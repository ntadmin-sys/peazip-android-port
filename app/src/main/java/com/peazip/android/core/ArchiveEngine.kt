package com.peazip.android.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStreamReader

/**
 * 7za 后端（PeaZip 的压缩引擎移植版）调用层。
 *
 * 后端以可执行文件形式随 APK 打包在 nativeLibraryDir（安装后可执行，符合 Android 10+ W^X 限制），
 * 这里通过子进程调用并解析 stdout 的进度与结果。
 */
class ArchiveEngine(private val context: Context) {

    companion object {
        const val BIN_NAME = "lib7zs.so"
        private val PERCENT = Regex("""(\d{1,3})%""")
    }

    data class Result(val exitCode: Int, val output: String)

    val binary: File = File(context.applicationInfo.nativeLibraryDir, BIN_NAME)

    @Volatile
    private var current: Process? = null

    fun isReady(): Boolean = binary.isFile && binary.canExecute()

    fun unsupportedAbiHint(): String =
        "当前设备的 ABI 没有可用的后端（${android.os.Build.SUPPORTED_ABIS.joinToString()}）。" +
            "本包内置 arm64-v8a / armeabi-v7a / x86_64 三种后端。"

    suspend fun version(): String = capture(listOf("i")).output
        .lineSequence()
        .firstOrNull { it.contains("7-Zip") }
        ?.trim()
        ?: "7za (backend unavailable)"

    fun cancel() {
        current?.let { runCatching { it.destroy() } }
    }

    suspend fun capture(
        args: List<String>,
        password: String? = null,
        workDir: File? = null
    ): Result = execute(args, password, null, null, capOutput = 8 * 1024 * 1024, workDir = workDir)

    suspend fun run(
        args: List<String>,
        password: String? = null,
        onLine: ((String) -> Unit)? = null,
        onPercent: ((Int) -> Unit)? = null,
        workDir: File? = null
    ): Result = execute(args, password, onLine, onPercent, capOutput = 0, workDir = workDir)

    private suspend fun execute(
        args: List<String>,
        password: String?,
        onLine: ((String) -> Unit)?,
        onPercent: ((Int) -> Unit)?,
        capOutput: Int,
        workDir: File? = null
    ): Result = withContext(Dispatchers.IO) {
        if (!isReady()) return@withContext Result(-1, "backend missing: ${binary.absolutePath}")

        val cmd = ArrayList<String>(args.size + 4)
        cmd.add(binary.absolutePath)
        cmd.add("-sccUTF-8")
        cmd.addAll(args)
        if (!password.isNullOrEmpty()) {
            // 口令放参数里，避免阻塞等待 stdin；Android 上 /proc 命令行对其它应用不可见
            cmd.add("-p$password")
        }

        val pb = ProcessBuilder(cmd)
        pb.redirectErrorStream(true)
        pb.directory(workDir?.takeIf { it.isDirectory } ?: context.filesDir)
        pb.environment().apply {
            put("HOME", context.filesDir.absolutePath)
            put("TMPDIR", context.cacheDir.absolutePath)
            put("TMP", context.cacheDir.absolutePath)
            put("LANG", "C.UTF-8")
        }

        val process = try {
            pb.start()
        } catch (e: Exception) {
            return@withContext Result(-1, "无法启动压缩后端：${e.javaClass.simpleName} ${e.message}")
        }
        current = process
        runCatching { process.outputStream.close() }

        val collected = StringBuilder()
        val logLines = ArrayList<String>()
        var lastPercent = -1

        fun handle(raw: String) {
            // 去掉 7-Zip 进度行里的退格/控制字符
            var line = raw.filter { it == '\t' || it.code >= 0x20 }.trim()
            val m = PERCENT.find(line)
            if (m != null) {
                val p = m.groupValues[1].toIntOrNull() ?: -1
                if (p in 0..100 && p != lastPercent) {
                    lastPercent = p
                    onPercent?.invoke(p)
                }
                line = line.replace(PERCENT, "").trim()
                if (line.isEmpty() || line.all { it == '-' || it == ' ' || it.isDigit() }) return
            }
            if (line.isBlank()) {
                // 捕获模式（-slt 之类）保留空行：条目之间靠空行分隔，丢了解析器就无法切块
                if (capOutput > 0 && collected.length < capOutput) collected.append('\n')
                return
            }
            if (capOutput > 0 && collected.length < capOutput) {
                collected.append(line).append('\n')
            }
            if (capOutput == 0) {
                logLines.add(line)
                if (logLines.size > 400) logLines.removeAt(0)
            }
            onLine?.invoke(line)
        }

        val reader = InputStreamReader(process.inputStream, Charsets.UTF_8)
        val buf = CharArray(4096)
        val line = StringBuilder()
        try {
            while (true) {
                val n = reader.read(buf)
                if (n < 0) break
                for (i in 0 until n) {
                    val c = buf[i]
                    if (c == '\n' || c == '\r') {
                        if (line.isNotEmpty()) {
                            handle(line.toString())
                            line.setLength(0)
                        }
                    } else if (line.length < 8192) {
                        line.append(c)
                    }
                }
            }
            if (line.isNotEmpty()) handle(line.toString())
        } catch (_: Exception) {
            // 进程被取消时读流会抛异常，忽略即可
        } finally {
            runCatching { reader.close() }
        }

        val code = runCatching { process.waitFor() }.getOrDefault(-1)
        current = null
        Result(code, collected.toString())
    }
}
