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

# Compile the real VMU write cases. Open an independent reader while the writer
# remains mounted, as an Android pause or process stop can precede fclose.
maple = (src / 'core/hw/maple/maple_devs.cpp').read_text()
start = maple.index('virtual bool fullSave()', maple.index('struct maple_sega_vmu'))
full = maple[start:maple.index('\n\t}', start)+3]
start = maple.index('if (file != nullptr)', maple.index('rptr(&flash_data[write_adr]'))
phase = maple[start:maple.index('return MDRS_DeviceReply;', start)]
probe = r"""
#include <cstdio>
#include <cassert>
#include <cstring>
#define ERROR_LOG(...) ((void)0)
constexpr bool MDRE_FileError = false;
struct Card {
    std::FILE *file;
    unsigned char flash_data[131072]{};
    bool fullSaveNeeded = false;
""" + full + r"""
    bool write(unsigned write_adr, unsigned write_len) {
""" + phase + r"""
        return true;
    }
};
int main() {
    Card c;
    c.file = std::fopen("synthetic.bin", "wb+");
    assert(c.file && c.fullSave());
    auto verify = [&] {
        unsigned char bytes[131072];
        auto *reader = std::fopen("synthetic.bin", "rb");
        assert(reader && std::fread(bytes, sizeof bytes, 1, reader) == 1);
        std::fclose(reader);
        assert(!std::memcmp(bytes, c.flash_data, sizeof bytes));
    };
    verify();
    for (int n=0; n<4; ++n) {
        unsigned offset = 254 * 512 + n * 128;
        std::memset(c.flash_data + offset, 0x50 + n, 128);
        assert(c.write(offset, 128));
        verify();
    }
    c.fullSaveNeeded = true;
    c.flash_data[131071] = 0xab;
    assert(c.write(0, 128));
    verify();
    std::fclose(c.file);
}
"""
with tempfile.TemporaryDirectory() as tmp:
    binary = Path(tmp) / 'vmu'
    subprocess.run(['c++', '-x', 'c++', '-', '-o', binary], input=probe, text=True, check=True)
    subprocess.run([binary], cwd=tmp, check=True, timeout=5)
print('Flycast VMU full save and all four FAT phases visible before close')

# Compile the actual pinned geometry callback. Base pixels size the GLES target,
# whereas aspect alone determines presentation, including rotated games.
start = frontend.index('static void setGameGeometry(')
geometry = frontend[start:frontend.index('\n}', start)+2]
probe = """
#include <cassert>
#include <algorithm>
struct retro_game_geometry { unsigned base_width, base_height, max_width, max_height; float aspect_ratio; };
int framebufferWidth, framebufferHeight, maxFramebufferWidth;
float framebufferAspectRatio;
bool rotate_screen;
""" + geometry + """
int main() {
 for (int h : {480,600,720,960,480}) for (float ratio : {4.f/3,16.f/9}) for(bool rotated : {false,true}) {
    framebufferAspectRatio = ratio;
    rotate_screen = rotated;
    framebufferWidth = h * ratio;
    framebufferHeight = h;
    maxFramebufferWidth = std::max(maxFramebufferWidth, framebufferWidth);
    retro_game_geometry g{};
    setGameGeometry(g);
    assert(g.base_width == framebufferWidth && g.base_height == framebufferHeight);
    assert(g.aspect_ratio == (rotated ? 1 / ratio : ratio));
    assert(g.max_width >= g.base_width && g.max_height >= g.base_height);
 }
}
"""
with tempfile.TemporaryDirectory() as tmp:
    binary = Path(tmp) / 'geometry'
    subprocess.run(['c++', '-x', 'c++', '-', '-o', binary], input=probe, text=True, check=True)
    subprocess.run([binary], cwd=tmp, check=True, timeout=5)
print('Flycast GLES base geometry and independent display aspect passed')
