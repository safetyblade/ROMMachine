"""Join the actual Android host callbacks to pinned Cemu's raw pad poll loop."""
from pathlib import Path
import tempfile
import subprocess
import sys

src = Path(sys.argv[1]).resolve() / 'src/libretro'
core = (src/'CemuLibretro.cpp').read_text()
host = Path("spikes/wiiu/vulkan-host").resolve()
runner = (host/'WiiuLibretroRunner.cpp').read_text()

def function(name):
    start = runner.index(name)
    return runner[start:runner.index('\n}', start)+2]

def jni(name, signature):
    start = runner.index('{', runner.index('RuntimeProbeActivity_native'+name+'('))
    return signature+runner[start:runner.index('\n}',start)+2]

# Use the same visibility export and TV-only guard as the Android package.
sys.path.insert(0, str(Path("scripts/ci").resolve()))
import wiiu_cemu_contract as contract
import hashlib

assert hashlib.sha256(core.encode()).hexdigest() == contract.TOUCHSCREEN_SOURCE_SHA256
core = core.replace(contract.TOUCHSCREEN_GUARD.decode(), contract.TOUCHSCREEN_GUARD_FIXED.decode())
header = (src / "LibretroDRC.h").read_text()

def native(name):
    start = core.index(name)
    return core[start:core.index("\n}", start)+2] + "\n"

for index, label in enumerate(("Default Screen", "GamePad Screen", "Side by Side"), 1):
    assert f's->options["cemu_screen_layout{index}"] = "{label}"' in runner
assert 's->options["cemu_number_of_screen_layouts"] = "3"' in runner
assert 's->options["cemu_next_screen_layout_button"] = "Tab"' in runner
screens = (
    header[header.index("enum class LibretroScreenLayout"):header.index("};")+2] +
    core[core.index("LibretroScreenLayout g_libretroScreenLayout"):core.index("// What steps to the next layout")] +
    native("bool LibretroDRC_ShouldRenderScreen(") +
    native("void LibretroDRC_ComputeViewport(") +
    contract.SCREEN_VISIBILITY_EXPORT.decode() +
    """
    namespace ActiveSettings { void SetLibretroDisplayDRCOverride(bool) {} }
    struct Window { bool pad_open; } window;
    namespace WindowSystem { Window& GetWindowInfo() { return window; } }
    #define libretro_log(...) ((void)0)
    const int libretro_out_width() { return 1280; }
    const int libretro_out_height() { return 720; }
    struct { bool touch_pressed; int16_t touch_x, touch_y; } s_input_state;
    """ +
    native("static void libretro_apply_screen_layout()") +
    native("static void libretro_next_screen_layout()") +
    native("bool libretro_get_touch_state(") +
    jni("Pointer", "void pointer(int x,int y,bool down)")
)

