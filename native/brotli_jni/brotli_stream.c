/* Brotli 流式文件编解码（与 JNI 解耦，便于在本机用 host 编译做回归测试） */
#include "brotli_stream.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <brotli/encode.h>
#include <brotli/decode.h>

#define BUF_SIZE (1u << 16)

long br_compress_file(const char *src, const char *dst, int quality) {
    FILE *in = fopen(src, "rb");
    if (!in) return -2;
    FILE *out = fopen(dst, "wb");
    if (!out) { fclose(in); return -3; }

    long src_size = 0;
    if (fseek(in, 0, SEEK_END) == 0) src_size = ftell(in);
    fseek(in, 0, SEEK_SET);

    BrotliEncoderState *st = BrotliEncoderCreateInstance(NULL, NULL, NULL);
    if (!st) { fclose(in); fclose(out); return -4; }
    BrotliEncoderSetParameter(st, BROTLI_PARAM_QUALITY, (uint32_t) quality);
    BrotliEncoderSetParameter(st, BROTLI_PARAM_LGWIN, 22);
    BrotliEncoderSetParameter(st, BROTLI_PARAM_MODE, BROTLI_MODE_GENERIC);
    if (src_size > 0) BrotliEncoderSetParameter(st, BROTLI_PARAM_SIZE_HINT, (uint32_t) src_size);

    uint8_t *ibuf = (uint8_t *) malloc(BUF_SIZE);
    uint8_t *obuf = (uint8_t *) malloc(BUF_SIZE);
    size_t avail_in = 0;
    const uint8_t *next_in = ibuf;
    int eof = 0;
    long total = 0;
    int ok = 1;

    for (;;) {
        if (avail_in == 0 && !eof) {
            size_t n = fread(ibuf, 1, BUF_SIZE, in);
            if (n == 0) {
                if (ferror(in)) { ok = 0; break; }
                eof = 1;
            } else {
                avail_in = n;
                next_in = ibuf;
            }
        }
        size_t avail_out = BUF_SIZE;
        uint8_t *next_out = obuf;
        BROTLI_BOOL ret = BrotliEncoderCompressStream(st,
                eof ? BROTLI_OPERATION_FINISH : BROTLI_OPERATION_PROCESS,
                &avail_in, &next_in, &avail_out, &next_out, NULL);
        if (!ret) { ok = 0; break; }
        size_t produced = BUF_SIZE - avail_out;
        if (produced) {
            if (fwrite(obuf, 1, produced, out) != produced) { ok = 0; break; }
            total += (long) produced;
        }
        if (eof && BrotliEncoderIsFinished(st)) break;
    }

    free(ibuf);
    free(obuf);
    BrotliEncoderDestroyInstance(st);
    fclose(in);
    fclose(out);
    return ok ? total : -5;
}

long br_decompress_file(const char *src, const char *dst) {
    FILE *in = fopen(src, "rb");
    if (!in) return -2;
    FILE *out = fopen(dst, "wb");
    if (!out) { fclose(in); return -3; }

    BrotliDecoderState *st = BrotliDecoderCreateInstance(NULL, NULL, NULL);
    if (!st) { fclose(in); fclose(out); return -4; }

    uint8_t *ibuf = (uint8_t *) malloc(BUF_SIZE);
    uint8_t *obuf = (uint8_t *) malloc(BUF_SIZE);
    size_t avail_in = 0;
    const uint8_t *next_in = ibuf;
    int eof = 0;
    long total = 0;
    int ok = 0;

    for (;;) {
        if (avail_in == 0 && !eof) {
            size_t n = fread(ibuf, 1, BUF_SIZE, in);
            if (n == 0) {
                if (ferror(in)) break;
                eof = 1;
            } else {
                avail_in = n;
                next_in = ibuf;
            }
        }
        size_t avail_out = BUF_SIZE;
        uint8_t *next_out = obuf;
        BrotliDecoderResult res = BrotliDecoderDecompressStream(st,
                &avail_in, &next_in, &avail_out, &next_out, NULL);
        size_t produced = BUF_SIZE - avail_out;
        if (produced) {
            if (fwrite(obuf, 1, produced, out) != produced) break;
            total += (long) produced;
        }
        if (res == BROTLI_DECODER_RESULT_SUCCESS) { ok = 1; break; }
        if (res == BROTLI_DECODER_RESULT_ERROR) break;
        if (res == BROTLI_DECODER_RESULT_NEEDS_MORE_INPUT && eof) break;
    }

    free(ibuf);
    free(obuf);
    BrotliDecoderDestroyInstance(st);
    fclose(in);
    fclose(out);
    return ok ? total : -6;
}
