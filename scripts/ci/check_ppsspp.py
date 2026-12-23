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
