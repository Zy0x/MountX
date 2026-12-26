#!/sbin/sh
##########################################################################################
# MountX Module Installation Script (Magisk / KernelSU / APatch)
##########################################################################################

ui_print "************************************************"
ui_print "                   MountX                       "
ui_print "     Kernel VFS Bind-Mount Game Engine          "
ui_print "************************************************"

# 1. Preserve Existing User Configuration (Upgrade Protection)
PREV_MOD=""
if [ -d "/data/adb/modules/MountX" ]; then
    PREV_MOD="/data/adb/modules/MountX"
elif [ -d "/data/adb/modules/mountx" ]; then
    PREV_MOD="/data/adb/modules/mountx"
fi

if [ -n "$PREV_MOD" ]; then
    ui_print "- Preserving existing configuration..."
    [ -f "$PREV_MOD/config.conf" ] && cp -f "$PREV_MOD/config.conf" /data/local/tmp/mountx_cfg.bak 2>/dev/null
    [ -f "$PREV_MOD/gamelist.conf" ] && cp -f "$PREV_MOD/gamelist.conf" /data/local/tmp/mountx_game.bak 2>/dev/null
    [ -f "$PREV_MOD/mountpoints.conf" ] && cp -f "$PREV_MOD/mountpoints.conf" /data/local/tmp/mountx_mp.bak 2>/dev/null
fi

# 2. Check Architecture & Android API Level
ui_print "- Checking Android Environment..."
API=$(getprop ro.build.version.sdk)
if [ -n "$API" ] && [ "$API" -lt 29 ]; then
    abort "! MountX requires Android 10 or newer (API 29+). Detected API: $API"
fi
ui_print "  [✓] Android $(getprop ro.build.version.release) (API $API) verified."

# 3. Extract and Install Companion APK
APK_FILE=""
if [ -f "$MODPATH/MountX.apk" ]; then
    APK_FILE="$MODPATH/MountX.apk"
elif [ -f "$ZIPFILE" ]; then
    ui_print "- Extracting MountX companion app..."
    unzip -o "$ZIPFILE" "MountX.apk" -d "$MODPATH" >/dev/null 2>&1
    [ -f "$MODPATH/MountX.apk" ] && APK_FILE="$MODPATH/MountX.apk"
fi

APK_PENDING_REBOOT=0
MOD_VC=$(grep -E '^versionCode=' "$MODPATH/module.prop" 2>/dev/null | cut -d= -f2 | tr -d ' \r\t\n')
CUR_APP_VC=$(dumpsys package app.mountx 2>/dev/null | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -n 1)
if [ -n "$APK_FILE" ] && [ -f "$APK_FILE" ]; then
    if [ -n "$CUR_APP_VC" ] && [ -n "$MOD_VC" ] && [ "$CUR_APP_VC" -ge "$MOD_VC" ] 2>/dev/null; then
        ui_print "  [✓] MountX companion app is already up to date (code $CUR_APP_VC)."
        rm -f "$APK_FILE"
    else
        ui_print "- Installing/updating companion app (MountX.apk)..."
        cp -f "$APK_FILE" /data/local/tmp/MountX_install.apk
        chmod 644 /data/local/tmp/MountX_install.apk 2>/dev/null
        pm install -r /data/local/tmp/MountX_install.apk >/dev/null 2>&1 || pm install /data/local/tmp/MountX_install.apk >/dev/null 2>&1
        NEW_APP_VC=$(dumpsys package app.mountx 2>/dev/null | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -n 1)
        if [ $? -eq 0 ] && pm path app.mountx >/dev/null 2>&1 && [ "${NEW_APP_VC:-0}" -ge "${MOD_VC:-0}" ] 2>/dev/null; then
            ui_print "  [✓] MountX app synced successfully (code ${NEW_APP_VC:-ok})!"
            rm -f "$APK_FILE"
        else
            APK_PENDING_REBOOT=1
            ui_print "  [!] Package Manager unavailable or busy now. Keeping MountX.apk for first-boot/Action install."
            set_perm "$APK_FILE" 0 0 0644
        fi
        rm -f /data/local/tmp/MountX_install.apk
    fi
fi

