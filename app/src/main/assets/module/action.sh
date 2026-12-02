#!/system/bin/sh
# MountX Module Action Button Handler (Magisk v28+ / KernelSU / APatch)

MODDIR="${0%/*}"
[ -z "${MODDIR}" ] && MODDIR="/data/adb/modules/MountX"

ui_print() {
    echo "$1"
}

find_installed_pkg() {
    if pm path app.mountx >/dev/null 2>&1; then
        echo "app.mountx"
        return 0
    elif pm path app.mountx.debug >/dev/null 2>&1; then
        echo "app.mountx.debug"
        return 0
    fi
    return 1
}

find_bundled_apk() {
    for _cand in \
        "${MODDIR}/MountX.apk" \
        "/data/adb/modules_update/MountX/MountX.apk" \
        /storage/emulated/0/Download/MountX*.apk \
        /data/media/0/Download/MountX*.apk; do
        [ -f "${_cand}" ] && [ -s "${_cand}" ] && {
            echo "${_cand}"
            return 0
        }
    done
    return 1
}

# Wait briefly for a volume key press (return 0=Vol+, 1=Vol-, 2=timeout/unavailable)
choose_vol_key() {
    local _ev
    _ev=$(timeout 10 getevent -qlc 2 /dev/input/event* 2>/dev/null | grep -m1 -E "KEY_VOLUMEUP|KEY_VOLUMEDOWN")
    case "${_ev}" in
        *KEY_VOLUMEUP*) return 0 ;;
        *KEY_VOLUMEDOWN*) return 1 ;;
        *) return 2 ;;
    esac
}

ui_print "========================================"
ui_print "             MountX Action              "
ui_print "========================================"

PKG=$(find_installed_pkg)
if [ -n "${PKG}" ]; then
    rm -f "${MODDIR}/disable" "${MODDIR}/remove" 2>/dev/null || true

    # Ensure background daemon is running
    if ! pgrep -f "${MODDIR}/service.sh" >/dev/null 2>&1; then
        ui_print "- Starting MountX watchdog service..."
        nohup /system/bin/sh "${MODDIR}/service.sh" >/dev/null 2>&1 &
        sleep 2
    fi

    SD_BASE="?"
    [ -f "${MODDIR}/config.conf" ] && SD_BASE=$(grep -E '^SD_BASE=' "${MODDIR}/config.conf" | cut -d= -f2 | tr -d '\r\n"')
    TOTAL_ENTRIES=0
    [ -f "${MODDIR}/mountpoints.conf" ] && TOTAL_ENTRIES=$(grep -cvE '^[[:space:]]*(#|$)' "${MODDIR}/mountpoints.conf" 2>/dev/null || echo 0)
    WD_PID=$(pgrep -f "${MODDIR}/service.sh" 2>/dev/null | head -n 1)

    ui_print "  [OK] App installed : ${PKG}"
    ui_print "  [OK] SD_BASE       : ${SD_BASE:-/data/sdext2}"
    ui_print "  [OK] Mount targets : ${TOTAL_ENTRIES}"
    ui_print "  [OK] Service PID   : ${WD_PID:-starting}"
    ui_print "- Opening MountX app..."
    am start -n "${PKG}/app.mountx.MainActivity" >/dev/null 2>&1 || \
        monkey -p "${PKG}" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
    ui_print "========================================"
    exit 0
fi

ui_print "  [!] MountX companion app is NOT installed."
APK_PATH=$(find_bundled_apk)
if [ -n "${APK_PATH}" ]; then
    ui_print "  Found APK: ${APK_PATH}"
    ui_print ""
    ui_print "  Install MountX.apk now?"
    ui_print "  [Vol +] Yes, install now  (10s)"
    ui_print "  [Vol -] No, cancel"
    choose_vol_key
    _ans=$?
    if [ "${_ans}" -eq 0 ]; then
        ui_print "- Installing MountX..."
        _tmp_apk="/data/local/tmp/MountX_action_install.apk"
        cp -f "${APK_PATH}" "${_tmp_apk}" 2>/dev/null && chmod 644 "${_tmp_apk}" 2>/dev/null
        if pm install -r "${_tmp_apk}" >/dev/null 2>&1 || pm install "${_tmp_apk}" >/dev/null 2>&1; then
            rm -f "${_tmp_apk}" 2>/dev/null || true
            case "${APK_PATH}" in
                "${MODDIR}/MountX.apk"|"/data/adb/modules_update/MountX/MountX.apk")
                    rm -f "${APK_PATH}" 2>/dev/null || true
                    ;;
            esac
            rm -f "${MODDIR}/disable" "${MODDIR}/remove" 2>/dev/null || true
            nohup /system/bin/sh "${MODDIR}/service.sh" >/dev/null 2>&1 &
            ui_print "  [OK] MountX installed! Launching app..."
            am start -n "app.mountx/.MainActivity" >/dev/null 2>&1 || \
                monkey -p "app.mountx" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
        else
            rm -f "${_tmp_apk}" 2>/dev/null || true
            ui_print "  [ERR] Failed to install APK via pm. Please open WebUI or install manually."
            exit 1
        fi
    elif [ "${_ans}" -eq 1 ]; then
        ui_print "- Cancelled by user."
    else
        ui_print "- No volume key pressed (timeout). Tip: tap WebUI for on-screen confirmation."
    fi
else
    ui_print "  No offline MountX.apk found on device."
    ui_print "  Download latest release from:"
    ui_print "  https://github.com/Zy0x/MountX/releases/latest"
    ui_print "- Opening download page..."
    am start -a android.intent.action.VIEW -d "https://github.com/Zy0x/MountX/releases/latest" >/dev/null 2>&1 || true
fi
ui_print "========================================"
exit 0
