package app.mountx.root

import app.mountx.data.model.ShellResult
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import app.mountx.util.AppLogger

/**
 * Singleton wrapper around libsu Shell for executing root commands.
 */
object RootShell {

    /**
     * Centralized execution mutex to synchronize high-level shell operations
     * (mount, unmount, rsync/cp, migration, registry sync) and prevent concurrent execution races.
     */
    val rootExecutionMutex = Mutex()

    /**
     * Common su binary locations across all Android root solutions, including
     * TempRoot exploits (mtk-su, CVEs) located at /dev/su or /data/local/tmp/su.
     */
    val SU_CANDIDATES = listOf(
        "su",
        "/dev/su",
        "/data/local/tmp/su",
        "/sbin/su",
        "/system/xbin/su",
        "/system/bin/su"
    )

    @Volatile
    private var resolvedSuPath: String? = null

    /**
     * Resolves the active 'su' binary candidate on the device.
     * Essential for TempRoot where 'su' is placed in non-standard paths like /dev/su or /data/local/tmp/su.
     */
    fun resolveSuBinary(forceRefresh: Boolean = false): String {
        if (!forceRefresh) {
            resolvedSuPath?.let { return it }
        }
        for (candidate in SU_CANDIDATES) {
            try {
                val p = Runtime.getRuntime().exec(arrayOf(candidate, "-c", "id"))
                val out = p.inputStream.bufferedReader().use { it.readText() }
                if (p.waitFor() == 0 && out.contains("uid=0")) {
                    resolvedSuPath = candidate
                    return candidate
                }
            } catch (_: Exception) {}
        }
        return "su"
    }

    /**
     * Directly tests if 'su' binary responds and grants root to this app UID.
     * Bypasses any libsu caching bugs or stale non-root state.
     */
    fun checkSuDirect(): Boolean {
        return try {
            val suBin = resolveSuBinary(forceRefresh = true)
            val process = Runtime.getRuntime().exec(arrayOf(suBin, "-c", "id"))
            val stdout = process.inputStream.bufferedReader().use { it.readText() }
            val exitCode = process.waitFor()
            exitCode == 0 && stdout.contains("uid=0")
        } catch (_: Exception) {
            false
        }
    }

    private val resetShellLock = Any()

    /**
     * Resets libsu's internal cached main shell and static confirmation state.
     * When libsu boots before root permission is granted, it permanently caches
     * a non-root 'sh' instance and locks Utils.currentRootState = 0 (false).
     * This method resets those internals via reflection so libsu is forced to spawn a true root shell.
     * Thread-safe: prevents concurrent callers from closing an already-valid root shell mid-command.
     */
    fun resetLibsuShell(): Boolean = synchronized(resetShellLock) {
        return try {
            val existing = Shell.getCachedShell()
            if (existing != null && existing.isRoot && existing.isAlive) {
                return true
            }
            try {
                existing?.close()
            } catch (e: Exception) {
                AppLogger.warn("RootShell", "Closing existing libsu shell failed: ${e.message}")
            }

            // 1. Clear MainShell.mainShell[0]
            try {
                val mainShellClass = Class.forName("com.topjohnwu.superuser.internal.MainShell")
                val mainShellField = mainShellClass.getDeclaredField("mainShell")
                mainShellField.isAccessible = true
                val array = mainShellField.get(null) as? Array<*>
                if (array != null && array.isNotEmpty()) {
                    @Suppress("UNCHECKED_CAST")
                    (array as Array<Any?>)[0] = null
                }
            } catch (e: Exception) {
                AppLogger.warn("RootShell", "Reflection clear mainShell: ${e.message}")
            }

            // 2. Reset Utils.currentRootState to -1 (UNKNOWN) so libsu re-queries su
            try {
                val utilsClass = Class.forName("com.topjohnwu.superuser.internal.Utils")
                val rootStateField = utilsClass.getDeclaredField("currentRootState")
                rootStateField.isAccessible = true
                rootStateField.setInt(null, -1)
            } catch (e: Exception) {
                AppLogger.warn("RootShell", "Reflection reset currentRootState: ${e.message}")
            }

            // 3. Rebuild main shell
            val shell = Shell.getShell()
            AppLogger.info("RootShell", "Libsu shell rebuilt: isRoot=${shell.isRoot}, status=${shell.status}")
            shell.isRoot
        } catch (e: Exception) {
            AppLogger.error("RootShell", "resetLibsuShell failed: ${e.message}")
            false
        }
    }

