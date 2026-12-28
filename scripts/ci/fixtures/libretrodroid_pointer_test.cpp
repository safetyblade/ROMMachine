#include <vector>
#include <cassert>
#include <cmath>
#include <cstdio>
#include <limits>
#include "videolayout.h"
#include "cartdeck_presentation.h"

using libretrodroid::Rect;
using libretrodroid::VideoLayout;

static void near(float actual, float expected) {
    assert(std::isfinite(actual));
    assert(std::fabs(actual - expected) < 0.00002f);
}

// A game's logical point projected through the real renderer's vertices.
// Inverse input mapping must round-trip it, regardless of rotation or letterbox.
static std::pair<float, float> project(VideoLayout& layout, bool bottomLeft, float x, float y) {
    const auto& v = layout.getForegroundVertices();
    const size_t o = bottomLeft ? 2 : 0;
    const size_t r = bottomLeft ? 10 : 4;
    const size_t d = bottomLeft ? 0 : 2;
    return {v[o] + x * (v[r] - v[o]) + y * (v[d] - v[o]),
            -(v[o + 1] + x * (v[r + 1] - v[o + 1]) + y * (v[d + 1] - v[o + 1]))};
}

int main() {
    auto& policy = cartdeck::presentation;
    policy.start(true);
    std::vector<unsigned char> ram(0x4ed864);
    assert(std::string(policy.xdWord(ram.data(), ram.size())) == "unavailable");
    std::memcpy(ram.data(), "GXXE01", 6);
    assert(std::string(policy.xdWord(ram.data(), ram.size())) == "absent");
    std::memcpy(ram.data() + 0x4ed860, "\x3f\xc9\x62\xf9", 4);
    assert(std::string(policy.xdWord(ram.data(), ram.size())) == "present");
    assert(std::string(policy.xdWord(ram.data(), 8)) == "unavailable");
    policy.option("dolphin_aspect_ratio", "2");
    for (int scale : {1, 2, 3}) {
        VideoLayout layout(true, 0, Rect(0, 0, 1, 1), V_ALIGN_CENTER);
        layout.updateScreenSize(2340, 1080);
        policy.frameW = 640 * scale;
        policy.frameH = 528 * scale;
        for (float aspect : {4.f/3, 16.f/9, 4.f/3}) {
            layout.updateAspectRatio(policy.resolve(aspect));
            assert(policy.fitW == 1440 && policy.fitH == 1080);
            auto xy = layout.getRelativePosition(0.f, 0.f);
            near(xy.first, .5f);
            near(xy.second, .5f);
            assert(layout.getRelativePosition(.9f, 0.f).first < 0.f);
        }
        std::puts(policy.snapshot().c_str());
    }
    policy.option("dolphin_aspect_ratio", "1");
    near(policy.resolve(4.f/3), 16.f/9);
    policy.option("dolphin_aspect_ratio", "0");
    near(policy.resolve(1.42f), 1.42f);
    policy.start(false);
    policy.option("dolphin_aspect_ratio", "2");
    near(policy.resolve(16.f/9), 16.f/9);
    // Flycast GLES targets can change mid-session without changing the physical aperture.
    for (bool landscape : {false, true}) {
        const int width = landscape ? 2340 : 1080;
        const int height = landscape ? 1080 : 2340;
        VideoLayout dc(true, 0, Rect(0, 0, 1, 1), V_ALIGN_CENTER);
        dc.updateScreenSize(width, height);
        for (float ratio : {4.f/3, 16.f/9, 4.f/3}) {
            for (int h : {480, 600, 720, 960, 1080, 1440, 480}) {
                policy.frameW = std::lround(h * ratio);
                policy.frameH = h;
                dc.updateAspectRatio(policy.resolve(ratio));
                auto tl = project(dc, true, 0, 0);
                auto br = project(dc, true, 1, 1);
                const auto w = std::lround(std::fabs(tl.first - br.first) * width / 2);
                const auto vh = std::lround(std::fabs(tl.second - br.second) * height / 2);
                assert(w == (landscape ? std::lround(height * ratio) : width));
                assert(vh == (landscape ? height : std::lround(width / ratio)));
                if (h == 1440) std::printf("DC %dx%d aspect %.4f quad %ldx%ld\n", width, height, ratio, w, vh);
                auto p = project(dc, true, .75f, .25f);
                auto xy = dc.getRelativePosition(p.first, p.second);
                near(xy.first, .75f);
                near(xy.second, .25f);
            }
        }
    }
    constexpr float pi = 3.14159265358979323846f;
    for (bool bottomLeft : {false, true}) {
        for (float angle : {0.0f, pi / 2, pi, 3 * pi / 2, pi / 4, -pi / 6}) {
            for (unsigned alignment : {V_ALIGN_CENTER, V_ALIGN_TOP, V_ALIGN_BOTTOM}) {
                VideoLayout layout(bottomLeft, angle, Rect(0.15f, 0.2f, 0.65f, 0.55f), alignment);
                layout.updateScreenSize(1920, 1080);
                layout.updateAspectRatio(4.0f / 3.0f);
                for (float x : {0.0f, 0.1f, 0.5f, 0.9f, 1.0f}) {
                    for (float y : {0.0f, 0.2f, 0.5f, 0.8f, 1.0f}) {
                        const auto point = project(layout, bottomLeft, x, y);
                        const auto result = layout.getRelativePosition(point.first, point.second);
                        near(result.first, x);
                        near(result.second, y);
                    }
                }
                // These points lie outside the game even if a rotated bounding
                // box would still contain them. Hardware shell touches stay out.
                for (const auto& logical : {std::pair<float, float>{-0.05f, 0.5f},
                                           {1.05f, 0.5f}, {0.5f, -0.05f}, {0.5f, 1.05f}}) {
                    const auto point = project(layout, bottomLeft, logical.first, logical.second);
                    const auto result = layout.getRelativePosition(point.first, point.second);
                    assert(result.first < 0 && result.second < 0);
                }
                auto invalid = layout.getRelativePosition(std::numeric_limits<float>::quiet_NaN(), 0);
                assert(invalid.first < 0 && invalid.second < 0);
            }
        }
    }
    VideoLayout uninitialised(false, 0, Rect(0, 0, 1, 1), V_ALIGN_CENTER);
    assert(uninitialised.getRelativePosition(0, 0).first < 0);
    std::puts("LibretroDroid rotated viewport pointer contract: PASS");
}
