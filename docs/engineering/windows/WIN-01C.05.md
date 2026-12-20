# WIN-01C.05 — Native viewport and fullscreen transitions

Status: implementation submitted for dual-architecture CI; physical acceptance pending.

## Baseline
WIN-01C.04 recovery 36a2552, build 50186591524: x64 and ARM64 MGBA_SMOKE_PASS (300 frames, 164118 audio frames), MGBA_IPC_PASS, GAMEINPUT_READY, MSI artifacts. AUDIO_UNAVAILABLE on both hosted runners; physical controller, audible audio and installation remain owner acceptance items.

## Implementation
- One embedded Swing/AWT viewport owns presentation of the genuine native mGBA host output. It stays in the same Compose window and does not relaunch the guest when entering or exiting fullscreen.
- Fit and integer-scale policies preserve the GBA 240x160 aspect ratio, centre and letterbox on black. Integer scaling uses device pixel dimensions on HiDPI and falls back to fit below native size. Nearest-neighbour interpolation preserves pixel art.
- F11 or the Fullscreen button enters/exits fullscreen; Escape leaves fullscreen. Return to previous floating or maximized placement. In fullscreen, application chrome is hidden; the window remains responsible for focus and game input.
- Clear input on mode transitions, then restore according to actual OS focus; existing focus-loss and stop contracts retained.
- Decode BGRA frames in a bounded bulk read, keep the latest immutable frame rather than posting per-frame tasks to the UI thread, and clear stale frames at session start/end.
- Retain the current isolated C++ host, software framebuffer pipe, pinned mGBA and GameInput architecture. This is not a D3D/zero-copy rendering implementation; no Android code changed.

## Automated gate
Both Windows jobs must pass previous MGBA_SMOKE_PASS and MGBA_IPC_PASS. Gradle check verifies viewport geometry, physical-pixel DPI scaling, latest-frame/clear presentation, and mode restoration state. A live native host test renders actual guest frames through the production decoder and viewport on wide, tall and undersized offscreen surfaces, exercises input/focus release, and exits cleanly. Requires MGBA_VIEWPORT_PASS on both architectures before accepting both MSI artifacts. These tests do not drive an actual monitor's fullscreen mode.

## Physical acceptance
Install corresponding MSI on x64 and ARM64; load an owned GBA ROM; resize, maximize, switch fullscreen repeatedly with F11, exit with Escape, and verify restored placement and uninterrupted gameplay. Check fit/integer mode, Windows mixed-DPI/multi-monitor movement, focus transitions, keyboard/controller reconnection, audible sound, clean shutdown and persistent saves. Do not mark physical acceptance based on CI alone.
