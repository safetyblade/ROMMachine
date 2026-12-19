#!/usr/bin/env python3
"""Apply pinned ARMSX3 audio gain and Android compilation memory bounds."""
import pathlib
import subprocess
import sys

PIN = "d396f0b6b8372789e6423a4f4d242cab4c5135eb"
REL = "rpcs3/Emu/Audio/Oboe/OboeBackend.cpp"


def apply(root):
    revision = subprocess.check_output(["git", "-C", str(root), "rev-parse", "HEAD"], text=True).strip()
    if revision != PIN:
        raise ValueError("ARMSX3 source pin mismatch")
    path = root / REL
    source = path.read_text()
    replacements = [
        ("#include <algorithm>", "#include <algorithm>\n#include <atomic>"),
        ('LOG_CHANNEL(Oboe, "Oboe");', '''LOG_CHANNEL(Oboe, "Oboe");

namespace {
std::atomic<int> cartdeck_gain_percent{0};
}

extern "C" __attribute__((visibility("default"), used))
void _armsx3_cartdeckSetAudioGain(int percent)
{
    cartdeck_gain_percent.store(std::clamp(percent, 0, 100), std::memory_order_relaxed);
}'''),
        ("OboeBackend::onAudioReady(oboe::AudioStream* /*stream*/,", "OboeBackend::onAudioReady(oboe::AudioStream* stream,"),
        ('''\treturn oboe::DataCallbackResult::Continue;
}

void OboeBackend::onErrorAfterClose''', '''\t// Scale the output only, including underrun padding. Never modify guest samples or the held sample.
\tconst int gain = cartdeck_gain_percent.load(std::memory_order_relaxed);
\tif (gain != 100 && stream)
\t{
\t\tconst auto count = static_cast<size_t>(num_frames) * stream->getChannelCount();
\t\tif (stream->getFormat() == oboe::AudioFormat::Float)
\t\t{
\t\t\tauto* samples = static_cast<float*>(audio_data);
\t\t\tfor (size_t i = 0; i < count; ++i)
\t\t\t\tsamples[i] *= gain / 100.0f;
\t\t}
\t\telse if (stream->getFormat() == oboe::AudioFormat::I16)
\t\t{
\t\t\tauto* samples = static_cast<int16_t*>(audio_data);
\t\t\tfor (size_t i = 0; i < count; ++i)
\t\t\t\tsamples[i] = static_cast<int16_t>(static_cast<int32_t>(samples[i]) * gain / 100);
\t\t}
\t}
\treturn oboe::DataCallbackResult::Continue;
}

void OboeBackend::onErrorAfterClose'''),
    ]
    for old, new in replacements:
        if source.count(old) != 1:
            raise ValueError("Unexpected ARMSX3 audio patch anchor: " + old[:80])
        source = source.replace(old, new, 1)
    path.write_text(source)
    subprocess.run(["git", "-C", str(root), "diff", "--check", "--", REL], check=True)

    # The pinned core defaults to every hardware thread for PPU/SPU LLVM compilation.
    # Bound parallel compiler allocations on Android without changing desktop cfg or user files.
    memory_path = root / "rpcs3/Emu/system_utils.cpp"
    memory_source = memory_path.read_text()
    include = "#include <charconv>"
    if memory_source.count(include) != 1:
        raise ValueError("Unexpected ARMSX3 memory patch include")
    memory_source = memory_source.replace(include, include + "\n#include <atomic>\n#include <fstream>\n#include <sstream>", 1)
    old = "\t\tconst u32 thread_count = max_threads > 0 ? std::min(max_threads, hw_threads) : hw_threads;\n\t\treturn thread_count;"
    new = "\t\tconst u32 thread_count = max_threads > 0 ? std::min(max_threads, hw_threads) : hw_threads;\n#ifdef __ANDROID__\n\t\t// Bound concurrent LLVM jobs on phones. Unknown memory is conservative.\n\t\tunsigned long long total_kib = 0;\n\t\tunsigned long long available_kib = 0;\n\t\tstd::ifstream meminfo(\"/proc/meminfo\");\n\t\tstd::string line;\n\t\twhile (std::getline(meminfo, line))\n\t\t{\n\t\t\tstd::istringstream fields(line);\n\t\t\tstd::string key;\n\t\t\tunsigned long long value = 0;\n\t\t\tif (!(fields >> key >> value))\n\t\t\t\tcontinue;\n\t\t\tif (key == \"MemTotal:\") total_kib = value;\n\t\t\tif (key == \"MemAvailable:\") available_kib = value;\n\t\t\tif (total_kib && available_kib) break;\n\t\t}\n\t\tconst u32 limit = total_kib >= 8ull * 1024 * 1024 &&\n\t\t\tavailable_kib >= 4ull * 1024 * 1024 ? 2u : 1u;\n\t\tconst u32 effective = std::max(1u, std::min(thread_count, limit));\n\t\tstatic std::atomic<u32> last_limit{0};\n\t\tif (last_limit.exchange(effective) != effective)\n\t\t\tsys_log.notice(\"CARTDECK ARMSX3 memory-safe compile limit: %u\", effective);\n\t\treturn effective;\n#else\n\t\treturn thread_count;\n#endif"
    if memory_source.count(old) != 1:
        raise ValueError("Unexpected ARMSX3 LLVM worker-count anchor")
    memory_path.write_text(memory_source.replace(old, new, 1))
    subprocess.run(["git", "-C", str(root), "diff", "--check", "--", "rpcs3/Emu/system_utils.cpp"], check=True)


    apply_startup_budget(root)


