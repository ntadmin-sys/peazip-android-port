/* Brotli JNI 封装：把 brotli_stream 的两个函数暴露给 Kotlin。
 * 7-Zip 不提供 Brotli，因此这一支完全走本机原生库，与 7zz 无关。 */
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "brotli_stream.h"

static char *dup_str(JNIEnv *env, jstring s) {
    const char *c = (*env)->GetStringUTFChars(env, s, NULL);
    if (!c) return NULL;
    char *r = strdup(c);
    (*env)->ReleaseStringUTFChars(env, s, c);
    return r;
}

JNIEXPORT jlong JNICALL
Java_com_peazip_android_core_BrotliCodec_compressFile(JNIEnv *env, jobject thiz,
                                                     jstring jsrc, jstring jdst, jint quality) {
    char *src = dup_str(env, jsrc);
    char *dst = dup_str(env, jdst);
    if (!src || !dst) { free(src); free(dst); return -10; }
    long r = br_compress_file(src, dst, quality);
    free(src);
    free(dst);
    return r;
}

JNIEXPORT jlong JNICALL
Java_com_peazip_android_core_BrotliCodec_decompressFile(JNIEnv *env, jobject thiz,
                                                       jstring jsrc, jstring jdst) {
    char *src = dup_str(env, jsrc);
    char *dst = dup_str(env, jdst);
    if (!src || !dst) { free(src); free(dst); return -10; }
    long r = br_decompress_file(src, dst);
    free(src);
    free(dst);
    return r;
}
