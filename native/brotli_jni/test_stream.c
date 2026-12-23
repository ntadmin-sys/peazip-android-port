#include "brotli_stream.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static int make_file(const char *p, long n, int kind) {
    FILE *f = fopen(p, "wb");
    if (!f) return 1;
    for (long i = 0; i < n; i++) {
        unsigned char b;
        if (kind == 0) b = (unsigned char) (i * 31 + (i / 97));      /* 半随机 */
        else if (kind == 1) b = (unsigned char) 'A';                  /* 全重复 */
        else b = (unsigned char) (rand() & 0xff);                     /* 随机 */
        fputc(b, f);
    }
    fclose(f);
    return 0;
}

static long file_size(const char *p) {
    FILE *f = fopen(p, "rb");
    if (!f) return -1;
    fseek(f, 0, SEEK_END);
    long n = ftell(f);
    fclose(f);
    return n;
}

static int same_file(const char *a, const char *b) {
    FILE *fa = fopen(a, "rb"), *fb = fopen(b, "rb");
    if (!fa || !fb) { if (fa) fclose(fa); if (fb) fclose(fb); return 0; }
    long na = file_size(a), nb = file_size(b);
    if (na != nb) { fclose(fa); fclose(fb); return 0; }
    int ok = 1;
    for (long i = 0; i < na; i++) {
        if (fgetc(fa) != fgetc(fb)) { ok = 0; break; }
    }
    fclose(fa);
    fclose(fb);
    return ok;
}

int main(void) {
    long sizes[] = {0, 1, 1000, 300000, 5000000};
    int fails = 0;
    for (int s = 0; s < 5; s++) {
        for (int kind = 0; kind < 3; kind++) {
            char src[64], br[64], back[64];
            snprintf(src, sizeof src, "/tmp/brt/in_%ld_%d.bin", sizes[s], kind);
            snprintf(br, sizeof br, "/tmp/brt/c_%ld_%d.br", sizes[s], kind);
            snprintf(back, sizeof back, "/tmp/brt/out_%ld_%d.bin", sizes[s], kind);
            make_file(src, sizes[s], kind);
            long c = br_compress_file(src, br, 5);
            long d = br_decompress_file(br, back);
            int ok = (c >= 0) && (d == sizes[s]) && same_file(src, back);
            printf("%-8ld kind=%d  compressed=%ld  decompressed=%ld  %s\n",
                   sizes[s], kind, c, d, ok ? "OK" : "FAIL");
            if (!ok) fails++;
        }
    }
    /* 不能解压的内容必须报错，而不是产出垃圾 */
    make_file("/tmp/brt/junk.bin", 4096, 2);
    long bad = br_decompress_file("/tmp/brt/junk.bin", "/tmp/brt/junk.out");
    printf("junk input -> %ld (%s)\n", bad, bad < 0 ? "rejected OK" : "FAIL, should reject");
    if (bad >= 0) fails++;
    printf("\n%d failure(s)\n", fails);
    return fails ? 1 : 0;
}
