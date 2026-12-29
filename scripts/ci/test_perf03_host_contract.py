"""Compile the real patched scheduler, resampler and frame signal on CI, without Android."""
import pathlib
import shutil
import subprocess
import sys
import tempfile

FIXTURE = r'''
#include "fpssync.h"
#include "resamplers/linearresampler.h"
#include "coreframesignal.h"
#include "cartdeck_av_timing.h"
#include <cassert>
#include <cmath>
#include <limits>
#include <stdexcept>
int main() {
    using namespace libretrodroid;
    const auto nan = std::numeric_limits<double>::quiet_NaN();
    assert(cartdeck::validLaunchTiming(59.945, 44100));
    assert(cartdeck::validLaunchTiming(60, 8000));
    assert(!cartdeck::validLaunchTiming(0, 44100));
    assert(!cartdeck::validLaunchTiming(nan, 44100));
    assert(!cartdeck::validLaunchTiming(60, nan));
    assert(!cartdeck::validLaunchTiming(60, 0));
    assert(cartdeck::validDimensions(400, 480));
    assert(!cartdeck::validDimensions(0, 480));
    assert(!cartdeck::validDimensions(400, 0));
    assert(cartdeck::reportedAspect(0.0f) == -1.0f);
    assert(cartdeck::reportedAspect(static_cast<float>(nan)) == -1.0f);
    FPSSync sync(60, 60);
    assert(sync.advanceFrames() == 1);
    sync.wait();
    for (double rate : {50.0, 59.945, 30.0, 20.0, 60.0}) {
        sync.updateContentRate(rate);
        sync.wait();
        assert(sync.advanceFrames() >= 1);
        sync.reset();
        sync.wait(); // sentinel must not be passed to sleep_until
        assert(sync.advanceFrames() >= 1);
        assert(std::isfinite(sync.getTimeStretchFactor()));
    }
    sync.updateContentRate(nan);
    assert(sync.advanceFrames() == 1);
    FPSSync fallback(60, nan);
    assert(fallback.getTimeStretchFactor() == 1.0);
    bool rejected = false;
    try { FPSSync invalid(0, 60); } catch (const std::invalid_argument&) { rejected = true; }
    assert(rejected);
    LinearResampler resampler;
    int16_t out[10] = {99,99,99,99,99,99,99,99,99,99};
    int16_t in[4] = {10,-10,20,-20};
    resampler.resample(nullptr, 0, out + 1, 4);
    assert(out[0] == 99 && out[9] == 99);
    for (int i=1;i<9;++i) assert(out[i] == 0);
    resampler.resample(in, 2, out + 1, 2);
    assert(std::equal(in, in + 4, out + 1) && out[0] == 99 && out[5] == 0);
    int16_t pcm[384], exact[384];
    for (int i=0; i<384; ++i) pcm[i]=static_cast<int16_t>(i*343);
    resampler.resample(pcm, 192, exact, 192);
    assert(std::equal(pcm, pcm + 384, exact));
    resampler.resample(in, 2, out + 1, 4);
    assert(out[0] == 99 && out[9] == 99);
    assert(out[1] == 10 && out[2] == -10);
    assert(out[7] == 20 && out[8] == -20);
    CoreFrameSignal frames;
    frames.record(nullptr, 400, 480);
    frames.record(in, 0, 480);
    assert(frames.count() == 0);
    frames.record(in, 400, 480);
    frames.record(reinterpret_cast<void*>(-1), 400, 480);
    assert(frames.count() == 2);
    frames.reset();
    assert(frames.count() == 0);
}
'''


