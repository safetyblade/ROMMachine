#ifndef CARTDECK_RUNTIME_H
#define CARTDECK_RUNTIME_H
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
/* Proposed ABI v1. No implemented engine is implied. HWND is borrowed for session lifetime.
 * Calls are serialized on host control thread; engine owns timing and audio.
 * Stop must release all input, surface references and worker threads. */
#define CD_RUNTIME_ABI 1u
typedef struct cd_session cd_session;
typedef enum { CD_OK=0, CD_UNSUPPORTED=1, CD_INVALID=2, CD_ENGINE_ERROR=3 } cd_result;
uint32_t cd_runtime_abi(void);
cd_result cd_open(const char* engine_id, const wchar_t* media_path, void* hwnd, cd_session** out);
cd_result cd_resize(cd_session* session, uint32_t width, uint32_t height);
cd_result cd_input(cd_session* session, uint32_t port, uint32_t control, float value);
cd_result cd_pause(cd_session* session, int paused);
cd_result cd_close(cd_session* session);
#ifdef __cplusplus
}
#endif
#endif
