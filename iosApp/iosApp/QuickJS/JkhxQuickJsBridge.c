#include "JkhxQuickJsBridge.h"
#include "quickjs.h"

#include <stdbool.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

typedef struct {
    JSRuntime *rt;
    int64_t deadline_ms;
    bool timeout_triggered;
    JkhxNativeDispatchFn dispatch_fn;
    void *user_data;
} JkhxRuntimeUserData;

static int64_t jkhx_qjs_time_ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000 + (ts.tv_nsec / 1000000);
}

static int jkhx_qjs_interrupt_handler(JSContext *ctx, void *opaque) {
    (void)ctx;
    JkhxRuntimeUserData *data = (JkhxRuntimeUserData *)opaque;
    if (data && data->deadline_ms > 0) {
        if (jkhx_qjs_time_ms() > data->deadline_ms) {
            data->timeout_triggered = true;
            return 1;
        }
    }
    return 0;
}

static char *jkhx_strdup(const char *s) {
    if (!s) return NULL;
    size_t len = strlen(s);
    char *copy = (char *)malloc(len + 1);
    if (copy) {
        memcpy(copy, s, len + 1);
    }
    return copy;
}

static char *jkhx_get_exception_str(JSContext *ctx) {
    JSValue exception = JS_GetException(ctx);
    const char *str = JS_ToCString(ctx, exception);
    char *result = str ? jkhx_strdup(str) : jkhx_strdup("Unknown JavaScript error");
    if (str) JS_FreeCString(ctx, str);
    JS_FreeValue(ctx, exception);
    return result;
}

static void jkhx_run_pending_jobs(JSContext *ctx) {
    JSRuntime *rt = JS_GetRuntime(ctx);
    JSContext *pctx = NULL;
    while (JS_ExecutePendingJob(rt, &pctx) > 0) {
        // Drain microtask queue
    }
}

int64_t jkhx_qjs_create_runtime(int64_t mem_limit, int64_t stack_size) {
    JSRuntime *rt = JS_NewRuntime();
    if (!rt) return 0;

    if (mem_limit > 0) {
        JS_SetMemoryLimit(rt, (size_t)mem_limit);
    }
    if (stack_size > 0) {
        JS_SetMaxStackSize(rt, (size_t)stack_size);
    } else {
        JS_SetMaxStackSize(rt, 0);
    }

    JkhxRuntimeUserData *data = (JkhxRuntimeUserData *)calloc(1, sizeof(JkhxRuntimeUserData));
    if (data) {
        data->rt = rt;
        JS_SetRuntimeOpaque(rt, data);
        JS_SetInterruptHandler(rt, jkhx_qjs_interrupt_handler, data);
    }

    return (int64_t)(uintptr_t)rt;
}

void jkhx_qjs_destroy_runtime(int64_t rt_ptr) {
    JSRuntime *rt = (JSRuntime *)(uintptr_t)rt_ptr;
    if (!rt) return;
    JS_UpdateStackTop(rt);
    JkhxRuntimeUserData *data = (JkhxRuntimeUserData *)JS_GetRuntimeOpaque(rt);
    if (data) {
        free(data);
    }
    JS_FreeRuntime(rt);
}

int64_t jkhx_qjs_create_context(int64_t rt_ptr) {
    JSRuntime *rt = (JSRuntime *)(uintptr_t)rt_ptr;
    if (!rt) return 0;
    JS_UpdateStackTop(rt);
    JSContext *ctx = JS_NewContext(rt);
    return (int64_t)(uintptr_t)ctx;
}

void jkhx_qjs_destroy_context(int64_t ctx_ptr) {
    JSContext *ctx = (JSContext *)(uintptr_t)ctx_ptr;
    if (!ctx) return;
    JSRuntime *rt = JS_GetRuntime(ctx);
    if (rt) JS_UpdateStackTop(rt);
    JS_FreeContext(ctx);
}

void jkhx_qjs_set_timeout(int64_t rt_ptr, int64_t timeout_ms) {
    JSRuntime *rt = (JSRuntime *)(uintptr_t)rt_ptr;
    if (!rt) return;
    JS_UpdateStackTop(rt);
    JkhxRuntimeUserData *data = (JkhxRuntimeUserData *)JS_GetRuntimeOpaque(rt);
    if (!data) return;

    if (timeout_ms > 0) {
        data->deadline_ms = jkhx_qjs_time_ms() + timeout_ms;
        data->timeout_triggered = false;
    } else {
        data->deadline_ms = 0;
        data->timeout_triggered = false;
    }
}