    /**
     * Checks if root shell is available.
     * When forceRefresh is true or when root was not previously granted,
     * directly verifies 'su' at OS level and re-elevates libsu's main shell.
     */
    fun isRootAvailable(forceRefresh: Boolean = false): Boolean {
        val cached = Shell.getCachedShell()
        if (cached != null && cached.isRoot && cached.isAlive) {
            return true
        }

        // Direct OS-level su verification
        val hasDirectSu = checkSuDirect()
        if (!hasDirectSu) {
            return false
        }

        // su is granted! Ensure libsu's main shell is elevated
        val currentCached = Shell.getCachedShell()
        if (currentCached == null || !currentCached.isRoot || !currentCached.isAlive) {
            resetLibsuShell()
        }

        val activeShell = Shell.getCachedShell()
        return activeShell != null && activeShell.isRoot
    }

    /** Returns true if root shell is available, initializing shell session if needed */
    val isAvailable: Boolean
        get() = isRootAvailable(forceRefresh = false)

    private const val ENV_SETUP = "case \":\$PATH:\" in *\":/dev/mountx_bin:\"*) ;; *) export PATH=\"/dev/mountx_bin:/data/adb/modules/MountX/bin:/data/adb/modules/mountx/bin:/data/adb/ap/modules/MountX/bin:/data/adb/ksu/modules/MountX/bin:/data/adb/ap/bin:/data/adb/magisk:\$PATH\" ;; esac; "

    /**
     * Execute a shell command with root and return the result.
     * Enforces a hard timeout (default 15 seconds) to prevent kernel/daemon deadlocks.
     * @param cmd The command string to execute
     * @param timeoutMillis Hard timeout in milliseconds (default 15000 ms)
     */
    suspend fun exec(cmd: String, timeoutMillis: Long = 15000L): ShellResult = withContext(Dispatchers.IO) {
        val cached = Shell.getCachedShell()
        if (cached == null || !cached.isRoot) {
            if (checkSuDirect()) {
                resetLibsuShell()
            }
        }

        val timedResult = withTimeoutOrNull(timeoutMillis) {
            val result = Shell.cmd("$ENV_SETUP$cmd").exec()
            ShellResult(
                stdout = result.out,
                stderr = result.err,
                code = if (result.isSuccess) 0 else 1
            )
        }

        if (timedResult == null) {
            AppLogger.error("RootShell", "Command timed out after ${timeoutMillis}ms: $cmd")
            ShellResult(
                stdout = emptyList(),
                stderr = listOf("MountX: Command timed out after ${timeoutMillis}ms: $cmd"),
                code = 124
            )
        } else {
            timedResult
        }
    }