# 4. Setup Permissions
ui_print "- Setting permissions..."
set_perm_recursive "$MODPATH" 0 0 0755 0644
set_perm "$MODPATH/service.sh" 0 0 0755
[ -f "$MODPATH/post-fs-data.sh" ] && set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
[ -f "$MODPATH/sepolicy.rule" ] && set_perm "$MODPATH/sepolicy.rule" 0 0 0644
[ -f "$MODPATH/action.sh" ] && set_perm "$MODPATH/action.sh" 0 0 0755
set_perm "$MODPATH/uninstall.sh" 0 0 0755
[ -f "$MODPATH/banner.png" ] && set_perm "$MODPATH/banner.png" 0 0 0644
[ -f "$MODPATH/action_icon.png" ] && set_perm "$MODPATH/action_icon.png" 0 0 0644

# Setup standalone binaries and applets
if [ -d "$MODPATH/bin" ]; then
    ui_print "- Setting up standalone binary toolchain..."
    set_perm_recursive "$MODPATH/bin" 0 0 0755 0755
    if [ -f "$MODPATH/bin/busybox" ]; then
        set_perm "$MODPATH/bin/busybox" 0 0 0755
        for _tool in fstrim awk flock blkid losetup fdisk tar; do
            if [ ! -e "$MODPATH/bin/${_tool}" ] && ! command -v "${_tool}" >/dev/null 2>&1; then
                ln -sf "$MODPATH/bin/busybox" "$MODPATH/bin/${_tool}" 2>/dev/null || true
            fi
        done
    fi
    if [ -x "/system/bin/make_f2fs" ] && [ ! -e "$MODPATH/bin/mkfs.f2fs" ] && ! command -v mkfs.f2fs >/dev/null 2>&1; then
        ln -sf "/system/bin/make_f2fs" "$MODPATH/bin/mkfs.f2fs" 2>/dev/null || true
    fi
fi

# Restore preserved user configurations if existed
if [ -f /data/local/tmp/mountx_cfg.bak ]; then
    cp -f /data/local/tmp/mountx_cfg.bak "$MODPATH/config.conf" 2>/dev/null
    set_perm "$MODPATH/config.conf" 0 0 0644
    rm -f /data/local/tmp/mountx_cfg.bak
    ui_print "  [✓] Restored user config.conf"
fi
if [ -f /data/local/tmp/mountx_game.bak ]; then
    cp -f /data/local/tmp/mountx_game.bak "$MODPATH/gamelist.conf" 2>/dev/null
    set_perm "$MODPATH/gamelist.conf" 0 0 0644
    rm -f /data/local/tmp/mountx_game.bak
    ui_print "  [✓] Restored user gamelist.conf"
fi
if [ -f /data/local/tmp/mountx_mp.bak ]; then
    cp -f /data/local/tmp/mountx_mp.bak "$MODPATH/mountpoints.conf" 2>/dev/null
    set_perm "$MODPATH/mountpoints.conf" 0 0 0644
    rm -f /data/local/tmp/mountx_mp.bak
    ui_print "  [✓] Restored user mountpoints.conf"
fi

# 5. Prepare MountX Data Directories
mkdir -p /data/sdext2
chmod 775 /data/sdext2 2>/dev/null

# 6. Zero-Residue Policy: Purge Installation Files & Residual Artifacts
ui_print "- Purging installation residue (Zero-Residue Policy)..."
rm -rf "$MODPATH/META-INF" "$MODPATH/webroot" 2>/dev/null || true
[ "${APK_PENDING_REBOOT:-0}" -eq 0 ] && rm -f "$MODPATH/MountX.apk" /data/adb/modules_update/MountX/MountX.apk 2>/dev/null || true
rm -f "$MODPATH"/*.bak* "$MODPATH"/*.tmp "$MODPATH/mountx_watchdog.log" 2>/dev/null || true
rm -f /data/local/tmp/MountX* /data/local/tmp/mountx* 2>/dev/null || true
rm -rf /data/adb/modules/Mountify /data/adb/modules_update/Mountify 2>/dev/null || true
rm -f "$MODPATH/customize.sh" 2>/dev/null || true

ui_print "************************************************"
ui_print "  MountX Module installed successfully!         "
ui_print "  Please reboot your device to activate service."
ui_print "************************************************"
