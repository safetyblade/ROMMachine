# TACO-01A · Mounted controller validation

The integration starts at da5a6d325 on PR #502, including 1b705f8f. Upgrade over 94293106. No data reset, engine replacement, save conversion or manual profile migration is required.

## Set up a device

Open CARTVAULT → Controller Management while the controller is connected. Choose Physical setup beside the controller. The same panel is in calibration. Edit the optional name separately from the Android identity.

* Pair a Pocket Taco in Android HID mode. Gamesir -Pocket 1 and Gamesir Pocket 1 resolve to the vertical clip. No vendor ID, product ID or Bluetooth service is assumed.
* For a Pocket Taco reporting Pro Controller, choose Change → GameSir Pocket Taco. For the Anko 43721344 reporting Xbox Wireless Controller, choose Telescopic. These generic names never identify a particular mount automatically.
* TACO-01B supersedes the 48% estimate for Pocket Taco. Physical density and an estimated 52 mm grip determine the edge, with 66% visible as fallback. Generic clip assignments keep their original default. Adjust in two percentage point steps. Release mount selects standalone. Reset physical setup clears the physical preferences and nickname, retaining buttons, calibration, shortcut and player assignment. Automatic recognition can immediately reactivate the clip.
* Android owns keyboards, permission windows and file pickers. Use Back to cancel or temporarily remove the clip. If Bluetooth drops, remove the clip before restoring full touch or reconnect it.
* Start + Select is the default Pocket menu chord. A configured shortcut takes precedence. For independent holds, the chord window is 160 ms. Four-direction lock is opt-in. X/Y normally joins the digital pad. Choose Left stick to preserve hardware X/Y in gameplay when the accessory emits that mode. A second independent stick, pressure-sensitive triggers and console-specific motion sensors cannot be assumed.

## Integration contract

PhysicalProfiles.kt contains the local version 1 definitions. Add a unique stable ID and a structure, then declare only evidenced aliases, verified hardware pairs or required capabilities. The resolver requires an unambiguous match after explicit settings. No fuzzy substring matching. Use ControllerHardwareProfile for protocol and GameplayControllerPresence for enabled devices. ControllerProfileStore stores only an additive device preference. Blank or duplicated descriptors cannot write it. Android IDs route live events, never saved player identity.

The display owner stays with the current eligible device. A profile change releases synthetic input before updating window bounds. Application content and owned prompts use separate window callbacks. The host receives the measured surface, with the physical rotation chosen independently of the rectangle. DualScreen changes only the automatic layout selection for the session. Explicit supported layouts remain selectable. No console preference or guest state is written by a mount change.

## Owner hardware checks · pending

1. Check an ordinary Pro Controller and Xbox pad with no assignments. Verify normal presentation, menu focus and existing mappings. Pair the clip at startup and while browsing. Confirm portrait, full access to product navigation, confirmation dialogs and the adjusted boundary after reconnect.
2. With a finger resting under the clamp, scroll and tap above it. Drag across the edge. Check DS and 3DS lower-screen corners and a switch back to the usual layout. Confirm no ghost presses.
3. Cycle digital, HAT and X/Y modes. Try diagonals and four-way lock, independent Start and Select taps and holds, one chord per menu action and a custom shortcut. Check confirm, Back and focus return in a long menu.
4. With the Anko assigned as telescopic, check landscape, game framing, native touch and unchanged Xbox mappings. Add a second pad and confirm guest ports. Disconnect while moving, while paused, after sleep and after returning from the background. Verify recovery and original rotation.
5. Sample the libretro and available native hosts with the accessory. Verify no guest restart, touch artwork overlap or input leaking behind menus. Reopen existing saves normally. Record the Android name, mode and useful top percentage for any fit correction. No physical result has been presumed.

## TACO-02 · Portrait fit and Shelf navigation

A vertical clip follows the activity orientation. Bluetooth cannot report physical attachment. In portrait the calibrated physical edge reserves another 16 dp, capped at one twenty-fourth of screen height. Measure the content's bottom in screen coordinates so system bars and the margin do not stack unnecessarily. Landscape restores the original padding and touch area. Neither change rewrites the saved profile.

Pending hardware checks for PR #506

1. Connect in portrait. Check the entire navigation bar, filter, Manage Shelf menu and a confirmation dialog above the clip. Touch inside and across the boundary, including a second finger.
2. Without touch, use directions, A and B on Shelf, search, Settings and Profile. Page with L1 and R1. Verify Select opens the focused cartridge's actions and Start launches it once. Return to the same cartridge. Alternate touch and D-pad.
3. Detach while paired. Rotate a game supporting rotation, check full landscape and return to portrait. Check a dual-screen game and an explicit orientation. Verify directions and existing shoulder and trigger mappings throughout.
4. Disconnect, check full touch, reconnect and compare with an ordinary Bluetooth pad. Check that menu input does not reach gameplay.
