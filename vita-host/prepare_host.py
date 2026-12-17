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
# orientation-specific defaults for explicitly selected native recovery only.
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
source = source.replace(old, new)
old = "    public InputOverlay getmOverlay() {"
if source.count(old) != 1:
    raise SystemExit("Unexpected Vita guest surface accessor")
activity.write_text(source.replace(old, """    public EmuSurface cartdeckGuestSurface() {
        return mSurface;
    }

    public InputOverlay getmOverlay() {""", 1))

# Preserve multi-finger native input, prevent stuck directions and clamp all
# actual drawable bounds (including user-scaled controls) to the viewport.
input_overlay = root / "android/app/src/main/java/org/vita3k/emulator/overlay/InputOverlay.java"
source = input_overlay.read_text()
replace_once(
    "  public void draw(Canvas canvas)\n",
    """  // CARTDECK owns presentation from construction, including before first frame.
  private boolean cartdeckSharedControls = true;
  private boolean cartdeckVirtualPadRequested = false;

  public void setCartdeckSharedControls(boolean enabled) {
    if (enabled == cartdeckSharedControls) return;
    releaseAllInputs();
    cartdeckSharedControls = enabled;
    cartdeckVirtualPadRequested = false;
    updateVirtualControllerState();
    invalidate();
  }

  public boolean isCartdeckSharedControls() {
    return cartdeckSharedControls;
  }

  public void cartdeckSelectFrontTouch() {
    if (cartdeckSharedControls) setTouchState(false);
  }

  public void setCartdeckVirtualPadActive(boolean active) {
    if (!cartdeckSharedControls || active == cartdeckVirtualPadRequested) return;
    releaseAllInputs();
    cartdeckVirtualPadRequested = active;
    updateVirtualControllerState();
  }

  @Override
  public boolean dispatchTouchEvent(MotionEvent event) {
    return !cartdeckSharedControls && super.dispatchTouchEvent(event);
  }

  public void draw(Canvas canvas)
"""
)
replace_once(
    "    super.draw(canvas);",
    "    if (cartdeckSharedControls) return;\n    super.draw(canvas);"
)
replace_once(
    "    if (mOverlayMask == 0)\n      return false;",
    "    if (cartdeckSharedControls) return false;\n    if (mOverlayMask == 0)\n      return false;"
)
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
# In shared mode the transport follows CARTDECK's request, not native art visibility or edit state.
replace_once(
    "boolean shouldAttach = mAllowVirtualController && mOverlayMask != 0 && getWindowToken() != null;",
    """boolean shouldAttach = (cartdeckSharedControls ? cartdeckVirtualPadRequested
        : (mAllowVirtualController && mOverlayMask != 0)) && getWindowToken() != null;"""
)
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

# SDL receives front-touch events only through the explicit CARTDECK front pad
# while CARTDECK owns presentation. Native recovery keeps upstream dispatch.
surface = root / "android/app/src/main/java/org/vita3k/emulator/EmuSurface.java"
source = surface.read_text()
replace_once(
    """    @Override
    public boolean onTouch(View v, MotionEvent event) {
        if(mOverlay.onTouch(v, event)){""",
    """    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return !mOverlay.isCartdeckSharedControls() && super.dispatchTouchEvent(event);
    }

    public boolean cartdeckFrontTouch(MotionEvent event) {
        return mOverlay.isCartdeckSharedControls() && super.onTouch(this, event);
    }

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        if (mOverlay.isCartdeckSharedControls()) return false;
        if(mOverlay.onTouch(v, event)){"""
)
surface.write_text(source)

