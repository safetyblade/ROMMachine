# Basic controller product lane — close-out (2 December 2026)

Owner accepted closure of the basic controller product lane following removal of the CARTDECK wordmark from GripARC landscape. The wordmark-only change removes the GripARC-specific landscape drawing flag from the shared console shell, the Libretro/native gameplay call sites, Controls preview and rendering fixtures. Retain portrait branding, footer C-slot, other shell artwork, safe-area/viewport allocation, controller geometry, input mapping and four programmable slots. The landscape fixture checks that no CARTDECK accessibility node is in the top half; footer badge remains permitted. No geometry or emulator changes in this commit.

## Disposition

- Basic controller product scope: implementation complete, no further planned redesign. Closure subject to exact-head CI and owner visual confirmation of the wordmark removal. Existing Standard/GripARC/PivotARC owner acceptance retained from 2 December; no claim of exhaustive console/device QA.
- Known or subsequently reported controller regressions transfer to defects, with cartridge, engine, layout, orientation, device, APK, reproduction and acceptance evidence. Targeted corrections only; do not reopen the whole product lane.
- MotionARC remains a distinct Wii specialist solution. PR #411 already includes PadKit correction 24dae4a5; its exact-head Kotlin/Wii/Room/APK gates passed. Owner had rejected prior raw aiming entry implementation and requested shared cursor continuity and revised C/Z placement. Device retest remains outstanding; do not mark the specialist lane accepted.
- Wii shader options, actual core identity, audio/stutter and gameplay defects remain WII-STABILITY work, with recovered R04 rendering baseline protected.
- Universal Audio menu (PS2 ARMSX2 missing mute) remains separate product work. No simulated mute controls or unverified backend support.
- Do not merge #411 or claim a release solely on the basic lane closure; exact-head verification and outstanding specialist acceptance remain separate release gates. Keep the current PR, no additional speculative controller work.

Owner accepted transfer of future basic controller issues into the defects stream. This document records the transition without inventing new defect IDs or marking physically untested issues resolved.
