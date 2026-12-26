package com.yansheng.clash.core

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class MihomoProcessManager(private val context: Context) {

    companion object {
        private const val TAG = "MihomoProcessManager"
        private const val CORE_LIB_NAME = "libmihomo.so"
        private const val ANDROID_CA_DIRS = "/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts"
    }

    @Volatile
    private var process: Process? = null
    @Volatile
    private var currentStopFlag: AtomicBoolean? = null

    fun getCoreBinary(): File {
        return File(context.applicationInfo.nativeLibraryDir, CORE_LIB_NAME)
    }

    fun isRunning(): Boolean {
        return process?.isAlive == true
    }

    /**
     * 从 mihomo 输出日志中精准提取真实报错原因（过滤无关启动信息）。
     */
    fun extractErrorMessage(lines: List<String>, fallback: String = "配置校验未通过"): String {
        val cleaned = lines.map { it.trim() }.filter { it.isNotEmpty() }
        val detailLine = cleaned.lastOrNull {
            it.contains("level=fatal", ignoreCase = true) ||
                it.contains("level=error", ignoreCase = true) ||
                it.contains("error:", ignoreCase = true)
        } ?: cleaned.lastOrNull {
            !it.endsWith("test failed") && !it.contains("Start initial configuration")
        } ?: cleaned.lastOrNull()
            ?: return fallback

        return Regex("""msg="([^"]+)"""").find(detailLine)?.groupValues?.getOrNull(1)
            ?: detailLine
    }

    /**
     * 启动前校验配置文件，并将完整校验日志写入面板，精准提取真实报错原因（不再只显示末尾的 test failed）。
     */
    fun testConfig(homeDir: File, configFile: File, onLog: (String) -> Unit = {}): Result<String> {
        val bin = getCoreBinary()
        if (!bin.exists()) {
            return Result.failure(IllegalStateException("未找到内核文件 ${bin.name}"))
        }
        return runCatching {
            val pb = ProcessBuilder(bin.absolutePath, "-t", "-d", homeDir.absolutePath, "-f", configFile.absolutePath)
            pb.redirectErrorStream(true)
            pb.environment()["GOMEMLIMIT"] = "48MiB"
            pb.environment()["GOGC"] = "30"
            pb.environment()["SSL_CERT_DIR"] = ANDROID_CA_DIRS
            val p = pb.start()
            val output = BufferedReader(InputStreamReader(p.inputStream)).use { it.readText() }
            val finished = p.waitFor(10, TimeUnit.SECONDS)
            if (!finished) {
                p.destroyForcibly()
                throw IllegalStateException("配置校验超时")
            }
            val lines = output.lines().map { it.trim() }.filter { it.isNotEmpty() }
            lines.forEach {
                Log.w(TAG, "[CHECK] $it")
                onLog("[CHECK] $it")
            }

            if (p.exitValue() != 0) {
                val extracted = extractErrorMessage(lines)
                Log.e(TAG, "Config test failed: $extracted")
                throw IllegalStateException(extracted)
            }
            output.trim()
        }
    }

    @Synchronized
    fun start(
        homeDir: File,
        configFile: File,
        memLimitMb: Int,
        onLog: (String) -> Unit,
        onUnexpectedExit: (Int) -> Unit
    ): Result<Unit> {
        stop()
        val bin = getCoreBinary()
        if (!bin.exists()) {
            return Result.failure(IllegalStateException("未找到内核文件 libmihomo.so"))
        }

        return runCatching {
            // 每个进程绑定独立的 stopFlag，彻底消除旧进程 watchdog 延迟退出误杀新进程的竞态 Bug
            val stopFlag = AtomicBoolean(false)
            currentStopFlag = stopFlag

            val pb = ProcessBuilder(bin.absolutePath, "-d", homeDir.absolutePath, "-f", configFile.absolutePath)
            pb.redirectErrorStream(true)
            val env = pb.environment()
            env["GOMEMLIMIT"] = "${memLimitMb.coerceIn(24, 128)}MiB"
            env["GOGC"] = "30"
            env["GOMAXPROCS"] = "4"
            // 关键：Go linux 二进制在 Android 上必须指定系统 CA 目录，否则 DoH / TLS 节点 / HTTPS 测速全部 x509 失败
            env["SSL_CERT_DIR"] = ANDROID_CA_DIRS

            val proc = pb.start()
            process = proc
            Log.i(TAG, "Started mihomo memLimit=${memLimitMb}MiB")

            Thread({
                try {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            val text = line.orEmpty().trim()
                            if (text.isNotEmpty()) {
                                onLog(text)
                            }
                        }
                    }
                } catch (e: Exception) {
                    if (!stopFlag.get()) {
                        Log.w(TAG, "Log reader interrupted", e)
                    }
                } finally {
                    val exitCode = runCatching { proc.waitFor() }.getOrDefault(-1)
                    if (!stopFlag.get() && process === proc) {
                        Log.e(TAG, "mihomo exited unexpectedly with code=$exitCode")
                        onUnexpectedExit(exitCode)
                    }
                }
            }, "mihomo-watchdog").start()
        }
    }

    @Synchronized
    fun stop() {
        currentStopFlag?.set(true)
        currentStopFlag = null
        val p = process ?: return
        process = null
        try {
            p.destroy()
            if (!p.waitFor(800, TimeUnit.MILLISECONDS)) {
                p.destroyForcibly()
                p.waitFor(500, TimeUnit.MILLISECONDS)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping mihomo", e)
            runCatching { p.destroyForcibly() }
        }
    }
}
