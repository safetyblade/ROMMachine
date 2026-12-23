"""Exercise the patched frame loop with synthetic PVR messages and Libretro calls."""
from pathlib import Path
import subprocess
import sys
import tempfile

src = Path(sys.argv[1])
renderer = (src / 'core/hw/pvr/Renderer_if.cpp').read_text()
frontend = (src / 'shell/libretro/libretro.cpp').read_text()
start = renderer.index('bool rend_single_frame(')
loop = renderer[start:renderer.index('\n}', start)+2]
start = frontend.index('if (config::ThreadedRendering && config::VblankPacing)')
branch = frontend[start:frontend.index('else if', start)]
assert 'pvrQueue.enqueue(PvrMessageQueue::VBlank)' in renderer
code = r"""
#include <cassert>
#define FC_PROFILE_SCOPE
namespace config { bool ThreadedRendering=true, VblankPacing=true; }
bool presented, vblankSeen, enabled=true;
struct { bool pal; bool isPAL(){return pal;} } SPG_CONTROL;
struct {
 int step=0, interval=1, blanks=0;
 bool waitAndExecute(int timeout) {
   assert(timeout==(SPG_CONTROL.pal?23:20));
   if (!step && blanks%interval==0) { presented=true; step++; }
   else { vblankSeen=true; blanks++; step=0; }
   return true;
 }
} pvrQueue;
""" + loop + """
struct {bool render(){return rend_single_frame(enabled);}} emu;
int main(){
 for(int rate: {50,60}) for(int every: {1,2}) {
  SPG_CONTROL.pal=rate==50;
  pvrQueue.interval=every;
  pvrQueue.blanks=0;
  int draws=0;
  for(int i=0;i<rate;i++){
   bool is_dupe=true;
""" + branch + """
   draws+=!is_dupe;
   assert(pvrQueue.blanks==i+1);
  }
  assert(draws==rate/every);
  enabled=false; assert(!emu.render() && pvrQueue.blanks==rate); enabled=true;
 }
}
"""
with tempfile.TemporaryDirectory() as tmp:
    binary = Path(tmp) / 'cadence'
    subprocess.run(['c++', '-include', 'initializer_list', '-x', 'c++', '-', '-o', binary],
                   input=code, text=True, check=True)
    subprocess.run([binary], check=True, timeout=5)
print('Flycast PAL/NTSC full/half cadence and stopped loop passed')
