"""Keep XenDroid's JNI ABI. Use 32 indices per user, offset 24 for attach."""
def apply(cpp):
    header = cpp / 'xe_android_input_driver.h'
    source = cpp / 'xe_android_input_driver.cpp'
    h = header.read_text()
    i = h.index('                std::array<KeyStatus')
    j = h.index('                explicit AndroidInputDriver', i)
    header.write_text(h[:i] + '''                struct Pad {
                    std::array<KeyStatus, 24> current{};
                    std::array<KeyStatus, 24> previous{};
                    uint32_t edges = 0;
                    uint32_t packet = 1;
                    bool connected = false;
                };
                std::array<Pad, 4> pads_{};

''' + h[j:])
    s = source.read_text()
    s = s.replace(',key_status_({', '{\n                const std::array<KeyStatus,24> initial{{')
    s = s.replace('}),prev_key_status_(this->key_status_){', '''}};
                for (auto& pad : pads_) pad.current = pad.previous = initial;
                pads_[0].connected = true;''')
    assert s.count('if (user_index != 0)') == 4
    for name in ['state_lock','key_lock']:
        s = s.replace('std::lock_guard<std::mutex> '+name+'(key_status_mutex_);', '')
    s = s.replace('if (user_index != 0)', '''std::lock_guard<std::mutex> lock(key_status_mutex_);
                if (user_index >= pads_.size() || !pads_[user_index].connected)''')
    s = s.replace('out_keystroke->user_index = 0;', 'out_keystroke->user_index = static_cast<uint8_t>(user_index);')
    i = s.index('                /*if', s.index('void AndroidInputDriver::OnKey'))
    j = s.index('                const bool was_pressed', i)
    s = s[:i] + '''                if (key_index < 0 || key_index >= 128) return;
                std::lock_guard<std::mutex> lock(key_status_mutex_);
                const unsigned user_index = unsigned(key_index) / 32;
                key_index %= 32;
                auto& pad = pads_[user_index];
                if (key_index == 24) {
                    if (pad.connected != pressed) {
                        for (auto& key : pad.current) {
                            key.pressed = false;
                            key.value = 0;
                        }
                        pad.previous = pad.current;
                        pad.edges = 0;
                        pad.connected = pressed;
                    }
                    return;
                }
                if (!pad.connected || key_index >= 24) return;
''' + s[j:]
    import re
    for old,new in [('prev_key_status_', 'previous'), ('key_status_', 'current'),
                    ('key_status_mask_', 'edges'), ('packet_number_', 'packet')]:
        s = re.sub(r'\b'+old+r'\b', 'pads_[user_index].'+new, s)
    i = s.index('                // XenDroid: edge')
    j = s.index('                return out;', i)
    s = s[:i] + '''                // Stable guest slots. GetCapabilities/GetState gate actual presence.
                std::vector<InputDeviceInfo> out;
                for (uint8_t slot = 0; slot < 4; ++slot) {
                    InputDeviceInfo info{};
                    info.driver_slot = info.preferred_slot = slot;
                    info.stable_id = slot ? "android-gamepad-" + std::to_string(slot) : "android-gamepad";
                    info.display_name = "Android Controller " + std::to_string(slot + 1);
                    out.push_back(std::move(info));
                }
''' + s[j:]
    assert 'initial{{' in s and 'pads_[0].connected = true' in s
    source.write_text('#include <string>\n' + s)
