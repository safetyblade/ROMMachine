#include "libretro.h"
#include <stdarg.h>
extern int dprintf(int, const char *, ...),
    vdprintf(int, const char *, va_list), strcmp(const char *, const char *);
extern void _exit(int);
extern unsigned alarm(unsigned);
extern char *getenv(const char *);
static void logit(enum retro_log_level level, const char *fmt, ...) {
  va_list args;
  va_start(args, fmt);
  vdprintf(2, fmt, args);
  va_end(args);
}
static bool env(unsigned cmd, void *data) {
  struct retro_variable *var = data;
  switch (cmd) {
  case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
    ((struct retro_log_callback *)data)->log = logit;
    return true;
  case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
  case RETRO_ENVIRONMENT_GET_CORE_ASSETS_DIRECTORY:
    *(char **)data = getenv("SYS");
    return true;
  case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
    *(char **)data = getenv("SAVE");
    return true;
  case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
    return true;
  case RETRO_ENVIRONMENT_GET_VARIABLE:
    if (!strcmp(var->key, "dolphin_renderer"))
      var->value = "Null";
    else if (!strcmp(var->key, "dolphin_cpu_core"))
      var->value = "0";
    else if (!strcmp(var->key, "dolphin_main_cpu_thread") ||
             !strcmp(var->key, "dolphin_fastmem"))
      var->value = "disabled";
    else
      return false;
    return true;
  default:
    return false;
  }
}
static void poll(void) {}
#ifdef PORT_TEST
#include "ports.h"
#else
static int16_t input(unsigned a, unsigned b, unsigned c, unsigned d) {
  return 0;
}
#endif
static size_t audio(const int16_t *a, size_t n) { return n; }
static void video(const void *a, unsigned b, unsigned c, size_t d) {}
extern int pthread_create(long *, void *, void *(*)(void *), void *),
    usleep(unsigned);
static void *watch(void *arg) {
  for (int i = 0; i < 200; i++) {
    usleep(100000);
    unsigned char *p = retro_get_memory_data(RETRO_MEMORY_SYSTEM_RAM);
    if (p && retro_get_memory_size(RETRO_MEMORY_SYSTEM_RAM) >= 0x124020) {
      if (i % 20 && !p[0x123457])
        continue;
      dprintf(2, "id %.6s\n", p);
      p += 0x123450;
      dprintf(2, "mem %02x%02x%02x%02x exec %02x\n", p[0], p[1], p[2], p[3],
              p[7]);
      if (p[7] == 42) {
        // The apploader copied 32 FST bytes. Two entries precede the name.
        const unsigned char *name = p + (0x124018 - 0x123450);
        dprintf(2, "fst: %02x%02x%02x%02x%02x%02x%02x%02x\n", name[0], name[1],
                name[2], name[3], name[4], name[5], name[6], name[7]);
        dprintf(2, "race: %.4s\n", p + 16);
#ifdef PORT_TEST
        if (i < 10 || !read_ports(p - 0x123450)) continue;
#endif
        _exit(0);
      }
    }
  }
  _exit(3);
  return 0;
}
void _start(void) {
  alarm(45);
  dprintf(2, "probe %s\n", getenv("GAME"));
  retro_set_environment(env);
  retro_set_input_state(input);
  retro_set_input_poll(poll);
  retro_set_video_refresh(video);
  retro_set_audio_sample_batch(audio);
  retro_init();
  struct retro_game_info game = {.path = getenv("GAME")};
  if (!retro_load_game(&game))
    _exit(2);
  dprintf(2, "game loaded\n");
  struct retro_system_av_info av;
  retro_get_system_av_info(&av);
  long id;
  pthread_create(&id, 0, watch, 0);
#ifdef PORT_TEST
  for (unsigned port = 0; port < 4; ++port)
    retro_set_controller_port_device(port, getenv("OLD") ? 1 : 1537);
#endif
  for (;;)
    retro_run();
}
