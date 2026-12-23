#include "WiiuInputLatch.h"
#include <cassert>
#include <cstring>

int main() {
    using namespace std::chrono_literals;
    WiiuInputLatch pad;
    auto t = WiiuInputLatch::Time{} + 1s;
    // Concurrent players must be independently readable and releasable.
    std::array<WiiuInputLatch, 4> pads;
    for (unsigned i=0;i<4;i++) pads[i].button(i,true,t);
    for (auto& p : pads) p.beginFrame(t);
    pads[0].clear();
    assert(!pads[0].read(0,true));
    for (unsigned i=1;i<4;i++) assert(pads[i].read(0,true)==(1u<<i));
    WiiuInputLatch first, second;
    first.button(0, true, t);
    second.button(1, true, t);
    first.beginFrame(t);
    second.beginFrame(t);
    assert(first.read(0, true) == 1);
    assert(second.read(0, true) == 2);
    first.clear();
    assert(second.read(1) == 1);
    second.clear();
    assert(second.read(0, true) == 0);
    // A real short tap between two frames is not lost.
    pad.button(8, true, t);
    pad.button(8, false, t + 1ms);
    pad.beginFrame(t + 20ms);
    assert(pad.read(8) == 1);
    assert(pad.read(8) == 1); // stable across repeated reads within the frame
    assert(pad.read(0, true) == (1u << 8));
    pad.beginFrame(t + 40ms);
    assert(pad.read(8) == 0);
    // Retain an unqueried short pulse across frames, but expire it.
    pad.button(0, true, t + 50ms);
    pad.button(0, false, t + 51ms);
    pad.beginFrame(t + 70ms);
    pad.read(1);
    pad.beginFrame(t + 90ms);
    assert(pad.read(0) == 1);
    pad.beginFrame(t + 110ms);
    assert(pad.read(0) == 0);
    pad.button(1, true, t + 120ms);
    pad.button(1, false, t + 121ms);
    pad.beginFrame(t + 400ms);
    assert(pad.read(1) == 0);
    // Continuous hold, repeated host snapshots, release.
    pad.button(15, true, t + 410ms);
    pad.button(15, true, t + 411ms);
    pad.beginFrame(t + 420ms);
    assert(pad.read(0, true) == 0x8000);
    pad.beginFrame(t + 700ms);
    assert(pad.read(15) == 1);
    pad.button(15, false, t + 701ms);
    pad.beginFrame(t + 720ms);
    assert(pad.read(15) == 0);
    // Cancellation while held and while a short pulse is pending.
    pad.button(2, true, t + 730ms);
    pad.button(3, true, t + 731ms);
    pad.button(3, false, t + 732ms);
    pad.clear();
    pad.beginFrame(t + 740ms);
    assert(pad.read(0, true) == 0);
    pad.poll();
    auto report = pad.report();
    assert(report.find("input_host_downs=6") != std::string::npos);
    assert(report.find("input_host_ups=5") != std::string::npos);
    assert(report.find("input_core_polls=1") != std::string::npos);
    assert(report.find("input_guest_acceptance=UNVERIFIED") != std::string::npos);
}
