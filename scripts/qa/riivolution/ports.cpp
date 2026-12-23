// Capture the real patched LibretroDroid input outputs for replay under ARM64 Bionic.
#include "input.h"
#include <android/keycodes.h>
#include <libretro.h>
#include <cassert>
#include <cstdio>
using libretrodroid::Input;

int main() {
  Input host{};
  const int codes[] = {AKEYCODE_BUTTON_A, AKEYCODE_BUTTON_B, AKEYCODE_BUTTON_X, AKEYCODE_BUTTON_Y};
  const float x[] = {-0.95f, 0.95f, -0.45f, 0.45f};
  puts("static const short samples[][4][4] = {");
  for (int step = 0; step < 4; ++step) {
    puts("{");
    for (int p = 0; p < 4; ++p) {
      const bool active = p ? step != 0 : step != 2;
      const int key = step == 3 && p == 0 ? AKEYCODE_BUTTON_START : codes[p];
      host.onKeyEvent(p, active ? 0 : 1, key);
      host.onMotionEvent(p, Input::MOTION_SOURCE_ANALOG_LEFT, active ? x[p] : 0, 0);
      host.onMotionEvent(p, Input::MOTION_SOURCE_ANALOG_TRIGGERS, active ? (p+1)*0.15f : 0, 0);
      int mask = 0;
      for (int k = 0; k < 16; ++k)
        if (host.getInputState(p, RETRO_DEVICE_JOYPAD, 0, k)) mask |= 1 << k;
      const int stick = host.getInputState(p, RETRO_DEVICE_ANALOG, 0, 0);
      const int trigger = host.getInputState(p, RETRO_DEVICE_ANALOG, RETRO_DEVICE_INDEX_ANALOG_BUTTON, RETRO_DEVICE_ID_JOYPAD_L2);
      assert(active ? (mask && stick && trigger) : (!mask && !stick && !trigger));
      printf("{%d,%d,%d,%d},\n", mask, stick, trigger, active);
    }
    puts("},");
  }
  puts("};");
}
