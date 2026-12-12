#!/usr/bin/env python3
"""Confine Vita3K host storage while retaining the original JNI classes."""
import sys
from pathlib import Path

root = Path(sys.argv[1])
path = root / "android/app/src/main/java/org/vita3k/emulator/data/AppStorage.kt"
source = path.read_bytes()
old = b'return (context.getExternalFilesDir(null) ?: context.filesDir ?: File(context.cacheDir, "files")).absolutePath'
new = b'return File(context.filesDir, "cartdeck/vita-owner").absolutePath'
if source.count(old) != 1:
    raise SystemExit("Unexpected Vita3K storage root; review upstream first")
path.write_bytes(source.replace(old, new))

# Keep the pinned native overlay and its real SDL virtual pad. CARTDECK supplies
# orientation-specific defaults; native per-title editing remains authoritative.
overlay = root / "android/app/src/main/java/org/vita3k/emulator/overlay/OverlayStore.kt"
source = overlay.read_text()

def replace_once(old, new):
    global source
    if source.count(old) != 1:
        raise SystemExit("Unexpected Vita overlay source: " + old[:90])
    source = source.replace(old, new, 1)

# Scope the default-layout replacement: the stored-layout loader returns the same expression.
start = source.index("    fun defaultLayout(")
end = source.index("    @JvmStatic\n    fun defaultState", start)
before_defaults, after_defaults = source[:start], source[end:]
source = source[start:end]
replace_once(
    "        return OverlayLayout(positions).normalized()",
    """        val portrait = resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_PORTRAIT
        // Normalized top-left positions. Preserve the gameplay centre and
        // the distinct front/rear touch selector.
        val cartdeck = if (portrait) mapOf(
            InputOverlay.ButtonType.TRIGGER_L to OverlayPosition(.04f, .45f),
            InputOverlay.ButtonType.TRIGGER_R to OverlayPosition(.72f, .45f),
            InputOverlay.ButtonType.DPAD_UP to OverlayPosition(.05f, .56f),
            InputOverlay.ButtonType.BUTTON_TRIANGLE to OverlayPosition(.77f, .54f),
            InputOverlay.ButtonType.BUTTON_SQUARE to OverlayPosition(.62f, .62f),
            InputOverlay.ButtonType.BUTTON_CIRCLE to OverlayPosition(.85f, .62f),
            InputOverlay.ButtonType.BUTTON_CROSS to OverlayPosition(.77f, .70f),
            InputOverlay.ButtonType.STICK_LEFT to OverlayPosition(.10f, .78f),
            InputOverlay.ButtonType.STICK_RIGHT to OverlayPosition(.64f, .78f),
            InputOverlay.ButtonType.BUTTON_SELECT to OverlayPosition(.04f, .92f),
            InputOverlay.ButtonType.BUTTON_START to OverlayPosition(.72f, .92f),
            InputOverlay.ButtonType.BUTTON_PS to OverlayPosition(.44f, .92f),
            InputOverlay.ButtonType.BUTTON_TOUCH_SWITCH to OverlayPosition(.44f, .48f),
            InputOverlay.ButtonType.BUTTON_TOUCH_HIDE to OverlayPosition(.44f, .40f)
        ) else mapOf(
            InputOverlay.ButtonType.TRIGGER_L to OverlayPosition(.02f, .03f),
            InputOverlay.ButtonType.TRIGGER_R to OverlayPosition(.85f, .03f),
            InputOverlay.ButtonType.DPAD_UP to OverlayPosition(.02f, .30f),
            InputOverlay.ButtonType.BUTTON_TRIANGLE to OverlayPosition(.88f, .22f),
            InputOverlay.ButtonType.BUTTON_SQUARE to OverlayPosition(.81f, .37f),
            InputOverlay.ButtonType.BUTTON_CIRCLE to OverlayPosition(.93f, .37f),
            InputOverlay.ButtonType.BUTTON_CROSS to OverlayPosition(.88f, .52f),
            InputOverlay.ButtonType.STICK_LEFT to OverlayPosition(.10f, .68f),
            InputOverlay.ButtonType.STICK_RIGHT to OverlayPosition(.75f, .68f),
            InputOverlay.ButtonType.BUTTON_SELECT to OverlayPosition(.29f, .90f),
            InputOverlay.ButtonType.BUTTON_START to OverlayPosition(.58f, .90f),
            InputOverlay.ButtonType.BUTTON_PS to OverlayPosition(.47f, .86f),
            InputOverlay.ButtonType.BUTTON_TOUCH_SWITCH to OverlayPosition(.47f, .72f),
            InputOverlay.ButtonType.BUTTON_TOUCH_HIDE to OverlayPosition(.47f, .03f)
        )
        return OverlayLayout(positions + cartdeck).normalized()"""
)
source = before_defaults + source + after_defaults
# Preserve existing landscape keys; portrait positions must not overwrite them.
replace_once(
    "loadScopeState(prefs, scopeId = null, fallback = fallback)",
    "loadScopeState(context, prefs, scopeId = null, fallback = fallback)"
)
source = source.replace("loadScopeState(preferences(context),", "loadScopeState(context, preferences(context),")
replace_once("private fun loadScopeState(\n        prefs:", "private fun loadScopeState(\n        context: Context,\n        prefs:")
replace_once("loadStoredLayout(prefs, normalizedScopeId, fallback.layout)", "loadStoredLayout(context, prefs, normalizedScopeId, fallback.layout)")
replace_once("private fun loadStoredLayout(\n        prefs:", "private fun loadStoredLayout(\n        context: Context,\n        prefs:")
replace_once("saveLayoutEntries(this, normalizedScopeId, normalizedState.layout)", "saveLayoutEntries(context, this, normalizedScopeId, normalizedState.layout)")
replace_once("private fun saveLayoutEntries(\n        editor:", "private fun saveLayoutEntries(\n        context: Context,\n        editor:")
# Only use orientation-specific keys in read/write paths; deletion clears both.
start = source.index("    private fun loadStoredLayout(")
end = source.index("    private fun legacyGlobalState(", start)
source = source[:start] + source[start:end].replace("positionKey(scopeId,", "positionKey(context, scopeId,") + source[end:]
start = source.index("    private fun saveLayoutEntries(")
end = source.index("    private fun removeScopePayload(", start)
segment = source[start:end].replace("positionKey(scopeId,", "positionKey(context, scopeId,")
segment = "\n".join(line for line in segment.split("\n") if 'editor.remove(scopePrefix(scopeId)' not in line)
source = source[:start] + segment + source[end:]
replace_once(
    '    private fun positionKey(scopeId: String?, buttonType: Int, suffix: String): String =',
    '''    private fun positionKey(context: Context, scopeId: String?, buttonType: Int, suffix: String): String {
        val orientation = if (context.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_PORTRAIT) "portrait" else "landscape"
        return scopePrefix(scopeId) + ":" + KEY_LAYOUT_PREFIX + ":" + orientation + ":" + buttonType + suffix
    }

    private fun positionKey(scopeId: String?, buttonType: Int, suffix: String): String ='''
)
# Avoid treating old landscape-only legacy positions as portrait preferences.
replace_once(
    "        val legacyLayout = loadLegacyGlobalLayout(context, defaultState.layout)",
    """        val legacyLayout = if (context.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_PORTRAIT) defaultState.layout
        else loadLegacyGlobalLayout(context, defaultState.layout)"""
)
overlay.write_text(source)

