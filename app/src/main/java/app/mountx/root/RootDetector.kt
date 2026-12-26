package app.mountx.root

import app.mountx.data.model.RootSolution
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class RootModuleInfo(
    val rootSolution: RootSolution = RootSolution.NONE,
    val isModuleInstalled: Boolean = false,
    val moduleVersion: String = "",
    val moduleVersionCode: Int = 0
)

/**
 * Detects which root solution is active on the device
 * and whether the MountX module is installed.
 */
object RootDetector {

    @Volatile
    var cachedInfo: RootModuleInfo? = null
    private val refreshMutex = Mutex()

    /**
     * Batch-detect root solution, module installation, and version in a single shell call.
     * Serialized via [refreshMutex] so concurrent callers never wipe/flash RootSolution.NONE.
     */
    suspend fun getRootAndModuleInfo(forceRefresh: Boolean = false): RootModuleInfo = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            val cached = cachedInfo
            if (cached != null && cached.rootSolution != RootSolution.NONE) {
                return@withContext cached
            }
        }

        refreshMutex.withLock {
            val previousValid = cachedInfo?.takeIf { it.rootSolution != RootSolution.NONE }
            if (!forceRefresh && previousValid != null) {
                return@withLock previousValid
            }

            if (!RootShell.isRootAvailable(forceRefresh = forceRefresh)) {
                // Keep returning NONE when root is genuinely unavailable, never permanently caching it.
                return@withLock RootModuleInfo()
            }

            val batchScript = """
                # ── Root solution detection (Magisk / KernelSU / APatch / TempRoot) ──
                if command -v magisk >/dev/null 2>&1 || [ -x /data/adb/magisk/magisk ] || magisk -v >/dev/null 2>&1; then
                    echo "ROOT:MAGISK"
                elif [ -e /data/adb/ksud ] || [ -e /data/adb/ksu/ksud ] || [ -e /data/adb/ksu/bin/ksud ] || ksud -V >/dev/null 2>&1; then
                    echo "ROOT:KERNELSU"
                elif [ -e /data/adb/apd ] || [ -e /data/adb/ap/bin/apd ] || apd -V >/dev/null 2>&1; then
                    echo "ROOT:APATCH"
                elif su --version 2>/dev/null | grep -qi "supersu"; then
                    echo "ROOT:MAGISK"
                else
                    echo "ROOT:TEMPROOT"
                fi

                # ── Module directory discovery (all known root manager paths) ──
                MODULE_FOUND=0
                for TRY_MOD in \
                    "/data/adb/modules/MountX" \
                    "/data/adb/modules/mountx" \
                    "/data/adb/modules/Mountify" \
                    "/data/adb/modules/mountify" \
                    "/data/adb/ksu/modules/MountX" \
                    "/data/adb/ksu/modules/mountx" \
                    "/data/adb/ksud/modules/MountX" \
                    "/data/adb/ksud/modules/mountx" \
                    "/data/adb/ap/modules/MountX" \
                    "/data/adb/ap/modules/mountx"; do
                    if [ -d "${'$'}TRY_MOD" ] && [ ! -f "${'$'}TRY_MOD/disable" ] && [ ! -f "${'$'}TRY_MOD/remove" ]; then
                        echo "MODULE:1"
                        if [ -f "${'$'}TRY_MOD/module.prop" ]; then
                            grep '^version=' "${'$'}TRY_MOD/module.prop" | head -n 1
                            grep '^versionCode=' "${'$'}TRY_MOD/module.prop" | head -n 1
                        else
                            echo "version="
                            echo "versionCode=0"
                        fi
                        MODULE_FOUND=1
                        break
                    fi
                done
                if [ "${'$'}MODULE_FOUND" -eq 0 ]; then
                    echo "MODULE:0"
                    echo "version="
                    echo "versionCode=0"
                fi
            """.trimIndent()

            val res = RootShell.exec(batchScript)
            var rootSol = RootSolution.NONE
            var modInstalled = false
            var modVer = ""
            var modVerCode = 0

            if (res.isSuccess) {
                for (line in res.stdout) {
                    val trimmed = line.trim()
                    when {
                        trimmed == "ROOT:MAGISK" -> rootSol = RootSolution.MAGISK
                        trimmed == "ROOT:KERNELSU" -> rootSol = RootSolution.KERNELSU
                        trimmed == "ROOT:APATCH" -> rootSol = RootSolution.APATCH
                        trimmed == "ROOT:TEMPROOT" -> rootSol = RootSolution.TEMPROOT
                        trimmed == "MODULE:1" -> modInstalled = true
                        trimmed == "MODULE:0" -> modInstalled = false
                        trimmed.startsWith("version=") -> modVer = trimmed.removePrefix("version=").trim()
                        trimmed.startsWith("versionCode=") -> modVerCode = trimmed.removePrefix("versionCode=").trim().toIntOrNull() ?: 0
                    }
                }
            }

            if (res.isSuccess && rootSol == RootSolution.NONE && !modInstalled && RootShell.isRootAvailable()) {
                rootSol = RootSolution.TEMPROOT
            } else if (rootSol == RootSolution.NONE && modInstalled) {
                rootSol = RootSolution.KERNELSU
            }

            if (!res.isSuccess && rootSol == RootSolution.NONE && previousValid != null) {
                return@withLock previousValid
            }

            val info = RootModuleInfo(rootSol, modInstalled, modVer, modVerCode)
            if (rootSol != RootSolution.NONE) {
                cachedInfo = info
            }
            info
        }
    }

    /**
     * Detect which root solution is currently active.
     */
    suspend fun detectRootSolution(): RootSolution {
        return getRootAndModuleInfo().rootSolution
    }

    /**
     * Check if the MountX Magisk/KSU module is installed.
     */
    suspend fun isModuleInstalled(): Boolean {
        return getRootAndModuleInfo().isModuleInstalled
    }

    /**
     * Get the installed module version from module.prop
     */
    suspend fun getModuleVersion(): String {
        return getRootAndModuleInfo().moduleVersion
    }

    fun invalidateCache() {
        cachedInfo = null
    }
}
