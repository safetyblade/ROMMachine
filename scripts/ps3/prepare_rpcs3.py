#!/usr/bin/env python3
"""Apply the small CARTDECK virtual-user adapter to one exact upstream revision.
The modified RPCS3 file remains under its upstream GPLv2 licence. No binary distribution clearance is implied.
"""
import pathlib
import subprocess
import sys

root = pathlib.Path(sys.argv[1])
assert subprocess.check_output(['git', '-C', str(root), 'rev-parse', 'HEAD'], text=True).strip() == '993a9914a05361e6b3afe0487c463d9cb5f5b12b'
path = root / 'rpcs3/libretro/libretro_core.cpp'
source = path.read_text()
old = '    Emu.SetUsr("00000001");'
new = '''    const char* cartdeck_user = get_option_value("cartdeck_ps3_user", "00000001");
    std::string user(cartdeck_user);
    if (user.size() != 8 || user.find_first_not_of("0123456789") != std::string::npos || user == "00000000")
        user = "00000001";
    Emu.SetUsr(user);'''
# get_option_value returns std::string in this pin; keep ownership in C++.
new = new.replace('const char* cartdeck_user =', 'const std::string cartdeck_user =')
assert source.count(old) == 1
source = source.replace(old, new)
old = ' + "home/00000001/exdata/";'
assert source.count(old) == 1
source = source.replace(old, ' + "home/" + Emu.GetUsr() + "/exdata/";')
path.write_text(source)

# Imported cross-build LLVMConfig reports the correct LLVM_VERSION_MAJOR (22),
# while its aggregate LLVM_PACKAGE_VERSION can inherit a nested dependency's 1.0.26.
# Enforce the real major-version floor, rather than weakening the LLVM requirement.
cmake = root / '3rdparty/llvm/CMakeLists.txt'
text = cmake.read_text()
assert text.count('if (LLVM_VERSION VERSION_LESS 18)') == 1
cmake.write_text(text.replace('if (LLVM_VERSION VERSION_LESS 18)', 'if (LLVM_VERSION_MAJOR LESS 18)'))

# Native installer outcome for CARTDECK's firmware replacement transaction.
core = root / 'rpcs3/libretro/libretro_core.cpp'
text = core.read_text()
old = "                ok = false;\n            }\n\n\n        }\n    }\n    else"
assert text.count(old) == 1
core.write_text(text.replace(old, "                ok = false;\n            }\n            if (environ_cb) environ_cb(0x43444657U, &ok);\n\n        }\n    }\n    else"))

# Preserve upstream install-only shutdown, expose completion to the integrated shelf.
text = core.read_text()
old = '        s_pkg_install_only = true;'
assert text.count(old) == 1
core.write_text(text.replace(old, '        bool cartdeck_package_installed = true;\n        if (environ_cb) environ_cb(0x4344504bU, &cartdeck_package_installed);\n' + old))
# Android begins with software presentation enabled. Once the frontend accepts
# Vulkan hardware rendering, defer guest boot to context_reset and use its images.
text = core.read_text()
old = """        if (!(readback && *readback == '1') && setup_vulkan_hw_render())
            g_libretro_vulkan_hw = true;"""
new = """        if (!(readback && *readback == '1') && setup_vulkan_hw_render())
        {
            g_libretro_vulkan_hw = true;
            g_libretro_software_present = false;
            if (log_cb) log_cb(RETRO_LOG_INFO, "CARTDECK: Android Vulkan hardware presentation selected\\n");
        }"""
assert text.count(old) == 1
core.write_text(text.replace(old, new))

