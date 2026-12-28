// CARTDECK decoder adapter based on jmacd/xdelta 3422850e xdelta3-lzma.h (Apache-2.0).
// The pinned Android libarchive JNI library also exports the liblzma public C ABI.
// Keep one bounded XZ stream per VCDIFF section across sync-flushed windows.
#include <dlfcn.h>

typedef struct {
  const uint8_t *next_in;
  size_t avail_in;
  uint64_t total_in;
  uint8_t *next_out;
  size_t avail_out;
  uint64_t total_out;
  const void *allocator;
  void *internal, *reserved[4];
  uint64_t seek_pos, reserved_int2;
  size_t reserved_int3, reserved_int4;
  int reserved_enum1, reserved_enum2;
} cart_lzma_stream;
_Static_assert(sizeof(cart_lzma_stream) == 136, "ARM64 liblzma ABI");

typedef struct {
  cart_lzma_stream state;
  void *library;
  int (*code)(cart_lzma_stream *, int);
  void (*end)(cart_lzma_stream *);
} xd3_lzma_stream;

static xd3_sec_stream *xd3_lzma_alloc(xd3_stream *stream) {
  xd3_lzma_stream *s = xd3_alloc(stream, sizeof(*s), 1);
  if (s) memset(s, 0, sizeof(*s));
  return (xd3_sec_stream *)s;
}

static void xd3_lzma_destroy(xd3_stream *stream, xd3_sec_stream *opaque) {
  xd3_lzma_stream *s = (xd3_lzma_stream *)opaque;
  if (!s) return;
  if (s->end) s->end(&s->state);
  if (s->library) dlclose(s->library);
  xd3_free(stream, s);
}

static int xd3_lzma_init(xd3_stream *stream, xd3_lzma_stream *s, int encode) {
  if (encode) return XD3_INVALID;
#ifdef __ANDROID__
  s->library = dlopen("libarchive-jni.so", RTLD_NOW | RTLD_LOCAL);
#else
  s->library = dlopen("liblzma.so.5", RTLD_NOW | RTLD_LOCAL);
#endif
  if (!s->library) return XD3_INVALID;
  int (*init)(cart_lzma_stream *, uint64_t, uint32_t) = dlsym(s->library, "lzma_stream_decoder");
  s->code = dlsym(s->library, "lzma_code");
  s->end = dlsym(s->library, "lzma_end");
  if (!init || !s->code || !s->end || init(&s->state, 40ULL << 20, 0)) {
    stream->msg = "LZMA decoder unavailable";
    return XD3_INVALID;
  }
  return 0;
}

static int xd3_decode_lzma(xd3_stream *stream, xd3_lzma_stream *s,
                           const uint8_t **in, const uint8_t *in_end,
                           uint8_t **out, const uint8_t *out_end) {
  cart_lzma_stream *z = &s->state;
  z->next_in = *in;
  z->avail_in = in_end - *in;
  z->next_out = *out;
  z->avail_out = out_end - *out;
  while (z->avail_out) {
    size_t before = z->avail_in;
    size_t space = z->avail_out;
    if (s->code(z, 0) || (before == z->avail_in && space == z->avail_out)) {
      stream->msg = "invalid LZMA section";
      return XD3_INVALID_INPUT;
    }
  }
  *in = z->next_in;
  *out = z->next_out;
  return 0;
}
