#!/usr/bin/env python3
"""Exercise the ownership methods from the actual prepared Vita host, without JNI.

This is a Java bridge contract test, not a device/rendering acceptance test.
The compiled Android host and physical gameplay gates remain mandatory.
"""
import re
import subprocess
import sys
import tempfile
from pathlib import Path


def method(source, signature):
    start = source.index(signature)
    opening = source.index("{", start)
    depth = 1
    end = opening + 1
    while depth:
        if source[end] == "{":
            depth += 1
        elif source[end] == "}":
            depth -= 1
        end += 1
    return source[start:end]


def first_statement(source, signature, expected):
    body = method(source, signature).split("{", 1)[1].lstrip()
    assert body.startswith(expected), signature


def main():
    root = Path(sys.argv[1]) / "android/app/src/main/java/org/vita3k/emulator"
    overlay = (root / "overlay/InputOverlay.java").read_text()
    surface = (root / "EmuSurface.java").read_text()

    first_statement(overlay, "public void draw(Canvas canvas)", "if (cartdeckSharedControls) return;")
    first_statement(overlay, "public boolean onTouch(View v, MotionEvent event)",
                    "if (cartdeckSharedControls) return false;")
    first_statement(surface, "public boolean onTouch(View v, MotionEvent event)",
                    "if (mOverlay.isCartdeckSharedControls()) return false;")

    fields = "\n".join(re.findall(
        r"private boolean cartdeck(?:SharedControls|VirtualPadRequested) = (?:true|false);", overlay
    ))
    assert len(fields.splitlines()) == 2
    overlay_methods = "\n".join(method(overlay, signature) for signature in (
        "public void setCartdeckSharedControls(boolean enabled)",
        "public boolean isCartdeckSharedControls()",
        "public void setCartdeckVirtualPadActive(boolean active)",
        "public boolean dispatchTouchEvent(MotionEvent event)",
        "private void updateVirtualControllerState()",
    ))
    surface_methods = "\n".join(method(surface, signature) for signature in (
        "public boolean dispatchTouchEvent(MotionEvent event)",
        "public boolean cartdeckFrontTouch(MotionEvent event)",
        "public boolean onTouch(View v, MotionEvent event)",
    ))

    # Test the extracted production methods verbatim using a minimal Java transport spy.
    program = """
public class OwnershipProbe {
    static class MotionEvent {}
    static class View {
        int touches = 0;
        public boolean dispatchTouchEvent(MotionEvent event) { touches++; return true; }
        public boolean onTouch(View v, MotionEvent event) { touches++; return true; }
    }
    static class Overlay extends View {
        boolean mAllowVirtualController = false;
        int mOverlayMask = 0;
        boolean mControllerAttached = false;
        boolean window = true;
        int releases = 0;
        int attaches = 0;
        int detaches = 0;
        Object getWindowToken() { return window ? this : null; }
        void releaseAllInputs() { releases++; }
        void invalidate() {}
        void attachController() { attaches++; }
        void detachVirtualController() { detaches++; mControllerAttached = false; }
        void nativeFlags(boolean allow, int mask) {
            mAllowVirtualController = allow;
            mOverlayMask = mask;
            updateVirtualControllerState();
        }
        public boolean onTouch(View v, MotionEvent event) {
            return !isCartdeckSharedControls() && super.onTouch(v, event);
        }
""" + fields + overlay_methods + """
    }
    static class Surface extends View {
        final Overlay mOverlay;
        Surface(Overlay overlay) { mOverlay = overlay; }
""" + surface_methods + """
    }
    public static void main(String[] args) {
        Overlay overlay = new Overlay();
        Surface surface = new Surface(overlay);
        MotionEvent event = new MotionEvent();
        assert overlay.isCartdeckSharedControls();
        overlay.nativeFlags(true, 127);
        assert !overlay.mControllerAttached;
        assert !overlay.dispatchTouchEvent(event);
        assert !surface.dispatchTouchEvent(event);
        assert !surface.onTouch(surface, event);
        assert surface.cartdeckFrontTouch(event);
        assert overlay.touches == 0 && surface.touches == 1;
        overlay.setCartdeckVirtualPadActive(true);
        assert overlay.mControllerAttached && overlay.attaches == 1;
        overlay.nativeFlags(false, 0);
        assert overlay.mControllerAttached && overlay.detaches == 0;
        overlay.setCartdeckVirtualPadActive(false);
        assert !overlay.mControllerAttached && overlay.detaches == 1;
        overlay.nativeFlags(true, 127);
        assert !overlay.mControllerAttached;
        assert !overlay.dispatchTouchEvent(event);
        overlay.setCartdeckSharedControls(false);
        assert !overlay.isCartdeckSharedControls();
        assert overlay.mControllerAttached;
        assert overlay.dispatchTouchEvent(event);
        assert surface.dispatchTouchEvent(event);
        assert !surface.cartdeckFrontTouch(event);
        assert surface.onTouch(surface, event);
        overlay.setCartdeckSharedControls(true);
        assert overlay.isCartdeckSharedControls() && !overlay.mControllerAttached;
        assert !overlay.dispatchTouchEvent(event);
        assert !surface.onTouch(surface, event);
        overlay.setCartdeckVirtualPadActive(true);
        assert overlay.mControllerAttached;
        assert overlay.releases >= 5;
        System.out.println("Vita ownership bridge contract PASS");
    }
}
"""
    with tempfile.TemporaryDirectory() as temp:
        java = Path(temp) / "OwnershipProbe.java"
        java.write_text(program)
        subprocess.run(["javac", str(java)], check=True)
        subprocess.run(["java", "-ea", "-cp", temp, "OwnershipProbe"], check=True)

    # Verify the Android caller has exactly one explicit native recovery grant.
    host = Path(__file__).resolve().parents[1] / (
        "lemuroid-app/src/vitaIntegration/java/com/swordfish/lemuroid/app/vita"
    )
    activity = (host / "VitaRuntimeGateActivity.kt").read_text()
    deck = (host / "VitaArcControls.kt").read_text()
    assert activity.count("setCartdeckSharedControls(false)") == 1
    assert "onFallback = {" in activity and "arcFallback = true" in activity
    assert "setCartdeckSharedControls(false)" not in deck
    assert "physicalControllerConnected = physicalController" in deck
    assert "guest.onTouch(" not in deck
    assert deck.count("guest.cartdeckFrontTouch(event)") == 2
    print("CARTDECK host ownership wiring PASS")


if __name__ == "__main__":
    main()
