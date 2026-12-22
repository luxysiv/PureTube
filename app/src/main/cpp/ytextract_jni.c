#include <dlfcn.h>
#include <jni.h>
#include <pthread.h>
#include <stdlib.h>
#include <string.h>

typedef char* (*yt_extract_fn)(char*);
typedef void (*yt_free_fn)(char*);

static pthread_once_t g_once = PTHREAD_ONCE_INIT;
static yt_extract_fn g_extract = NULL;
static yt_free_fn g_free = NULL;
static char g_init_error[256] = {0};

static void set_init_error(const char* prefix, const char* detail) {
    size_t pos = 0;
    for (; prefix && *prefix && pos + 1 < sizeof(g_init_error); ++prefix) {
        g_init_error[pos++] = *prefix;
    }
    for (; detail && *detail && pos + 1 < sizeof(g_init_error); ++detail) {
        char c = *detail;
        /* Chỉ giữ ký tự an toàn trong JSON string. */
        if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') ||
            (c >= '0' && c <= '9') || c == ' ' || c == ':' || c == '/' ||
            c == '_' || c == '-' || c == '.') {
            g_init_error[pos++] = c;
        }
    }
    g_init_error[pos] = '\0';
}

static void resolve_symbols(void) {
    /* Java đã gọi System.loadLibrary("ytextract") trước khi gọi hàm này.
       RTLD_NOLOAD lấy handle đang nạp; fallback dlopen phòng trường hợp chỉ
       có libytextract.so trong jniLibs mà chưa được load. */
    void* handle = dlopen("libytextract.so", RTLD_NOW | RTLD_NOLOAD);
    if (!handle) {
        handle = dlopen("libytextract.so", RTLD_NOW);
    }
    if (!handle) {
        set_init_error("dlopen: ", dlerror());
        return;
    }
    g_extract = (yt_extract_fn)dlsym(handle, "YtExtract");
    g_free = (yt_free_fn)dlsym(handle, "YtFree");
    if (!g_extract || !g_free) {
        set_init_error("dlsym: YtExtract/YtFree missing", NULL);
        g_extract = NULL;
        g_free = NULL;
    }
}

JNIEXPORT jstring JNICALL
Java_com_luxysiv_puretube_data_repository_YtExtractBridge_nativeExtract(
        JNIEnv* env, jclass clazz, jstring videoId) {
    (void)clazz;
    if (videoId == NULL) return NULL;

    pthread_once(&g_once, resolve_symbols);
    if (!g_extract || !g_free) {
        const char* msg = g_init_error[0] ? g_init_error : "libytextract.so not loaded";
        char buf[320];
        snprintf(buf, sizeof(buf), "{\"error\":\"%s\"}", msg);
        return (*env)->NewStringUTF(env, buf);
    }

    const char* id = (*env)->GetStringUTFChars(env, videoId, NULL);
    if (id == NULL) return NULL;
    char* json = g_extract((char*)id);
    (*env)->ReleaseStringUTFChars(env, videoId, id);
    if (json == NULL) {
        return (*env)->NewStringUTF(env, "{\"error\":\"YtExtract returned null\"}");
    }
    jstring result = (*env)->NewStringUTF(env, json);
    g_free(json);
    return result;
}
