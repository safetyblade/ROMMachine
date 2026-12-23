"""Exercise pinned JNI translation and Pad::SetControllerState with recording pad endpoints."""
from pathlib import Path
import sys
import tempfile
import subprocess

src = Path(sys.argv[1])
pad = src/'pcsx2/SIO/Pad'
android = (src/'platforms/android/app/src/main/cpp/native-lib.cpp').read_text()
dualshock = (pad/'PadDualshock2.h').read_text()
dispatch = (pad/'Pad.cpp').read_text()
test = """
#include <cassert>
#include <cstdio>
#include <mutex>
using s32 = int;
using u32 = unsigned;
using jint = int;
using jboolean = bool;
using JNIEnv = void;
using jclass = void*;
#define JNIEXPORT
#define JNICALL
struct PadDualshock2 {
""" + dualshock[dualshock.index('enum Inputs'):dualshock.index('static constexpr u8 VIBRATION_MOTORS')] + """
float inputs[LENGTH]{};
void Set(unsigned bind,float value) { inputs[bind]=value; }
};
constexpr unsigned NUM_CONTROLLER_PORTS=8;
PadDualshock2 pads[8];
PadDualshock2* s_controllers[8];
namespace Pad { void SetControllerState(u32,u32,float); }
""" + dispatch[dispatch.index('void Pad::SetControllerState'):dispatch.index('void Pad::ResetControllerInputs')] + """
namespace VMManager { bool HasValidVM(){return true;} }
namespace Arcade { bool IsActive(){return false;} }
namespace USB { void SetDeviceBindValue(u32,u32,float){assert(false);} }
void ArcadePadEvent(u32,int,float){assert(false);}
enum class GenericInputBinding { Unknown };
GenericInputBinding PadKeyToGeneric(int){return GenericInputBinding::Unknown;}
int s_usb_generic_binds[2][1];
std::mutex s_pad_mutex;
""" + android[android.index('static void applyPadButton('):android.index('Java_kr_co_iefriends_pcsx2_NativeApp_resetKeyStatus')].rsplit('extern "C"',1)[0] + """
int main(){
  using D=PadDualshock2;
  auto send=Java_kr_co_iefriends_pcsx2_NativeApp_setPadButtonForPort;
  for(int i=0;i<8;i++){
    s_controllers[i]=&pads[i];
    send(nullptr,nullptr,i,96+i%2,0,true);
    send(nullptr,nullptr,i,104,4000+i,true);
    send(nullptr,nullptr,i,i%2?111:113,10000+i,true);
  }
  send(nullptr,nullptr,0,96,0,false);
  for(int i=0;i<8;i++){
    auto& p=pads[i].inputs;
    assert(p[D::PAD_CROSS]==(i>0 && i%2==0));
    assert(p[D::PAD_CIRCLE]==i%2);
    assert(p[D::PAD_L2]==(4000+i)/32767.f);
    assert(p[i%2?D::PAD_L_RIGHT:D::PAD_L_LEFT]==(10000+i)/32767.f);
  }
  puts("eight JNI to Pad::Set routes passed (recording endpoints)");
}
"""
with tempfile.TemporaryDirectory() as temp:
    root=Path(temp)
    (root/'test.cpp').write_text(test)
    subprocess.run(['c++','-std=c++17','test.cpp','-o','check'],cwd=root,check=True)
    subprocess.run([root/'check'],check=True)
