// Build with the pinned hakuX checkout on the include path.
#include "native/dev/xid.c"
#include <assert.h>
uint64_t hle_back_swap_count(void) { return 0; }

int main(void) {
    uint8_t report[20];
    for (int i = 0; i < 4; ++i) {
        NcPadState pad = {.buttons = 1u << i, .lx = -500-i, .rx = 700+i};
        pad.analog[6] = 55+i;
        pad.analog[7] = 230-i;
        nc_pad_set(i, &pad);
    }
    for (int phase = 0; phase < 3; ++phase) {
        if (phase) nc_pad_set(0, &(NcPadState){.buttons = phase == 1 ? 0 : 16});
        for (int i = 0; i < 4; ++i) {
            make_report(i, report);
            assert(report[1] == 20);
            if (i == 0 && phase) {
                assert(nc_rd16(report+2) == (phase == 1 ? 0 : 16));
                assert(nc_rd16(report+12) == 0 && nc_rd16(report+16) == 0);
            } else {
                assert(nc_rd16(report+2) == (1u << i));
                assert((int16_t)nc_rd16(report+12) == -500-i && nc_rd16(report+16) == 700+i);
                assert(report[10] == 55+i && report[11] == 230-i);
            }
        }
    }
    puts("four independent XID reports passed");
}
