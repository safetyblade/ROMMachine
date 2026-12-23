"""Run the patched Vita event consumer and buffer merge with minimal SDL/guest structs."""
from pathlib import Path
import subprocess
import sys
import tempfile

src = Path(sys.argv[1])/'vita3k/touch'
h = (src/'include/touch/state.h').read_text()
s = (src/'src/touch.cpp').read_text()
i = s.index('int handle_touch_event')
j = s.index('        buffers[touch.touchscreen_port] = touch_data;')
code = """
#include <algorithm>
#include <mutex>
#include <cassert>
#include <cstdio>
#include <cstdint>
using SDL_TouchID = uint64_t;
enum { SDL_EVENT_FINGER_DOWN,SDL_EVENT_FINGER_MOTION,SDL_EVENT_FINGER_UP,SDL_EVENT_FINGER_CANCELED };
enum { SCE_TOUCH_PORT_FRONT, SCE_TOUCH_PORT_BACK, SCE_TOUCH_MAX_REPORT=8 };
struct SDL_TouchFingerEvent { SDL_TouchID touchID; int fingerID,type; float x,y; };
struct Report { unsigned id,force,x,y; };
struct Panel { int reportNum; Report report[8]; } buffers[2];
""" + h[h.index('constexpr SDL_TouchID'):h.index('    SceTouchSamplingState touch_mode')] + """
 bool force_touch_enabled[2]{};
} touch;
""" + s[s.index('static uint16_t to_panel_units'):s.index('static SceTouchData recover_touch_events')] + s[i:s.index('#endif', i)] + """
#endif
return -1;
}
void poll(){
 buffers[0]={}; buffers[1]={};
""" + s[s.index('#ifdef',j):s.index('#endif',j)] + """
#endif
}
int main(){
 SDL_TouchFingerEvent front{CARTDECK_REAR_TOUCH_ID,33,0,.75f,.5f};
 SDL_TouchFingerEvent rear{CARTDECK_REAR_TOUCH_ID,34,0,.25f,.5f};
 handle_touch_event(touch,front); handle_touch_event(touch,rear); poll();
 assert(buffers[0].reportNum==1 && buffers[1].reportNum==1);
 assert(buffers[0].report[0].x==1440 && buffers[0].report[0].y==544);
 assert(buffers[1].report[0].x==480 && buffers[1].report[0].y==498);
 front.type=2; rear.type=1; rear.x=1;
 handle_touch_event(touch,front); handle_touch_event(touch,rear); poll();
 assert(!buffers[0].reportNum && buffers[1].report[0].x==1919);
 rear.type=3; handle_touch_event(touch,rear); poll();
 assert(!buffers[1].reportNum);
 puts("Vita front/rear event merge and cancellation passed");
}
"""
with tempfile.TemporaryDirectory() as temp:
    root=Path(temp)
    (root/'test.cpp').write_text(code)
    subprocess.run(['c++','-std=c++17','-D__ANDROID__','test.cpp','-o','check'],cwd=root,check=True)
    subprocess.run([root/'check'],check=True)
