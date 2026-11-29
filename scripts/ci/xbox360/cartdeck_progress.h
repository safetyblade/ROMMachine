// SPDX-License-Identifier: BSD-3-Clause
#pragma once
#include <atomic>
#include <cstdio>
#include <cstring>
#include "cartdeck_performance.h"
namespace cartdeck {
inline std::atomic<unsigned> stages{0}, error{0};
inline std::atomic<bool> exited{false};
inline std::atomic<unsigned> gpu_vendor{0}, gpu_device{0}, gpu_driver{0}, vulkan_api{0};
inline std::atomic<int> device_result{0}, present_result{0};
inline std::atomic<const char*> missing_capability{"NONE_RECORDED"};
inline std::atomic<unsigned long long> jit_blocks{0}, guest_swaps{0}, host_presents{0};
// Lifetime counters: host transitions, API delivery and held-state observation.
// These do not prove that the guest title accepted the event.
inline std::atomic<unsigned long long> start_host_down{0}, start_host_up{0};
inline std::atomic<unsigned long long> start_guest_down{0}, start_guest_up{0};
inline std::atomic<unsigned long long> start_state_observed{0}, input_edge_overflow{0};
inline std::atomic<unsigned> arcade_mask_queries{0}, arcade_last_mask{0};
inline void note_arcade_mask(unsigned mask) {
  arcade_last_mask.store(mask, std::memory_order_relaxed);
  arcade_mask_queries.fetch_add(1, std::memory_order_release);
}
enum Stage { HOST_INIT=1, GPU_READY=2, CONTENT_OPENED=4, GUEST_BOOT=8, AUDIO_INPUT_READY=16 };
inline void mark(Stage stage) { stages.fetch_or(stage); }
inline void fail(unsigned code) { error.store(code ? code : 1); }
inline void report(char* out, size_t size) {
  const unsigned flags = stages.load();
  const char* last = (flags & GUEST_BOOT) ? "GUEST_BOOT" :
      (flags & GPU_READY) ? "GPU_READY" : (flags & HOST_INIT) ? "HOST_INIT" : "ENGINE_LOADED";
  snprintf(out,size,"last_verified_stage=%s stages=0x%x native_error=0x%x jit_blocks=%llu guest_swaps=%llu host_presents=%llu "
    "gpu_vendor=0x%x gpu_device=0x%x gpu_driver=0x%x vulkan_api=0x%x missing_capability=%s "
    "device_VkResult=%d present_VkResult=%d shutdown_complete=%d "
    "guest_image=UNVERIFIED submitted_frame=UNVERIFIED accepted_present=UNVERIFIED gameplay=UNVERIFIED driver=SYSTEM",
    last,flags,error.load(),jit_blocks.load(),guest_swaps.load(),host_presents.load(),
    gpu_vendor.load(),gpu_device.load(),gpu_driver.load(),vulkan_api.load(),missing_capability.load(),
    device_result.load(),present_result.load(),int(exited.load()));
  const size_t used = std::strlen(out);
  if (used < size) {
    snprintf(out + used, size - used,
      "\ninput_schema=1 start_host_down=%llu start_host_up=%llu start_guest_down=%llu start_guest_up=%llu "
      "start_state_observed=%llu input_edge_overflow=%llu",
      start_host_down.load(std::memory_order_relaxed), start_host_up.load(std::memory_order_relaxed),
      start_guest_down.load(std::memory_order_relaxed), start_guest_up.load(std::memory_order_relaxed),
      start_state_observed.load(std::memory_order_relaxed), input_edge_overflow.load(std::memory_order_relaxed));
  }
  const size_t license_used = std::strlen(out);
  if (license_used < size) {
    const auto queries = arcade_mask_queries.load(std::memory_order_acquire);
    snprintf(out + license_used, size - license_used,
      "\narcade_mask_queries=%u arcade_last_returned_mask=%u mask_observed=%s",
      queries, arcade_last_mask.load(std::memory_order_relaxed), queries ? "YES" : "NO");
  }
  perf::append(out, size);
}
}