# Render the established CARTDECK control masters into bitmaps at runtime.
# Upstream uses BitmapFactory (not VectorDrawable), so keep its exact hit
# geometry and paint only the existing bitmap canvas.
source = input_overlay.read_text()
replace_once(
    "    final Bitmap defaultStateBitmap =\n            resizeBitmap(context, BitmapFactory.decodeResource(res, defaultResId), scale);\n    final Bitmap pressedStateBitmap =\n            resizeBitmap(context, BitmapFactory.decodeResource(res, pressedResId), scale);",
    """    final Bitmap defaultStateBitmap =
            resizeBitmap(context, CartdeckControlArt.button(BitmapFactory.decodeResource(res, defaultResId), legacyId, false), scale);
    final Bitmap pressedStateBitmap =
            resizeBitmap(context, CartdeckControlArt.button(BitmapFactory.decodeResource(res, pressedResId), legacyId, true), scale);"""
)
replace_once(
    """    final Bitmap defaultStateBitmap =
            resizeBitmap(context, BitmapFactory.decodeResource(res, defaultResId), scale);
    final Bitmap pressedOneDirectionStateBitmap =
            resizeBitmap(context, BitmapFactory.decodeResource(res, pressedOneDirectionResId),
                    scale);
    final Bitmap pressedTwoDirectionsStateBitmap =
            resizeBitmap(context, BitmapFactory.decodeResource(res, pressedTwoDirectionsResId),
                    scale);""",
    """    final Bitmap defaultStateBitmap =
            resizeBitmap(context, CartdeckControlArt.dpad(BitmapFactory.decodeResource(res, defaultResId), 0), scale);
    final Bitmap pressedOneDirectionStateBitmap =
            resizeBitmap(context, CartdeckControlArt.dpad(BitmapFactory.decodeResource(res, pressedOneDirectionResId), 1), scale);
    final Bitmap pressedTwoDirectionsStateBitmap =
            resizeBitmap(context, CartdeckControlArt.dpad(BitmapFactory.decodeResource(res, pressedTwoDirectionsResId), 2), scale);"""
)
replace_once(
    """    final Bitmap bitmapOuter =
            resizeBitmap(context, BitmapFactory.decodeResource(res, resOuter), scale);
    final Bitmap bitmapInnerDefault = BitmapFactory.decodeResource(res, defaultResInner);
    final Bitmap bitmapInnerPressed = BitmapFactory.decodeResource(res, pressedResInner);""",
    """    final Bitmap bitmapOuter =
            resizeBitmap(context, CartdeckControlArt.stick(BitmapFactory.decodeResource(res, resOuter), true, false), scale);
    final Bitmap bitmapInnerDefault = CartdeckControlArt.stick(BitmapFactory.decodeResource(res, defaultResInner), false, false);
    final Bitmap bitmapInnerPressed = CartdeckControlArt.stick(BitmapFactory.decodeResource(res, pressedResInner), false, true);"""
)
input_overlay.write_text(source)
art = input_overlay.with_name("CartdeckControlArt.java")
art.write_text("""package org.vita3k.emulator.overlay;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** Original CARTDECK master geometry, adapted without changing native input bounds. */
public final class CartdeckControlArt {
    private static int BEZEL = 0xff0d1721;
    private static int BUTTON = 0xff111923;
    private static int SECONDARY = 0xff1c2430;
    private static int ACCENT = 0xff4ed8c4;
    private static int INK = 0xffedf6f2;
    private static int EDGE = 0xff626f7a;

    public static void configure(int bezel, int button, int secondary, int accent, int ink, int edge) {
        BEZEL = bezel;
        BUTTON = button;
        SECONDARY = secondary;
        ACCENT = accent;
        INK = ink;
        EDGE = edge;
    }

    private static int pressedFace() {
        return Color.rgb(
            (Color.red(BUTTON) + Color.red(ACCENT)) / 2,
            (Color.green(BUTTON) + Color.green(ACCENT)) / 2,
            (Color.blue(BUTTON) + Color.blue(ACCENT)) / 2);
    }

    private final Bitmap bitmap;
    private final Canvas canvas;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private CartdeckControlArt(Bitmap source, float width, float height) {
        bitmap = Bitmap.createBitmap(source.getWidth(), source.getHeight(), Bitmap.Config.ARGB_8888);
        canvas = new Canvas(bitmap);
        canvas.scale(bitmap.getWidth() / width, bitmap.getHeight() / height);
    }

    private void circle(float x, float y, float radius, int fill, int stroke, float thickness) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        canvas.drawCircle(x, y, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(stroke);
        paint.setStrokeWidth(thickness);
        canvas.drawCircle(x, y, radius, paint);
    }

    private void line(float x1, float y1, float x2, float y2, int color, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        paint.setStrokeWidth(width);
        paint.setStrokeCap(Paint.Cap.ROUND);
        canvas.drawLine(x1, y1, x2, y2, paint);
    }

    private void label(String text, float x, float y, float size) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(INK);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(size);
        canvas.drawText(text, x, y - (paint.ascent() + paint.descent()) / 2, paint);
    }

    private void box(RectF bounds, int fill, int stroke) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(fill);
        canvas.drawRoundRect(bounds, 12, 12, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f);
        paint.setColor(stroke);
        canvas.drawRoundRect(bounds, 12, 12, paint);
    }

    static Bitmap button(Bitmap original, int id, boolean pressed) {
        final int face = pressed ? pressedFace() : BUTTON;
        String glyph;
        boolean shoulder = false;
        switch (id) {
            case InputOverlay.ButtonType.BUTTON_CROSS: glyph = "×"; break;
            case InputOverlay.ButtonType.BUTTON_CIRCLE: glyph = "○"; break;
            case InputOverlay.ButtonType.BUTTON_SQUARE: glyph = "□"; break;
            case InputOverlay.ButtonType.BUTTON_TRIANGLE: glyph = "△"; break;
            case InputOverlay.ButtonType.TRIGGER_L: glyph = "L"; shoulder = true; break;
            case InputOverlay.ButtonType.TRIGGER_R: glyph = "R"; shoulder = true; break;
            case InputOverlay.ButtonType.BUTTON_SELECT: glyph = "SELECT"; shoulder = true; break;
            case InputOverlay.ButtonType.BUTTON_START: glyph = "START"; shoulder = true; break;
            case InputOverlay.ButtonType.BUTTON_PS: glyph = "MENU"; break;
            case InputOverlay.ButtonType.BUTTON_TOUCH_SWITCH: glyph = pressed ? "REAR" : "TOUCH"; break;
            case InputOverlay.ButtonType.BUTTON_TOUCH_HIDE: glyph = "HIDE"; break;
            default: return original;
        }
        if (shoulder) {
            CartdeckControlArt art = new CartdeckControlArt(original, 192, 80);
            art.box(new RectF(11, 13, 181, 71), BEZEL, SECONDARY);
            art.box(new RectF(21, 21, 171, 55), face, ACCENT);
            art.line(31, 29, 161, 29, 0x66edf6f2, 3);
            art.label(glyph, 96, 40, glyph.length() > 2 ? 21 : 30);
            return art.bitmap;
        }
        CartdeckControlArt art = new CartdeckControlArt(original, 128, 128);
        art.circle(64, 66, 58, BEZEL, SECONDARY, 2.5f);
        art.circle(64, 60, 47, face, ACCENT, 2.2f);
        art.circle(64, 60, 43, face, SECONDARY, 2);
        art.line(38, 27, 90, 27, 0x59edf6f2, 3);
        art.label(glyph, 64, 60, glyph.length() > 2 ? 20 : 48);
        return art.bitmap;
    }

    static Bitmap stick(Bitmap original, boolean base, boolean pressed) {
        CartdeckControlArt art = new CartdeckControlArt(original, 100, 100);
        art.circle(50, 50, 46, BEZEL, SECONDARY, 2);
        art.circle(50, 47, 38, base ? SECONDARY : pressed ? pressedFace() : BUTTON, ACCENT, 1.8f);
        art.circle(50, 47, 32, BUTTON, EDGE, 1.5f);
        art.line(27, 33, 74, 33, 0x59edf6f2, 3);
        return art.bitmap;
    }

    static Bitmap dpad(Bitmap original, int pressed) {
        CartdeckControlArt art = new CartdeckControlArt(original, 128, 128);
        Path cross = new Path();
        float[] xy = {48,9,80,9,83,12,83,44,116,44,119,47,119,81,116,84,83,84,83,116,
            80,119,48,119,45,116,45,84,12,84,9,81,9,47,12,44,45,44,45,12};
        cross.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) cross.lineTo(xy[i], xy[i+1]);
        cross.close();
        art.paint.setStyle(Paint.Style.FILL);
        art.paint.setColor(BUTTON);
        art.canvas.drawPath(cross, art.paint);
        art.paint.setStyle(Paint.Style.STROKE);
        art.paint.setColor(EDGE);
        art.paint.setStrokeWidth(2.7f);
        art.canvas.drawPath(cross, art.paint);
        art.line(56, 31, 72, 31, pressed > 0 ? ACCENT : EDGE, 3);
        art.line(56, 97, 72, 97, EDGE, 3);
        art.line(22, 64, 35, 64, pressed == 2 ? ACCENT : EDGE, 3);
        art.line(93, 64, 106, 64, EDGE, 3);
        art.circle(64, 64, 7.1f, BUTTON, EDGE, 2.7f);
        return art.bitmap;
    }
}
""")
