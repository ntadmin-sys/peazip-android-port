package com.peazip.android.core

import net.jpountz.lz4.LZ4Factory
import net.jpountz.lz4.LZ4FrameInputStream
import net.jpountz.lz4.LZ4FrameOutputStream
import net.jpountz.xxhash.XXHashFactory
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * 7-Zip 不支持的两种单文件压缩格式，由 App 自己实现：
 *  - LZ4：lz4-java 的纯 Java 实现（frame 格式，与 lz4 CLI 兼容）
 *  - Brotli：NDK 编译的 libbrotli（tools: native/build-brotli-jni.sh）
 */
enum class ExtraCodec(val label: String, val suffix: String) {
    LZ4("LZ4", ".lz4"),
    BROTLI("Brotli", ".br");

    companion object {
        fun of(fileName: String): ExtraCodec? {
            val n = fileName.lowercase()
            return when {
                n.endsWith(".lz4") -> LZ4
                n.endsWith(".br") -> BROTLI
                else -> null
            }
        }
    }
}

/** 去掉 .lz4 / .br 后缀，`.tar.lz4` → `.tar` */
fun String.stripCodecSuffix(): String {
    val n = lowercase()
    return when {
        n.endsWith(".lz4") -> dropLast(4)
        n.endsWith(".br") -> dropLast(3)
        else -> this
    }
}

object BrotliCodec {

    private val loaded: Boolean = runCatching { System.loadLibrary("brotlijni") }.isSuccess

    fun available(): Boolean = loaded

    external fun compressFile(src: String, dst: String, quality: Int): Long
    external fun decompressFile(src: String, dst: String): Long

    /** 返回写入字节数，<0 表示失败 */
    fun compress(src: File, dst: File, quality: Int = 9): Long =
        if (loaded) compressFile(src.absolutePath, dst.absolutePath, quality) else -100L

    fun decompress(src: File, dst: File): Long =
        if (loaded) decompressFile(src.absolutePath, dst.absolutePath) else -100L
}

object Lz4Codec {

    // 只用纯 Java 实现：jar 里自带的 JNI 库是 x86/ARM 桌面版，Android 上不可用
    private val factory by lazy { LZ4Factory.fastestJavaInstance() }
    private val hash by lazy { XXHashFactory.fastestJavaInstance().hash32() }

    fun compress(src: File, dst: File): Long {
        var read = 0L
        LZ4FrameOutputStream(
            BufferedOutputStream(FileOutputStream(dst), 1 shl 16),
            LZ4FrameOutputStream.BLOCKSIZE.SIZE_4MB,
            -1L,
            factory.fastCompressor(),
            hash,
            LZ4FrameOutputStream.FLG.Bits.BLOCK_INDEPENDENCE
        ).use { out ->
            FileInputStream(src).use { ins ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    read += n
                }
            }
        }
        return read
    }

    fun decompress(src: File, dst: File): Long {
        var written = 0L
        LZ4FrameInputStream(
            BufferedInputStream(FileInputStream(src), 1 shl 16),
            factory.safeDecompressor(),
            hash
        ).use { ins ->
            FileOutputStream(dst).use { out ->
                val buf = ByteArray(1 shl 16)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    written += n
                }
            }
        }
        return written
    }
}
