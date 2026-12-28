"""#366. Exercise the pinned AX grouping code on synthetic signed stereo PCM."""
import hashlib
from pathlib import Path
import subprocess
import tempfile

PINS = {
    "ax_out": "8ee785763420606307aca8a8d3b3f58ea965ef82942f78e0ba4447700bd639c0",
    "ax_ist": "b3b90457b6012b720a68a13240ffd8df5543822316c34c6354d8ea1e1d68188a",
}


def check(source, corrected):
    out = source["ax_out"]
    calls = [line.strip() for line in source["ax_ist"].splitlines()
             if line.strip().startswith(("AXOut_SubmitTVFrame(", "AXOut_SubmitDRCFrame("))]
    assert len(calls) == 2
    fixture = r"""
#include <cstdint>
#include <cstdio>
#include <shared_mutex>
#include <cassert>
#include <algorithm>
using sint16=int16_t; using sint32=int; using uint32=unsigned;
constexpr int AX_SAMPLES_PER_3MS_48KHZ=144, AX_SAMPLES_MAX=144, AX_TV_CHANNEL_COUNT=6, AX_DEV_DRC=1;
struct { struct { int frameLength; } initParam; } sndGeneric{};
#define cemu_assert assert
std::shared_mutex g_audioMutex;
int mode=2;
int AIGetChannelCount(int){ return mode; }
sint16 _swapEndianS16(sint16 v){ return __builtin_bswap16(v); }
sint16 tv[288], drc[288], output[3456];
int cursor=0;
struct Sink {
 int GetChannels(){return 2;}
 void FeedBlock(sint16* data){std::copy_n(data,1152,output+cursor);cursor+=1152;}
} sink, *g_tvAudio=&sink;
""" + out[out.index("#define AX_FRAMES_PER_GROUP"):out.index("sint32 AIGetSamplesPerChannel(uint32 device)\n\t{")] + out[out.index("void AIInitDRCDMA("):out.index("void AXOut_SubmitDRCFrame(")] + """
void AXOut_SubmitTVFrame(int){ AIInitDMA(tv,sizeof(tv)); }
void AXOut_SubmitDRCFrame(int){ AIInitDRCDMA(drc,sizeof(drc)); }
void step(){
""" + "\n".join(calls) + """
}
int main(){
 tv[0]=drc[0]=_swapEndianS16(22000);
 tv[1]=drc[1]=_swapEndianS16(-23000);
 step();
 tv[0]=drc[0]=tv[1]=drc[1]=0;
 for(int i=1;i<8;++i)step();
 assert(cursor==2304 && output[0]==22000 && output[1]==-23000);
 printf("AX mirror: first=%d next-group=%d\\n",output[0],output[1152]);
""" + ("""
 assert(std::all_of(output+2,output+2304,[](int x){return x==0;}));
 mode=1;
 tv[0]=_swapEndianS16(200);
 drc[0]=drc[1]=_swapEndianS16(700);
 for(int i=0;i<4;++i)step();
 assert(output[2304]==900 && output[2305]==700 && output[2306]==0 && output[2307]==0);
""" if corrected else "assert(output[1152]==22000 && output[1153]==-23000);") + "\n}"
    with tempfile.TemporaryDirectory() as d:
        path = Path(d) / "pcm"
        subprocess.run(["c++", "-std=c++17", "-x", "c++", "-", "-o", path],
                       input=fixture, text=True, check=True)
        subprocess.run([path], check=True)


def patch(root):
    base = Path(root) / "src/Cafe/OS/libs/snd_core"
    files = {k: base / (k + ".cpp") for k in PINS}
    for k, path in files.items():
        if hashlib.sha256(path.read_bytes()).hexdigest() != PINS[k]:
            raise ValueError(f"Unexpected AX source {k}")
    source = {k: path.read_text() for k, path in files.items()}
    check(source, False)
    tv = "AXOut_SubmitTVFrame(0);"
    pad = "AXOut_SubmitDRCFrame(0);"
    source["ax_ist"] = source["ax_ist"].replace(tv + "\n\t\t" + pad,
        "// The TV submission consumes the corresponding DRC group.\n\t\t" + pad + "\n\t\t" + tv)
    # The mono producer has already expanded each sample to a stereo pair.
    # Mix unique channels normally. Never amplify a mirrored channel twice.
    source["ax_out"] = source["ax_out"].replace(
        "const uint32 channelsIn = (uint32)AIGetChannelCount(AX_DEV_DRC);",
        "const uint32 channelsIn = (uint32)AIGetChannelCount(AX_DEV_DRC) == 6 ? 6 : 2;"
    ).replace("for (size_t f = 0; f < frames; ++f)", """auto mirrored = [&](size_t ch) {
                        if (channels < 2) return false;
                        for (size_t f = 0; f < frames; ++f)
                            if (tempTVChannelData[f * channels + ch] != s_drcMixBlock[f * 2 + ch])
                                return false;
                        return true;
                    };
                    const bool sameLeft = mirrored(0), sameRight = mirrored(1);
                    for (size_t f = 0; f < frames; ++f)""", 1).replace(
        "mix(tv[0], l);", "if (!sameLeft) mix(tv[0], l);"
    ).replace("mix(tv[1], r);", "if (!sameRight) mix(tv[1], r);")
    check(source, True)
    proof = []
    for k, path in files.items():
        path.write_text(source[k])
        proof.append(dict(path=path.relative_to(root).as_posix(), before=PINS[k],
                          after=hashlib.sha256(path.read_bytes()).hexdigest()))
    return proof