SHADER_FIXTURE = r'''
#include <cassert>
#include <optional>
#include <stdexcept>
#include <string>
#include <utility>
#include <vector>
namespace {
struct ShaderManager {
    enum class Type { SHADER_DEFAULT, EFFECT };
    struct Config {
        Type type;
        int params;
        bool operator==(const Config& other) const { return type == other.type && params == other.params; }
    };
    struct Pass { std::string vertex, fragment; };
    struct Chain { std::vector<Pass> passes; };
    static Chain getShader(Config config) {
        return config.type == Type::SHADER_DEFAULT ? Chain{{{"plain", "plain"}}}
                                                  : Chain{{{"effect", "good"}, {"effect", "bad"}}};
    }
};
struct ShaderChainEntry {
    unsigned gProgram;
    int gvPositionHandle, gvCoordinateHandle, gTextureHandle, gPreviousPassTextureHandle,
        gTextureSizeHandle, gScreenDensityHandle;
};
struct Renderer {
    std::string shader;
    void setShaders(const ShaderManager::Chain& chain) { shader = chain.passes.front().vertex; }
};
struct Video {
    ShaderManager::Config requestedShaderConfig{ShaderManager::Type::EFFECT, 0};
    std::optional<ShaderManager::Config> loadedShaderType;
    std::vector<ShaderChainEntry> shadersChain;
    Renderer *renderer;
    void updateProgram();
};
std::vector<unsigned> deleted;
unsigned compileAttempts = 0;
bool failPlain = false;

void glDeleteProgram(unsigned program) { deleted.push_back(program); }
int glGetAttribLocation(unsigned, const char*) { return 1; }
int glGetUniformLocation(unsigned, const char*) { return 1; }
unsigned createProgram(const char* vertex, const char* fragment) {
    ++compileAttempts;
    if (std::string(fragment) == "bad" || (failPlain && std::string(vertex) == "plain")) return 0;
    return compileAttempts;
}
#define LOGE(...) ((void)0)
'''

SHADER_ASSERTIONS = r'''
}
int main() {
    Renderer renderer;
    Video video;
    video.renderer = &renderer;
    video.updateProgram();
    assert(renderer.shader == "plain");
    assert(video.shadersChain.size() == 1 && video.shadersChain[0].gProgram == 3);
    assert(deleted == std::vector<unsigned>{1});
    video.updateProgram();
    assert(compileAttempts == 3);
    failPlain = true;
    video.requestedShaderConfig.params = 1;
    bool threw = false;
    try { video.updateProgram(); } catch (const std::runtime_error&) { threw = true; }
    assert(threw && video.shadersChain[0].gProgram == 3);
    assert(deleted == (std::vector<unsigned>{1, 4}));
}
'''

# Extract the actual patched writer and reader: the fake FIFO reproduces Oboe's
# accepted-sample count and zero-fill contract, not Android's physical output.
AUDIO_FIXTURE = r'''
#include "cartdeck_gameplay_gain.h"
#include "trilogy.h"
#include <algorithm>
#include <array>
#include <atomic>
#include <cassert>
#include <cmath>
#include <cstdint>
#include <memory>
#include <vector>
namespace oboe {
struct AudioStream {};
enum class DataCallbackResult { Continue };
}
namespace cartdeck {
int32_t boundedStereoFrames(double requested, uint32_t capacity) {
    return static_cast<int32_t>(std::clamp(requested, 0.0, capacity / 2.0));
}
}
struct Fifo {
    int32_t available = 6;
    int32_t readable = 2;
    int32_t getFullFramesAvailable() const { return readable; }
    uint32_t getBufferCapacityInFrames() const { return 8; }
    int32_t write(const int16_t*, int32_t samples) {
        return std::min(samples, available);
    }
    int32_t readNow(int16_t* dest, int32_t samples) {
        const auto count = std::min(samples, readable);
        std::fill_n(dest, count, 17);
        std::fill_n(dest + count, samples - count, 0);
        return count;
    }
};
struct Resampler {
    void resample(const int16_t* input, int32_t count, int16_t* output, int32_t frames) {
        assert(count == frames);
        std::copy_n(input, count * 2, output);
    }
};
struct Tuner { void tune() {} };
CartdeckGameplayAudioSession gameplayAudio;
struct Audio {
    GameplayPcmGain gameplayGain;
    std::unique_ptr<Fifo> fifoBuffer = std::make_unique<Fifo>();
    std::unique_ptr<int16_t[]> temporaryAudioBuffer = std::make_unique<int16_t[]>(8);
    Resampler resampler;
    std::unique_ptr<Tuner> latencyTuner;
    double baseConversionFactor = 1.0, framesToSubmit = 0.0;
    double inputSampleRate = 48000, contentRefreshRate = 60;
    std::atomic<double> playbackSpeed{1.0}, timingRatio{1.0};
    inline static std::atomic<bool> performanceCountersEnabled{true};
    inline static std::atomic<uint64_t> offeredFrames{0}, acceptedFrames{0},
        underrunFrames{0}, callbackCount{0};
    double computeDynamicBufferConversionFactor(double) { return 1.0; }
    size_t write(const int16_t* data, size_t frames);
    static void resetPerformanceCounters();
    static void setPerformanceCountersEnabled(bool enabled);
    static std::array<uint64_t, 4> performanceCounters();
    void setPlaybackSpeed(double speed);
    void setTimingRatio(double ratio);
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream*, void*, int32_t);
};
struct LibretroDroid {
    Audio* audio;
    bool audioEnabled = true, playAudioBackpressure = false;
    size_t handleAudioCallback(const int16_t*, size_t);
};
'''

