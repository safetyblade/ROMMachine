#pragma once
#include <array>
#include <chrono>
#include <cstdint>
#include <mutex>
#include <string>

// RetroPad frame snapshots. Retain real short presses until sampled, with a
// bounded lifetime. Never synthesize repeating presses or carry input through
// lifecycle cancellation. All UI/VM access uses the same lock.
class WiiuInputLatch {
public:
    using Clock = std::chrono::steady_clock;
    using Time = Clock::time_point;
    static constexpr unsigned buttons = 16;
    static constexpr auto lifetime = std::chrono::milliseconds(250);

    void button(unsigned id, bool down, Time now = Clock::now()) {
        if (id >= buttons) return;
        std::lock_guard<std::mutex> lock(mutex_);
        const uint16_t bit = uint16_t(1u << id);
        if (down && !(held_ & bit)) {
            held_ |= bit;
            pending_[id] = now + lifetime;
            ++downs_;
        } else if (!down && (held_ & bit)) {
            held_ &= uint16_t(~bit);
            ++ups_;
        }
    }
    void beginFrame(Time now = Clock::now()) {
        std::lock_guard<std::mutex> lock(mutex_);
        // Preserve an unqueried pulse only until its original expiry.
        for (unsigned id = 0; id < buttons; ++id) {
            const uint16_t bit = uint16_t(1u << id);
            if (!(observed_ & bit) && frame_pending_[id] > pending_[id])
                pending_[id] = frame_pending_[id];
            frame_pending_[id] = pending_[id] > now ? pending_[id] : Time{};
            pending_[id] = Time{};
        }
        observed_ = 0;
        snapshot_ = held_;
        for (unsigned id = 0; id < buttons; ++id)
            if (frame_pending_[id] > now) snapshot_ |= uint16_t(1u << id);
    }
    uint16_t read(unsigned id, bool mask = false) {
        if (!mask && id >= buttons) return 0;
        std::lock_guard<std::mutex> lock(mutex_);
        ++queries_;
        const uint16_t result = mask ? snapshot_ : uint16_t(snapshot_ & (1u << id));
        const uint16_t newly_observed = uint16_t(result & ~observed_);
        if (newly_observed) ++positive_queries_;
        observed_ |= result;
        return mask ? result : uint16_t(result != 0);
    }
    void poll() {
        std::lock_guard<std::mutex> lock(mutex_);
        ++polls_;
    }
    void clear() {
        std::lock_guard<std::mutex> lock(mutex_);
        held_ = snapshot_ = observed_ = 0;
        pending_.fill(Time{});
        frame_pending_.fill(Time{});
        ++resets_;
    }
    std::string report() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return "\ninput_schema=1 input_host_downs=" + std::to_string(downs_) +
            " input_host_ups=" + std::to_string(ups_) +
            " input_core_polls=" + std::to_string(polls_) +
            " input_core_queries=" + std::to_string(queries_) +
            " input_positive_query_groups=" + std::to_string(positive_queries_) +
            " input_resets=" + std::to_string(resets_) +
            " input_guest_acceptance=UNVERIFIED";
    }
private:
    mutable std::mutex mutex_;
    uint16_t held_ = 0, snapshot_ = 0, observed_ = 0;
    std::array<Time, buttons> pending_{}, frame_pending_{};
    uint64_t downs_ = 0, ups_ = 0, polls_ = 0, queries_ = 0, positive_queries_ = 0, resets_ = 0;
};