# On a real rotation, resolve the stored layout for the new orientation.
activity = root / "android/app/src/main/java/org/vita3k/emulator/Emulator.java"
source = activity.read_text()
old = """        super.onConfigurationChanged(newConfig);
        refreshNativeDisplayRotation();"""
new = """        super.onConfigurationChanged(newConfig);
        releaseControllerOverlayInputs();
        refreshControllerOverlayScope();
        refreshNativeDisplayRotation();"""
if source.count(old) != 1:
    raise SystemExit("Unexpected Vita orientation callback")
activity.write_text(source.replace(old, new))

# Preserve multi-finger native input, prevent stuck directions and clamp all
# actual drawable bounds (including user-scaled controls) to the viewport.
input_overlay = root / "android/app/src/main/java/org/vita3k/emulator/overlay/InputOverlay.java"
source = input_overlay.read_text()
replace_once(
    "    if (mOverlayMask == 0)\n      return false;",
    """    if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
      releaseAllInputs();
      setTouchState(false);
      return false;
    }
    if (mOverlayMask == 0)
      return false;"""
)
replace_once(
    """            if (dpad.getTrackId() == event.getPointerId(pointerIndex))
            {
              concerned = true;
              // Up, Down, Left, Right""",
    """            int tracked = event.findPointerIndex(dpad.getTrackId());
            if (tracked >= 0)
            {
              concerned = true;
              // Up, Down, Left, Right"""
)
start = source.index("              // Up, Down, Left, Right")
end = source.index("              setDpadState(", start)
segment = source[start:end].replace("event.getY(pointerIndex)", "event.getY(tracked)").replace("event.getX(pointerIndex)", "event.getX(tracked)")
segment = segment.replace(
    "                if (dpadPressed[i])\n                  setButton(dpad.getControl(i), true);",
    "                setButton(dpad.getControl(i), dpadPressed[i]);"
)
source = source[:start] + segment + source[end:]
# Scale the entire physical cluster consistently, not individual symbols.
if source.count("    scale *= globalScale;") != 3:
    raise SystemExit("Unexpected Vita overlay scaling")
source = source.replace(
    "    scale *= globalScale;",
    """    scale *= globalScale;
    if (layoutBounds.height > layoutBounds.width)
      scale *= 0.85f;"""
)
anchor = "    int height = overlayDrawable.getHeight();\n"
if source.count(anchor) != 2:
    raise SystemExit("Unexpected Vita overlay drawable bounds")
source = source.replace(
    anchor,
    anchor + """    drawableX = Math.max(0, Math.min(drawableX, layoutBounds.width - width));
    drawableY = Math.max(0, Math.min(drawableY, layoutBounds.height - height));
"""
)
replace_once(
    "    int outerSize = bitmapOuter.getWidth();\n",
    """    int outerSize = bitmapOuter.getWidth();
    drawableX = Math.max(0, Math.min(drawableX, layoutBounds.width - outerSize));
    drawableY = Math.max(0, Math.min(drawableY, layoutBounds.height - outerSize));
"""
)
input_overlay.write_text(source)
