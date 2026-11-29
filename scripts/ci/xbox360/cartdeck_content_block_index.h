// SPDX-License-Identifier: BSD-3-Clause
#pragma once
#include <algorithm>
#include <cstddef>
#include <limits>
#include <vector>

namespace cartdeck {
// Immutable sparse index over the logical block list of a read-only package.
// One checkpoint per 64 records avoids per-read linear scans without storing
// another full block map or altering the original package.
class ContentBlockIndex {
 public:
  static constexpr size_t stride = 64;
  struct Start { size_t index; size_t offset; };

  template <typename Records>
  explicit ContentBlockIndex(const Records& records) {
    size_t offset = 0;
    for (size_t i = 0; i < records.size(); ++i) {
      if (i % stride == 0) checkpoints_.push_back(offset);
      if (records[i].length > std::numeric_limits<size_t>::max() - offset) {
        valid_ = false;
        return;
      }
      offset += records[i].length;
    }
  }

  bool valid() const { return valid_; }

  Start find(size_t offset) const {
    if (checkpoints_.empty()) return {0, 0};
    const auto after = std::upper_bound(checkpoints_.begin(), checkpoints_.end(), offset);
    if (after == checkpoints_.begin()) return {0, 0};
    const auto slot = static_cast<size_t>(after - checkpoints_.begin() - 1);
    return {slot * stride, checkpoints_[slot]};
  }

 private:
  std::vector<size_t> checkpoints_;
  bool valid_ = true;
};
}  // namespace cartdeck
