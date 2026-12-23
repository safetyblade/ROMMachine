#!/usr/bin/env bash
# Exercise the patched Play! input handler, upstream mappings and pad interface.
set -euo pipefail
src=$(cd "${1:?Play source tree required}/Source" && pwd)
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
cat >"$tmp/Types.h" <<'CPP'
#pragma once
#include <cstdint>
using uint8 = uint8_t;
using uint32 = uint32_t;
using int8 = int8_t;
using int16 = int16_t;
CPP
cat >"$tmp/test.cpp" <<'CPP'
#include "PH_Libretro_Input.h"
#include "ext/libretro.h"
#include <cassert>
using C = PS2::CControllerInfo;
bool libretro_supports_bitmasks;
std::map<int,int> g_ds2_to_retro_btn_map;
static unsigned polls;
static bool release;
retro_input_poll_t g_input_poll_cb = [] { ++polls; };
retro_input_state_t g_input_state_cb = [](unsigned p, unsigned d, unsigned index, unsigned id) -> int16_t {
    assert(p < 2);
    if (release && p == 0) return 0;
    if (d == RETRO_DEVICE_ANALOG) return (p ? -1 : 1) * (8192 + 4096 * (index*2 + id));
    const int mask = (1 << (p ? RETRO_DEVICE_ID_JOYPAD_A : RETRO_DEVICE_ID_JOYPAD_B)) |
                     (1 << (p ? RETRO_DEVICE_ID_JOYPAD_R2 : RETRO_DEVICE_ID_JOYPAD_L2));
    return id == RETRO_DEVICE_ID_JOYPAD_MASK ? mask : ((mask >> id) & 1);
};
struct Guest : CPadInterface {
    int values[2][C::MAX_BUTTONS]{};
    void SetButtonState(unsigned p, C::BUTTON b, bool v, uint8*) override { assert(p<2); values[p][b]=v; }
    void SetAxisState(unsigned p, C::BUTTON b, uint8 v, uint8*) override { assert(p<2); values[p][b]=v; }
    void GetVibration(unsigned, uint8&, uint8&) override {}
};
int main() {
    for(int i=0; i<C::MAX_BUTTONS; ++i) g_ds2_to_retro_btn_map[i] = i<4 ? i%2 : RETRO_DEVICE_ID_JOYPAD_UP;
    g_ds2_to_retro_btn_map[C::CROSS]=RETRO_DEVICE_ID_JOYPAD_B;
    g_ds2_to_retro_btn_map[C::CIRCLE]=RETRO_DEVICE_ID_JOYPAD_A;
    g_ds2_to_retro_btn_map[C::L2]=RETRO_DEVICE_ID_JOYPAD_L2;
    g_ds2_to_retro_btn_map[C::R2]=RETRO_DEVICE_ID_JOYPAD_R2;
    for(bool useMask : {false,true}) {
        libretro_supports_bitmasks = useMask;
        CPH_Libretro_Input handler;
        Guest guest;
        handler.InsertListener(&guest);
        for(bool up : {false,true,false}) {
            release=up;
            handler.UpdateInputState();
            handler.Update(nullptr);
            auto& state=guest.values;
            assert(state[0][C::CROSS]==!up && !state[0][C::CIRCLE]);
            assert(state[0][C::L2]==!up && !state[0][C::R2]);
            assert(state[1][C::CIRCLE] && !state[1][C::CROSS]);
            assert(state[1][C::R2] && !state[1][C::L2]);
            for(int i=0;i<4;++i) {
                assert(up ? state[0][i]==127 : state[0][i]>127);
                assert(state[1][i]<127);
            }
        }
    }
    assert(polls==6);
}
CPP
c++ -std=c++17 -I"$tmp" -I"$src" -I"$src/ui_libretro" "$tmp/test.cpp" \
    "$src/ui_libretro/PH_Libretro_Input.cpp" "$src/ControllerInfo.cpp" "$src/PadHandler.cpp" -o "$tmp/test"
"$tmp/test"
echo 'Play! two input ports, mask and individual callback modes passed'
