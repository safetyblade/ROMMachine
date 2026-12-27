"""Compare pinned and patched mixer functions with identical simulated dequeue streams."""
from pathlib import Path
import subprocess
import sys
import tempfile

HARNESS = r"""
#include <algorithm>
#include <array>
#include <atomic>
#include <bit>
#include <cassert>
#include <cmath>
#include <chrono>
#include <cstdio>
#include <cstdint>
using u32 = uint32_t;
using s16 = int16_t;
using DT_s = double;
namespace Trilogy {std::atomic<bool> active{false};}
namespace MathUtil {
template<class T> T SaturatingCast(long x) { return std::clamp(x,-32768L,32767L); }
}
struct Mixer {
  double m_output_sample_rate=48000, m_config_emulation_speed=1;
  bool m_config_audio_preserve_pitch=false;
  size_t m_config_audio_buffer_ms=20;
  struct MixerFifo {
    TYPES
    Mixer *m_mixer;
    Granule m_front{},m_back{};
    u32 m_input_sample_rate_dividend=32000, m_input_sample_rate_divisor=1, m_current_index=0;
    float m_fade_volume=1;
    StereoPair m_quantization_error;
    std::atomic<int> m_LVolume{256},m_RVolume{256},m_granule_queue_size{};
    std::atomic<bool> m_queue_fading{false};
    int count=0, kind=0;
    bool Dequeue(Granule* g) {
      ++count;
      g->fill(StereoPair{});
      if(kind==1 || (kind==2 && (count%9==2 || count%9==3)))
        (*g)[count%256]=StereoPair{17012.5f,-24000.f};
      return m_queue_fading=(count%5==2);
    }
    void original(s16*,size_t);
    void changed(s16*,size_t);
  };
  MixerFifo m_dma_mixer{this},m_streaming_mixer{this};
};
FUNCTIONS
int main(){
  Mixer m;
  std::array<s16,1602> x{},y{};
  for(bool enabled:{false,true}) for(int kind:{0,1,2}) for(unsigned rate:{3000u,32000u,48000u}) {
    Trilogy::active=enabled;
    Mixer::MixerFifo a{&m},b{&m};
    a.kind=b.kind=kind;
    a.m_input_sample_rate_dividend=b.m_input_sample_rate_dividend=rate;
    for (int i=0;i<120;++i){
      for(int j=0;j<1602;++j) x[j]=y[j]=s16(301*j+179*i);
      if (i==60) a.m_quantization_error=b.m_quantization_error={.5f,-.5f};
      a.original(x.data(),800+i%2);
      b.changed(y.data(),800+i%2);
      assert(x==y && a.count==b.count && a.m_current_index==b.m_current_index &&
        a.m_fade_volume==b.m_fade_volume && a.m_quantization_error.l==b.m_quantization_error.l &&
        a.m_quantization_error.r==b.m_quantization_error.r);
    }
  }
  puts("2160 field pairs passed, including nonzero transitions and residual error");
  for(int kind:{0,1}) for(auto mix:{&Mixer::MixerFifo::original,&Mixer::MixerFifo::changed}){
    Mixer::MixerFifo a{&m}; a.kind=kind;
    auto start=std::chrono::steady_clock::now();
    for(int i=0;i<5000;++i) (a.*mix)(x.data(),800);
    printf("input=%d cpu fixture us=%lld check=%d/%d\n",kind,(long long)
      std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now()-start).count(),
      x[300],a.count);
  }
}
"""


def function(path, name):
    text = path.read_text()
    start = text.index("void Mixer::MixerFifo::Mix(")
    return text[start:text.index("\n}", start)+2].replace("::Mix(", "::"+name+"(")


def main(header, before, after):
    text = header.read_text()
    types = text[text.index("static constexpr std::size_t MAX_GRANULE_QUEUE_SIZE"):text.index("  public:", text.index("using Granule ="))]
    bodies = function(before, "original") + "\n" + function(after, "changed")
    with tempfile.TemporaryDirectory() as tmp:
        binary = Path(tmp)/"fixture"
        subprocess.run(["c++", "-std=c++20", "-O3", "-x", "c++", "-", "-o", binary],
                       input=HARNESS.replace("TYPES", types).replace("FUNCTIONS", bodies), text=True, check=True)
        subprocess.run([binary], check=True)


if __name__ == "__main__":
    main(*map(Path, sys.argv[1:]))