char *jkhx_qjs_eval(int64_t ctx_ptr, const char *script, const char *filename, char **out_error) {
    if (out_error) *out_error = NULL;
    JSContext *ctx = (JSContext *)(uintptr_t)ctx_ptr;
    if (!ctx || !script) {
        if (out_error) *out_error = jkhx_strdup("Invalid QuickJS context or script");
        return NULL;
    }

    JSRuntime *rt = JS_GetRuntime(ctx);
    if (rt) {
        // Guard against coroutine thread hops across Dispatchers.IO / Default
        JS_UpdateStackTop(rt);
    }

    const char *safe_filename = filename ? filename : "<eval>";
    JSValue val = JS_Eval(ctx, script, strlen(script), safe_filename, JS_EVAL_TYPE_GLOBAL);

    if (JS_IsException(val)) {
        if (out_error) *out_error = jkhx_get_exception_str(ctx);
        return NULL;
    }

    jkhx_run_pending_jobs(ctx);

    JSValue final_val = val;
    if (JS_IsPromise(val)) {
        JSPromiseStateEnum state = JS_PromiseState(ctx, val);
        if (state == JS_PROMISE_REJECTED) {
            JSValue err_val = JS_PromiseResult(ctx, val);
            const char *err_str = JS_ToCString(ctx, err_val);
            if (out_error) {
                *out_error = err_str ? jkhx_strdup(err_str) : jkhx_strdup("Promise rejected");
            }
            if (err_str) JS_FreeCString(ctx, err_str);
            JS_FreeValue(ctx, err_val);
            JS_FreeValue(ctx, val);
            return NULL;
        } else if (state == JS_PROMISE_FULFILLED) {
            final_val = JS_PromiseResult(ctx, val);
            JS_FreeValue(ctx, val);
        } else {
            if (out_error) *out_error = jkhx_strdup("Promise did not resolve");
            JS_FreeValue(ctx, val);
            return NULL;
        }
    }

    if (JS_IsString(final_val)) {
        const char *str = JS_ToCString(ctx, final_val);
        char *result = str ? jkhx_strdup(str) : jkhx_strdup("null");
        if (str) JS_FreeCString(ctx, str);
        JS_FreeValue(ctx, final_val);
        return result;
    }

    JSValue json_val = JS_JSONStringify(ctx, final_val, JS_UNDEFINED, JS_UNDEFINED);
    JS_FreeValue(ctx, final_val);

    if (JS_IsException(json_val) || JS_IsUndefined(json_val)) {
        JS_FreeValue(ctx, json_val);
        return jkhx_strdup("null");
    }

    const char *json_str = JS_ToCString(ctx, json_val);
    char *result = json_str ? jkhx_strdup(json_str) : jkhx_strdup("null");
    if (json_str) JS_FreeCString(ctx, json_str);
    JS_FreeValue(ctx, json_val);
    return result;
}

static JSValue jkhx_native_dispatch(JSContext *ctx, JSValueConst this_val, int argc, JSValueConst *argv) {
    (void)this_val;
    if (argc < 2) return JS_UNDEFINED;

    JSRuntime *rt = JS_GetRuntime(ctx);
    JkhxRuntimeUserData *data = (JkhxRuntimeUserData *)JS_GetRuntimeOpaque(rt);
    if (!data || !data->dispatch_fn) return JS_UNDEFINED;

    const char *action = JS_ToCString(ctx, argv[0]);
    const char *payload = JS_ToCString(ctx, argv[1]);

    char *res_cstr = data->dispatch_fn(
        action ? action : "",
        payload ? payload : "",
        data->user_data
    );

    if (action) JS_FreeCString(ctx, action);
    if (payload) JS_FreeCString(ctx, payload);

    const char *safe_res = res_cstr ? res_cstr : "null";
    JSValue ret_val = JS_ParseJSON(ctx, safe_res, strlen(safe_res), "<bridge>");
    if (res_cstr) {
        free(res_cstr);
    }
    return ret_val;
}

void jkhx_qjs_register_bridge(int64_t ctx_ptr, JkhxNativeDispatchFn fn, void *user_data) {
    JSContext *ctx = (JSContext *)(uintptr_t)ctx_ptr;
    if (!ctx) return;

    JSRuntime *rt = JS_GetRuntime(ctx);
    if (rt) {
        JS_UpdateStackTop(rt);
        JkhxRuntimeUserData *data = (JkhxRuntimeUserData *)JS_GetRuntimeOpaque(rt);
        if (data) {
            data->dispatch_fn = fn;
            data->user_data = user_data;
        }
    }

    JSValue global_obj = JS_GetGlobalObject(ctx);
    JSValue js_fn = JS_NewCFunction(ctx, jkhx_native_dispatch, "__native_dispatch", 2);
    JS_SetPropertyStr(ctx, global_obj, "__native_dispatch", js_fn);
    JS_FreeValue(ctx, global_obj);
}

void jkhx_qjs_free_string(char *ptr) {
    if (ptr) {
        free(ptr);
    }
}
