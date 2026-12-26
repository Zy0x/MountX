package app.mountx.data.rescue

import app.mountx.data.db.GameDao
import app.mountx.data.model.MountStatus
import app.mountx.root.MountManager
import app.mountx.root.RootShell
import app.mountx.util.AppLogger
import app.mountx.util.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EmergencyRescueManager @Inject constructor(
    private val gameDao: GameDao,
    private val mountManager: MountManager,
    private val appPreferences: AppPreferences
) {

    companion object {
        const val RESCUE_SCRIPT_PATH = "/sdcard/MountX_Emergency_Restore.sh"
    }

    /**
     * Generates a standalone emergency restore shell script at /sdcard/MountX_Emergency_Restore.sh
     * Can be run anytime via Termux (su -c "sh /sdcard/MountX_Emergency_Restore.sh") or ADB shell.
     */
    suspend fun generateRescueScript(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val sdBase = appPreferences.sdBasePath.first()
            val scriptContent = """
                #!/system/bin/sh
                # ==============================================================================
                # MountX Emergency Restore & Rescue Script
                # Can be run via ADB Shell, Termux (su), or Recovery Terminal
                # ==============================================================================
                echo "[*] MountX Emergency Restore Initiated..."
                
                # 1. Unmount ONLY bind mounts backed by SD_BASE block device or containers under SD_BASE/ (no -f)
                echo "[*] Unmounting bind mounts from $sdBase..."
                SB_CLEAN="${sdBase.trimEnd('/')}"
                _mi=/proc/1/mountinfo
                [ -r "${'$'}_mi" ] || _mi=/proc/self/mountinfo
                SD_BLK=${'$'}(B="${'$'}SB_CLEAN" awk -F ' - ' '{split(${'$'}1,L," ");split(${'$'}2,R," ");m=L[5];gsub(/\\040/," ",m);if(m==ENVIRON["B"])d=R[2]} END{print d}' "${'$'}_mi" 2>/dev/null)
                if [ -z "${'$'}SD_BLK" ]; then
                    SD_BLK=${'$'}(awk -v b="${'$'}SB_CLEAN" '${'$'}2 == b {print ${'$'}1; exit}' /proc/mounts 2>/dev/null)
                fi
                R_BLK=""
                [ -n "${'$'}SD_BLK" ] && R_BLK=${'$'}(readlink -f "${'$'}SD_BLK" 2>/dev/null || echo "${'$'}SD_BLK")
                SB_LOOPS=" "
                for _lrow in ${'$'}(losetup -a 2>/dev/null | tr ' ' '_'); do
                    case "${'$'}_lrow" in
                        *"(${'$'}SB_CLEAN/"*|*".mountx/containers/"*)
                            _ldev="${'$'}{_lrow%%:*}"
                            [ -n "${'$'}_ldev" ] && SB_LOOPS="${'$'}SB_LOOPS${'$'}_ldev "
                            ;;
                    esac
                done
                awk -F ' - ' -v d1="${'$'}R_BLK" -v d2="${'$'}SD_BLK" -v sb="${'$'}SB_CLEAN" -v loops="${'$'}SB_LOOPS" '
                    {
                        split(${'$'}1, L, " "); split(${'$'}2, R, " ")
                        dev = R[2]; mnt = L[5]; gsub(/\\040/, " ", mnt)
                        if (mnt == sb || mnt == "" || mnt == "/") next
                        hit = 0
                        if ((d1 != "" && dev == d1) || (d2 != "" && dev == d2)) hit = 1
                        else if (loops != " " && index(loops, " " dev " ") > 0) hit = 1
                        if (hit) print length(mnt), mnt
                    }
                ' "${'$'}_mi" 2>/dev/null | sort -rn -k1,1 | cut -d' ' -f2- | awk '!seen[${'$'}0]++' | while IFS= read -r m; do
                    [ -n "${'$'}m" ] || continue
                    echo "    Unmounting ${'$'}m"
                    umount "${'$'}m" 2>/dev/null || umount -l "${'$'}m" 2>/dev/null
                done
                
                # 2. Reset and restore internal storage permissions
                echo "[*] Restoring internal storage permissions..."
                chmod 775 /data/media/0/Android/data 2>/dev/null
                chmod 775 /data/media/0/Android/obb 2>/dev/null
                chmod 775 /data/media/0/Android/media 2>/dev/null
                
                # 3. Restore SELinux contexts
                echo "[*] Restoring SELinux contexts..."
                restorecon -R /data/media/0/Android 2>/dev/null
                
                # 4. Sync filesystem buffers
                sync
                
                echo "[+] MountX Emergency Restore Completed Successfully!"
                echo "[+] All bind-mounts detached and storage permissions restored."
            """.trimIndent()

            val escaped = scriptContent.replace("'", "'\\''")
            RootShell.exec("echo '$escaped' > \"$RESCUE_SCRIPT_PATH\" && chmod 755 \"$RESCUE_SCRIPT_PATH\"")
            AppLogger.success("Rescue", "Generated emergency restore script at $RESCUE_SCRIPT_PATH")
            RESCUE_SCRIPT_PATH
        }
    }

    /**
     * Executes 1-click total emergency recovery directly inside MountX.
     * Unmounts all game directories, resets permissions, and restores SELinux.
     */
    suspend fun executeEmergencyReset(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val sdBase = appPreferences.sdBasePath.first()
            AppLogger.warn("Rescue", "Executing Emergency Panic Reset on $sdBase...")

            // 1. Force unmount all game bind-mounts
            mountManager.unmountAll(sdBase)

            // 2. Restore internal storage permissions
            RootShell.exec("chmod 775 /data/media/0/Android/data 2>/dev/null")
            RootShell.exec("chmod 775 /data/media/0/Android/obb 2>/dev/null")
            RootShell.exec("chmod 775 /data/media/0/Android/media 2>/dev/null")
            RootShell.exec("restorecon -R /data/media/0/Android 2>/dev/null")
            RootShell.exec("sync")

            // 3. Mark all games as UNMOUNTED in Room DB
            val games = gameDao.getAllGames().firstOrNull() ?: emptyList()
            for (g in games) {
                gameDao.updateMountStatus(g.packageName, MountStatus.UNMOUNTED)
            }

            AppLogger.success("Rescue", "Emergency Panic Reset completed. All mounts cleared and permissions restored.")
        }
    }
}
