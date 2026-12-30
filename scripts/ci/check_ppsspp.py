"""Compile the actual queue accounting, sample clamp and pipeline worker with host stubs."""
from pathlib import Path
import subprocess
import sys
import tempfile

root = Path(sys.argv[1])
t = (root / 'GPU/Common/TextureReplacer.cpp').read_text()
v = (root / 'Common/GPU/Vulkan/VulkanRenderManager.cpp').read_text()
a = (root / 'UI/BackgroundAudio.cpp').read_text()
assert t.index('if (!SaveQueueHasRoom(saveBufSize))') < t.index('malloc(saveBufSize)') < t.index('savedCache_[replacementKey]')
assert 'rm->StopThreads(true)' in (root / 'GPU/Vulkan/GPU_Vulkan.cpp').read_text()
assert v.index('cancel_ = true;') < v.index('CreateMultiPipelinesTask::WaitForAll();') < v.index('cancel_ = false;')
queue = t[t.index('static std::atomic<size_t> g_saveQueuedBytes'):t.index('// This must be set to I/O blocking',t.index('class SaveTextureTask'))]
worker = v[v.index('void Run() override',v.index('class CreateMultiPipelinesTask')):]
worker = worker[:worker.index('VulkanContext *vulkan_')].replace('override','')
clamp = next(l for l in a.splitlines() if 'std::min((now - lastPlaybackTime_)' in l)
code = r"""
#include <cassert>
#include <atomic>
#include <algorithm>
#include <cstdlib>
#include <cstdint>
using u8=uint8_t; using u32=uint32_t; using Path=int; struct Task{};
#define WARN_LOG_N_TIMES(...)
""" + queue + r"""
};
constexpr int VK_NULL_HANDLE=0;
struct Sink {int posted=0; void Post(int handle){assert(!handle);posted++;}};
struct Pipeline {
 Sink* pipeline[1]; int created=0;
 void Create(int,int,int,int,int,int){created++;}
};
struct Job { Pipeline* pipeline; int rpType=0,compatibleRenderPass=0,sampleCount=0,scheduleTime=0,countToCompile=0; };
struct Batch {
 std::atomic<bool> cancel_{true};
 std::atomic<int> tasksInFlight_{1};
 int vulkan_=0;
 Sink sink;
 Pipeline p{{&sink}};
 Job tasks_[2]={{&p},{&p}};
""" + worker + """
};
int main(){
 constexpr size_t MB=1024*1024;
 assert(SaveQueueHasRoom(129*MB));
 {
  SaveTextureTask big(nullptr,129*MB);
  assert(!SaveQueueHasRoom(1));
 }
 assert(!g_saveQueuedBytes);
 {
  SaveTextureTask a(nullptr,100*MB);
  assert(!SaveQueueHasRoom(29*MB) && SaveQueueHasRoom(28*MB));
  SaveTextureTask b(nullptr,28*MB);
  assert(!SaveQueueHasRoom(1));
 }
 assert(!g_saveQueuedBytes && SaveQueueHasRoom(29*MB));
 Batch b;
 b.Run(); assert(b.sink.posted==2 && !b.p.created && !b.tasksInFlight_);
 b.cancel_=false; b.tasksInFlight_=1; b.Run();
 assert(b.p.created==2 && !b.tasksInFlight_);
 int BUFSIZE=8192,sz=0;
 double now=1e9,lastPlaybackTime_=0;
""" + clamp + """
 assert(sz==4096);
}
"""
with tempfile.TemporaryDirectory() as tmp:
    binary = Path(tmp) / 'queue'
    subprocess.run(['c++','-std=c++17','-x','c++','-','-o',binary], input=code, text=True, check=True)
    subprocess.run([binary], check=True)
print('PPSSPP saturation, destruction, retry, long gap and shutdown worker passed')

