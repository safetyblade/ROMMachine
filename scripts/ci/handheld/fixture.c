// Offline Libretro integration probe, with generated ARM code and no BIOS.
#include <libretro.h>
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static unsigned char *ram;
static unsigned frames, polls, samples;
static uint16_t first_pixel;
static bool environment(unsigned cmd, void *data) {
    if (cmd == RETRO_ENVIRONMENT_SET_MEMORY_MAPS) {
        const struct retro_memory_map *map = data;
        for (unsigned i = 0; i < map->num_descriptors; i++) {
            const struct retro_memory_descriptor *d = map->descriptors + i;
            if (d->start == 0x02000000 && d->ptr && d->len > 77)
                ram = (unsigned char *)d->ptr + d->offset;
        }
        return true;
    }
    if (cmd == RETRO_ENVIRONMENT_SET_PIXEL_FORMAT)
        return *(enum retro_pixel_format *)data == RETRO_PIXEL_FORMAT_RGB565;
    if (cmd == RETRO_ENVIRONMENT_GET_CAN_DUPE) {
        *(bool *)data = false;
        return true;
    }
    return false;
}
static void video(const void *data, unsigned w, unsigned h, size_t pitch) {
    assert(data && w == 240 && h == 160 && pitch >= 480);
    memcpy(&first_pixel, data, sizeof(first_pixel));
    frames++;
}
static size_t audio(const int16_t *data, size_t n) {
    assert(data);
    samples += n;
    return n;
}
static void poll(void) { polls++; }
static int16_t input(unsigned port, unsigned device, unsigned index, unsigned id) {
    return 0;
}
int main(int argc, char **argv) {
    assert(argc == 3);
    static unsigned char rom[32768];
    // ARM little endian. Branch over header, mode 3, BG2, paint pixel 0 red, spin.
    const uint32_t code[] = {0xe3a00301, 0xe3a01b01, 0xe2811003, 0xe1c010b0,
                             0xe3a00406, 0xe3a0101f, 0xe1c010b0, 0xeafffffe};
    rom[0] = 0x2e;
    rom[3] = 0xea;
    rom[0xb2] = 0x96;
    memcpy(rom + 0xac, "TD01", 4);
    for (unsigned i = 0xa0; i < 0xbd; i++) rom[0xbd] -= rom[i];
    rom[0xbd] -= 0x19;
    memcpy(rom + 0xc0, code, sizeof(code));
    retro_set_environment(environment);
    retro_set_video_refresh(video);
    retro_set_audio_sample_batch(audio);
    retro_set_input_poll(poll);
    retro_set_input_state(input);
    retro_init();
    struct retro_game_info game = {.path = "generated.gba", .data = rom, .size = sizeof(rom)};
    assert(retro_load_game(&game));
    struct retro_system_av_info av;
    retro_get_system_av_info(&av);
    assert(av.timing.fps > 59 && av.timing.fps < 60);
    for (unsigned i = 0; i < 120; i++) retro_run();
    assert(frames == 120 && polls >= frames && samples > 0 && first_pixel == 0xf800);
    size_t n = retro_serialize_size();
    assert(ram && n && n <= 16 * 1024 * 1024);
    void *state = malloc(n);
    assert(state);
    if (strcmp(argv[1], "write") == 0) {
        ram[77] = 42;
        assert(retro_serialize(state, n));
        FILE *out = fopen(argv[2], "wb");
        assert(out && fwrite(state, 1, n, out) == n && !fclose(out));
    } else {
        FILE *in = fopen(argv[2], "rb");
        assert(in && fread(state, 1, n, in) == n && fgetc(in) == EOF && !fclose(in));
    }
    ram[77] = 0;
    assert(retro_unserialize(state, n) && ram[77] == 42);
    free(state);
    size_t size = retro_get_memory_size(RETRO_MEMORY_SAVE_RAM);
    unsigned char *save = retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
    assert(save && size && size <= 131072);
    save[0] = 73;
    void *snapshot = malloc(size);
    assert(snapshot);
    memcpy(snapshot, save, size);
    retro_unload_game();
    assert(retro_load_game(&game) && retro_get_memory_size(RETRO_MEMORY_SAVE_RAM) == size);
    save = retro_get_memory_data(RETRO_MEMORY_SAVE_RAM);
    assert(save);
    memcpy(save, snapshot, size);
    free(snapshot);
    retro_run();
    assert(save[0] == 73);
    printf("frames=%u audio=%u hz=%.4f state=%zu save=%zu\n", frames, samples, av.timing.fps, n, size);
    retro_unload_game();
    retro_deinit();
}
