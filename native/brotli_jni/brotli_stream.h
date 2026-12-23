#ifndef PEAZIP_BROTLI_STREAM_H
#define PEAZIP_BROTLI_STREAM_H

/* 返回写入字节数；<0 表示错误 */
long br_compress_file(const char *src, const char *dst, int quality);
long br_decompress_file(const char *src, const char *dst);

#endif