# Run the actual scheduler guard against a chain of callbacks that re-enter ProcessEvents.
timing = (root / "Core/CoreTiming.cpp").read_text()
events = timing[timing.index("void ProcessEvents() {"):timing.index("void ForceCheck()")]
demux = (root / "Core/HW/MpegDemux.cpp").read_text()
start = demux.index("bool MpegDemux::addStreamData(")
append = demux[start:demux.index("\n}", start)+2]
test = r"""
#include <cassert>
#include <climits>
#include <cstring>
#include <vector>
using s64 = long long;
using u8 = unsigned char;
#define _dbg_assert_msg_(v, ...) assert(v)
struct MpegDemux {
    int m_len=4, m_readSize=0;
    u8 m_buf[4]{};
    bool addStreamData(const u8*,int);
};
struct Event { int type=0, userdata=0, time=0; Event* next=nullptr; };
Event *first;
int GetTicks(){ return 1; }
void FreeEvent(Event*) {}
void ProcessEvents();
int count=0, nesting=0, maximum=0;
struct Handler {
    void callback(int id,int) {
        assert(id == count++);
        maximum=std::max(maximum,++nesting);
        ProcessEvents();
        --nesting;
    }
};
std::vector<Handler> event_types(1);
""" + events + append + """
int main(){
    std::vector<Event> burst(50000);
    for (int i=49999;i>=0;--i) {
        burst[i].next=first;
        burst[i].userdata=i;
        first=&burst[i];
    }
    ProcessEvents();
    assert(count==50000 && maximum==8 && !first);
    MpegDemux d;
    const u8 data[]={1,2,3,4};
    assert(d.addStreamData(data,1));
    assert(!d.addStreamData(data,-1) && !d.addStreamData(data,INT_MAX));
    assert(d.addStreamData(data+1,3) && !memcmp(data,d.m_buf,4));
}
"""
with tempfile.TemporaryDirectory() as tmp:
    binary = Path(tmp) / 'events'
    subprocess.run(['c++','-std=c++17','-x','c++','-','-o',binary], input=test, text=True, check=True)
    subprocess.run([binary], check=True, timeout=15)
print('PPSSPP nested event ordering and demux bounds passed')

# Exercise the diagnostic transport independently of Android log access.
trace_test = r"""#include "Core/CartdeckSaveTrace.h"
#include <cassert>
int main(){
 char path[]="/tmp/cd03XXXXXX";
 int fd=mkstemp(path);
 assert(fd>=0 && !ftruncate(fd,192));
 setenv("CARTDECK_TRACE_V4",path,1);
 CartdeckTraceStart();
 assert(cartdeckTrace && cartdeckTrace[0]==4);
 CartdeckSaveTrace(CdEvent::request,3);
 CartdeckSaveTrace(CdEvent::write,1);
 CartdeckSaveTrace(CdEvent::writeResult,0x80110305);
 CartdeckSaveTrace(CdEvent::reply,0);
 CartdeckSaveTrace(CdEvent::freeKiB,9999);
 CartdeckSaveTrace(CdEvent::init,1);
 CartdeckSaveTrace(CdEvent::usedKiB,123);
 CartdeckSaveTrace(CdEvent::openWrite,0);
 CartdeckSaveTrace(CdEvent::writeBytes,1024);
 CartdeckSaveTrace(CdEvent::discError,0x80010002);
 uint32_t b[48]={};
 assert(pread(fd,b,192,0)==192);
 assert(b[0]==4 && b[1]==1 && b[2]==3 && b[6]==0x80110305 && b[7]==1 && b[10]==9999);
 assert(b[16]==1 && b[32]==1 && b[33]==0 && b[37]==1024 && b[41]==123 && b[45]==0x80010002);
 CartdeckTraceEnd();
 close(fd);unlink(path);
}
"""
with tempfile.TemporaryDirectory() as tmp:
    binary = Path(tmp) / 'trace'
    subprocess.run(['c++','-std=c++17','-I',root,'-x','c++','-','-o',binary], input=trace_test, text=True, check=True)
    subprocess.run([binary], check=True, timeout=15)
print('PPSSPP v4 shared trace page passed')

# Validate the real call sites, including the previously mislabelled capacity hook.
stick = (root / 'Core/HW/MemoryStick.cpp').read_text()
used, free = stick.split('u64 MemoryStick_FreeSpace(std::string gameID) {')
assert 'CdEvent::usedKiB' in used and 'CdEvent::freeKiB' not in used
assert free.index('std::min(simulatedFreeSpace, realFreeSpace)') < free.index('CdEvent::freeKiB') < free.index('return space;')
utility = (root / 'Core/HLE/sceUtility.cpp').read_text()
assert utility.index('CdEvent::init,') < utility.index('saveDialog->Init(paramAddr)') < utility.index('CdEvent::initResult, (u32)result')
directory = (root / 'Core/FileSystems/DirectoryFileSystem.cpp').read_text()
assert directory.index('hFile.Write(pointer,size)') < directory.index('CdEvent::writeBytes') < directory.index('CdEvent::shortWrite')
host = (root / 'libretro/libretro.cpp').read_text()
assert host.index('__CtrlUpdateButtons(map[i].sceCtrl, 0)') < host.index('CdEvent::confirm')
print('Verified utility entry, direct writes, capacity and controller submission hook placement')
assert directory.index('static bool CdSavedata') < directory.index('CdSavedata(dirname)')
