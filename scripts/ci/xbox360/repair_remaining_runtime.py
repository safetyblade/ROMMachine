"""Pinned Xenia S6b corrections: guest kick completion and bounded scheduler diagnostics."""
from pathlib import Path
import shutil


def replace_once(text, old, new):
    if text.count(old) != 1:
        raise ValueError("Pinned runtime anchor drift: " + old[:100])
    return text.replace(old, new)


def repair_context_header(text):
    return replace_once(text, "  // Worker, after the decoded context data has been written back.",
                        """  // Invalid/unallocated kicks still need their own completion sequence.
  // Keep the arm test and consumption under the same lock as Work().
  bool ConsumeUnallocatedKick() {
    // Avoid taking hundreds of inactive context locks on every scan.
    if (!is_enabled() || is_allocated()) return false;
    std::lock_guard<xe_mutex> lock(lock_);
    if (!is_enabled() || is_allocated()) return false;
    ConsumeKick();
    return true;
  }

  // Worker, after the decoded context data has been written back.""")


def repair_decoder(text):
    text = replace_once(text, """      if (!worked && contexts_[n]->is_enabled() &&
          !contexts_[n]->is_allocated()) {
        // Consume a kick on an unallocated context so its kicker is released.
        contexts_[n]->set_is_enabled(false);
        worked = true;
      }""", """      if (!worked) {
        worked = contexts_[n]->ConsumeUnallocatedKick();
      }""")
    return replace_once(text, """        if (context.Work()) {
          context.CompleteConsumedKick();
        }""", """        if (context.Work() || context.ConsumeUnallocatedKick()) {
          context.CompleteConsumedKick();
        }""")


def repair_scheduler(text):
    # The documented zero-spin mode actually yielded once: loop_count starts
    # at zero. Preserve the existing event, timeout and default spin count.
    return replace_once(text, "if (loop_count > cvars::gpu_stall_spin_iterations)",
                        "if (loop_count >= cvars::gpu_stall_spin_iterations)")


def report_mask(text):
    text = replace_once(text, '#include "xenia/base/logging.h"',
                        '#include "xenia/base/logging.h"\n#include "cartdeck_progress.h"')
    return replace_once(text, "*mask_ptr = static_cast<uint32_t>(cvars::license_mask);",
                        "*mask_ptr = static_cast<uint32_t>(cvars::license_mask);\n"
                        "      cartdeck::note_arcade_mask(static_cast<uint32_t>(cvars::license_mask));")


def repair_container_header(text):
    text = replace_once(text, '#include "xenia/vfs/file.h"',
                        '#include "xenia/vfs/file.h"\n#include "cartdeck_content_block_index.h"')
    return replace_once(text, "  XContentContainerEntry* entry_;",
                        "  XContentContainerEntry* entry_;\n  const cartdeck::ContentBlockIndex block_index_;")


def repair_container_file(text):
    text = replace_once(text, ": File(file_access, entry), entry_(entry) {}",
                        ": File(file_access, entry), entry_(entry), block_index_(entry->block_list()) {}")
    text = replace_once(text, """  if (byte_offset >= entry_->size()) {
    return X_STATUS_END_OF_FILE;
  }

  size_t src_offset = 0;""", """  *out_bytes_read = 0;
  if (!block_index_.valid() || byte_offset >= entry_->size()) {
    return X_STATUS_END_OF_FILE;
  }
  if (buffer.empty()) return X_STATUS_SUCCESS;

  const auto start = block_index_.find(byte_offset);
  size_t src_offset = start.offset;""")
    text = replace_once(text, """  *out_bytes_read = 0;
  for (size_t i = 0; i < entry_->block_list().size(); i++) {""",
                        """  for (size_t i = start.index; i < entry_->block_list().size(); i++) {""")
    return replace_once(text, """    *out_bytes_read += num_read;
    p += num_read;""", """    // Never advance to the next logical block after a short physical read.
    // That would silently concatenate unrelated bytes and hide a truncated package.
    *out_bytes_read += num_read;
    if (num_read != read_length) {
      return *out_bytes_read ? X_STATUS_SUCCESS : X_STATUS_END_OF_FILE;
    }
    p += num_read;""")


def repair_primitive_callbacks(text, implementation):
    # Every assignment in the pinned switch is a static constexpr function
    # with this exact signature. Avoid type-erased callback copies in the
    # primitive conversion path; no change to topology, counts or cache keys.
    old = "std::function<uint32_t(uint32_t)> single_primitive_guest_to_host_count"
    new = "uint32_t (*single_primitive_guest_to_host_count)(uint32_t)"
    if text.count(old) != 2:
        raise ValueError("Pinned primitive callback anchors drifted")
    text = text.replace(old, new)
    if implementation:
        for name in ("TriangleFanList", "LineLoopStrip", "QuadListTriangleList", "TriangleStripList"):
            if text.count("host_index_count_getter = Get" + name + "IndexCount;") != 1:
                raise ValueError("Pinned primitive dispatch drifted: " + name)
        text = replace_once(text, "std::function<uint32_t(uint32_t)> host_index_count_getter;",
                            "uint32_t (*host_index_count_getter)(uint32_t);")
    return text


def apply(cpp, support):
    cpp = Path(cpp)
    root = cpp / "xenia/src/xenia"
    transforms = {
        root / "apu/xma_context.h": repair_context_header,
        root / "apu/xma_decoder.cc": repair_decoder,
        root / "gpu/command_processor.cc": repair_scheduler,
        root / "kernel/xam/xam_content.cc": report_mask,
        root / "vfs/devices/xcontent_container_file.h": repair_container_header,
        root / "vfs/devices/xcontent_container_file.cc": repair_container_file,
        root / "gpu/primitive_processor.h": lambda text: repair_primitive_callbacks(text, False),
        root / "gpu/primitive_processor.cc": lambda text: repair_primitive_callbacks(text, True),
    }
    changes = {p: fn(p.read_text()) for p, fn in transforms.items()}
    shutil.copyfile(Path(support) / 'cartdeck_content_block_index.h', cpp / 'cartdeck_content_block_index.h')
    for path, result in changes.items():
        path.write_text(result)
    cmake = cpp / "CMakeLists.txt"
    cmake.write_text(cmake.read_text() + '\ntarget_include_directories(xenia-kernel PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}")\n' +
                     'target_include_directories(xenia-vfs PUBLIC "${CMAKE_CURRENT_SOURCE_DIR}")\n')
