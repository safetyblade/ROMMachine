"""Host execution of 3.0.4 native input, pacing resolver and Vulkan readback decisions."""
from pathlib import Path
import subprocess
import sys
import tempfile

root = Path(sys.argv[1]).resolve()
vk = root / 'pcsx2/GS/Renderers/Vulkan'


def function(text, declaration):
    start = text.index(declaration)
    return text[start:text.index('\n}', start)+2]


kick = next(function(p.read_text(), 'u32 GSDeviceVK::ReadbackKickSpacing(')
            for p in vk.glob('*.cpp') if 'u32 GSDeviceVK::ReadbackKickSpacing(' in p.read_text())
constants = '\n'.join(line for line in (vk / 'GSDeviceVK.h').read_text().splitlines()
                      if 'static constexpr u32 READBACK_KICK_' in line)
resolve = function((root / 'pcsx2/GameDatabase.cpp').read_text(), 'bool GameDatabase::ResolveDynamicPacing(')
code = r"""
#include <algorithm>
#include <cassert>
#include <cmath>
#include <utility>
#include <vector>
#include "pcsx2/SIO/Pad/PadButtons.h"
enum class SpeedHack { DynamicPacing };
namespace GameDatabaseSchema {struct GameEntry {std::vector<std::pair<SpeedHack,int>> speedHacks;};}
struct SettingsInterface {
 bool enabled;
 bool GetBoolValue(const char*,const char*,bool* out) const {*out=enabled;return true;}
};
""" + constants + kick.replace('GSDeviceVK::','') + resolve.replace('GameDatabase::','') + r"""
int main() {
 PadButtons a,b;
 a.Set(6,true); a.Set(6,false); b.Set(2,true);
 assert(!(a.Read()&64) && !(b.Read()&4));
 a.Set(6,true); a.Set(6,false);
 assert(a.Read()&64); assert(!(a.Read()&64)); assert(a.Read()&64);
 assert(!(b.Read()&4)); b.Set(2,false); assert(b.Read()&4);
 GameDatabaseSchema::GameEntry game{{{SpeedHack::DynamicPacing,1}}};
 SettingsInterface off{false};
 assert(ResolveDynamicPacing(&game,nullptr,true));
 assert(!ResolveDynamicPacing(nullptr,nullptr,true));
 assert(!ResolveDynamicPacing(&game,&off,true));
 assert(!ResolveDynamicPacing(&game,nullptr,false));
 assert(ReadbackKickSpacing(7830,110000,1150000,359*256)==518);
 assert(ReadbackKickSpacing(7830,392000,180000,359*256)==2474);
 assert(ReadbackKickSpacing(170,400000,0,4*256)==READBACK_KICK_NONE);
}
"""
with tempfile.TemporaryDirectory() as tmp:
    binary = Path(tmp) / 'arms'
    subprocess.run(['c++','-std=c++20','-I',root,'-x','c++','-','-o',binary], input=code, text=True, check=True)
    subprocess.run([binary], check=True)
print('ARMSX2 short presses, per-game pacing and Vulkan readback spacing passed')
