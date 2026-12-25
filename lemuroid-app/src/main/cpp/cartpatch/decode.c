// CARTPATCH, decoder only. Never process paths or commands from VCDIFF application headers.
#include "upstream/xdelta3.h"
#include <stdio.h>
#include <stdlib.h>
#include <sys/types.h>

#define BLOCK 65536
#define LIMIT (192UL << 20)
typedef union { size_t size; max_align_t alignment; } Header;
static void *bounded(void *opaque, size_t count, usize_t size) {
  size_t *used = opaque;
  if (!count || !size || size > (LIMIT - *used) / count) return NULL;
  size_t bytes = count * size;
  Header *p = malloc(sizeof(Header) + bytes);
  if (!p) return NULL;
  p->size = bytes;
  *used += bytes;
  return p + 1;
}
static void release(void *opaque, void *address) {
  if (!address) return;
  Header *p = (Header *)address - 1;
  *(size_t *)opaque -= p->size;
  free(p);
}

typedef int (*Monitor)(void *, long long);
static int decode(FILE *base, FILE *patch, FILE *out, long long limit, Monitor progress, void *data) {
  xd3_stream stream = {0};
  xd3_config config;
  xd3_source src = {0};
  size_t used = 0;
  xd3_init_config(&config, 0);
  config.alloc = bounded;
  config.freef = release;
  config.opaque = &used;
  unsigned char *buf = malloc(BLOCK * 2);
  int ok = 0;
  if (!buf || !base || !patch || !out || limit <= 0 || fseeko(base, 0, SEEK_END)) goto done;
  off_t length = ftello(base);
  src.blksize = BLOCK;
  src.curblkno = (xoff_t)-1;
  if (length <= 0 || xd3_config_stream(&stream, &config) ||
      xd3_set_source_and_size(&stream, &src, length)) goto done;
  for (;;) {
    if (!progress(data, ftello(patch))) goto done;
    switch (xd3_decode_input(&stream)) {
    case XD3_INPUT: {
      size_t got = fread(buf, 1, BLOCK, patch);
      if (ferror(patch)) goto done;
      if (!got) {
        ok = stream.total_out > 0 && !xd3_close_stream(&stream) && !fflush(out);
        goto done;
      }
      if (got < BLOCK) xd3_set_flags(&stream, stream.flags | XD3_FLUSH);
      xd3_avail_input(&stream, buf, got);
      break;
    }
    case XD3_GETSRCBLK:
      if (src.getblkno > (uint64_t)(length - 1) / BLOCK ||
          fseeko(base, src.getblkno * BLOCK, SEEK_SET)) goto done;
      src.curblk = buf + BLOCK;
      src.onblk = fread(buf + BLOCK, 1, BLOCK, base);
      if (!src.onblk || ferror(base)) goto done;
      src.curblkno = src.getblkno;
      break;
    case XD3_OUTPUT:
      if (stream.avail_out > (uint64_t)limit ||
          fwrite(stream.next_out, 1, stream.avail_out, out) != stream.avail_out) goto done;
      limit -= stream.avail_out;
      xd3_consume_output(&stream);
      break;
    case XD3_GOTHEADER: case XD3_WINSTART: case XD3_WINFINISH: break;
    default: goto done;
    }
  }
done:
  xd3_free_stream(&stream);
  free(buf);
  return ok;
}

#include <jni.h>
typedef struct { JNIEnv *env; jobject obj; jmethodID method; } Callback;
static int report(void *data, long long offset) {
  Callback *c = data;
  JNIEnv *env = c->env;
  jboolean proceed = (*env)->CallBooleanMethod(env, c->obj, c->method, (jlong)offset);
  return !(*env)->ExceptionCheck(env) && proceed;
}
JNIEXPORT jboolean JNICALL Java_com_swordfish_lemuroid_app_mobile_feature_cartvault_Xdelta_apply(
    JNIEnv *env, jobject obj, jstring source, jstring delta, jstring target, jlong limit) {
  Callback cb = {env, obj, (*env)->GetMethodID(env, (*env)->GetObjectClass(env,obj), "progress", "(J)Z")};
  if (!cb.method) return JNI_FALSE;
  jstring names[] = {source, delta, target};
  FILE *files[3] = {0};
  for (int i = 0; i < 3; i++) {
    const char *path = (*env)->GetStringUTFChars(env, names[i], NULL);
    if (!path) break;
    files[i] = fopen(path, i == 2 ? "wbx" : "rb");
    (*env)->ReleaseStringUTFChars(env, names[i], path);
    if (!files[i]) break;
  }
  int ok = decode(files[0], files[1], files[2], limit, report, &cb);
  for (int i = 0; i < 3; i++) if (files[i] && fclose(files[i])) ok = 0;
  return ok;
}

// Bounded one-shot RVZ frames. Resolve only the codecs packaged with CARTDECK.
#include <dlfcn.h>
JNIEXPORT jboolean JNICALL Java_com_swordfish_lemuroid_app_mobile_feature_cartvault_Xdelta_unpack(
    JNIEnv *env, jobject self, jint codec, jbyteArray input, jbyteArray output) {
  size_t n = (*env)->GetArrayLength(env, input), m = (*env)->GetArrayLength(env, output);
  if (!n || !m || n > (8u << 20) || m > (8u << 20)) return JNI_FALSE;
  void *lib = dlopen("libarchive-jni.so", RTLD_NOW | RTLD_LOCAL);
  if (!lib) return JNI_FALSE;
  jbyte *src = (*env)->GetByteArrayElements(env, input, NULL);
  jbyte *dst = src ? (*env)->GetByteArrayElements(env, output, NULL) : NULL;
  int ok = 0;
  if (dst && codec == 5) {
    size_t (*unpack)(void *, size_t, const void *, size_t) = dlsym(lib,"ZSTD_decompress");
    size_t (*size)(const void *, size_t) = dlsym(lib,"ZSTD_findFrameCompressedSize");
    ok = unpack && size && size(src, n) == n && unpack(dst, m, src, n) == m;
  } else if (dst && codec == 2) {
    int (*unpack)(char *, unsigned *, char *, unsigned, int, int) =
        dlsym(lib,"BZ2_bzBuffToBuffDecompress");
    unsigned len = m;
    ok = unpack && !unpack((char *)dst, &len, (char *)src, n, 0, 0) && len == m;
  }
  if (dst) (*env)->ReleaseByteArrayElements(env, output, dst, ok ? 0 : JNI_ABORT);
  if (src) (*env)->ReleaseByteArrayElements(env, input, src, JNI_ABORT);
  dlclose(lib);
  return ok;
}
