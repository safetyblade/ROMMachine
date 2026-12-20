#include "cartlink_gba_memory.h"
#include <cassert>
#include <array>
using libretrodroid::CartlinkGbaMemory;
int main() {
    std::array<uint8_t, 0x40000> e{};
    std::array<uint8_t, 0x8000> i{};
    retro_memory_descriptor desc[2]{};
    desc[0].ptr=e.data(); desc[0].start=0x02000000; desc[0].len=e.size(); desc[0].select=0xff000000;
    desc[1].ptr=i.data(); desc[1].start=0x03000000; desc[1].len=i.size(); desc[1].select=0xff000000;
    retro_memory_map map{desc,2};
    CartlinkGbaMemory m;
    assert(!m.accept(&map));
    m.configure(true);
    assert(m.accept(&map));
    assert(m.read()[0]==0);
    i[0x26f9]=2;
    assert(m.read()[0]==2);
    e[0x2406c]=2; e[0x24076]=0; e[0x24077]=1;
    auto at=0x24084+0x58;
    e[at]=25; e[at+0x2a]=5; e[at+0x28]=12; e[at+0x2c]=20;
    auto sample=m.read();
    assert(sample[0]==1 && sample[1]==1 && sample[3]==25 && sample[5]==12);
    e[0x24210]=2;
    assert(m.read()[0]==2);
    e[0x24210]=0; e[0x2433a]=1;
    assert(m.read()[0]==2);
    e[0x2433a]=0; i[0x26f9]=0;
    assert(m.read()[0]==0);
    desc[1].len=1;
    assert(!m.accept(&map) && m.read()[0]==-1);
    m.configure(false);
    assert(m.read()[0]==-1);
}