AUDIO_ASSERTIONS = r'''
int main() {
    Audio audio;
    Audio::resetPerformanceCounters();
    int16_t samples[12] = {};
    LibretroDroid host{&audio};
    // Existing cores preserve their frontend callback semantics.
    assert(host.handleAudioCallback(samples, 6) == 6);
    host.playAudioBackpressure = true;
    assert(host.handleAudioCallback(samples, 6) == 3);
    audio.fifoBuffer->available = 0;
    assert(host.handleAudioCallback(samples, 6) == 0);
    host.audioEnabled = false;
    assert(host.handleAudioCallback(samples, 6) == 6);
    int16_t output[8] = {};
    audio.onAudioReady(nullptr, output, 4);
    assert(output[0] == 17 && output[1] == 17 && output[2] == 0);
    assert((Audio::performanceCounters() == std::array<uint64_t, 4>{18, 6, 3, 1}));
    Audio::resetPerformanceCounters();
    assert((Audio::performanceCounters() == std::array<uint64_t, 4>{0, 0, 0, 0}));
    // R02: Dolphin's older callback accepts all guest frames and does not
    // update the C07-C05 measurement counters. Preserve bounded I/O.
    Audio::setPerformanceCountersEnabled(false);
    host.playAudioBackpressure = false;
    host.audioEnabled = true;
    audio.fifoBuffer->available = 6;
    assert(host.handleAudioCallback(samples, 6) == 6);
    audio.onAudioReady(nullptr, output, 4);
    assert(output[0] == 17 && output[1] == 17 && output[2] == 0);
    assert((Audio::performanceCounters() == std::array<uint64_t, 4>{0, 0, 0, 0}));
    // Switching back to Play must restore the measured acceptance contract.
    Audio::setPerformanceCountersEnabled(true);
    host.playAudioBackpressure = true;
    assert(host.handleAudioCallback(samples, 6) == 3);
    audio.onAudioReady(nullptr, output, 4);
    assert((Audio::performanceCounters() == std::array<uint64_t, 4>{6, 3, 3, 1}));

    assert(gameplayAudio.command(1, 50, true));
    assert(!gameplayAudio.command(2, 100, false));
    audio.gameplayGain.reset(gameplayAudio.percent());
    audio.onAudioReady(nullptr, output, 4);
    assert(output[0] == 8 && output[1] == 8 && output[2] == 0);
    assert(gameplayAudio.command(1, 0, false));
    int16_t ramp[512];
    std::fill_n(ramp, 512, 12000);
    audio.gameplayGain.apply(ramp, 256, gameplayAudio.percent());
    assert(ramp[0] > 0 && ramp[0] < 6000 && ramp[510] == 0 && ramp[511] == 0);
    assert(gameplayAudio.command(1, -1, false));
    assert(!gameplayAudio.command(1, 100, false));
    assert(!gameplayAudio.command(1, 100, true));
    assert(gameplayAudio.command(2, 100, true));
    assert(!gameplayAudio.command(1, -1, false));
    assert(gameplayAudio.percent() == 100);

    // One partial field formerly escaped, followed by padding. Preserve it until primed.
    audio.gameplayGain.reset(gameplayAudio.percent());
    cartdeck::trilogy.start(true);
    Audio::resetPerformanceCounters();
    audio.onAudioReady(nullptr, output, 4);
    assert(output[0] == 0 && cartdeck::trilogy.holds == 1);
    assert(Audio::performanceCounters()[2] == 0);
    audio.fifoBuffer->readable = 8;
    audio.onAudioReady(nullptr, output, 4);
    assert(!cartdeck::trilogy.priming);
    audio.fifoBuffer->readable = 2;
    audio.onAudioReady(nullptr, output, 4);
    assert(!cartdeck::trilogy.priming && Audio::performanceCounters()[2] == 3);
    output[0] = 0;
    audio.onAudioReady(nullptr, output, 4);
    assert(output[0] == 17 && cartdeck::trilogy.holds == 1 && Audio::performanceCounters()[2] == 6);
    // Identical 48 kHz input bursts, 566 permille synthetic producer. Count
    // withheld real PCM separately from empty producer slots. No new samples.
    for (bool legacy : {true,false}) {
        cartdeck::trilogy.start(true);
        int queued = 0, withheld = 0, produced = 0, played = 0, longest = 0, gap = 0;
        for (int tick=0; tick<11000; ++tick) {
            const int target = tick * 192 * 566 / 1000 / 801 * 801;
            queued += target - produced;
            produced = target;
            if (tick == 100) gap = longest = 0;
            if (cartdeck::trilogy.hold(queued,6400,192,801)) {
                if (queued >= 192) ++withheld;
                longest = std::max(longest,++gap);
                continue;
            }
            const int read = std::min(queued,192);
            queued -= read;
            played += read;
            if (read) gap = 0; else longest = std::max(longest,++gap);
            if (legacy && read < 192) cartdeck::trilogy.priming = true;
        }
        assert(played + queued == produced);
        assert(legacy ? withheld > 100 : withheld < 10);
        assert(legacy ? longest >= 10 : longest <= 3);
        std::printf("566 permille burst fixture legacy=%d held_with_full_callback=%d longest_after_warmup_ms=%d played=%d\n",
                    legacy, withheld, 4 * longest, played);
    }
    for (int request : {192, 1280}) {
        // 60/1.001 Hz, 48 kHz. Sweep initial callback phase for 10 seconds.
        for (int phase = 0; phase < 800; phase += 8) {
            cartdeck::trilogy.start(true);
            int available = 0, fields = 0, played = 0;
            for (int t = phase; t < 480000; t += request) {
                while (fields * 4004 <= t * 5) {
                    ++fields;
                    available = fields * 4004 / 5 - played;
                }
                if (cartdeck::trilogy.hold(available, 6400, request, 801)) continue;
                assert(available >= request);
                available -= request;
                played += request;
            }
            assert(played > 475000);
        }
    }
    cartdeck::trilogy.start(false);
    assert(cartdeck::trilogy.report().empty());
}
'''


