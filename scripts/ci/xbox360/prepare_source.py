"""Deterministic adaptation of the pinned Android runtime, not its frontend."""
import pathlib
import re
import shutil


def prepare(source, support):
    source, support = pathlib.Path(source), pathlib.Path(support)
    cpp = source / 'emulator-core/src/main/cpp'
    shutil.copyfile(support / 'cartdeck_progress.h', cpp / 'cartdeck_progress.h')
    # Native-only Gradle build; the upstream branded application is never built.
    settings = source / 'settings.gradle'
    settings.write_text(settings.read_text().replace("include ':app'", ''))
    cmake = cpp / 'CMakeLists.txt'
    cmake.write_text(cmake.read_text().replace('OUTPUT_NAME "e"', 'OUTPUT_NAME "cartdeck_xenia"'))
    gradle = source / 'emulator-core/build.gradle'
    gradle.write_text(gradle.read_text().replace("abiFilters 'arm64-v8a'", "abiFilters 'arm64-v8a'\n                arguments '-DANDROID_STL=c++_static'"))
    jni = cpp / 'emulator_xendroid.cpp'
    text = jni.read_text()
    text = '#include "cartdeck_progress.h"\n' + text
    text = text.replace('    g_context = env->NewGlobalRef(context);',
                        '    g_context = env->NewGlobalRef(context);\n    cartdeck::mark(cartdeck::HOST_INIT);')
    # Register only the retained ABI. Metadata/install/delete/profile UIs remain outside this adapter.
    start = text.index('    static const JNINativeMethod methods[] = {', text.index('int register_xendroid_Emulator'))
    end = text.index('    return env->RegisterNatives', start)
    text = text[:start] + '''    static const JNINativeMethod methods[] = {
        {"setup_context", "(Landroid/content/Context;)V", (void*)j_setup_context},
        {"install_content", "(Ljava/lang/String;Ljava/lang/String;)I", (void*)j_install_content},
        {"setup_launch_args", "([Ljava/lang/String;)V", (void*)j_setup_launch_args},
        {"setup_uri_info_list_file", "(Ljava/lang/String;)V", (void*)j_setup_uri_info_list_file},
        {"cartdeck_report", "()Ljava/lang/String;", (void*)j_cartdeck_report},
        {"cartdeck_set_xgfx_diagnostics", "(Z)V", (void*)j_cartdeck_set_xgfx_diagnostics},
    };
''' + text[end:]
    text = text.replace('int register_xendroid_Emulator(JNIEnv* env)', '''static jstring j_cartdeck_report(JNIEnv* env, jobject) {
    char out[16384]; cartdeck::report(out, sizeof(out)); return env->NewStringUTF(out);
}
static void j_cartdeck_set_xgfx_diagnostics(JNIEnv*, jobject, jboolean enabled) {
    cartdeck::perf::set_capture_enabled(enabled == JNI_TRUE);
}
int register_xendroid_Emulator(JNIEnv* env)''')
    # Release JNI strings; do not pin per-launch arrays indefinitely.
    text = text.replace('g_launch_args.push_back(env->GetStringUTFChars(arg,NULL) );',
                        'const char* p = env->GetStringUTFChars(arg,nullptr);\n'
                        '        g_launch_args.emplace_back(p); env->ReleaseStringUTFChars(arg,p); env->DeleteLocalRef(arg);')
    text += """
extern "C" JNIEXPORT void JNICALL
Java_com_swordfish_lemuroid_app_shared_game_xbox360_Xbox360Activity_nativeSetGameplayVolume(
    JNIEnv*, jobject, jint percent) {
    if (percent >= 0 && percent <= 100)
        cartdeck::gameplay_audio_percent.store(percent, std::memory_order_relaxed);
}
extern "C" JNIEXPORT jboolean JNICALL
Java_com_swordfish_lemuroid_app_shared_game_xbox360_Xbox360Activity_nativeGameplayAudioSupported(
    JNIEnv*, jobject) {
    return cartdeck::gameplay_audio_supported.load(std::memory_order_relaxed) ? JNI_TRUE : JNI_FALSE;
}
"""
    jni.write_text(text)
    # P1C-05B: upstream VFS extractor must propagate failures instead of
    # reporting success for a truncated or escaping package. Exact pinned anchors.
    vfs = cpp / 'xenia/src/xenia/vfs/virtual_file_system.cc'
    source = vfs.read_text()
    old = """  if (extract_to_root) {
    dest_name = base_path / xe::to_path(entry->name());
  }

  if (entry->attributes() & kFileAttributeDirectory) {"""
    new = """  if (extract_to_root) {
    dest_name = base_path / xe::to_path(entry->name());
  }
  const auto relative = dest_name.lexically_relative(base_path);
  if (relative.empty() || relative.is_absolute()) return X_STATUS_INVALID_PARAMETER;
  for (const auto& component : relative) {
    if (component == "..") return X_STATUS_INVALID_PARAMETER;
  }

  if (entry->attributes() & kFileAttributeDirectory) {"""
    assert source.count(old) == 1
    source = source.replace(old, new)
    old = '      fwrite(map->data() + offset, bytes_to_read, 1, file);'
    new = """      if (fwrite(map->data() + offset, 1, bytes_to_read, file) != bytes_to_read) {
        map->Close();
        fclose(file);
        in_file->Destroy();
        return X_STATUS_DISK_FULL;
      }"""
    assert source.count(old) == 1
    source = source.replace(old, new)
    old = """      in_file->ReadSync(std::span<uint8_t>(buffer, write_buffer_size), offset,
                        &bytes_read);
      fwrite(buffer, bytes_read, 1, file);"""
    new = """      const auto requested = std::min(write_buffer_size, remaining_size);
      const auto status = in_file->ReadSync(std::span<uint8_t>(buffer, requested), offset,
                                           &bytes_read);
      if (status != X_STATUS_SUCCESS || !bytes_read || bytes_read > requested ||
          fwrite(buffer, 1, bytes_read, file) != bytes_read) {
        fclose(file);
        in_file->Destroy();
        delete[] buffer;
        return X_STATUS_ACCESS_DENIED;
      }"""
    assert source.count(old) == 1
    source = source.replace(old, new)
    old = """  fclose(file);
  in_file->Destroy();

  if (buffer) {
    delete[] buffer;
  }
  return 0;"""
    new = """  const int close_status = fclose(file);
  in_file->Destroy();

  if (buffer) {
    delete[] buffer;
  }
  return close_status == 0 ? X_STATUS_SUCCESS : X_STATUS_DISK_FULL;"""
    assert source.count(old) == 1
    source = source.replace(old, new)
    old = '    ExtractContentFile(entry, base_path, progress);'
    new = """    const auto status = ExtractContentFile(entry, base_path, progress);
    if (status != X_STATUS_SUCCESS) return status;"""
    assert source.count(old) == 1
    source = source.replace(old, new)
    vfs.write_text(source)
    host = cpp / 'xendroid_emu.cpp'
    text = '#include "cartdeck_progress.h"\n' + host.read_text()
    text = text.replace('DECLARE_bool(host_present_from_non_ui_thread);', 'DECLARE_bool(host_present_from_non_ui_thread);\nDECLARE_string(vulkan_lib_path);')
    text = text.replace('cvars::host_present_from_non_ui_thread = true;', 'cvars::host_present_from_non_ui_thread = true;\n    cvars::vulkan_lib_path.clear(); // CARTDECK baseline is always the system Vulkan loader.\n    cvars::android_soft_keyboard = false; cvars::android_disc_swap = false; cvars::android_message_box = false;')
    text = text.replace('XELOGE("Failed to setup emulator: {:08X}", result);',
                        'cartdeck::fail(result); XELOGE("Failed to setup emulator: {:08X}", result);')
    text = text.replace('XELOGE("Failed to setup subsystems: {:08X}", result);',
                        'cartdeck::fail(result); XELOGE("Failed to setup subsystems: {:08X}", result);')
    text = text.replace('    app_context().CallInUIThread(\n            [this]() { emu_window->SetupGraphicsSystemPresenterPainting(); });',
                        '    cartdeck::mark(cartdeck::GPU_READY);\n    cartdeck::mark(cartdeck::AUDIO_INPUT_READY);\n'
                        '    app_context().CallInUIThread(\n            [this]() { emu_window->SetupGraphicsSystemPresenterPainting(); });')
    text = text.replace('xe::FatalError(fmt::format("Failed to launch target: {:08X}", result));',
                        'cartdeck::fail(result); xe::FatalError(fmt::format("Failed to launch target: {:08X}", result));')
    text = text.replace('''    auto xam = emu->kernel_state()->GetKernelModule''',
                        '''    cartdeck::mark(cartdeck::CONTENT_OPENED); cartdeck::mark(cartdeck::GUEST_BOOT);
    auto xam = emu->kernel_state()->GetKernelModule''')
    # Upstream quit is empty. Request the existing UI loop to drain, then destroy the guest.
    text = text.replace('    void quit(){\n    }',
                        '    void quit(){\n        if (g_app_context) g_app_context->RequestDeferredQuit();\n    }')
    text = text.replace('''        if(g_windowed_app->OnInitialize()){
            wnd_ctx.main_loop();
        }''', '''        if(g_windowed_app->OnInitialize()){
            wnd_ctx.main_loop();
        }
        g_windowed_app.reset();
        g_windowed_app_ref = nullptr; g_app_context = nullptr;
        cartdeck::exited = true;''')
    audio_factory = '    return factory.Create(cvars::apu, processor);'
    assert text.count(audio_factory) == 1
    text = text.replace(audio_factory,
        '    auto system = factory.Create(cvars::apu, processor);\n'
        '    const auto driver = system ? system->name() : "";\n'
        '    cartdeck::gameplay_audio_supported.store(driver == "AAudio" || driver == "OpenSLES", std::memory_order_relaxed);\n'
        '    cartdeck::audio_backend.store(driver == "AAudio" ? "AAudio" : driver == "OpenSLES" ? "OpenSLES" :\n'
        '        system ? "UNKNOWN" : "NOT_CAPTURED");\n'
        '    return system;')
    host.write_text(text)
    jit = cpp / 'xenia/src/xenia/cpu/backend/a64/a64_code_cache.cc'
    text = '#include "cartdeck_progress.h"\n' + jit.read_text()
    text = text.replace('''#if defined(__linux__)
  if (!cvars::a64_perf_map)''', '''  cartdeck::jit_blocks.fetch_add(1); // JIT compilation, not guest instruction retirement.
#if defined(__linux__)
  if (!cvars::a64_perf_map)''')
    jit.write_text(text)
    # Header must also be visible to the separately compiled ARM64 backend target.
    cmake.write_text(cmake.read_text() + '\ntarget_include_directories(xenia-cpu-backend-a64 PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}")\n')
    # Device evidence comes from the actual selected physical device, not Android feature flags.
    device = cpp / 'xenia/src/xenia/ui/vulkan/vulkan_device.cc'
    text = '#include "cartdeck_progress.h"\n' + device.read_text()
    text = text.replace('ifn.vkGetPhysicalDeviceProperties(physical_device, &properties);',
        'ifn.vkGetPhysicalDeviceProperties(physical_device, &properties);\n'
        '  cartdeck::gpu_vendor = properties.vendorID; cartdeck::gpu_device = properties.deviceID;\n'
        '  cartdeck::gpu_driver = properties.driverVersion; cartdeck::vulkan_api = properties.apiVersion;')
    text = text.replace('if (!supported_features.independentBlend) {',
        'if (!supported_features.independentBlend) {\n'
        '      cartdeck::missing_capability = "independentBlend"; cartdeck::fail(0x36000001);')
    text = text.replace('if (device_create_result != VK_SUCCESS) {',
        'cartdeck::device_result = device_create_result;\n  if (device_create_result != VK_SUCCESS) {\n'
        '    cartdeck::fail(0x36000002);')
    device.write_text(text)
    pipeline = cpp / 'xenia/src/xenia/gpu/vulkan/vulkan_pipeline_cache.cc'
    pipeline_text = pipeline.read_text()
    submission = 'void VulkanPipelineCache::EndSubmission() {'
    assert pipeline_text.count(submission) == 1
    pipeline.write_text('#include "cartdeck_progress.h"\n' + pipeline_text.replace(
        submission, submission + '\n  cartdeck::async_skip_draws = int(cvars::vulkan_async_skip_draws);'))
    presenter = cpp / 'xenia/src/xenia/ui/vulkan/vulkan_presenter.cc'
    text = '#include "cartdeck_progress.h"\n' + presenter.read_text()
    text = text.replace('switch (present_result) {',
        'cartdeck::present_result = present_result;\n'
        '  if (present_result == VK_SUCCESS || present_result == VK_SUBOPTIMAL_KHR) ++cartdeck::host_presents;\n'
        '  if (present_result == VK_ERROR_DEVICE_LOST) cartdeck::fail(0x36000003);\n'
        '  switch (present_result) {')
    presenter.write_text(text)
    gpu = cpp / 'xenia/src/xenia/gpu/vulkan/vulkan_command_processor.cc'
    text = '#include "cartdeck_progress.h"\n' + gpu.read_text()
    text = text.replace('xe::RecordGuestPresent();', 'xe::RecordGuestPresent(); ++cartdeck::guest_swaps;')
    gpu.write_text(text)
    cmake.write_text(cmake.read_text() + '\ntarget_include_directories(xenia-ui-vulkan PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}")\n'
                     'target_include_directories(xenia-gpu-vulkan PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}")\n')
    # Android trigger values were ignored upstream. Preserve the full 0..255 range.
    driver = cpp / 'xe_android_input_driver.cpp'
    text = driver.read_text().replace('                                left_trigger = 0xFF;', '                                left_trigger = static_cast<uint8_t>(std::clamp(ks.value, 0, 255));')
    text = text.replace('                                right_trigger = 0xFF;', '                                right_trigger = static_cast<uint8_t>(std::clamp(ks.value, 0, 255));')
    text = '#include <algorithm>\n' + text
    # GetState also reads key_status_; protect it with the same mutex as OnKey.
    text = text.replace('packet_number_++;', 'std::lock_guard<std::mutex> state_lock(key_status_mutex_);\n                packet_number_++;')
    assert text.count('std::clamp(ks.value, 0, 255)') == 2
    assert 'out_caps->gamepad.left_trigger = 0xFF;' in text
    assert 'out_caps->gamepad.right_trigger = 0xFF;' in text
    driver.write_text(text)
    from player_ports import apply as apply_ports
    apply_ports(cpp)
    for marker in ('j_cartdeck_report', 'cartdeck::HOST_INIT'):
        assert marker in jni.read_text(), marker
    assert 'cartdeck::GPU_READY' in host.read_text()

    from repair_shared_memory import apply
    apply(cpp)
    from shader_translation_wait import apply as apply_shader_wait
    apply_shader_wait(cpp)
    from instrument_performance import instrument
    aaudio = cpp / 'xe_aaudio_audio_driver.cpp'
    text = aaudio.read_text()
    master = '  const uint32_t master = std::min<uint32_t>(cvars::volume, 100);'
    assert text.count(master) == 1
    aaudio.write_text('#include "cartdeck_progress.h"\n' + text.replace(master,
        '  const int selected = cartdeck::gameplay_audio_percent.load(std::memory_order_relaxed);\n'
        '  const uint32_t master = selected >= 0 ? selected : std::min<uint32_t>(cvars::volume, 100);'))
    opensles = cpp / 'xe_opensles_audio_driver.cpp'
    text = opensles.read_text()
    mute = '    if (cvars::volume == 0) {'
    assert text.count(mute) == 1
    text = text.replace(mute, '    const int selected = cartdeck::gameplay_audio_percent.load(std::memory_order_relaxed);\n'
                       '    if (selected == 0 || (selected < 0 && cvars::volume == 0)) {')
    callback_output = '          output_frame, buffer, driver->channel_samples_);'
    assert text.count(callback_output) == 1
    opensles.write_text('#include "cartdeck_progress.h"\n' + text.replace(callback_output, callback_output +
        '\n      if (selected > 0 && selected < 100) {\n'
        '        for (auto& sample : output_frame) sample *= selected / 100.0f;\n'
        '      }'))
    instrument(cpp, support)
    # Upstream Xendroid+ #123: don't yield on every guest audio change-bit query.
    from remove_audio_stub_yield import apply as remove_audio_yield
    remove_audio_yield(cpp)
