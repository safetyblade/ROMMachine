import unittest
from trilogy_interval import interval

# Synthetic schema fixture, never a device measurement.
FIRST = """session: synthetic
cartridgeId: demo
buildRevision: control
createdAtMillis: 30000
selected_core_file_sha256={digest}
FIFO missing stereo frames=50
retro_run_us bins_le_8334_16684_25000_33368_over=1,2,3,4,5, max=999 callback_gap_max_us=50 prime_callbacks=3 fifo_short_callbacks=8 max_consecutive_short=4
ram_readbacks=50 max_us=5 total_ms=1 gpu_loop_wall_ms=20 gpu_loop_thread_cpu_ms=10
guest_speed_permille=1000 dual=1 shader=0 wait=0 skip_efb_ram=0 skip_xfb_ram=0 defer=0 skip_dupe_xfb=0
sync_pipeline_count=0 max_us=0 wbfs_reads=4
""".format(digest="a" * 64)
LAST = FIRST.replace("30000", "300000").replace("1,2,3,4,5,", "4,2,3,4,6,").replace("frames=50", "frames=90")


class Intervals(unittest.TestCase):
    def test_counters_and_peaks(self):
        result = interval(FIRST, LAST)
        self.assertEqual(result["interval"]["run_us_over33368"], 1)
        self.assertEqual(result["interval"]["fifo_missing_frames"], 40)
        self.assertEqual(result["final_snapshot"]["max_consecutive_short"], 4)
        self.assertNotIn("synthetic", str(result))

    def test_incompatible_inputs(self):
        for old, new in (("synthetic", "other"), ("dual=1", "dual=0"), ("300000", "30"),
                         ("frames=90", "frames=1"), ("a" * 64, "unknown"), ("wbfs_reads", "absent")):
            with self.assertRaises(ValueError):
                interval(FIRST, LAST.replace(old, new))
