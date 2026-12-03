#ifndef JKHX_QUICKJS_BRIDGE_H
#define JKHX_QUICKJS_BRIDGE_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

typedef char *(*JkhxNativeDispatchFn)(const char *action, const char *payload, void *user_data);

int64_t jkhx_qjs_create_runtime(int64_t mem_limit, int64_t stack_size);
void jkhx_qjs_destroy_runtime(int64_t rt_ptr);
int64_t jkhx_qjs_create_context(int64_t rt_ptr);
void jkhx_qjs_destroy_context(int64_t ctx_ptr);
void jkhx_qjs_set_timeout(int64_t rt_ptr, int64_t timeout_ms);
char *jkhx_qjs_eval(int64_t ctx_ptr, const char *script, const char *filename, char **out_error);
void jkhx_qjs_register_bridge(int64_t ctx_ptr, JkhxNativeDispatchFn fn, void *user_data);
void jkhx_qjs_free_string(char *ptr);

#ifdef __cplusplus
}
#endif

#endif /* JKHX_QUICKJS_BRIDGE_H */
