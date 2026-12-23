# PERFSUP-04 native boundaries

Run at repository root against clean checkouts of the pins in docs/engineering/PERFSUP-04-controllers.md. Use disposable copies for the XenDroid and Vita3K preparation commands. They apply the same changes as CI to the upstream work trees.

```sh
python3 scripts/qa/players/armsx2.py "$ARMSX2"
python3 scripts/qa/players/cemu.py "$CEMU"
cc -I"$HAKUX" -ffunction-sections -Wl,--gc-sections scripts/qa/players/xid.c -o /tmp/xid-test
/tmp/xid-test
PYTHONPATH=scripts/ci/xbox360 python3 -c 'import sys,prepare_source;prepare_source.prepare(sys.argv[1],"scripts/ci/xbox360")' "$XENDROID"
python3 scripts/qa/players/xenia.py "$XENDROID"
PYTHONPATH=scripts/vita python3 -c 'import sys,pathlib,isolate_sdl;isolate_sdl.patch_rear_touch(pathlib.Path(sys.argv[1]))' "$VITA"
python3 scripts/qa/players/vita.py "$VITA"
```

These compile upstream functions with host compilers. ARMSX2 records the final Set call with a running VM stub. It cannot test VM parking or electrical SIO protocol. Cemu joins real host callbacks to the raw pad loop without a graphics context. Xbox reads the real XID report with no script. Xenia uses the driver with minimal XInput types, without the emulator kernel. Vita uses the patched SDL event consumer and touch buffer code with simplified structures. None simulates Android Bluetooth or retail gameplay. Use the A–M sequence in the matrix on a device.

For Dolphin use scripts/qa/riivolution/ports.sh. The pinned LibretroDroid build test exercises slots 0, 4–7 and rejects slot 8. The Play! fixture is scripts/ci/test_play_two_pads.sh.
