package com.serenity.vpn.vpn.plugin

import com.serenity.vpn.core.util.AtomicFiles
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Manages the lifecycle of an external native plugin executable (e.g., `libnaive.so`, `libmieru.so`,
 * `libamneziawg.so`) with bounded stderr/stdout draining and clean shutdown.
 */
class ExternalPluginProcessRunner(
    private val pluginId: String,
) {
    private val processRef = AtomicReference<Process?>(null)
    private val tailLines = ArrayDeque<String>()
    private val tailLock = Any()

    fun isAlive(): Boolean = processRef.get()?.isAlive == true

    fun startProcess(
        executable: File,
        args: List<String>,
        workDir: File,
        env: Map<String, String> = emptyMap(),
    ): Result<Unit> = runCatching {
        stopProcess()
        if (!executable.isFile) {
            error("plugin executable missing: ${executable.absolutePath}")
        }
        if (!executable.canExecute()) {
            runCatching { executable.setExecutable(true, true) }
        }
        if (!workDir.isDirectory && !workDir.mkdirs()) {
            error("failed to create plugin workdir: ${workDir.absolutePath}")
        }
        val cmd = ArrayList<String>(args.size + 1).apply {
            add(executable.absolutePath)
            addAll(args)
        }
        val pb = ProcessBuilder(cmd)
            .directory(workDir)
            .redirectErrorStream(true)
        if (env.isNotEmpty()) {
            pb.environment().putAll(env)
        }
        val proc = pb.start()
        processRef.set(proc)
        synchronized(tailLock) { tailLines.clear() }
        Thread({
            runCatching {
                proc.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        synchronized(tailLock) {
                            if (tailLines.size >= MAX_TAIL_LINES) tailLines.removeFirst()
                            tailLines.addLast(line)
                        }
                    }
                }
            }
        }, "serenity-plugin-$pluginId").apply {
            isDaemon = true
            start()
        }
    }

    fun writeConfigAndStart(
        executable: File,
        workDir: File,
        configJson: String,
        argsBuilder: (File) -> List<String>,
    ): Result<Unit> = runCatching {
        if (!workDir.isDirectory && !workDir.mkdirs()) {
            error("failed to create plugin workdir: ${workDir.absolutePath}")
        }
        val cfgFile = File(workDir, "$pluginId.json")
        AtomicFiles.writeTextOrThrow(configJson, cfgFile)
        startProcess(executable, argsBuilder(cfgFile), workDir).getOrThrow()
    }

    fun stopProcess(): Result<Unit> = runCatching {
        val proc = processRef.getAndSet(null) ?: return@runCatching
        proc.destroy()
        val exited = runCatching { proc.waitFor(STOP_TIMEOUT_MS, TimeUnit.MILLISECONDS) }.getOrDefault(false)
        if (!exited) {
            proc.destroyForcibly()
            runCatching { proc.waitFor(500L, TimeUnit.MILLISECONDS) }
        }
    }

    fun recentOutput(): String = synchronized(tailLock) {
        tailLines.joinToString("\n")
    }

    companion object {
        private const val MAX_TAIL_LINES = 60
        private const val STOP_TIMEOUT_MS = 1_500L

        /** Builds standard CLI arguments for supported external plugin executables. */
        fun defaultArgs(pluginId: String, configFile: File): List<String> = when (pluginId) {
            ExternalPluginCatalog.naiveProxy.id -> listOf(configFile.absolutePath)
            ExternalPluginCatalog.mieru.id -> listOf("run", configFile.absolutePath)
            ExternalPluginCatalog.amneziaWg31.id -> listOf("-f", configFile.absolutePath)
            ExternalPluginCatalog.finalMask.id -> listOf("run", "-c", configFile.absolutePath)
            else -> listOf(configFile.absolutePath)
        }
    }
}
