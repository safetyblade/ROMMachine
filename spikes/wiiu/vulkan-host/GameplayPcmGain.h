#pragma once
#include <algorithm>
#include <cstddef>
#include <cstdint>

class GameplayPcmGain {
public:
    void reset(int percent) { gain_ = std::clamp(percent, 0, 100) * stepsPerPercent; }

    void apply(int16_t* stereo, size_t frames, int percent) {
        const int target = std::clamp(percent, 0, 100) * stepsPerPercent;
        if (gain_ == unity && target == unity) return;
        for (size_t frame = 0; frame < frames; ++frame) {
            gain_ += std::clamp(target - gain_, -100, 100);
            *stereo = static_cast<int16_t>(static_cast<int>(*stereo) * gain_ / unity);
            ++stereo;
            *stereo = static_cast<int16_t>(static_cast<int>(*stereo) * gain_ / unity);
            ++stereo;
        }
    }

private:
    // A full-range transition takes at most 256 stereo frames.
    static constexpr int stepsPerPercent = 256;
    static constexpr int unity = stepsPerPercent * 100;
    int gain_ = unity;
};
