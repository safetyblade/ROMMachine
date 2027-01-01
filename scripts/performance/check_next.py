"""Compare portable kernels from two patch sets without modifying upstream sources.

Usage: python3 scripts/performance/check_next.py <directory with Mixer.cpp,
CsoFileReader.cpp, TextureReplacer.cpp and format.cpp from the pinned revisions>.
Set SAN=1 for an additional sanitizer run. CSV times under sanitizers are diagnostic only.
"""
import hashlib
import os
from pathlib import Path
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
BASE = "2f84c0558a77e992d6a41b7cc58e4e53394f8349"
sys.path[:0] = [str(ROOT / "scripts" / name) for name in ("ci", "vita")]
import isolate_sdl
import ps2_next_armsx2

sources = {
    "mix": ("Mixer.cpp", "8b94d4eea4239bd65b002e8ebf761df53324c221c3b0cceb75ffd9227bd3aa6b"),
    "tex": ("TextureReplacer.cpp", "cfb9dc7b256115ad40531d1a8e9c2ccf7cfbbda1952cbdbab5103e73af71529b"),
    "vf0": ("format.cpp", "84f913eb1a4cee4f5263231e63bb20d8cdd1d322cd5004c0bce2844ee41e5c33"),
    "cso": ("CsoFileReader.cpp", "818d1cd93ff6472613d738655078e6acc7da63a37d1a29faacf8cda20d8e6fa3"),
}
scratch = tempfile.TemporaryDirectory()
data = Path(scratch.name)
for key, (name, digest) in sources.items():
    raw = (Path(sys.argv[1]) / name).read_bytes()
    if hashlib.sha256(raw).hexdigest() != digest:
        raise ValueError(f"Unexpected source for {name}")
    (data / key).write_bytes(raw)


def install(name, source):
    path = data / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes((data / source).read_bytes())


def apply(directory, name, target, baseline=False):
    path = f"scripts/ci/patches/{name}.patch"
    patch = (subprocess.check_output(["git", "show", f"{BASE}:{path}"], cwd=ROOT)
             if baseline else (ROOT / path).read_bytes())
    subprocess.run(["git", "apply", "--include=" + target, "-"], input=patch,
                   cwd=data / directory, check=True)


mixer = "Source/Core/AudioCommon/Mixer.cpp"
gain = "libretrodroid/src/main/cpp/cartdeck_gameplay_gain.h"
for directory in ("before", "after"):
    install(directory + "/" + mixer, "mix")
    apply(directory, "dolphin-trilogy", mixer, directory == "before")
    apply(directory, "libretrodroid-gameplay-audio", gain, directory == "before")
install("pristine/GPU/Common/TextureReplacer.cpp", "tex")
apply("pristine", "ppsspp-stability", "GPU/Common/TextureReplacer.cpp")
install("vita3k/renderer/src/texture/format.cpp", "vf0")
isolate_sdl.patch_texture_conversion(data)
install("pcsx2/CDVD/CsoFileReader.cpp", "cso")
ps2_next_armsx2.patch_compressed_media(data)
reader = (data / "pcsx2/CDVD/CsoFileReader.cpp").read_text()
assert "m_index = std::make_unique_for_overwrite<u32[]>(indexSize);" in reader

# Run the pinned inner mixer loop with synthetic granules and a deterministic
# dequeue boundary. The PS2 workload isolates allocation and the exact-size read.
# PSP tests only the alias join. No firmware, native device or game required.
def extract(f,start,end):
    s=(data/f).read_text()
    a=s.index(start)
    return s[a:s.index(end,a)]
code=r'''
#include <bits/stdc++.h>
using namespace std;
using u32=uint32_t;
using s16=int16_t;
struct StereoPair {
    float l=0,r=0;
    StereoPair()=default;
    StereoPair(float v):l(v),r(v){}
    StereoPair operator+(StereoPair b)const{StereoPair t;t.l=l+b.l;t.r=r+b.r;return t;}
    StereoPair operator*(StereoPair b)const{StereoPair t;t.l=l*b.l;t.r=r*b.r;return t;}
    bool operator==(const StereoPair&)const=default;
};
namespace MathUtil { template<class T> T SaturatingCast(long v){return clamp(v,-32768L,32767L);} }
struct Fifo {
    using Block=array<StereoPair,256>;
    Block m_front{},m_back{};
    float m_fade_volume=1;
    StereoPair m_quantization_error{};
    u32 m_current_index=0, calls=0;
    bool signal=false;
    bool operator==(const Fifo&) const=default;
    bool Dequeue(Block* b){
        ++calls;
        if(signal)(*b)[23]=StereoPair(calls%5==0?321.f:0.f);
        return signal && calls%3==2;
    }
'''
for tag,mix in [('baseline','before/'+mixer),('candidate','after/'+mixer)]:
    code+='__attribute__((noinline)) void '+tag+'''(s16* samples,size_t num_samples,u32 index_jump,bool peripheral=true){
        constexpr u32 INDEX_HALF=0x80000000,GRANULE_FRAC_BITS=24,GRANULE_MASK=255;
        float fade_out_mul=.00032f,fade_in_mul=.0026f;
        bool fade_audio=false; const StereoPair volume{1.f};
    '''+extract(mix,'  const auto silent =','std::size_t Mixer::Mix(')
