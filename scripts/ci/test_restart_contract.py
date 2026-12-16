"""Per-engine dispatch regression. This checks source wiring only, not native reset behavior."""
from pathlib import Path
import unittest

from perf03_inventory import LEGACY, MODERN, NATIVE


SRC = Path(__file__).resolve().parents[2] / "lemuroid-app/src"
HOSTS = {
    "armsx2": "Armsx2RuntimeProbeActivity",
    "hakux": "NativeCoreActivity",
    "cemu": "WiiuVulkanRuntimeProbeActivity",
    "xenia": "Xbox360Activity",
    "armsx3": "Ps3RuntimeActivity",
    "rpcs3-libretro": "Ps3RuntimeActivity",
    "vita3k": "VitaRuntimeGateActivity",
}


def source(name):
    return next(SRC.rglob(name + ".kt")).read_text()


class RestartContract(unittest.TestCase):
    def test_inventory_has_explicit_restart_path(self):
        self.assertEqual(set(HOSTS), set(NATIVE))
        core = next(SRC.parents[1].rglob("CoreID.kt")).read_text()
        for engine in [*LEGACY, *MODERN]:
            with self.subTest(engine=engine):
                self.assertIn(f"lib{engine}_libretro_android.so", core)
                self.assertIn("GameMenuContract.RESULT_RESET", source("GameMenuHomeScreen"))
                self.assertIn("baseGameScreenViewModel.reset()", source("BaseGameActivity"))
                self.assertIn("retroGameViewFlow().reset()", source("BaseGameScreenViewModel"))

    def test_native_relaunch_returns_through_process_gate(self):
        for engine, host in HOSTS.items():
            with self.subTest(engine=engine):
                text = source(host)
                self.assertIn("RestartGameLink" if engine == "vita3k" else "onRestart =", text)
                self.assertIn('"cartdeck.reopen"', text)
                self.assertIn("PLAY_GAME_RESULT_GAME", text)
                self.assertIn("GameProcessLock", text)
        launcher = source("GameLauncher").split("fun reopenNativeGame(", 1)[1]
        self.assertLess(launcher.index("GameProcessLock.isHeldByAnotherProcess"), launcher.index("launchGameAsync("))
        self.assertLess(launcher.index("GameSessionCheckpoint("), launcher.index("launchGameAsync("))
        self.assertRegex(launcher, r"launchGameAsync\(\s*activity,\s*game,\s*false,")
        ps3 = source("Ps3RuntimeActivity")
        self.assertIn("PLAY_GAME_RESULT_LEANBACK", ps3)
        self.assertIn('"RELAUNCH"', ps3)
        armsx2 = source("Armsx2RuntimeProbeActivity")
        self.assertIn('putExtra("cartdeck.reopen", reopen && !failed && !shutdown.isAlive)', armsx2)
