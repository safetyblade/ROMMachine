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
int main(){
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