test = """
#include <atomic>
#include <cassert>
#include <cstdio>
#include "libretro.h"
#include "WiiuInputLatch.h"
constexpr unsigned kLibretroMaxPorts=4;
std::atomic<unsigned> applied_controller{1}, presented_screens{}, screen_requests{}, requested_ports{2};
std::atomic<bool> tab_down{},pointer_down{},frontend_paused{},stop_requested{};
std::atomic<int16_t> pointer_x{},pointer_y{};
""" + runner[runner.index('std::array<WiiuInputLatch'):runner.index('// Keep existing WPAD')] + """
""" + runner[runner.index('std::array<std::atomic<int16_t>'):runner.index('void clearPads()')] + function('void clearPads()') + function('int16_t input(unsigned') + jni('Button','void button(int id,bool pressed)') + jni('Axis','void axis(int axis,int value)') + """
auto input_state_cb=input;
unsigned s_polled_ports=4;
""" + core[core.index('struct LibretroPortState'):core.index('// GamePad Motion:')] + """
void sample(){
 for(auto& latch:latches)latch.beginFrame();
""" + core[core.index('for (uint32_t port = 0; port < s_polled_ports; ++port)'):core.index('auto& state = s_input_state;', core.index('for (uint32_t port = 0; port < s_polled_ports; ++port)'))] + """
}
""" + screens + """
bool touch(int x, int y=0) {
 pointer(x,y,true);
 s_input_state.touch_pressed=input(0,RETRO_DEVICE_POINTER,0,RETRO_DEVICE_ID_POINTER_PRESSED);
 s_input_state.touch_x=input(0,RETRO_DEVICE_POINTER,0,RETRO_DEVICE_ID_POINTER_X);
 s_input_state.touch_y=input(0,RETRO_DEVICE_POINTER,0,RETRO_DEVICE_ID_POINTER_Y);
 uint16_t tx=0,ty=0;
 if(!libretro_get_touch_state(&tx,&ty))return false;
 assert(tx>2000 && tx<2070 && ty>1950 && ty<2040);
 return true;
}
#include <unordered_map>
#include <string>
struct Session { std::unordered_map<std::string,std::string> options; } session;
std::atomic<int> requested_resolution{}, layout_registration{};
""" + function('static const char* resolutionValue(') + """
bool env(unsigned command,void *data){
 auto* s=&session;
 switch(command){
 """ + runner[runner.index('case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION:'):runner.index('case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE:')] + """
 default:return false;
 }
}
int main(){
 retro_core_option_v2_definition defs[1]{};
 retro_core_options_v2 plain{nullptr,defs};
 retro_core_options_v2_intl intl{nullptr,nullptr};
 assert(!env(RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL,&intl));
 intl.us=&plain;
 for(bool wrapped:{true,false}){
  session.options.clear();
  if(wrapped)assert(env(RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL,&intl));
  else assert(env(RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2,&plain));
  retro_variable tab{"cemu_next_screen_layout_button",nullptr};
  assert(env(RETRO_ENVIRONMENT_GET_VARIABLE,&tab) && std::string(tab.value)=="Tab");
  retro_variable count{"cemu_number_of_screen_layouts",nullptr};
  assert(env(RETRO_ENVIRONMENT_GET_VARIABLE,&count) && std::string(count.value)=="3");
 }

 s_screen_layout_count=3;
 for (unsigned mask:{1u,2u,3u,1u}){
  assert(cartdeck_screen_visibility()==mask);
  presented_screens.store(mask);
  assert(touch(0)==(mask==2));
  if(mask==3){ assert(!touch(26215)); assert(touch(26215,26215)); } // bottom-right inset
  applied_controller.store(513);
  assert(!touch(mask==3?26215:0,mask==3?26215:0));
  applied_controller.store(1);
  tab_down.store(true);
  assert(!touch(mask==3?26215:0,mask==3?26215:0));
  if(input(0,RETRO_DEVICE_KEYBOARD,0,RETROK_TAB))libretro_next_screen_layout();
  tab_down.store(false);
 }
 puts("Cemu TV, GamePad, side-by-side, TV and touch ownership passed");
 for(unsigned type:{1u,513u}){
  applied_controller.store(type);
  clearPads();
  for(int i=0;i<4;i++){
   button(i*16+i,true);
   if(!i)button(0,false);
   axis(i*4,(i%2?-1:1)*(16000+i));
   axis(i*4+2,3000+i);
  }
  sample();
  assert(s_port_state[0].buttons[0]);
  button(-2,false);
  sample();
  assert(s_port_state[0].left_x==0 && !s_port_state[0].buttons[0]);
  for(int i=1;i<4;i++){
   for(int j=0;j<16;j++)assert(s_port_state[i].buttons[j]==(i==j));
   assert(s_port_state[i].left_x==(i%2?-1:1)*(16000+i));
   assert(s_port_state[i].right_x==3000+i);
  }
 }
 puts("Cemu raw pad poll passed, four ports and first short tap");
}
"""
with tempfile.TemporaryDirectory() as temp:
    root=Path(temp)
    (root/'test.cpp').write_text(test)
    subprocess.run(['c++','-std=c++17','-I',src,'-I',host,'test.cpp','-o','check'],cwd=root,check=True)
    subprocess.run([root/'check'],check=True)
