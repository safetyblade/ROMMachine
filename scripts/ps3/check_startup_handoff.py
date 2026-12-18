#!/usr/bin/env python3
"""Exercise the patched ARMSX3 startup paths using a host compiler and a controllable dispatcher.

Run against the prepared, pinned source checkout. No VM, shaders or game data are involved.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile


def extract(path, start, end):
    source = path.read_text()
    first = source.index(start)
    return source[first:source.index(end, first)]


def verify(root):
    emu = root / 'rpcs3/Emu'
    renderer = (emu / 'RSX/VK/VKGSRender.cpp').read_text()
    interpreter = (emu / 'RSX/VK/VKShaderInterpreter.cpp').read_text()
    assert 'm_shader_interpreter.preload(' not in renderer
    assert 'm_shaders_cache->load(&dlg)' in renderer
    assert 'm_current_interpreter = link(properties, key.compiler_opt);' in interpreter
    assert 'm_program_cache[key] = cache_entry;' in interpreter
    assert 'GAME_SHADER_CACHE' in renderer and 'FRAME_CONTEXT' in renderer
    metrics = extract(emu / 'system_utils.hpp', 'namespace cartdeck_ps3', 'struct GameInfo;')
    metrics += extract(emu / 'system_utils.cpp', 'namespace cartdeck_ps3', 'namespace rpcs3::utils')
    post = extract(emu / 'RSX/RSXThread.cpp', 'bool requested = false;', '// Wait for startup')
    assert 'request_ppu();' in extract(emu / 'RSX/RSXThread.cpp', '// Wait for startup', 'do_context_management();')
    presentation = extract(emu / 'RSX/VK/VKPresent.cpp', 'if (present_result == VK_SUCCESS ||', 'switch (VkResult error')
    tag = extract(emu / 'RSX/VK/VKPresent.cpp', 'm_current_frame->cartdeck_guest_image =', 'queue_swap_request();')
    load = extract(emu / 'Cell/PPUThread.cpp', 'const bool direct_load =', 'cartdeck_ps3::set(cartdeck_ps3::direct_load')
    ppu = (emu / 'Cell/PPUThread.cpp').read_text()
    assert 'if (!direct_load && !_main.segs.empty())' in ppu
    assert 'if (!direct_load && !compile_fw)' in ppu
    assert 'if (ptr == &_main) continue;' in ppu
    assert 'ppu_initialize(_main);' in ppu and 'ppu_initialize(*ptr);' in ppu
    harness = r"""
#include <atomic>
#include <cassert>
#include <functional>
#include <stdexcept>
#include <string>
#include <sys/resource.h>
using u64 = unsigned long long;
std::atomic<unsigned> g_progr_ptotal{0}, g_progr_pdone{0}, g_progr_ftotal{0}, g_progr_fdone{0};
""" + metrics + r"""
struct {
    bool starting = false, fail = false, restore = false, vsh = false;
    unsigned posted = 0, runs = 0;
    std::function<void()> queued;
    bool IsStarting() { return starting; }
    bool IsVsh() { return vsh; }
    bool DeserialManager() { return restore; }
    void CallFromMainThread(std::function<void()> cb) { ++posted; queued = cb; }
    void RunPPU() {
#ifdef __cpp_exceptions
        if (fail) throw std::runtime_error("test");
#endif
        ++runs;
    }
} Emu;
namespace rpcs3::utils { int workers = 1; int get_max_threads() { return workers; } }
bool direct(bool firmware_boot) {
""" + load + r"""
return direct_load;
}
void request(bool delayed) {
""" + post + r"""
    if (delayed) { assert(Emu.posted == 0); Emu.starting = true; }
    for (int i = 0; i < 500; ++i) request_ppu();
}
struct Frame { bool cartdeck_guest_image = false; };
void submit(Frame* m_current_frame, bool emu_flip, bool image_to_flip) {
    struct { bool emu_flip; } info{emu_flip};
""" + tag + r"""
}
void present(Frame* ctx, int present_result) {
    constexpr int VK_SUCCESS = 0, VK_SUBOPTIMAL_KHR = 1;
""" + presentation + r"""
}
int main() {
    using namespace cartdeck_ps3;
    assert(direct(false) && !direct(true));
    Emu.restore = true; assert(!direct(false)); Emu.restore = false;
    Emu.vsh = true; assert(!direct(false)); Emu.vsh = false;
    rpcs3::utils::workers = 2; assert(!direct(false));
    request(true);
    assert(Emu.posted == 1 && !Emu.runs);
    Emu.queued(); assert(Emu.runs == 1);
    request(false); Emu.starting = false; Emu.queued();
    assert(Emu.runs == 1 && values[dispatch_completed] == 1);
#ifdef __cpp_exceptions
    Emu.starting = Emu.fail = true;
    request(false);
    try { Emu.queued(); assert(false); } catch (const std::runtime_error&) {}
    assert(values[dispatch_errors] == 1 && values[dispatch_entered] == 2);
#else
    assert(values[dispatch_errors] == 0 && values[dispatch_entered] == 1);
#endif
    Frame overlay, game;
    submit(&game, true, true); submit(&overlay, false, true);
    for (int i = 0; i < 23171; ++i) present(&overlay, 0);
    present(&game, -1);
    assert(values[presents] == 23171 && values[guest_presents] == 0);
    present(&game, 1);
    submit(&game, true, false); present(&game, 0);
    assert(values[guest_presents] == 1);
    const std::string report = _armsx3_cartdeckStartupReport();
    assert(report.find("vk_guest_present_success=1\n") != std::string::npos);
}
"""
    with tempfile.TemporaryDirectory() as temp:
        binary = str(Path(temp) / 'check')
        for mode in ("-fno-exceptions", "-fexceptions"):
            subprocess.run(["c++", "-std=c++17", mode, "-Wall", "-Wextra", "-Werror", "-x", "c++", "-", "-o", binary],
                           input=harness, text=True, check=True)
            subprocess.run([binary], check=True)
    print('PASS: module selection, delayed dispatch, cancellation, exception and frame attribution (host only)')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('source', type=Path)
    verify(parser.parse_args().source)
