#!/system/bin/sh
# =============================================================================
# MountX — uninstall.sh
# Magisk / KernelSU / APatch official module uninstall script.
# Triggered automatically when the module is removed.
# Ensures clean ecosystem teardown with Zero-Residue Policy.
# =============================================================================

MODDIR="${0%/*}"

# 1. Unmount ONLY bind mounts backed by SD_BASE's block device or containers under SD_BASE/
if [ -f "${MODDIR}/config.conf" ]; then
    . "${MODDIR}/config.conf"
fi
SD_BASE="${SD_BASE:-/data/sdext2}"
SB_CLEAN="${SD_BASE%/}"

_mi="/proc/1/mountinfo"
[ -r "$_mi" ] || _mi="/proc/self/mountinfo"
SD_BLK="${SD_BLOCK:-}"
if [ -z "$SD_BLK" ] && [ -r "$_mi" ]; then
    SD_BLK=$(B="$SB_CLEAN" awk -F ' - ' '{split($1,L," ");split($2,R," ");m=L[5];gsub(/\\040/," ",m);if(m==ENVIRON["B"])d=R[2]} END{print d}' "$_mi" 2>/dev/null)
fi
if [ -z "$SD_BLK" ]; then
    SD_BLK=$(awk -v b="$SB_CLEAN" '$2 == b {print $1; exit}' /proc/mounts 2>/dev/null)
fi
R_BLK=""
[ -n "$SD_BLK" ] && R_BLK=$(readlink -f "$SD_BLK" 2>/dev/null || echo "$SD_BLK")

SB_LOOPS=" "
for _lrow in $(losetup -a 2>/dev/null | tr ' ' '_'); do
    case "$_lrow" in
        *"($SB_CLEAN/"*|*".mountx/containers/"*)
            _ldev="${_lrow%%:*}"
            [ -n "$_ldev" ] && SB_LOOPS="${SB_LOOPS}${_ldev} "
            ;;
    esac
done

if [ -r "$_mi" ]; then
    awk -F ' - ' -v d1="$R_BLK" -v d2="$SD_BLK" -v sb="$SB_CLEAN" -v loops="$SB_LOOPS" '
        {
            split($1, L, " "); split($2, R, " ")
            dev = R[2]; mnt = L[5]; gsub(/\\040/, " ", mnt)
            if (mnt == sb || mnt == "" || mnt == "/") next
            hit = 0
            if ((d1 != "" && dev == d1) || (d2 != "" && dev == d2)) hit = 1
            else if (loops != " " && index(loops, " " dev " ") > 0) hit = 1
            if (hit) print length(mnt), mnt
        }
    ' "$_mi" 2>/dev/null | sort -rn -k1,1 | cut -d' ' -f2- | awk '!seen[$0]++' | while IFS= read -r m; do
        [ -n "$m" ] && (umount "$m" 2>/dev/null || umount -l "$m" 2>/dev/null)
    done
fi

# Also lazy unmount SD_BASE itself if mounted (no -f to protect F2FS superblock)
umount "$SB_CLEAN" 2>/dev/null || umount -l "$SB_CLEAN" 2>/dev/null

# 2. Detach any virtual loop containers associated with .mountx/containers
for loop_dev in $(losetup -a 2>/dev/null | grep "\.mountx/containers" | cut -d':' -f1); do
    if [ -n "$loop_dev" ]; then
        sync
        umount "$loop_dev" 2>/dev/null || umount -l "$loop_dev" 2>/dev/null
        losetup -d "$loop_dev" 2>/dev/null
    fi
done

# 3. Restore internal storage folder permissions and SELinux contexts to factory stock
chmod 775 /data/media/0/Android/data /data/media/0/Android/obb /data/media/0/Android/media 2>/dev/null
restorecon -FR /data/media/0/Android 2>/dev/null

# Dual apps / multi-user restore if present
if [ -d "/data/media/999/Android" ]; then
    chmod 775 /data/media/999/Android/data /data/media/999/Android/obb /data/media/999/Android/media 2>/dev/null
    restorecon -FR /data/media/999/Android 2>/dev/null
fi

# 4. Clean up runtime memory buffers, mounts, and sentinels in /dev/
rm -rf /dev/mountx 2>/dev/null
rm -f /dev/.mountx* 2>/dev/null

# 5. Clean up temporary installation and legacy residue (Zero-Residue Policy)
rm -f /data/local/tmp/MountX* /data/local/tmp/mountx* 2>/dev/null
rm -rf /data/adb/modules/Mountify /data/adb/modules/mountx 2>/dev/null

# Exit cleanly
exit 0
