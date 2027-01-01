#!/usr/bin/env python3
"""Relocate the pinned Vita SDL JNI/Java namespace without touching CARTDECK SDL."""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess

SDL_REVISION = "fa2c02bb6e21974a89ea9824bc53c9932abe5f9c"
VITA_REVISION = "d9c2be18a3df779e0cd06301737251bd80edc99d"
REPLACEMENTS = {
    b"org_libsdl_app": b"dev_prestwich_cartdeck_vita_sdl",
    b"org/libsdl/app": b"dev/prestwich/cartdeck/vita/sdl",
    b"org.libsdl.app": b"dev.prestwich.cartdeck.vita.sdl",
}


def git(root, *args, allowed=(0,)):
    result = subprocess.run(["git", "-C", str(root), *args], capture_output=True)
    if result.returncode not in allowed:
        raise RuntimeError(result.stderr.decode(errors="replace"))
    return result.stdout


def relocate(root, paths):
    args = ["grep", "-I", "-l", "-z", "-F"]
    for old in REPLACEMENTS:
        args += ["-e", old.decode()]
    names = git(root, *args, "--", *paths, allowed=(0, 1))
    changed = []
    for name in names.decode().split("\0"):
        if not name:
            continue
        p = root / name
        if p.is_symlink() or not p.is_file():
            raise ValueError(f"Unsafe source: {name}")
        original = p.read_bytes()
        modified = original
        for old, new in REPLACEMENTS.items():
            modified = modified.replace(old, new)
        if modified == original:
            raise ValueError(f"No replacement in {name}")
        p.write_bytes(modified)
        changed.append(name)
    return sorted(changed)


