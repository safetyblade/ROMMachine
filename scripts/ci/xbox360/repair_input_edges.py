"""BR-007: preserve ordered Android XInput transitions on the pinned XenDroid host."""
from pathlib import Path
import shutil


def replace_once(text, old, new):
    if text.count(old) != 1:
        raise ValueError("Pinned Android input anchor drift: " + old[:100])
    return text.replace(old, new)


def transform_header(text):
    text = replace_once(text, '#include <mutex>', '#include <mutex>\n#include "cartdeck_input_edges.h"')
    text = replace_once(text, '                std::array<KeyStatus, 24> prev_key_status_;\n\n                uint32_t key_status_mask_ = 0;',
                        '                cartdeck::InputEdges<> pending_edges_;')
    return text


def transform_driver(text):
    text = replace_once(text, '#include "xe_android_input_driver.h"',
                        '#include "xe_android_input_driver.h"\n#include "cartdeck_progress.h"')
    text = replace_once(text, '}),prev_key_status_(this->key_status_){', '}){')
    # Keep the prior GetState mutex and authentic button values. Counters
    # indicate what was returned by the native API, not title-level acceptance.
    text = replace_once(text, '                out_state->gamepad.buttons = buttons;',
                        '                out_state->gamepad.buttons = buttons;\n'
                        '                if (buttons & 0x0010) cartdeck::start_state_observed.fetch_add(1, std::memory_order_relaxed);')
    begin = '                X_RESULT result = X_ERROR_EMPTY;\n\n                ui::VirtualKey xinput_virtual_key'
    end = '                // X_ERROR_EMPTY if no new keys'
    if text.count(begin) != 1 or text.count(end) != 1:
        raise ValueError("Pinned GetKeystroke anchors drifted")
    a = text.index(begin)
    b = text.index(end, a)
    text = text[:a] + '''                cartdeck::InputEdges<>::Edge edge{};
                {
                    std::lock_guard<std::mutex> key_lock(key_status_mutex_);
                    if (!pending_edges_.pop(edge)) return X_ERROR_EMPTY;
                    // id is immutable, but snapshot the whole event under the lock.
                    out_keystroke->virtual_key = uint16_t(key_status_[edge.index].id);
                }
                out_keystroke->unicode = 0;
                out_keystroke->flags = edge.pressed ? 0x0001 : 0x0002;
                out_keystroke->user_index = 0;
                out_keystroke->hid_code = 0;
                if (edge.index == 9) {
                    (edge.pressed ? cartdeck::start_guest_down : cartdeck::start_guest_up)
                        .fetch_add(1, std::memory_order_relaxed);
                }
                X_RESULT result = X_ERROR_SUCCESS;

''' + text[b:]
    begin = '                const bool was_pressed = key_status_[key_index].pressed;'
    end = '                    key_status_mask_ |= (1 << key_index);\n                }'
    if text.count(begin) != 1 or text.count(end) != 1:
        raise ValueError("Pinned OnKey anchors drifted")
    a = text.index(begin)
    b = text.index(end, a) + len(end)
    text = text[:a] + '''                if (key_index < 0 || static_cast<size_t>(key_index) >= key_status_.size()) return;
                const bool was_pressed = key_status_[key_index].pressed;
                key_status_[key_index].pressed = pressed;
                key_status_[key_index].value = value;
                // A press/release pair is two events, even between guest polls.
                // Repeated state/analog samples do not create artificial repeats.
                if (was_pressed != pressed) {
                    if (pending_edges_.push(key_index, pressed)) {
                        cartdeck::input_edge_overflow.fetch_add(1, std::memory_order_relaxed);
                    }
                    if (key_index == 9) {
                        (pressed ? cartdeck::start_host_down : cartdeck::start_host_up)
                            .fetch_add(1, std::memory_order_relaxed);
                    }
                }''' + text[b:]
    if 'prev_key_status_' in text or 'key_status_mask_' in text:
        raise ValueError("Stale input state references")
    return text


def apply(cpp, support):
    cpp, support = Path(cpp), Path(support)
    header = cpp / 'xe_android_input_driver.h'
    driver = cpp / 'xe_android_input_driver.cpp'
    # Check both transformations before writing either.
    new_header = transform_header(header.read_text())
    new_driver = transform_driver(driver.read_text())
    shutil.copyfile(support / 'cartdeck_input_edges.h', cpp / 'cartdeck_input_edges.h')
    header.write_text(new_header)
    driver.write_text(new_driver)