code+='};\n'
for tag,tex,gain,psp in [('oldv','vf0','before/'+gain,'tex'),('newv','vita3k/renderer/src/texture/format.cpp','after/'+gain,'pristine/GPU/Common/TextureReplacer.cpp')]:
    code+='namespace '+tag+' {\n'+extract(tex,'static uint32_t compact_one_by_one','static uint32_t Part1By1')+extract(tex,'void swizzled_texture_to_linear_texture','void tiled_texture_to_linear_texture')
    code+=extract(gain,'class GameplayPcmGain','// Commands')
    code+='''__attribute__((noinline)) string aliasName(const map<int,string>& levels) {
        struct {const map<int,string>& second;} pair{levels};
        string alias;int mipIndex=0;
    '''+extract(psp,'for (auto &level : pair.second)','WARN_LOG')+'''break;}}return alias;}
    }\n'''
code+=r'''
template<class A,class B>void bench(const char* name,int n,A a,B b){
    auto time=[&](auto f){
        auto start=chrono::steady_clock::now();
        for(int i=0;i<n;i++){f();asm volatile("":::"memory");}
        return chrono::duration<double,micro>(chrono::steady_clock::now()-start).count();
    };
    a();b();
    for(int i=0;i<9;i++){
        double x,y;
        if(i%2){y=time(b);x=time(a);}else{x=time(a);y=time(b);}
        cout<<name<<","<<n<<","<<i<<","<<x<<","<<y<<endl;
    }
}
int main(){
    cout<<"case,iterations,run,baseline_us,candidate_us"<<endl;
    mt19937 rng(329);
    array<s16,2048>a{},b{};
    for(int i=0;i<4000;i++){
        Fifo x;x.signal=i%2;x.m_current_index=rng();
        if(i%3==0)x.m_fade_volume=0;
        if(i%7==0)x.m_quantization_error.l=.125f;
        auto y=x;
        u32 jumps[]={0,1,0x80000000u,0xffffffffu,1<<24,1<<21,static_cast<u32>(rng())};
        for(int j=0;j<4;j++){
            auto n=rng()%1025;
            auto jump=jumps[i%7];
            a.fill(i);b=a;
            x.baseline(a.data(),n,jump,i%9!=0);
            y.candidate(b.data(),n,jump,i%9!=0);
            assert(a==b && x==y);
        }
    }
    Fifo x,y;
    bench("Dolphin_idle",10000,[&]{x.baseline(a.data(),800,1<<21);},[&]{y.candidate(b.data(),800,1<<21);});
    x.signal=y.signal=true;
    bench("Dolphin_wake",1000,[&]{x.baseline(a.data(),800,1<<24);},[&]{y.candidate(b.data(),800,1<<24);});
    assert(a==b && x==y);
    oldv::GameplayPcmGain ga;newv::GameplayPcmGain gb;
    for(int i=0;i<5000;i++){
        for(auto&v:a)v=rng();
        b=a;int n=rng()%1025,p=int(rng()%121)-10;
        ga.apply(a.data(),n,p);gb.apply(b.data(),n,p);assert(a==b);
    }
    for(auto p:{0,65,100}){
        ga.reset(p);gb.reset(p);
        bench(p==0?"Mute":p==65?"Volume65":"Unity",100000,[&]{ga.apply(a.data(),192,p);},[&]{gb.apply(b.data(),192,p);});
    }
    vector<uint8_t> src(1024*1024*4+16);
    for(auto&v:src)v=rng();
    for(int w=1;w<=1024;w*=2)for(int h=1;h<=1024;h*=2)for(int bits:{8,16,24,32}){
        vector<uint8_t> m(w*h*bits/8+16,17),n=m;
        auto f=[&]{oldv::swizzled_texture_to_linear_texture(m.data()+1,src.data()+3,w,h,bits);};
        auto g=[&]{newv::swizzled_texture_to_linear_texture(n.data()+1,src.data()+3,w,h,bits);};
        f();g();assert(m==n);
        if(bits==32 && w==1024 && h==1024)bench("Vita_RGBA",6,f,g);
    }
    map<int,string> levels{{0,string(24,'a')+".png"},{1,string(24,'a')+"_1.png"}};
    assert(oldv::aliasName(levels)==newv::aliasName(levels));
    string result;
    bench("PSP_alias",10000,[&]{result=oldv::aliasName(levels);},[&]{result=newv::aliasName(levels);});
    const size_t count=(4ull<<30)/2048+1;
    auto f=tmpfile();assert(f);
    vector<u32> index(count);for(auto&v:index)v=rng();
    assert(fwrite(index.data(),4,count,f)==count);
    auto read_table=[&](bool fast){
        rewind(f);
        auto table=fast?make_unique_for_overwrite<u32[]>(count):make_unique<u32[]>(count);
        assert(fread(table.get(),4,count,f)==count);
        assert(table[count-1]==index.back());asm volatile(""::"r"(table.get()):"memory");
    };
    bench("PS2_index",12,[&]{read_table(false);},[&]{read_table(true);});
    fclose(f);
}
'''
with tempfile.TemporaryDirectory() as temp:
    path=Path(temp)/'fixture.cpp'
    path.write_text(code)
    flags=['-O3'] if not os.getenv('SAN') else ['-O1','-fsanitize=address,undefined','-fno-sanitize-recover=all','-no-pie']
    subprocess.run(['g++','-std=c++20',*flags,str(path),'-o',temp+'/run'],check=True)
    subprocess.run([temp+'/run'],check=True)