    /**
     * Execute a shell command and stream stdout lines in real-time.
     * Uses an isolated, dedicated OS root process to prevent locking the global libsu Shell
     * and guarantees all stdout reading happens strictly on Dispatchers.IO (zero UI thread ANR).
     */
    suspend fun execStreaming(
        cmd: String,
        timeoutMillis: Long = 600000L,
        onStdoutLine: (String) -> Unit
    ): ShellResult = withContext(Dispatchers.IO) {
        val timedResult = withTimeoutOrNull(timeoutMillis) {
            val stdoutList = mutableListOf<String>()
            val stderrList = mutableListOf<String>()
            var exitCode = 1
            var process: Process? = null

            try {
                val suBin = resolveSuBinary()
                val fullCmd = "$ENV_SETUP$cmd"
                val suCmds = listOf(
                    arrayOf(suBin, "-M", "-c", fullCmd),
                    arrayOf(suBin, "-mm", "-c", fullCmd),
                    arrayOf(suBin, "-c", fullCmd)
                )

                for (suCmd in suCmds) {
                    try {
                        process = Runtime.getRuntime().exec(suCmd)
                        break
                    } catch (e: Exception) {
                        AppLogger.warn("RootShell", "Stderr drain failed: ${e.message}")
                    }
                }

                if (process == null) {
                    AppLogger.error("RootShell", "Failed to spawn standalone su process for execStreaming")
                    return@withTimeoutOrNull ShellResult(emptyList(), listOf("Failed to spawn su process"), 1)
                }

                val p = process
                val errReaderJob = kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                    try {
                        p.errorStream.bufferedReader().useLines { lines ->
                            lines.forEach { stderrList.add(it) }
                        }
                    } catch (e: Exception) {
                        AppLogger.warn("RootShell", "Stderr drain failed: ${e.message}")
                    }
                }

                p.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        stdoutList.add(line)
                        onStdoutLine(line)
                    }
                }