def patch_rear_touch(root):
    """Add an independent Android rear panel on the SDL event thread.

    The reserved touch device ID marks normalized panel coordinates, not a
    front-screen finger. Preserve the original upstream touch paths elsewhere.
    """
    changed = []

    def edit(name, replacements):
        target = root / name
        source = target.read_text()
        for old, new in replacements:
            if source.count(old) != 1:
                raise ValueError(f"Unexpected rear-touch patch anchor in {name}: {old[:80]}")
            source = source.replace(old, new, 1)
        target.write_text(source)
        changed.append(name)

    edit("vita3k/touch/include/touch/state.h", [
        ("#include <atomic>", "#include <atomic>\n#include <mutex>"),
        ("struct TouchState {", """// Reserved synthetic SDL touch device for CARTDECK's independently routed rear panel.
constexpr SDL_TouchID CARTDECK_REAR_TOUCH_ID = static_cast<SDL_TouchID>(-42);

struct TouchState {
    std::mutex cartdeck_rear_mutex;
    SDL_TouchFingerEvent cartdeck_rear_fingers[8] = {};
    uint8_t cartdeck_rear_count = 0;
    uint8_t cartdeck_rear_next_id = 1;"""),
        ("        touch_mode[0] = SCE_TOUCH_SAMPLING_STATE_STOP;", """        {
            std::lock_guard<std::mutex> lock(cartdeck_rear_mutex);
            std::fill_n(cartdeck_rear_fingers, 8, SDL_TouchFingerEvent{});
            cartdeck_rear_count = 0;
            cartdeck_rear_next_id = 1;
        }
        touch_mode[0] = SCE_TOUCH_SAMPLING_STATE_STOP;"""),
    ])
    edit("vita3k/touch/src/touch.cpp", [
        ("        buffers[touch.touchscreen_port] = touch_data;", """        buffers[touch.touchscreen_port] = touch_data;
#ifdef __ANDROID__
        {
            std::lock_guard<std::mutex> guard(touch.cartdeck_rear_mutex);
            // Finger IDs 33/34 are reserved for the assigned controller's R2/L2.
            // Merge independently of the touchscreen and rear panel view.
            for (uint8_t i = 0; i < touch.cartdeck_rear_count; ++i) {
                const auto &finger = touch.cartdeck_rear_fingers[i];
                const auto port = finger.fingerID == 33 ? SCE_TOUCH_PORT_FRONT : SCE_TOUCH_PORT_BACK;
                auto &panel = buffers[port];
                if (panel.reportNum >= SCE_TOUCH_MAX_REPORT)
                    continue;
                auto &report = panel.report[panel.reportNum++];
                report = {};
                report.id = static_cast<uint8_t>(finger.touchID);
                report.force = touch.force_touch_enabled[port] ? 128 : 0;
                report.x = to_panel_units(finger.x, 1920.0f);
                report.y = port == SCE_TOUCH_PORT_FRONT ? to_panel_units(finger.y, 1088.0f)
                                                        : 108 + to_panel_units(finger.y, 781.0f);
            }
        }
#endif"""),
        ("int handle_touch_event(TouchState &state, SDL_TouchFingerEvent &finger) {", """int handle_touch_event(TouchState &state, SDL_TouchFingerEvent &finger) {
#ifdef __ANDROID__
    if (finger.touchID == CARTDECK_REAR_TOUCH_ID) {
        std::lock_guard<std::mutex> guard(state.cartdeck_rear_mutex);
        auto *first = state.cartdeck_rear_fingers;
        auto *end = first + state.cartdeck_rear_count;
        auto *found = std::find_if(first, end, [&](const auto &entry) {
            return entry.fingerID == finger.fingerID;
        });
        if (finger.type == SDL_EVENT_FINGER_DOWN && found == end && state.cartdeck_rear_count < 8) {
            *end = finger;
            // Separate ID range from ordinary front contacts.
            end->touchID = 64 + state.cartdeck_rear_next_id;
            state.cartdeck_rear_next_id = (state.cartdeck_rear_next_id + 1) % 64;
            ++state.cartdeck_rear_count;
        } else if (found != end && finger.type == SDL_EVENT_FINGER_MOTION) {
            auto id = found->touchID;
            *found = finger;
            found->touchID = id;
        } else if (found != end && (finger.type == SDL_EVENT_FINGER_UP || finger.type == SDL_EVENT_FINGER_CANCELED)) {
            std::move(found + 1, end, found);
            --state.cartdeck_rear_count;
        }
        return 0;
    }
#endif"""),
    ])
    edit("vita3k/sdl-frontend/src/session.cpp", [
        ("                    handle_touch_event(emuenv.touch, event.tfinger);\n                    auto &mouse", """                    handle_touch_event(emuenv.touch, event.tfinger);
#ifdef __ANDROID__
                    if (event.tfinger.touchID == CARTDECK_REAR_TOUCH_ID)
                        break;
#endif
                    auto &mouse"""),
    ])
    edit("vita3k/android/jni/input_overlay.cpp", [
        ("#include <touch/functions.h>", "#include <touch/functions.h>\n#include <touch/state.h>\n#include <SDL3/SDL_events.h>\n#include <algorithm>\n#include <cmath>"),
        ('extern "C" {', """extern "C" {

JNIEXPORT jboolean JNICALL
Java_org_vita3k_emulator_overlay_InputOverlay_cartdeckRearTouch(JNIEnv *, jobject, jint action, jint id, jfloat x, jfloat y) {
    auto *controller = get_app_session_controller();
    if (!controller || !controller->has_active_session() || id < 0 || id > 33 ||
        !std::isfinite(x) || !std::isfinite(y))
        return JNI_FALSE;
    SDL_Event event{};
    switch (action) {
    case 0: event.type = SDL_EVENT_FINGER_DOWN; break;
    case 1: event.type = SDL_EVENT_FINGER_MOTION; break;
    case 2: event.type = SDL_EVENT_FINGER_UP; break;
    case 3: event.type = SDL_EVENT_FINGER_CANCELED; break;
    default: return JNI_FALSE;
    }
    event.tfinger.touchID = CARTDECK_REAR_TOUCH_ID;
    event.tfinger.fingerID = static_cast<SDL_FingerID>(id + 1);
    event.tfinger.x = std::clamp(x, 0.0f, 1.0f);
    event.tfinger.y = std::clamp(y, 0.0f, 1.0f);
    event.tfinger.pressure = action < 2 ? 1.0f : 0.0f;
    return SDL_PushEvent(&event) ? JNI_TRUE : JNI_FALSE;
}
"""),
    ])
    edit("android/app/src/main/java/org/vita3k/emulator/overlay/InputOverlay.java", [
        ("  public native void setTouchState(boolean is_back);", """  public native void setTouchState(boolean is_back);
  public native boolean cartdeckRearTouch(int action, int id, float x, float y);"""),
    ])
    return changed


