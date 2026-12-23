// Only the synthetic PowerPC guest writes the serial interface samples in RAM.
#include "samples.h"
static unsigned phase;
static int16_t input(unsigned port, unsigned device, unsigned index, unsigned id) {
  if (port >= 4) return 0;
  const short *sample = samples[__atomic_load_n(&phase, __ATOMIC_RELAXED)][port];
  if (device == RETRO_DEVICE_JOYPAD && id < 16) return (sample[0] >> id) & 1;
  if (device != RETRO_DEVICE_ANALOG) return 0;
  if (!index && !id) return sample[1];
  if (index == RETRO_DEVICE_INDEX_ANALOG_BUTTON && id == RETRO_DEVICE_ID_JOYPAD_L2) return sample[2];
  return 0;
}
static bool read_ports(const unsigned char *ram) {
  unsigned n = __atomic_load_n(&phase, __ATOMIC_RELAXED);
  unsigned buttons[] = {n == 3 ? 16 : 1, 2, 4, 8};
  bool valid = true;
  for (unsigned p = 0; p < 4; ++p) {
    const unsigned char *s = ram + 0x123500 + 8*p;
    const short *expected = samples[n][p];
    if (getenv("OLD")) {
      if (!(s[0] & 0x80)) return false;
    } else if (!expected[3]) {
      if (s[0] || s[2] != 128 || s[6]) valid = false;
    } else if (s[0] != buttons[p] || (expected[1] < 0 ? s[2] >= 120 : s[2] <= 136) ||
               s[6] < expected[2]*255/32767 - 1 || s[6] > expected[2]*255/32767 + 1) {
      valid = false;
    }
    dprintf(2, " %02x%02x%02x%02x:%02x%02x%02x%02x", s[0],s[1],s[2],s[3],s[4],s[5],s[6],s[7]);
  }
  dprintf(2, " SI phase=%u valid=%u\n", n, valid);
  if (!valid) return false;
  if (n == 3 || getenv("OLD")) return true;
  __atomic_store_n(&phase, n+1, __ATOMIC_RELAXED);
  return false;
}
