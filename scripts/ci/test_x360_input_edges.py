"""Portable FIFO fixture and exact-source transform checks for BR-007."""
import pathlib
import subprocess
import tempfile
import unittest
import sys

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE / 'xbox360'))
from repair_input_edges import replace_once, transform_header


class InputEdgesTest(unittest.TestCase):
    def test_fails_closed(self):
        for source in ('missing', 'anchor anchor'):
            with self.assertRaises(ValueError):
                replace_once(source, 'anchor', 'replacement')
        with self.assertRaises(ValueError):
            transform_header('#include <mutex>')

    def test_fifo_quick_start_interleaving_overflow(self):
        source = r'''
#include "cartdeck_input_edges.h"
#include <cassert>
int main() {
    cartdeck::InputEdges<4> q;
    cartdeck::InputEdges<4>::Edge e{};
    assert(!q.pop(e));
    // Start down/up both precede the first guest poll.
    assert(!q.push(9, true));
    assert(!q.push(9, false));
    assert(!q.push(4, true));
    assert(!q.push(4, false));
    assert(q.pop(e) && e.index == 9 && e.pressed);
    assert(q.pop(e) && e.index == 9 && !e.pressed);
    assert(q.pop(e) && e.index == 4 && e.pressed);
    assert(q.pop(e) && e.index == 4 && !e.pressed);
    assert(!q.pop(e));
    // Ring wrap, bounded overflow, and FIFO order of retained events.
    for (int i = 0; i < 4; ++i) assert(!q.push(i, true));
    assert(q.push(9, false));
    for (int i = 1; i < 4; ++i) assert(q.pop(e) && e.index == i && e.pressed);
    assert(q.pop(e) && e.index == 9 && !e.pressed);
    assert(!q.pop(e));
}
'''
        with tempfile.TemporaryDirectory() as d:
            src = pathlib.Path(d) / 'fixture.cpp'
            exe = pathlib.Path(d) / 'fixture'
            src.write_text(source)
            subprocess.run(['c++', '-std=c++17', '-Wall', '-Wextra', '-Werror',
                            '-I', str(HERE / 'xbox360'), str(src), '-o', str(exe)], check=True)
            subprocess.run([str(exe)], check=True, timeout=10)


class RuntimeRemainderTest(unittest.TestCase):
    def test_exact_transforms_and_drift(self):
        from repair_remaining_runtime import (
            repair_context_header, repair_decoder, repair_scheduler, report_mask,
        )
        header = "  // Worker, after the decoded context data has been written back."
        self.assertIn("ConsumeKick();", repair_context_header(header))
        self.assertIn("std::lock_guard<xe_mutex> lock(lock_);", repair_context_header(header))
        decoder = """      if (!worked && contexts_[n]->is_enabled() &&
          !contexts_[n]->is_allocated()) {
        // Consume a kick on an unallocated context so its kicker is released.
        contexts_[n]->set_is_enabled(false);
        worked = true;
      }
        if (context.Work()) {
          context.CompleteConsumedKick();
        }"""
        fixed = repair_decoder(decoder)
        self.assertIn("worked = contexts_[n]->ConsumeUnallocatedKick()", fixed)
        self.assertIn("context.Work() || context.ConsumeUnallocatedKick()", fixed)
        self.assertNotIn("set_is_enabled(false)", fixed)
        self.assertEqual(repair_scheduler("if (loop_count > cvars::gpu_stall_spin_iterations)"),
                         "if (loop_count >= cvars::gpu_stall_spin_iterations)")
        self.assertIn("note_arcade_mask", report_mask('#include "xenia/base/logging.h"\n'
                     '*mask_ptr = static_cast<uint32_t>(cvars::license_mask);'))
        for fn in (repair_context_header, repair_decoder, repair_scheduler, report_mask):
            with self.assertRaises(ValueError):
                fn("unexpected source")

    def test_primitive_callback_transform_preserves_exact_dispatch(self):
        from repair_remaining_runtime import repair_primitive_callbacks
        sig = "std::function<uint32_t(uint32_t)> single_primitive_guest_to_host_count"
        source = sig + "\n" + sig + "\n"
        source += "std::function<uint32_t(uint32_t)> host_index_count_getter;\n"
        for name in ("TriangleFanList", "LineLoopStrip", "QuadListTriangleList", "TriangleStripList"):
            source += "host_index_count_getter = Get" + name + "IndexCount;\n"
        transformed = repair_primitive_callbacks(source, True)
        self.assertNotIn("std::function", transformed)
        self.assertIn("uint32_t (*host_index_count_getter)(uint32_t);", transformed)
        self.assertIn("host_index_count_getter = GetTriangleStripListIndexCount;", transformed)
        with self.assertRaises(ValueError):
            repair_primitive_callbacks(sig, False)

    def test_sparse_block_lookup_and_actual_mask_report(self):
        source = r'''
#include "cartdeck_content_block_index.h"
#include "cartdeck_progress.h"
#include <cassert>
#include <cstring>
#include <vector>
struct Record { size_t length; };
int main() {
    std::vector<Record> blocks;
    size_t total = 0;
    for (size_t i = 0; i < 1500; ++i) {
        const size_t len = (i % 9) ? (i % 37) + 1 : 0;
        blocks.push_back({len});
        total += len;
    }
    const cartdeck::ContentBlockIndex index(blocks);
    assert(index.valid());
    size_t expected = 0, start = 0;
    for (size_t off = 0; off < total; ++off) {
        while (start + blocks[expected].length <= off) {
            start += blocks[expected++].length;
        }
        auto actual = index.find(off);
        assert(actual.index <= expected);
        assert(expected - actual.index < index.stride);
        while (actual.offset + blocks[actual.index].length <= off) {
            actual.offset += blocks[actual.index++].length;
        }
        assert(actual.index == expected && actual.offset == start);
    }
    assert(!cartdeck::ContentBlockIndex(
        std::vector<Record>{{std::numeric_limits<size_t>::max()}, {1}}).valid());
    char report[16384]{};
    cartdeck::report(report, sizeof(report));
    assert(std::strstr(report, "mask_observed=NO"));
    cartdeck::note_arcade_mask(1);
    cartdeck::report(report, sizeof(report));
    assert(std::strstr(report, "arcade_mask_queries=1 arcade_last_returned_mask=1 mask_observed=YES"));
}
'''
        with tempfile.TemporaryDirectory() as d:
            src = pathlib.Path(d) / 'runtime.cpp'
            exe = pathlib.Path(d) / 'runtime'
            src.write_text(source)
            subprocess.run(['c++', '-std=c++17', '-Wall', '-Wextra', '-Werror',
                            '-I', str(HERE / 'xbox360'), str(src), '-o', str(exe)], check=True)
            subprocess.run([str(exe)], check=True, timeout=10)


if __name__ == '__main__':
    unittest.main()
