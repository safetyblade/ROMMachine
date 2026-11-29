"""Pinned Xenia S6b corrections: guest kick completion and bounded scheduler diagnostics."""
from pathlib import Path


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


def apply(cpp):
    cpp = Path(cpp)
    root = cpp / "xenia/src/xenia"
    transforms = {
        root / "apu/xma_context.h": repair_context_header,
        root / "apu/xma_decoder.cc": repair_decoder,
        root / "gpu/command_processor.cc": repair_scheduler,
        root / "kernel/xam/xam_content.cc": report_mask,
    }
    changes = {p: fn(p.read_text()) for p, fn in transforms.items()}
    for path, result in changes.items():
        path.write_text(result)
    cmake = cpp / "CMakeLists.txt"
    cmake.write_text(cmake.read_text() + '\ntarget_include_directories(xenia-kernel PRIVATE "${CMAKE_CURRENT_SOURCE_DIR}")\n')