# Vulkan context_reset is void. A rejected guest otherwise leaves retro_run
# returning immediately forever while the host shows blank frames.
text = core.read_text()
old = "static void vk_context_reset()\n{\n    vk_fetch_interface();\n    if (!s_vk_iface)\n    {\n        if (log_cb)\n            log_cb(RETRO_LOG_ERROR, \"RPCS3: Vulkan: the frontend gave a context but no Vulkan interface\\n\");\n        return;\n    }\n\n    if (pending_game_boot && !game_loaded)\n    {\n        if (do_boot_game())\n        {\n            game_loaded = true;\n            start_pause_watchdog();\n        }\n        pending_game_boot = false;\n    }\n}"
new = "static void vk_context_reset()\n{\n    vk_fetch_interface();\n    if (!s_vk_iface)\n    {\n        if (log_cb)\n            log_cb(RETRO_LOG_ERROR, \"RPCS3: Vulkan: the frontend gave a context but no Vulkan interface\\n\");\n        bool cartdeck_booted = false;\n        if (environ_cb) environ_cb(0x43444254U, &cartdeck_booted);\n        return;\n    }\n\n    if (pending_game_boot && !game_loaded)\n    {\n        if (do_boot_game())\n        {\n            game_loaded = true;\n            start_pause_watchdog();\n        }\n        pending_game_boot = false;\n    }\n    if (environ_cb) environ_cb(0x43444254U, &game_loaded);\n    if (log_cb) log_cb(RETRO_LOG_INFO, \"CARTDECK: Vulkan guest boot receipt=%d\\n\", game_loaded ? 1 : 0);\n}"
assert text.count(old) == 1
core.write_text(text.replace(old, new))

changelog = root / 'CHANGELOG.md'
text = changelog.read_text()
changelog.write_text(text.replace('## November 2026\n', '## November 2026\n\n- CARTDECK adapter: preserve selected virtual users and their licences, report native firmware installation outcome for recovery, and report package installation before the frontend reopens the installed title in a fresh process, and distinguish Vulkan context creation from guest boot acceptance. Device gameplay remains unverified.\n', 1))

# A successful BootGame request can be followed by an immediate stopped state.
# Do not issue an accepted receipt or start a watchdog for a dead VM.
text = core.read_text()
old = "    system_state final_state = Emu.GetStatus();"
assert text.count(old) == 1
text = text.replace(old, old + '''
    if (final_state == system_state::stopped)
    {
        if (log_cb) log_cb(RETRO_LOG_ERROR, "CARTDECK: RPCS3 stopped during guest boot\\n");
        stop_failed_boot();
        return false;
    }''')

# Mirror the counters on their respective producer threads. Do not
# dereference the renderer from the frontend during teardown or exitspawn.
rsx = root / 'rpcs3/Emu/RSX/RSXThread.cpp'
body = rsx.read_text()
for old, new in [
    ('#include "RSXThread.h"', '#include "RSXThread.h"\n#include <atomic>\n'
     'std::atomic<unsigned long long> cartdeck_flips{0}, cartdeck_vblanks{0};'),
    ('\t\tvblank_count++;', '\t\tvblank_count++;\n\t\tcartdeck_vblanks.fetch_add(1, std::memory_order_relaxed);'),
    ('int_flip_index += flip_notification_count;', 'int_flip_index += flip_notification_count;\n'
     '\t\tcartdeck_flips.fetch_add(flip_notification_count, std::memory_order_relaxed);'),
]:
    assert body.count(old) == 1
    body = body.replace(old, new)
rsx.write_text(body)

# Feed observed VM state and RSX progress independently of host retro_run calls.
old = '#include "stdafx.h"'
assert text.count(old) == 1
text = text.replace(old, old + '\n#include <atomic>\nextern std::atomic<unsigned long long> cartdeck_flips, cartdeck_vblanks;')
old = "    static u64 s_run_counter = 0;"
assert text.count(old) == 1
text = text.replace(old, '''    if (environ_cb)
    {
        uint64_t sample[3] = {static_cast<uint64_t>(Emu.GetStatus()),
            cartdeck_flips.load(std::memory_order_relaxed), cartdeck_vblanks.load(std::memory_order_relaxed)};
        environ_cb(0x43445354U, sample);
    }

''' + old)
core.write_text(text)