def patch_session_audio(root):
    """Add a transient game-only gain without changing Vita configuration or saves."""
    changed = []

    def edit(name, replacements):
        target = root / name
        source = target.read_text()
        for old, new in replacements:
            if source.count(old) != 1:
                raise ValueError(f"Unexpected Vita audio patch anchor in {name}: {old[:80]}")
            source = source.replace(old, new, 1)
        target.write_text(source)
        changed.append(name)

    edit("vita3k/audio/include/audio/state.h", [
        ("    float global_volume = 1;",
         "    float global_volume = 1;\n    std::atomic<float> cartdeck_gain{1.0f};"),
        ("    void set_global_volume(float volume);",
         "    void set_global_volume(float volume);\n    void set_cartdeck_gain(float gain);"),
    ])
    edit("vita3k/audio/src/audio.cpp", [
        ("adapter->set_volume(out_port, volume * global_volume);",
         "adapter->set_volume(out_port, volume * global_volume * cartdeck_gain.load());"),
        ("adapter->set_volume(*port, port->volume * volume);",
         "adapter->set_volume(*port, port->volume * volume * cartdeck_gain.load());"),
        ("void AudioState::switch_state(const bool pause) {", """void AudioState::set_cartdeck_gain(float gain) {
    const std::lock_guard lock(mutex);
    cartdeck_gain.store(gain);
    if (!adapter)
        return;
    for (const auto &[_, port] : out_ports)
        adapter->set_volume(*port, port->volume * global_volume * gain);
}

void AudioState::switch_state(const bool pause) {"""),
    ])
    edit("vita3k/android/jni/native_config.cpp", [
        ('extern "C" {', """extern "C" {

JNIEXPORT jboolean JNICALL
Java_org_vita3k_emulator_NativeLib_cartdeckSetAudioGain(JNIEnv *, jobject, jint percent) {
    auto *emuenv = get_emuenv();
    if (!emuenv || percent < 0 || percent > 100)
        return JNI_FALSE;
    emuenv->audio.set_cartdeck_gain(percent / 100.0f);
    return JNI_TRUE;
}
"""),
    ])
    edit("android/app/src/main/java/org/vita3k/emulator/NativeLib.kt", [
        ("    external fun getGlobalConfig(): EmulatorConfig",
         "    external fun getGlobalConfig(): EmulatorConfig\n    external fun cartdeckSetAudioGain(percent: Int): Boolean"),
    ])
    return changed


def patch_presentation(root):
    """Report execution and guest-bearing presents separately from session setup."""
    changes = {
        "vita3k/android/jni/native_session.cpp": [
            ('extern "C" {', """extern "C" {

JNIEXPORT jboolean JNICALL
Java_org_vita3k_emulator_NativeLib_cartdeckGuestRunning(JNIEnv *, jobject) {
    auto *controller = get_app_session_controller();
    return controller && controller->is_running() ? JNI_TRUE : JNI_FALSE;
}"""),
        ],
        "vita3k/renderer/include/renderer/vulkan/screen_renderer.h": [
            ("    vk::CommandBuffer current_cmd_buffer;", """    vk::CommandBuffer current_cmd_buffer;
    bool cartdeck_guest_image = false;"""),
        ],
        "vita3k/renderer/src/vulkan/screen_renderer.cpp": [
            ("static std::atomic<bool> has_surface{ false };", """static std::atomic<bool> has_surface{ false };
static std::atomic<uint64_t> cartdeck_presented_extent{ 0 };

extern "C" JNIEXPORT jboolean JNICALL
Java_org_vita3k_emulator_NativeLib_cartdeckPresented(JNIEnv *, jobject, jint width, jint height) {
    if (width <= 0 || height <= 0 || !has_surface.load())
        return JNI_FALSE;
    const auto expected = (static_cast<uint64_t>(width) << 32) | static_cast<uint32_t>(height);
    return cartdeck_presented_extent.load() == expected ? JNI_TRUE : JNI_FALSE;
}"""),
            ("    has_surface.store(surface_present,", """    cartdeck_presented_extent.store(0);
    has_surface.store(surface_present,"""),
            ("    filter->render(false, image_view, layout, viewport);", """    filter->render(false, image_view, layout, viewport);
    cartdeck_guest_image = true;"""),
            ("void ScreenRenderer::swap_window() {", """void ScreenRenderer::swap_window() {
    const bool guest_image = cartdeck_guest_image;
    cartdeck_guest_image = false;"""),
            ("        result = state.general_queue.presentKHR(&present_info);", """        result = state.general_queue.presentKHR(&present_info);
#ifdef __ANDROID__
        if (guest_image && (result == vk::Result::eSuccess || result == vk::Result::eSuboptimalKHR))
            cartdeck_presented_extent.store((static_cast<uint64_t>(extent.width) << 32) | extent.height);
#endif"""),
        ],
        "android/app/src/main/java/org/vita3k/emulator/NativeLib.kt": [
            ("    external fun isAppRunning(): Boolean", """    external fun isAppRunning(): Boolean
    external fun cartdeckGuestRunning(): Boolean
    external fun cartdeckPresented(width: Int, height: Int): Boolean"""),
        ],
    }
    for name, replacements in changes.items():
        path = root / name
        source = path.read_text()
        for old, new in replacements:
            if source.count(old) != 1:
                raise ValueError(f"Unexpected Vita presentation anchor in {name}: {old}")
            source = source.replace(old, new, 1)
        path.write_text(source)
    return list(changes)


