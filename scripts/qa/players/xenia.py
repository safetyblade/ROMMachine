"""Compile XenDroid's actual Android input driver against a minimal XInput ABI."""
from pathlib import Path
import re
import subprocess
import sys
import tempfile

cpp = Path(sys.argv[1]) / "emulator-core/src/main/cpp"
with tempfile.TemporaryDirectory() as temp:
    root = Path(temp)
    for extension in ("h", "cpp"):
        name = "xe_android_input_driver." + extension
        source = (cpp / name).read_text()
        (root/name).write_text(re.sub(r'^#include "xenia/.*$', '', source, flags=re.M).replace(" override;", ";"))
    keys = sorted(set(re.findall(r'VirtualKey::(k\w+)', source)))
    (root/"test.cpp").write_text("""
#include <array>
#include <cassert>
#include <cstdint>
#include <cstdio>
#include <string>
namespace xe {
namespace ui { struct Window {}; enum class VirtualKey { """ + ','.join(keys) + """ }; }
namespace hid {
using X_STATUS = int;
using X_RESULT = int;
enum { X_STATUS_SUCCESS, X_ERROR_SUCCESS, X_ERROR_DEVICE_NOT_CONNECTED, X_ERROR_EMPTY };
enum class InputType { Controller };
struct InputDriver { InputDriver(ui::Window*, size_t) {} };
struct InputDeviceInfo { uint8_t driver_slot; int8_t preferred_slot; std::string stable_id,display_name; };
struct PadData { uint16_t buttons; uint8_t left_trigger,right_trigger; int16_t thumb_lx,thumb_ly,thumb_rx,thumb_ry; };
struct X_INPUT_VIBRATION { int left_motor_speed,right_motor_speed; };
struct X_INPUT_CAPABILITIES { int type,sub_type,flags; PadData gamepad; X_INPUT_VIBRATION vibration; };
struct X_INPUT_STATE { unsigned packet_number; PadData gamepad; };
struct X_INPUT_KEYSTROKE { int virtual_key,unicode,flags,user_index,hid_code; };
}}
#include "xe_android_input_driver.cpp"
using namespace xe::hid;
int main(){
    android::AndroidInputDriver d(nullptr,0);
    auto devices=d.EnumerateDevices();
    assert(devices.size()==4);
    X_INPUT_STATE state{};
    for(int p=0;p<4;p++){
        assert(devices[p].driver_slot==p && devices[p].preferred_slot==p);
        if(p) assert(d.GetState(p,&state)==X_ERROR_DEVICE_NOT_CONNECTED);
        d.OnKey(32*p+24,true,1);
        d.OnKey(32*p+4+p,true,1);
        d.OnKey(32*p+14,true,31+p);
        d.OnKey(32*p+16,true,-3000-p);
        d.OnKey(32*p+22,true,4000+p);
        X_INPUT_KEYSTROKE k{};
        assert(d.GetKeystroke(p,0,&k)==X_ERROR_SUCCESS && k.user_index==p);
    }
    for(int phase=0;phase<3;phase++){
        if(phase) d.OnKey(24,phase==2,phase==2);
        for(int p=0;p<4;p++){
            auto r=d.GetState(p,&state);
            if(!p && phase==1){assert(r==X_ERROR_DEVICE_NOT_CONNECTED); continue;}
            assert(r==X_ERROR_SUCCESS);
            auto g=state.gamepad;
            if(!p && phase==2){assert(!g.buttons && !g.thumb_lx && !g.left_trigger); continue;}
            assert(g.buttons==(0x1000<<p) && g.left_trigger==31+p);
            assert(g.thumb_lx==-3000-p && g.thumb_rx==4000+p);
        }
    }
    puts("four Android XInput slots, edges, analog and reconnect passed");
}
""")
    subprocess.run(["c++", "-std=c++17", "test.cpp", "-o", "check"], cwd=root, check=True)
    subprocess.run([root/"check"], check=True)
