/* Android/Bionic 要求可执行文件的 TLS 段至少 64 字节对齐。
 * 本工程对 Android 目标默认使用 emulated TLS（__emutls_v_*），不会生成 .tdata，
 * 静态链接 bionic libc 后 PT_TLS 只有 8 字节对齐，exec 时会报
 * "executable's TLS segment is underaligned"。
 * 这里用内联汇编直接放一个 64 字节对齐的 .tdata 符号，把 PT_TLS 的 p_align 抬到 64。 */
__asm__(
    ".section .tdata,\"awT\"\n"
    ".balign 64\n"
    ".globl peazip_tls_align_anchor\n"
    ".size peazip_tls_align_anchor, 64\n"
    "peazip_tls_align_anchor:\n"
    ".zero 64\n"
    ".previous\n"
);