                errReaderJob.join()
                exitCode = p.waitFor()
            } catch (e: Exception) {
                AppLogger.error("RootShell", "execStreaming error: ${e.message}")
                stderrList.add(e.message ?: "Unknown error")
                try {
                    process?.destroyForcibly()
                } catch (e: Exception) {
                    AppLogger.warn("RootShell", "destroyForcibly failed: ${e.message}")
                }
            } finally {
                try {
                    process?.destroy()
                } catch (e: Exception) {
                    AppLogger.warn("RootShell", "process.destroy failed: ${e.message}")
                }
            }

            ShellResult(
                stdout = stdoutList,
                stderr = stderrList,
                code = exitCode
            )
        }

        if (timedResult == null) {
            AppLogger.error("RootShell", "Streaming command timed out after ${timeoutMillis}ms: $cmd")
            ShellResult(
                stdout = emptyList(),
                stderr = listOf("MountX: Streaming command timed out after ${timeoutMillis}ms"),
                code = 124
            )
        } else {
            timedResult
        }
    }

    /**
     * Execute multiple commands as a script block.
     * @param script Multi-line shell script
     * @param timeoutMillis Hard timeout in milliseconds (default 30000 ms)
     */
    suspend fun execScript(script: String, timeoutMillis: Long = 30000L): ShellResult = withContext(Dispatchers.IO) {
        val timedResult = withTimeoutOrNull(timeoutMillis) {
            val scriptCmd = "$ENV_SETUP sh << 'MOUNTX_SCRIPT_EOF'\n${script.trim()}\nMOUNTX_SCRIPT_EOF"
            val result = Shell.cmd(scriptCmd).exec()
            ShellResult(
                stdout = result.out,
                stderr = result.err,
                code = if (result.isSuccess) 0 else 1
            )
        }

        if (timedResult == null) {
            AppLogger.error("RootShell", "Script execution timed out after ${timeoutMillis}ms")
            ShellResult(
                stdout = emptyList(),
                stderr = listOf("MountX: Script execution timed out after ${timeoutMillis}ms"),
                code = 124
            )
        } else {
            timedResult
        }
    }

    /**
     * Execute a command and return stdout as a single string.
     */
    suspend fun execForOutput(cmd: String): String {
        return exec(cmd).output.trim()
    }

    /**
     * Check if a file or directory exists via root.
     */
    suspend fun exists(path: String): Boolean {
        return exec("[ -e \"$path\" ] && echo 1 || echo 0").output.trim() == "1"
    }

    /**
     * Batch check existence of multiple paths in a single root shell command.
     * Returns the Set of paths that actually exist on disk.
     */
    suspend fun pathsExistBatch(paths: Collection<String>): Set<String> = withContext(Dispatchers.IO) {
        val validPaths = paths.map { it.trim().trim('\"') }.filter { it.isNotBlank() }.distinct()
        if (validPaths.isEmpty()) return@withContext emptySet()
        val existing = mutableSetOf<String>()
        validPaths.chunked(50).forEach { chunk ->
            val targets = chunk.joinToString(" ") { "\"$it\"" }
            val res = exec("ls -d $targets 2>/dev/null")
            for (line in res.stdout) {
                val p = line.trim()
                if (p.isNotBlank()) {
                    existing.add(p)
                }
            }
        }
        existing
    }

    /**
     * Builds a portable shell snippet that converts [path] (and subtree) to rprivate propagation.
     * Android's toybox `mount` lacks `--make-rprivate` (prints "bad /etc/fstab"), so prefer bundled BusyBox.
     */
    fun makeRprivateCmd(path: String): String {
        val escaped = path.replace("\"", "\\\"")
        return "(busybox mount --make-rprivate \"$escaped\" 2>/dev/null || mount --make-rprivate \"$escaped\" 2>/dev/null)"
    }

    /**
     * Builds a portable POSIX shell expression that evaluates true iff [doubleQuotedTarget] is
     * currently an active mountpoint in [mountInfoPath] (falling back to /proc/self/mountinfo and
     * `mountpoint -q`). Immune to same-backing-device `st_dev` collisions on nested bind mounts.
     */
    fun shellIsMountedExpr(doubleQuotedTarget: String, mountInfoPath: String = "/proc/1/mountinfo"): String {
        return "(T=\"$doubleQuotedTarget\"; _mi=\"$mountInfoPath\"; [ -r \"\$_mi\" ] || _mi=/proc/self/mountinfo; if [ -r \"\$_mi\" ]; then T=\"\$T\" awk '{m=\$5;gsub(/\\\\040/,\" \",m);if(m==ENVIRON[\"T\"]){f=1;exit}} END{exit !f}' \"\$_mi\" 2>/dev/null; else mountpoint -q \"\$T\" 2>/dev/null; fi)"
    }

    /**
     * Check if a path is an active mountpoint by inspecting /proc/1/mountinfo (falling back to
     * /proc/self/mountinfo and `mountpoint -q`). Parsing mountinfo avoids Toybox/BusyBox `mountpoint`
     * false negatives when a bind submount resides on the same backing block device (identical st_dev)
     * as its parent mount (e.g. PRIVATE_INTERNAL + CACHE_SHADERS or APP_PACKAGE + LIB on MicroSD).
     */
    suspend fun isMountpoint(path: String): Boolean {
        val clean = path.trim().trimEnd('/').ifEmpty { "/" }
        val escaped = clean.replace("'", "'\\''")
        val cmd = """
            _p='$escaped'
            _rp=$(readlink -f "${'$'}_p" 2>/dev/null)
            _rp=${'$'}{_rp%/}
            [ -z "${'$'}_rp" ] && _rp="${'$'}_p"
            _mi=/proc/1/mountinfo
            [ -r "${'$'}_mi" ] || _mi=/proc/self/mountinfo
            if [ -r "${'$'}_mi" ]; then
                T1="${'$'}_p" T2="${'$'}_rp" awk '{ m=$5; gsub(/\\040/, " ", m); if (m == ENVIRON["T1"] || m == ENVIRON["T2"]) { f=1; exit } } END { exit !f }' "${'$'}_mi" 2>/dev/null && echo 1 || echo 0
            else
                mountpoint -q "${'$'}_p" && echo 1 || echo 0
            fi
        """.trimIndent()
        return exec(cmd).output.trim() == "1"
    }

    /**
     * Atomically writes string content to a target file via root using Base64 decoding.
     * Prevents shell escaping glitches, argument buffer limits, and newline/quote corruption.
     */
    suspend fun writeFile(path: String, content: String): Boolean = withContext(Dispatchers.IO) {
        val b64 = android.util.Base64.encodeToString(content.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        val res = exec("echo '$b64' | base64 -d > \"$path\" && sync")
        res.isSuccess
    }

    /**
     * Checks whether any configured or registered external storage block device is physically
     * present in the kernel — universally across Android 10-17 without hardcoding mmcblk0/mmcblk1.
     */
    suspend fun isAnyExternalBackingDiskAlive(
        sdBase: String,
        configuredBlock: String = "",
        diskUuids: Collection<String> = emptyList()
    ): Boolean = withContext(Dispatchers.IO) {
        val safeBase = sdBase.trim().trimEnd('/').replace("'", "'\\''")
        val safeCfg = configuredBlock.trim().replace("'", "'\\''")
        val uuidLines = diskUuids.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            .joinToString("\n") { it.replace("'", "'\\''") }
        val script = """
            _base='$safeBase'
            _cfg='$safeCfg'
            if [ -n "${'$'}_cfg" ]; then
                [ -b "${'$'}_cfg" ] && { echo 1; exit 0; }
                _bn=$(basename "${'$'}_cfg")
                case "${'$'}_bn" in
                    mmcblk*p[0-9]*|nvme*n*p[0-9]*) _pd="${'$'}{_bn%p[0-9]*}" ;;
                    *) _pd=$(echo "${'$'}_bn" | sed 's/[0-9]*$//') ;;
                esac
                if [ -n "${'$'}_pd" ] && { [ -b "/dev/block/${'$'}_pd" ] || [ -d "/sys/block/${'$'}_pd" ]; }; then
                    echo 1; exit 0
                fi
            fi
            if [ -n "${'$'}_base" ]; then
                _active=$(awk -v t="${'$'}_base" '{m=${'$'}2; if(m==t){print ${'$'}1; exit}}' /proc/mounts 2>/dev/null)
                if [ -n "${'$'}_active" ] && [ -b "${'$'}_active" ]; then
                    echo 1; exit 0
                fi
            fi
            _blkid=$(blkid 2>/dev/null)
            for _u in $uuidLines; do
                [ -z "${'$'}_u" ] && continue
                if echo "${'$'}_blkid" | grep -qi "UUID=\"${'$'}_u\""; then
                    echo 1; exit 0
                fi
            done
            for _sb in /sys/block/*; do
                [ ! -d "${'$'}_sb" ] && continue
                _dn=$(basename "${'$'}_sb")
                case "${'$'}_dn" in loop*|ram*|zram*|dm-*) continue ;; esac
                if [ -r "${'$'}_sb/device/type" ] && [ "$(cat "${'$'}_sb/device/type" 2>/dev/null | tr -d '\r\n')" = "SD" ]; then
                    echo 1; exit 0
                fi
                if [ -r "${'$'}_sb/removable" ] && [ "$(cat "${'$'}_sb/removable" 2>/dev/null | tr -d '\r\n')" = "1" ]; then
                    echo 1; exit 0
                fi
            done
            echo 0
        """.trimIndent()
        exec(script).output.trim() == "1"
    }

    /**
     * Authoritative 2-stage live functional I/O probe for the active backing storage at [sdBase].
     * Retries once after 1000ms to tolerate transient SDHCI/MSDC controller resume from deep sleep.
     * Returns "OK", "RO", "MISSING", or "IO_ERROR".
     */
    suspend fun probeStorageIoHealth(sdBase: String, configuredBlock: String = ""): String = withContext(Dispatchers.IO) {
        val safeBase = sdBase.trim().trimEnd('/').replace("'", "'\\''")
        val safeCfg = configuredBlock.trim().replace("'", "'\\''")
        val probeCmd = """
            _base='$safeBase'
            _cfg='$safeCfg'
            _mnt_line=$(awk -v t="${'$'}_base" '${'$'}2 == t {print ${'$'}1 "=" ${'$'}4; exit}' /proc/mounts 2>/dev/null)
            if [ -z "${'$'}_mnt_line" ]; then
                echo "UNMOUNTED"
                exit 0
            fi
            _blk="${'$'}{_mnt_line%%=*}"
            _opts="${'$'}{_mnt_line#*=}"
            [ -z "${'$'}_blk" ] && _blk="${'$'}_cfg"
            if echo "${'$'}_opts" | grep -qE '(^|,)ro(,|$)'; then
                echo "RO"
                exit 0
            fi
            if [ -n "${'$'}_blk" ] && [ ! -b "${'$'}_blk" ]; then
                echo "MISSING"
                exit 0
            fi
            if [ -n "${'$'}_blk" ]; then
                if ! dd if="${'$'}_blk" of=/dev/null bs=4096 count=1 2>/dev/null; then
                    echo "IO_ERROR"
                    exit 0
                fi
            fi
            if ! ls "${'$'}_base" >/dev/null 2>&1; then
                echo "IO_ERROR"
                exit 0
            fi
            # Detect silent VFS write-dead / F2FS SBI_IS_SHUTDOWN (-EIO) superblocks that still serve cached reads
            _pf="${'$'}_base/.mountx/.rw_probe_app_${'$'}$"
            mkdir -p "${'$'}_base/.mountx" 2>/dev/null
            if ! touch "${'$'}_pf" 2>/dev/null; then
                _pf="${'$'}_base/.mx_rw_probe_app_${'$'}$"
                if ! touch "${'$'}_pf" 2>/dev/null; then
                    echo "IO_ERROR"
                    exit 0
                fi
            fi
            rm -f "${'$'}_pf" 2>/dev/null
            echo "OK"
        """.trimIndent()

        var status = exec(probeCmd).output.trim()
        if (status == "IO_ERROR" || status.isBlank()) {
            delay(1_000L)
            status = exec(probeCmd).output.trim()
        }
        status.ifBlank { "OK" }
    }

    /**
     * Waits until any active service.sh boot or unlock mount cycle releases its lock files
     * (/dev/.mountx_boot_active or /dev/.mountx_apply.lock) with a live PID check.
     * Resilient against transient empty output while libsu shell is initializing on cold boot.
     */
    suspend fun awaitServiceMountCycleIfActive(
        waitForWatchdogUnlockGrace: Boolean = false,
        timeoutMillis: Long = 45_000L
    ): Unit = withContext(Dispatchers.IO) {
        val probeCmd = """
            _active=0
            for _lf in /dev/.mountx_boot_active /dev/.mountx_apply.lock; do
                if [ -f "${'$'}_lf" ]; then
                    _lpid=$(cat "${'$'}_lf" 2>/dev/null | tr -d ' \r\t\n')
                    if [ -n "${'$'}_lpid" ] && [ -d "/proc/${'$'}_lpid" ]; then
                        _active=1
                    else
                        rm -f "${'$'}_lf" 2>/dev/null || true
                    fi
                fi
            done
            _init=0
            [ -f /dev/.mountx_initial_mounted ] && _init=1
            _wd=0
            if pgrep -f '/(MountX|mountx|Mountify)/service\.sh' >/dev/null 2>&1; then _wd=1; fi
            echo "${'$'}_active|${'$'}_init|${'$'}_wd"
        """.trimIndent()

        val start = System.currentTimeMillis()
        val graceEnd = if (waitForWatchdogUnlockGrace) start + 8_000L else start
        var emptyRetries = 0
        while (System.currentTimeMillis() - start < timeoutMillis) {
            val raw = execForOutput(probeCmd).trim()
            val parts = raw.split('|')
            if (parts.size < 3) {
                emptyRetries++
                if (emptyRetries <= 4) {
                    delay(500L)
                    continue
                }
                break
            }
            emptyRetries = 0
            val isActive = parts[0] == "1"
            val isInitialMounted = parts[1] == "1"
            val isServiceAlive = parts[2] == "1"

            if (isActive) {
                delay(500L)
                continue
            }
            if (waitForWatchdogUnlockGrace && !isInitialMounted && isServiceAlive && System.currentTimeMillis() < graceEnd) {
                delay(500L)
                continue
            }
            break
        }
    }
}
