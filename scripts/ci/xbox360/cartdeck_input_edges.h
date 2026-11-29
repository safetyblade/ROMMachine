// SPDX-License-Identifier: BSD-3-Clause
#pragma once
#include <array>
#include <cstddef>
#include <cstdint>

namespace cartdeck {
// Caller owns the existing AndroidInputDriver mutex. Fixed storage means no
// allocation on touch/physical input; overflow is observable, not silent.
template <std::size_t Capacity = 128>
class InputEdges {
 public:
  static_assert(Capacity > 0);
  struct Edge { int index; bool pressed; };

  bool push(int index, bool pressed) {
    const bool overflow = size_ == Capacity;
    if (overflow) {
      head_ = (head_ + 1) % Capacity;
      --size_;
    }
    edges_[(head_ + size_) % Capacity] = {index, pressed};
    ++size_;
    return overflow;
  }

  bool pop(Edge& edge) {
    if (!size_) return false;
    edge = edges_[head_];
    head_ = (head_ + 1) % Capacity;
    --size_;
    return true;
  }

 private:
  std::array<Edge, Capacity> edges_{};
  std::size_t head_ = 0;
  std::size_t size_ = 0;
};
}  // namespace cartdeck