def apply_startup_budget(root):
    """Constrain speculative work. Do not change guest codegen, virtual memory or cache keys."""
    changed = []

    def patch(relative, edits):
        path = root / "rpcs3/Emu" / relative
        text = path.read_text()
        for before, after in edits:
            if text.count(before) != 1:
                raise ValueError(f"Unexpected {relative} startup anchor: {before[:90]}")
            text = text.replace(before, after)
        path.write_text(text)
        changed.append(str(path.relative_to(root)))

    # The integration runs one game per isolated process. Snapshot cumulative
    # process high-water marks at the actual native boundaries, including phases
    # shorter than Android's sampling interval. They are not allocation totals.
    patch("system_utils.hpp", [
        ("struct GameInfo;", """namespace cartdeck_ps3
{
    enum metric : unsigned
    {
        workers, deferred_dirs, cache_hits, compile_attempts, linked, shader_workers,
        attrib_mib, interpreter_mib, presents,
        scan_hwm, compile_hwm, link_hwm, finish_hwm, rings_hwm,
        spu_cache_workers, spu_workers, spu_cache_hwm, spu_jit_hwm,
        dispatch_posted, dispatch_entered, dispatch_completed, dispatch_errors,
        ppu_wakes, ppu_commands, analysis_units, module_checks, modules_loaded,
        guest_flips, guest_presents, ppu_tid, direct_load, count
    };
    void set(metric key, u64 value);
    void increment(metric key);
    void peak(metric key);
    void mark(const char* literal);
}

struct GameInfo;"""),
    ])
    patch("system_utils.cpp", [
        ('#include <charconv>', '#include <charconv>\n#include <sys/resource.h>\n#include "system_progress.hpp"'),
        ('LOG_CHANNEL(sys_log, "SYS");', '''LOG_CHANNEL(sys_log, "SYS");

namespace cartdeck_ps3
{
    static std::atomic<u64> values[count]{};
    static std::atomic<const char*> step{"BOOT_REQUEST"};
    void mark(const char* literal) { step.store(literal, std::memory_order_release); }
    void set(metric key, u64 value) { values[key].store(value, std::memory_order_relaxed); }
    void increment(metric key) { values[key].fetch_add(1, std::memory_order_relaxed); }
    void peak(metric key)
    {
        rusage usage{};
        if (::getrusage(RUSAGE_SELF, &usage) != 0 || usage.ru_maxrss <= 0) return;
        const u64 current = static_cast<u64>(usage.ru_maxrss);
        u64 old = values[key].load(std::memory_order_relaxed);
        while (old < current && !values[key].compare_exchange_weak(old, current, std::memory_order_relaxed)) {}
    }
}

extern "C" __attribute__((visibility("default"), used))
const char* _armsx3_cartdeckStartupReport()
{
    static constexpr const char* keys[] = {
        "llvm_worker_limit", "deferred_precompile_dirs", "ppu_cache_hits", "ppu_compile_attempts",
        "ppu_linked_objects", "shader_workers", "vk_initial_attrib_mib", "vk_initial_interpreter_mib",
        "vk_present_success", "scan_peak_kib", "compile_peak_kib", "link_peak_kib", "jit_peak_kib", "rings_peak_kib",
        "spu_cache_workers", "spu_jit_workers", "spu_cache_peak_kib", "spu_jit_peak_kib",
        "dispatch_posted", "dispatch_entered", "dispatch_completed", "dispatch_errors",
        "ppu_wakes", "ppu_commands", "analysis_units", "module_checks", "modules_loaded",
        "guest_flip_requests", "vk_guest_present_success", "ppu_thread_id", "direct_module_load"
    };
    static_assert(sizeof(keys) / sizeof(keys[0]) == cartdeck_ps3::count);
    thread_local std::string report;
    report = "startup_step=";
    report += cartdeck_ps3::step.load(std::memory_order_acquire);
    report += "\\nwork_total=" + std::to_string(g_progr_ptotal.load());
    report += "\\nwork_done=" + std::to_string(g_progr_pdone.load());
    report += "\\nfiles_total=" + std::to_string(g_progr_ftotal.load());
    report += "\\nfiles_done=" + std::to_string(g_progr_fdone.load()) + "\\n";
    for (unsigned i = 0; i < cartdeck_ps3::count; ++i)
    {
        report += keys[i];
        report += '=';
        report += std::to_string(cartdeck_ps3::values[i].load(std::memory_order_relaxed));
        report += '\\n';
    }
    return report.c_str();
}'''),
        ('return effective;', 'cartdeck_ps3::set(cartdeck_ps3::workers, effective);\n\t\treturn effective;'),
    ])

    patch("Cell/PPUThread.cpp", [
        # The allocator also coordinates nested PRX and overlay compilation.
        ('const s32 by_cores = std::min<s32>(0x7fff, utils::get_thread_count());',
         'const s32 by_cores = std::min<s32>(0x7fff, rpcs3::utils::get_max_threads());'),
        ('std::min<u32>(software_thread_limit, cpu_thread_limit)',
         'std::min<u32>({software_thread_limit, cpu_thread_limit, rpcs3::utils::get_max_threads()})'),
        # Decide before the check-only JIT pass. A one-worker game that
        # won't walk directories has no use for its cache predictions.
        # Preserve VSH, firmware, restore fixups and actual PRX initialization.
        ('\t// Check main module cache\n\tif (!_main.segs.empty())', """\tconst std::string mount_point = vfs::get("/dev_flash/");
\tconst bool firmware_boot = Emu.IsPathInsideDir(Emu.GetBoot(), mount_point);
\tconst bool direct_load = !firmware_boot && !Emu.IsVsh() && !Emu.DeserialManager()
\t\t&& rpcs3::utils::get_max_threads() == 1;
\tcartdeck_ps3::set(cartdeck_ps3::direct_load, direct_load);
\tcartdeck_ps3::mark("MODULE_DISCOVERY");
\tif (!direct_load && !_main.segs.empty())"""),
        ('\tconst std::string mount_point = vfs::get("/dev_flash/");\n\n\tbool dev_flash_located',
         '\tbool dev_flash_located'),
        ('!Emu.GetCat().ends_with(\'P\') && Emu.IsPathInsideDir(Emu.GetBoot(), mount_point)',
         '!Emu.GetCat().ends_with(\'P\') && firmware_boot'),
        ('\t// Check preloaded libraries cache\n\tif (!compile_fw)', '\tif (!direct_load && !compile_fw)'),
        ('\tppu_precompile(dir_queue, &module_list, false);', """\tif (direct_load)
\t{
\t\tcartdeck_ps3::set(cartdeck_ps3::deferred_dirs, dir_queue.size());
\t}
\telse
\t{
\t\tcartdeck_ps3::mark("DIRECTORY_SCAN");
\t\tppu_precompile(dir_queue, &module_list, false);
\t}
\tcartdeck_ps3::peak(cartdeck_ps3::scan_hwm);"""),
        ('\t\tppu_initialize(_main);', """\t\tcartdeck_ps3::mark("MAIN_MODULE");
\t\tppu_initialize(_main);
\t\tcartdeck_ps3::increment(cartdeck_ps3::modules_loaded);"""),
        ('\t\tppu_initialize(*ptr);', """\t\t// Main is also in module_list for directory exclusion.
\t\tif (ptr == &_main) continue;
\t\tcartdeck_ps3::mark("PRELOADED_PRX");
\t\tppu_initialize(*ptr);
\t\tcartdeck_ps3::increment(cartdeck_ps3::modules_loaded);"""),
        ('\tppu_initialize_patch_helpers();',
         '\tcartdeck_ps3::mark("PATCH_HELPERS");\n\tppu_initialize_patch_helpers();'),
        ('\t_main.validate(0);', '\tcartdeck_ps3::mark("VALIDATE_EXECUTABLE");\n\t_main.validate(0);'),
        ('\t\t\t// Check object file', '\t\t\tcartdeck_ps3::increment(cartdeck_ps3::module_checks);\n\t\t\t// Check object file'),
        ('\t\t\tppu_initialize();', """\t\t\tcartdeck_ps3::increment(cartdeck_ps3::ppu_commands);
\t\t\tcartdeck_ps3::set(cartdeck_ps3::ppu_tid, ::gettid());
\t\t\tcartdeck_ps3::mark("ANALYSE_EXECUTABLE");
\t\t\tppu_initialize();"""),
        ('#include "PPUThread.h"', '#include "PPUThread.h"\n#include <unistd.h>'),
        ('\t\t\tspu_cache::initialize();', """\t\t\tcartdeck_ps3::mark("SPU_CACHE");
\t\t\tspu_cache::initialize();
\t\t\tcartdeck_ps3::mark("PROGRESS_DRAIN");"""),
        ('\t\t\tEmu.FixGuestTime();', '\t\t\tcartdeck_ps3::mark("GUEST_CLOCK");\n\t\t\tEmu.FixGuestTime();'),
        ('\t\t\tif (lv2_obj::is_scheduler_ready())',
         '\t\t\tcartdeck_ps3::mark("SCHEDULER_WAIT");\n\t\t\tif (lv2_obj::is_scheduler_ready())'),
        ('\t// Multithreaded load_object\n\tatomic_t<bool> compiled_new = false;',
         '''\t// On constrained phones validate cached objects now but reopen each at
\t// link time. Avoid retaining the whole uncompressed cache during compilation.
\tconst bool stream_cache = rpcs3::utils::get_max_threads() == 1;
\tatomic_t<bool> compiled_new = false;'''),
        ('\t\t\t\t\t\tentry.object = std::move(object);',
         '''\t\t\t\t\t\tif (!stream_cache) entry.object = std::move(object);
\t\t\t\t\t\tcartdeck_ps3::increment(cartdeck_ps3::cache_hits);'''),
        ('result = ppu_initialize2(jit, part, cache_path, obj_name);',
         '''cartdeck_ps3::increment(cartdeck_ps3::compile_attempts);
\t\t\t\t\t\tresult = ppu_initialize2(jit, part, cache_path, obj_name);
\t\t\t\t\t\tcartdeck_ps3::peak(cartdeck_ps3::compile_hwm);'''),
        ('\t// Initialize compiler instance\n\twhile (jits.size()', '''\t// Workers have joined. Drop analysis fragments before allocating linkers.
\tconst bool compiled_parts = !workload.empty();
\tworkload.clear();
\t// Initialize compiler instance
\twhile (jits.size()'''),
        ('const bool divide_by_twenty = !workload.empty();', 'const bool divide_by_twenty = compiled_parts;'),
        ('\t\t\t\t: jit->add(cache_path + entry.obj_name);', '''\t\t\t\t: jit->add(cache_path + entry.obj_name);
\t\t\tif (ok) cartdeck_ps3::increment(cartdeck_ps3::linked);
\t\t\tcartdeck_ps3::peak(cartdeck_ps3::link_hwm);'''),
        ('\t\t\tjit->fin();', '\t\t\tjit->fin();\n\t\t\tcartdeck_ps3::peak(cartdeck_ps3::finish_hwm);'),
    ])
    patch("Cell/SPUCommonRecompiler.cpp", [
        ('\tatomic_t<u32> pending_progress = 0;',
         '\tcartdeck_ps3::set(cartdeck_ps3::spu_cache_workers, worker_count);\n\tatomic_t<u32> pending_progress = 0;'),
        ('\t// Running out of JIT memory part-way',
         '\tcartdeck_ps3::peak(cartdeck_ps3::spu_cache_hwm);\n\t// Running out of JIT memory part-way'),
        ('const auto target = compiler->compile(std::move(func2));',
         'const auto target = compiler->compile(std::move(func2));\n'
         '\t\t\t\tcartdeck_ps3::peak(cartdeck_ps3::spu_jit_hwm);'),
        ('\t\tstd::vector<u8> notify_compile(worker_count);',
         '''\t\tworker_count = std::min<u32>(worker_count, rpcs3::utils::get_max_threads());
\t\tcartdeck_ps3::set(cartdeck_ps3::spu_workers, worker_count);
\t\tstd::vector<u8> notify_compile(worker_count);'''),
    ])
    include = ('#include "stdafx.h"', '#include "stdafx.h"\n#include "Emu/system_utils.hpp"')
    patch("RSX/VK/VKPipelineCompiler.cpp", [
        include,
        ('\t\treturn num_worker_threads;', '''\t\tnum_worker_threads = std::min<int>(num_worker_threads, rpcs3::utils::get_max_threads());
\t\tcartdeck_ps3::set(cartdeck_ps3::shader_workers, num_worker_threads);
\t\treturn num_worker_threads;'''),
    ])
    # Match the pin's existing small growable rings. Keep the normal dynamic
    # grow/reclaim path and the hardware view limit, which clamps to heap.size().
    patch("RSX/VK/VKGSRender.cpp", [
        include,
        # The native skip button is inaccessible behind the embedded host.
        # Do not submit the speculative matrix and wait on every deferred
        # callback before RunPPU. get() synchronously links and caches the
        # exact requested interpreter pipeline on a miss. Keep shader disk cache.
        ("""\tif (g_cfg.video.shadermode == shader_mode::async_with_interpreter ||
\t\tg_cfg.video.shadermode == shader_mode::interpreter_only)
\t{
\t\tstd::unique_ptr<rsx::shader_loading_dialog> dlg = RSX(m_ctx)->overlay_manager()
\t\t\t? std::make_unique<rsx::shader_loading_dialog_native>(RSX(m_ctx))
\t\t\t: std::make_unique<rsx::shader_loading_dialog>();
\t\tm_shader_interpreter.preload(dlg.get());
\t\tdlg->close();
\t}""", '\tcartdeck_ps3::mark("GAME_SHADER_CACHE");'),
        ('\tcreate_frame_context();\n\n\tif (Emu.GetBootMode()', '\tcartdeck_ps3::mark("FRAME_CONTEXT");\n\tcreate_frame_context();\n\n\tif (Emu.GetBootMode()'),
        ('\t// VRAM allocation\n\t// This first set', '''\tconst u32 initial_ring_mib = rpcs3::utils::get_max_threads() == 1 ? 16u : 32u;
\tcartdeck_ps3::set(cartdeck_ps3::attrib_mib, initial_ring_mib);
\t// VRAM allocation
\t// This first set'''),
        ('attrib_ring_usage, VK_ATTRIB_RING_BUFFER_SIZE_M *', 'attrib_ring_usage, initial_ring_mib *'),
        ('m_vertex_instructions_buffer.create(VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, 64 *',
         '''cartdeck_ps3::set(cartdeck_ps3::interpreter_mib, 2 * initial_ring_mib);
\t\tm_vertex_instructions_buffer.create(VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, initial_ring_mib *'''),
        ('m_fragment_instructions_buffer.create(VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, 64 *',
         'm_fragment_instructions_buffer.create(VK_BUFFER_USAGE_STORAGE_BUFFER_BIT, initial_ring_mib *'),
        ('\t// Initialize optional allocation information with placeholders',
         '\tcartdeck_ps3::peak(cartdeck_ps3::rings_hwm);\n\t// Initialize optional allocation information with placeholders'),
    ])
    patch("Cell/PPUAnalyser.cpp", [
        include,
        ('\t\tif (check_aborted && check_aborted())',
         '\t\tif (check_aborted) cartdeck_ps3::increment(cartdeck_ps3::analysis_units);\n'
         '\t\tif (check_aborted && check_aborted())'),
    ])
    patch("System.cpp", [
        ('\t\tcpu.state.notify_one();\n\t\tsignalled_thread = true;',
         '\t\tcartdeck_ps3::increment(cartdeck_ps3::ppu_wakes);\n'
         '\t\tcpu.state.notify_all();\n\t\tsignalled_thread = true;'),
        ('\tlv2_obj::make_scheduler_ready();',
         '\tcartdeck_ps3::mark("SCHEDULER_RELEASE");\n\tlv2_obj::make_scheduler_ready();'),
        ('\tm_state.compare_and_swap_test(system_state::starting, system_state::running);',
         '\tif (m_state.compare_and_swap_test(system_state::starting, system_state::running))\n'
         '\t\tcartdeck_ps3::mark("RUNNING");'),
    ])
    # Renderer initialization and Emu.Run can race. Recheck the handoff
    # in the existing RSX startup wait, post once and retain the core's
    # stop-generation check. Do not run under the caller's locks.
    patch("RSX/RSXThread.cpp", [
        ('\t\t\tm_renderer->on_init();\n\t\t\tcreate_backend_resources();',
         '\t\t\tm_renderer->on_init();\n\t\t\tcartdeck_ps3::mark("RSX_RESOURCES");\n\t\t\tcreate_backend_resources();'),
        ('\t\t\tm_renderer->on_init();', '\t\t\tcartdeck_ps3::mark("RSX_INIT");\n\t\t\tm_renderer->on_init();'),
        ("""\t\tif (Emu.IsStarting())
\t\t{
\t\t\tEmu.CallFromMainThread([]
\t\t\t{
\t\t\t\tEmu.RunPPU();
\t\t\t});
\t\t}""", """\t\tbool requested = false;
\t\tcartdeck_ps3::mark("RSX_READY");
\t\tauto request_ppu = [&requested]()
\t\t{
\t\t\tif (requested || !Emu.IsStarting()) return;
\t\t\trequested = true;
\t\t\tcartdeck_ps3::mark("DISPATCH_PENDING");
\t\t\tcartdeck_ps3::increment(cartdeck_ps3::dispatch_posted);
\t\t\tEmu.CallFromMainThread([]
\t\t\t{
\t\t\t\tif (!Emu.IsStarting()) return;
\t\t\t\tcartdeck_ps3::increment(cartdeck_ps3::dispatch_entered);
\t\t\t\tcartdeck_ps3::mark("PPU_WAKE");
\t\t\t\t// Android builds with -fno-exceptions. Never intercept a native failure.
\t\t\t\tstruct dispatch_guard
\t\t\t\t{
\t\t\t\t\tbool completed = false;
\t\t\t\t\t~dispatch_guard()
\t\t\t\t\t{
\t\t\t\t\t\tcartdeck_ps3::increment(completed ? cartdeck_ps3::dispatch_completed : cartdeck_ps3::dispatch_errors);
\t\t\t\t\t}
\t\t\t\t} guard;
\t\t\t\tEmu.RunPPU();
\t\t\t\tguard.completed = true;
\t\t\t});
\t\t};
\t\trequest_ppu();"""),
        ('\t\twhile (!rsx_thread_running || Emu.IsPausedOrReady())\n\t\t{',
         '\t\twhile (!rsx_thread_running || Emu.IsPausedOrReady())\n\t\t{\n\t\t\trequest_ppu();'),
    ])
    # Queueing and vkQueuePresent may run on different frames. Carry
    # provenance with the exact frame context through deferred presentation.
    patch("RSX/VK/VKGSRenderTypes.hpp", [
        ('\t\tu32 present_image = -1;', '\t\tu32 present_image = -1;\n\t\tbool cartdeck_guest_image = false;'),
    ])
    patch("RSX/VK/VKPresent.cpp", [
        ('\tif (!info.emu_flip)\n\t{\n\t\t// Native UI flips',
         '\tif (info.emu_flip) cartdeck_ps3::increment(cartdeck_ps3::guest_flips);\n'
         '\tif (!info.emu_flip)\n\t{\n\t\t// Native UI flips'),
        ('\tqueue_swap_request();', '\tm_current_frame->cartdeck_guest_image = info.emu_flip && image_to_flip;\n\tqueue_swap_request();'),
        ('\tctx->swap_command_buffer = nullptr;', '\tctx->cartdeck_guest_image = false;\n\tctx->swap_command_buffer = nullptr;'),
        include,
        ('\t\tswitch (VkResult error = present_result)', '''\t\tif (present_result == VK_SUCCESS || present_result == VK_SUBOPTIMAL_KHR)
\t\t{
\t\t\tcartdeck_ps3::increment(cartdeck_ps3::presents);
\t\t\tif (ctx->cartdeck_guest_image) cartdeck_ps3::increment(cartdeck_ps3::guest_presents);
\t\t}
\t\tswitch (VkResult error = present_result)'''),
    ])
    subprocess.run(["git", "-C", str(root), "diff", "--check", "--", *changed], check=True)


if __name__ == "__main__":
    apply(pathlib.Path(sys.argv[1]))