def main(source):
    cpp = pathlib.Path(source) / "libretrodroid/src/main/cpp"
    with tempfile.TemporaryDirectory(prefix="cartdeck-perf03-") as tmp:
        work = pathlib.Path(tmp)
        for name in ("trilogy.h", "fpssync.cpp", "fpssync.h", "coreframesignal.h", "cartdeck_av_timing.h", "cartdeck_gameplay_gain.h"):
            shutil.copy2(cpp / name, work / name)
        shutil.copytree(cpp / "resamplers", work / "resamplers")
        (work / "log.h").write_text("#pragma once\n#define LOGI(...) ((void)0)\n")
        (work / "fixture.cpp").write_text(FIXTURE)
        subprocess.run(
            ["c++", "-std=c++17", "-Wall", "-Wextra", "-Werror", "-pthread",
             "fixture.cpp", "fpssync.cpp", "resamplers/linearresampler.cpp", "-o", "fixture"],
            cwd=work, check=True, timeout=120,
        )
        subprocess.run([str(work / "fixture")], check=True, timeout=15)
        video = (cpp / "video.cpp").read_text()
        update_program = video[video.index("void Video::updateProgram()"):video.index("void Video::renderFrame()")]
        (work / "shader-fixture.cpp").write_text(SHADER_FIXTURE + update_program + SHADER_ASSERTIONS)
        subprocess.run(
            ["c++", "-std=c++17", "-Wall", "-Wextra", "-Werror", "shader-fixture.cpp", "-o", "shader-fixture"],
            cwd=work, check=True, timeout=120,
        )
        subprocess.run([str(work / "shader-fixture")], check=True, timeout=15)
        audio = (cpp / "audio.cpp").read_text()
        audio_methods = audio[audio.index("size_t Audio::write("):
                              audio.index("// To prevent audio buffer overruns")]
        host = (cpp / "libretrodroid.cpp").read_text()
        host_callback = host[host.index("size_t LibretroDroid::handleAudioCallback("):
                             host.index("int16_t LibretroDroid::handleSetInputState(")]
        (work / "audio-fixture.cpp").write_text(AUDIO_FIXTURE + audio_methods + host_callback + AUDIO_ASSERTIONS)
        subprocess.run(
            ["c++", "-std=c++17", "-Wall", "-Wextra", "-Wno-unused-parameter", "-Werror", "-pthread",
             "audio-fixture.cpp", "-o", "audio-fixture"],
            cwd=work, check=True, timeout=120,
        )
        subprocess.run([str(work / "audio-fixture")], check=True, timeout=15)
        print("PERF-03 patched scheduler, resampler, frame signal, shader and audio contracts PASS")


if __name__ == "__main__":
    main(sys.argv[1])
