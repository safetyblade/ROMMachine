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


if __name__ == '__main__':
    unittest.main()
