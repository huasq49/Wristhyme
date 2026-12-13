/* SPDX-License-Identifier: AGPL-3.0-or-later */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <time.h>
#include "quickjs/quickjs.h"

typedef struct {
    JNIEnv *env;
    jobject host;
    jmethodID dispatch;
    int64_t deadline;
} Bridge;

static int64_t millis(void) {
    struct timespec now;
    clock_gettime(CLOCK_MONOTONIC, &now);
    return (int64_t)now.tv_sec * 1000 + now.tv_nsec / 1000000;
}

static int interrupted(JSRuntime *runtime, void *opaque) {
    (void)runtime;
    return millis() >= ((Bridge *)opaque)->deadline;
}

static JSValue call_host(JSContext *ctx, JSValueConst this_value, int argc, JSValueConst *argv) {
    (void)this_value;
    Bridge *bridge = JS_GetContextOpaque(ctx);
    JNIEnv *env = bridge->env;
    if (argc != 1 || millis() >= bridge->deadline)
        return JS_ThrowInternalError(ctx, "Plugin request expired");
    size_t size;
    const char *request = JS_ToCStringLen(ctx, &size, argv[0]);
    if (!request) return JS_EXCEPTION;
    if (size > 512 * 1024) {
        JS_FreeCString(ctx, request);
        return JS_ThrowRangeError(ctx, "Plugin request is too large");
    }
    jbyteArray input = (*env)->NewByteArray(env, (jsize)size);
    if (input) (*env)->SetByteArrayRegion(env, input, 0, (jsize)size, (const jbyte *)request);
    JS_FreeCString(ctx, request);
    if (!input || (*env)->ExceptionCheck(env)) {
        if (input) (*env)->DeleteLocalRef(env, input);
        return JS_EXCEPTION;
    }
    jint remaining = (jint)(bridge->deadline - millis());
    jbyteArray output = (*env)->CallObjectMethod(env, bridge->host, bridge->dispatch, input, remaining);
    (*env)->DeleteLocalRef(env, input);
    if (!output || (*env)->ExceptionCheck(env))
        return JS_ThrowInternalError(ctx, "Plugin host request failed");
    jsize length = (*env)->GetArrayLength(env, output);
    jbyte *bytes = (*env)->GetByteArrayElements(env, output, NULL);
    JSValue value = bytes ? JS_NewStringLen(ctx, (const char *)bytes, length) : JS_EXCEPTION;
    if (bytes) (*env)->ReleaseByteArrayElements(env, output, bytes, JNI_ABORT);
    (*env)->DeleteLocalRef(env, output);
    return value;
}

static int evaluate(JSContext *ctx, JNIEnv *env, jbyteArray source, const char *name) {
    jsize length = (*env)->GetArrayLength(env, source);
    char *bytes = malloc((size_t)length + 1);
    if (!bytes) return 0;
    (*env)->GetByteArrayRegion(env, source, 0, length, (jbyte *)bytes);
    bytes[length] = 0;
    JSValue result = JS_Eval(ctx, bytes, length, name, JS_EVAL_TYPE_GLOBAL);
    free(bytes);
    int success = !JS_IsException(result);
    JS_FreeValue(ctx, result);
    return success;
}

JNIEXPORT jbyteArray JNICALL Java_cn_tolike_watchmusic_LxEngine_execute(
        JNIEnv *env, jobject instance, jobject host, jbyteArray bootstrap,
        jbyteArray script, jbyteArray command) {
    (void)instance;
    jclass type = (*env)->GetObjectClass(env, host);
    jmethodID dispatch = (*env)->GetMethodID(env, type, "dispatch", "([BI)[B");
    (*env)->DeleteLocalRef(env, type);
    if (!dispatch) return NULL;
    Bridge bridge = {env, host, dispatch, millis() + 15000};
    JSRuntime *runtime = JS_NewRuntime();
    if (!runtime) return NULL;
    JS_SetMemoryLimit(runtime, 20 * 1024 * 1024);
    JS_SetMaxStackSize(runtime, 256 * 1024);
    JS_SetInterruptHandler(runtime, interrupted, &bridge);
    JSContext *ctx = JS_NewContext(runtime);
    jbyteArray output = NULL;
    if (!ctx) goto finish;
    JS_SetContextOpaque(ctx, &bridge);
    JSValue global = JS_GetGlobalObject(ctx);
    JS_SetPropertyStr(ctx, global, "__wristhymeHost", JS_NewCFunction(ctx, call_host, "__wristhymeHost", 1));
    if (!evaluate(ctx, env, bootstrap, "lx.js") ||
        !evaluate(ctx, env, script, "plugin.js")) goto release;
    JSContext *job_context;
    for (int step = 0; step < 2000 && !interrupted(runtime, &bridge); ++step) {
        int pending = JS_ExecutePendingJob(runtime, &job_context);
        if (pending < 0) goto release;
        if (!pending) break;
    }
    if (interrupted(runtime, &bridge) || !evaluate(ctx, env, command, "action.js")) goto release;
    for (int step = 0; step < 2000 && !interrupted(runtime, &bridge); ++step) {
        int pending = JS_ExecutePendingJob(runtime, &job_context);
        if (pending < 0) break;
        if (!pending) break;
    }
    JSValue result = JS_GetPropertyStr(ctx, global, "__wristhymeResult");
    if (JS_IsString(result)) {
        size_t length;
        const char *value = JS_ToCStringLen(ctx, &length, result);
        if (value && length <= 65536) {
            output = (*env)->NewByteArray(env, (jsize)length);
            if (output) (*env)->SetByteArrayRegion(env, output, 0, (jsize)length, (const jbyte *)value);
        }
        if (value) JS_FreeCString(ctx, value);
    }
    JS_FreeValue(ctx, result);
release:
    JS_FreeValue(ctx, global);
    JS_FreeContext(ctx);
finish:
    JS_FreeRuntime(runtime);
    return output;
}
