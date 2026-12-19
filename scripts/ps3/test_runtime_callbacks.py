"""Host regression for the production libretro callback, independent of Android/Vulkan."""
import pathlib
import subprocess
import tempfile
import unittest


class Ps3CallbacksTest(unittest.TestCase):
    def test_only_successful_hardware_presentations_count(self):
        root = pathlib.Path(__file__).resolve().parents[2]
        source = (root / 'native/ps3/libretro/WiiuLibretroRunner.cpp').read_text()
        callback = source[source.index("void video("):source.index("size_t audioBatch(")]
        # The test presenter can accept a submission without presenting it,
        # e.g. while recreating an out-of-date swapchain.
        harness = r"""
#include <atomic>
#include <cassert>
#include <cstdint>
#include <string>
#define RETRO_HW_FRAME_BUFFER_VALID ((void*)-1)
namespace WiiuMetrics { uint64_t nowUs() { static uint64_t time = 0; return ++time; } }
std::atomic<bool> stop_requested{false};
std::atomic<unsigned> hardware_frames{0}, repeat_frames{0}, frame_count{0}, image_width{0}, image_height{0};
std::atomic<uint64_t> first_present_us{0}, last_present_us{0};
struct Presenter {
    unsigned count = 0;
    bool visible = true, failed = false;
    unsigned presentedFrames() { return count; }
    bool present(unsigned, unsigned, std::string*) {
        if (failed) return false;
        if (visible) ++count;
        return true;
    }
};
struct Session { Presenter presenter; std::string error; } session, *active = &session;
""" + callback + r"""
int main() {
    video(nullptr, 0, 0, 0);
    assert(repeat_frames == 1 && !frame_count && !first_present_us);
    video(RETRO_HW_FRAME_BUFFER_VALID, 1280, 720, 0);
    assert(image_width == 1280 && image_height == 720 && first_present_us == 1);
    video(nullptr, 1280, 720, 0);
    assert(frame_count == 1 && repeat_frames == 2 && last_present_us == 1);
    session.presenter.visible = false;
    video(RETRO_HW_FRAME_BUFFER_VALID, 1280, 720, 0);
    assert(hardware_frames == 2 && frame_count == 1 && !stop_requested);
    session.presenter.visible = true;
    video(RETRO_HW_FRAME_BUFFER_VALID, 1280, 720, 0);
    assert(frame_count == 2 && first_present_us == 1 && last_present_us == 2);
    session.presenter.failed = true;
    video(RETRO_HW_FRAME_BUFFER_VALID, 1280, 720, 0);
    assert(stop_requested && frame_count == 2);
    stop_requested = false;
    int unexpected = 0;
    video(&unexpected, 1, 1, 0);
    assert(stop_requested && session.error == "PS3_UNEXPECTED_SOFTWARE_IMAGE" && frame_count == 2);
}
"""
        with tempfile.TemporaryDirectory() as directory:
            binary = pathlib.Path(directory) / "callback"
            subprocess.run(["c++", "-std=c++17", "-Wall", "-Wextra", "-x", "c++", "-", "-o", str(binary)],
                           input=harness, text=True, check=True)
            subprocess.run([str(binary)], check=True)


if __name__ == '__main__':
    unittest.main()