def patch_vulkan_visibility(root):
    """Vita3K 35422389 (partial pages) and 3e58f6fd (screen quad)."""
    header = "vita3k/renderer/include/renderer/vulkan/types.h"
    screen = "vita3k/renderer/src/vulkan/screen_filters.cpp"
    update = "screen.current_cmd_buffer.updateBuffer(vao.buffer, screen.swapchain_image_idx * sizeof(screen_vertices_t), sizeof(screen_vertices_t), &vertex_buffer_data);"
    changes = [
        (header, "bool always_trap = false, bool cover_everything = false",
         "bool always_trap = false, bool cover_everything = true"),
        (screen, update, update + """
            const vk::MemoryBarrier vertices_written{ .srcAccessMask = vk::AccessFlagBits::eTransferWrite, .dstAccessMask = vk::AccessFlagBits::eVertexAttributeRead };
            screen.current_cmd_buffer.pipelineBarrier(vk::PipelineStageFlagBits::eTransfer, vk::PipelineStageFlagBits::eVertexInput, {}, vertices_written, {}, {});"""),
    ]
    for name, before, after in changes:
        path = root / name
        text = path.read_text()
        if text.count(before) != 1 or after in text:
            raise ValueError(f"Unexpected Vita Vulkan source in {name}")
        path.write_text(text.replace(before, after))
    return [header, screen]


def patch_texture_conversion(root):
    """Specialize only complete 4x4 Morton tiles in the pinned CPU converter."""
    name = "vita3k/renderer/src/texture/format.cpp"
    path = root / name
    text = path.read_text()
    anchor = """    uint32_t k = std::bit_width(min) - 1;

    for (uint32_t i = 0; i < width * static_cast<uint32_t>(height); i++) {"""
    start = text.index("void swizzled_texture_to_linear_texture(")
    end = text.index("void tiled_texture_to_linear_texture(", start)
    body = text[start:end]
    if body.count(anchor) != 1 or "decode_morton2_x(i)" not in body:
        raise ValueError("Unexpected Vita swizzle converter")
    # Same y-first layout as the scalar loop. memcpy avoids alignment and aliasing assumptions.
    fast = """    // The low four Morton bits describe one 4x4 tile. Decode only its origin.
    if (bits_per_pixel == 32 && min >= 4 && std::has_single_bit(width) && std::has_single_bit(height)) {
        const uint32_t shift = std::bit_width(min) - 1;
        const uint32_t pitch = width * 4u;
        for (uint32_t i = 0; i < width * static_cast<uint32_t>(height); i += 16) {
            uint32_t x = decode_morton2_x(i) & (min - 1);
            uint32_t y = decode_morton2_y(i) & (min - 1);
            const uint32_t upper = (i >> (2 * shift)) << shift;
            if (width >= height)
                x |= upper;
            else
                y |= upper;
            const auto *tile = src + static_cast<size_t>(i) * 4;
            auto *out = dest + static_cast<size_t>(y) * pitch + x * 4;
            for (unsigned row = 0; row < 4; ++row) {
                const unsigned offset = ((row & 2) * 2 + (row & 1)) * 4;
                memcpy(out + row * pitch, tile + offset, 4);
                memcpy(out + row * pitch + 4, tile + offset + 8, 4);
                memcpy(out + row * pitch + 8, tile + offset + 32, 4);
                memcpy(out + row * pitch + 12, tile + offset + 40, 4);
            }
        }
        return;
    }

"""
    if fast in body:
        raise ValueError("Vita converter already patched")
    path.write_text(text[:start] + body.replace(anchor, fast + anchor) + text[end:])
    return [name]


