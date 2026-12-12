package com.yansheng.clash.core

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 原生拉起并守护打包在 nativeLibraryDir 下的 libmihomo.so：
 * - 彻底免去每次通过电脑 ADB 手动启进程
 * - 支持启动前配置校验 (-t)
 * - 严格限制 Go 堆内存 (GOMEMLIMIT / GOGC) 适配手表 2GB RAM
 * - 异常退出时实时回调 Watchdog 触发系统代理防断网清理
 */
class MihomoProcessManager(private val context: Context) {

    companion object {
        private const val TAG = "MihomoProcessManager"
        private const val CORE_LIB_NAME = "libmihomo.so"
    }

    @Volatile
    private var process: Process? = null
    private val intentionalStop = AtomicBoolean(false)

    fun getCoreBinary(): File {
        return File(context.applicationInfo.nativeLibraryDir, CORE_LIB_NAME)
    }

    fun isCorePresent(): Boolean {
        val bin = getCoreBinary()
        return bin.exists() && bin.canExecute()
    }

    fun isRunning(): Boolean {
        return process?.isAlive == true
    }

    /**
     * 启动前校验配置文件合法性，避免坏配置导致进程闪退
     */
    fun testConfig(homeDir: File, configFile: File): Result<String> {
        val bin = getCoreBinary()
        if (!bin.exists()) {
            return Result.failure(IllegalStateException("未找到内核文件 ${bin.name}，请使用云端 Actions 构建的完整 APK"))
        }
        return runCatching {
            val pb = ProcessBuilder(bin.absolutePath, "-t", "-d", homeDir.absolutePath, "-f", configFile.absolutePath)
            pb.redirectErrorStream(true)
            pb.environment()["GOMEMLIMIT"] = "48MiB"
            pb.environment()["GOGC"] = "30"
            val p = pb.start()
            val output = BufferedReader(InputStreamReader(p.inputStream)).use { it.readText() }
            val finished = p.waitFor(8, TimeUnit.SECONDS)
            if (!finished) {
                p.destroyForcibly()
                throw IllegalStateException("配置校验超时")
            }
            if (p.exitValue() != 0) {
                throw IllegalStateException("配置校验失败: ${output.lines().lastOrNull { it.isNotBlank() } ?: output}")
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
            intentionalStop.set(false)
            val pb = ProcessBuilder(bin.absolutePath, "-d", homeDir.absolutePath, "-f", configFile.absolutePath)
            pb.redirectErrorStream(true)
            val env = pb.environment()
            env["GOMEMLIMIT"] = "${memLimitMb.coerceIn(24, 128)}MiB"
            env["GOGC"] = "30"
            env["GOMAXPROCS"] = "2"

            val proc = pb.start()
            process = proc
            Log.i(TAG, "Started mihomo pid=${proc.hashCode()} memLimit=${memLimitMb}MiB")

            // 日志收集与异常退出 Watchdog 线程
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
                    if (!intentionalStop.get()) {
                        Log.w(TAG, "Log reader interrupted", e)
                    }
                } finally {
                    val exitCode = runCatching { proc.waitFor() }.getOrDefault(-1)
                    if (!intentionalStop.get()) {
                        Log.e(TAG, "mihomo exited unexpectedly with code=$exitCode")
                        onUnexpectedExit(exitCode)
                    }
                }
            }, "mihomo-watchdog").start()
        }
    }

    @Synchronized
    fun stop() {
        intentionalStop.set(true)
        val p = process ?: return
        process = null
        try {
            p.destroy()
            if (!p.waitFor(1500, TimeUnit.MILLISECONDS)) {
                p.destroyForcibly()
                p.waitFor(1000, TimeUnit.MILLISECONDS)
            }
            Log.i(TAG, "Stopped mihomo process")
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping mihomo", e)
            runCatching { p.destroyForcibly() }
        }
    }
}
