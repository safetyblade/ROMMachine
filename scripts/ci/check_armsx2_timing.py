"""Exercise pinned CDVD scheduling and the CARTDECK readback with a deterministic VM fixture."""
import pathlib
import subprocess
import sys
import tempfile

source = pathlib.Path(sys.argv[1]) / "pcsx2"
config = (source / "Pcsx2Config.cpp").read_text()
speed = config.split("SpeedhackOptions::LoadSave", 1)[1].split("\n}", 1)[0]
if 'SettingsWrapSection("EmuCore/Speedhacks")' not in speed or "SettingsWrapBitBool(fastCDVD)" not in speed:
    raise ValueError("ARMSX2 timing option moved")
if 'SettingsWrapIntEnumEx(AccurateBlendingUnit, "accurate_blending_unit")' not in config:
    raise ValueError("ARMSX2 blending key moved")
levels = (source / "Config.h").read_text().split("enum class AccBlendLevel : u8", 1)[1].split("};",1)[0]
assert "".join(levels.split()) == "{Minimum,Basic,Medium,High,Full,Maximum,MaxCount"
cdvd = (source / "CDVD/CDVD.cpp").read_text()
handlers = cdvd[cdvd.index("static void CDVDSECTORREADY_INT"):cdvd.index("static void CDVD_INT(")]
bridge = (pathlib.Path(__file__).parent / "patches/armsx2-timing.inc").read_text()
probe = """
#include <cassert>
#include <initializer_list>
#define JNIEXPORT
#define JNICALL
using JNIEnv = void;
using jclass = void*;
using jint = int;
using u32 = unsigned;
struct { struct { bool fastCDVD; } Speedhacks; struct { int AccurateBlendingUnit; } GS; } EmuConfig;
struct { unsigned interrupt; } psxRegs;
enum { IopEvt_CdvdSectorReady, IopEvt_CdvdRead };
unsigned cycles;
void PSX_INT(int, unsigned value) { cycles = value; }
unsigned Cdvd_FullSeek_Cycles() { return 500; }
namespace Host { template<class T> void RunOnCPUThread(T f, bool block) { assert(block); f(); } }
namespace VMManager { bool active; bool HasValidVM() { return active; } }
""" + handlers + bridge + """
int main() {
    auto read = [] { return Java_kr_co_iefriends_pcsx2_NativeApp_getDiscTiming(nullptr, nullptr); };
    assert(read() == -1);
    auto blend = [] { return Java_kr_co_iefriends_pcsx2_NativeApp_getBlendingAccuracy(nullptr, nullptr); };
    assert(blend() == -1);
    VMManager::active = true;
    for (int i : {1, 3, 0, 2, 4, 5, 1}) {
        EmuConfig.GS.AccurateBlendingUnit = i;
        assert(blend() == i);
    }
    for (int i = 0; i < 3; ++i) {
        EmuConfig.Speedhacks.fastCDVD = (i == 1);
        assert(read() == (i == 1));
        CDVDREAD_INT(100); assert(cycles == (i == 1 ? 50 : 100));
        CDVDSECTORREADY_INT(100); assert(cycles == (i == 1 ? 50 : 100));
        CDVDREAD_INT(500); assert(cycles == 500);
        CDVDSECTORREADY_INT(1); assert(cycles == 1);
    }
}
"""
with tempfile.TemporaryDirectory() as temp:
    binary = pathlib.Path(temp) / "timing"
    subprocess.run(["c++", "-std=c++17", "-x", "c++", "-", "-o", binary], input=probe, text=True, check=True)
    subprocess.run([binary], check=True, timeout=10)
print("CDVD accurate/accelerated/accurate and readback fixture passed")