def patch_ring_bounds(root):
    """Vita3K #4788, 5003855bea1c153176bd3b6893b5c7665d2de4c3."""
    name = "vita3k/vkutil/src/objects.cpp"
    path = root / name
    source = path.read_text()
    anchor = "    memcpy(static_cast<uint8_t *>(buffer.mapped_data) + data_offset + offset, data, size);"
    if source.count(anchor) != 1 or "void HostRingBuffer::copy(" not in source:
        raise ValueError("Unexpected Vita ring copy")
    guard = """    // Uniform offsets can still refer to the original, unclamped allocation.
    if (static_cast<uint64_t>(data_offset) + offset + size > buffer.size) {
        LOG_ERROR("Ring buffer {}: {} bytes at offset {} do not fit, skipping the copy", name, size, offset);
        return;
    }
"""
    path.write_text(source.replace(anchor, guard + anchor))
    return [name]


def isolate(root, evidence):
    root = root.resolve()
    sdl = root / "external/sdl"
    for directory, pin in ((root, VITA_REVISION), (sdl, SDL_REVISION)):
        if git(directory, "rev-parse", "HEAD").decode().strip() != pin:
            raise ValueError(f"Unexpected source revision: {directory}")
        if git(directory, "diff", "--name-only", "--ignore-submodules=all"):
            raise ValueError(f"Source must be pristine: {directory}")
    if git(root, "diff", "--cached", "--name-only", "--ignore-submodules=all") or git(sdl, "diff", "--cached", "--name-only"):
        raise ValueError("Unexpected staged changes")
    activity = sdl / "android-project/app/src/main/java/org/libsdl/app/SDLActivity.java"
    original = activity.read_text()
    if not all(x in original for x in (
        "SDL_MAJOR_VERSION = 3;", "SDL_MINOR_VERSION = 4;", "SDL_MICRO_VERSION = 16;",
    )):
        raise ValueError("Unexpected SDL Java version")
    sdl_files = relocate(sdl, ["src", "android-project/app/src/main/java"])
    vita_files = relocate(root, ["android/app/src/main/java", "vita3k"])
    if "src/core/android/SDL_android.c" not in sdl_files or not vita_files:
        raise ValueError("Required native/Java namespace references not relocated")
    if b"dev_prestwich_cartdeck_vita_sdl" not in (sdl / "src/core/android/SDL_android.c").read_bytes():
        raise ValueError("SDL JNI prefix missing")
    if "package dev.prestwich.cartdeck.vita.sdl;" not in activity.read_text():
        raise ValueError("SDL Java package missing")
    vita_files = sorted(set(vita_files + patch_rear_touch(root) + patch_session_audio(root) + patch_presentation(root) + patch_ring_bounds(root) + patch_vulkan_visibility(root) + patch_texture_conversion(root)))
    evidence.mkdir(parents=True, exist_ok=False)
    for directory, name, files in ((sdl, "sdl.patch", sdl_files), (root, "vita.patch", vita_files)):
        git(directory, "diff", "--check", "--", *files)
        diff = git(directory, "diff", "--binary", "--", *files)
        if not diff:
            raise ValueError("Missing corresponding source patch")
        (evidence / name).write_bytes(diff)
    metadata = {
        "vita_revision": VITA_REVISION,
        "sdl_revision": SDL_REVISION,
        "java_namespace": "dev.prestwich.cartdeck.vita.sdl",
        "jni_prefix": "dev_prestwich_cartdeck_vita_sdl",
        "sdl_files": sdl_files,
        "vita_files": vita_files,
        "patches": {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(evidence.glob("*.patch"))},
    }
    (evidence / "isolation.json").write_text(json.dumps(metadata, indent=2) + "\n")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("upstream", type=Path)
    parser.add_argument("evidence", type=Path)
    args = parser.parse_args()
    isolate(args.upstream, args.evidence)
