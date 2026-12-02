#!/system/bin/sh
# MountX Module Action Button Handler (Magisk v28+ / KernelSU / APatch)

MODDIR="${0%/*}"
[ -z "${MODDIR}" ] && MODDIR="/data/adb/modules/MountX"
CONF_FILE="${MODDIR}/config.conf"
MP_FILE="${MODDIR}/mountpoints.conf"
GITHUB_API="https://api.github.com/repos/Zy0x/MountX/releases/latest"

ui_print() {
    echo "$1"
}

hr() {
    ui_print "----------------------------------------"
}

resolve_busybox() {
    if [ -x "/dev/mountx_bin/busybox" ]; then
        echo "/dev/mountx_bin/busybox"
    elif [ -x "${MODDIR}/bin/busybox" ]; then
        echo "${MODDIR}/bin/busybox"
    elif command -v busybox >/dev/null 2>&1; then
        command -v busybox
    fi
}

is_id_locale() {
    local _loc
    _loc=$(getprop persist.sys.locale 2>/dev/null)
    [ -z "${_loc}" ] && _loc=$(getprop ro.product.locale 2>/dev/null)
    case "${_loc}" in
        id*|in*) return 0 ;;
        *) return 1 ;;
    esac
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

find_local_apk() {
    for _cand in \
        "${MODDIR}/MountX.apk" \
        "/data/adb/modules_update/MountX/MountX.apk" \
        /storage/emulated/0/Download/MountX*.apk \
        /data/media/0/Download/MountX*.apk; do
        [ -f "${_cand}" ] && [ -s "${_cand}" ] || continue
        case "$(dd if="${_cand}" bs=2 count=1 2>/dev/null)" in
            PK*)
                echo "${_cand}"
                return 0
                ;;
        esac
    done
    return 1
}

# Detect input event nodes capable of volume keys so touch/sensor noise never interrupts key wait
find_vol_input_devs() {
    local _devs=""
    _devs=$(getevent -p 2>/dev/null | awk '
        /^add device [0-9]+:/ { dev=$4 }
        /0072|0073|KEY_VOLUMEDOWN|KEY_VOLUMEUP/ {
            if (dev != "" && seen[dev] != 1) {
                seen[dev]=1; out=(out=="" ? dev : out " " dev)
            }
        }
        END { print out }')
    echo "${_devs}"
}

# Wait up to N seconds for physical Volume+ or Volume- press (0=Vol+, 1=Vol-, 2=timeout)
choose_vol_key() {
    local _wait_sec="${1:-10}"
    local _now _deadline _rem _devs _ev _dev_arg
    _devs=$(find_vol_input_devs)
    _now=$(date +%s 2>/dev/null || echo 0)
    _deadline=$((_now + _wait_sec))

    while true; do
        _now=$(date +%s 2>/dev/null || echo 0)
        _rem=$((_deadline - _now))
        [ "${_rem}" -le 0 ] && return 2

        _ev=""
        case "${_devs}" in
            ""|*" "*)
                _ev=$(timeout "${_rem}" getevent -qlc 1 2>/dev/null)
                ;;
            *)
                _ev=$(timeout "${_rem}" getevent -qlc 1 "${_devs}" 2>/dev/null)
                ;;
        esac
        [ -z "${_ev}" ] && return 2

        case "${_ev}" in
            *KEY_VOLUMEUP*DOWN*) return 0 ;;
            *KEY_VOLUMEDOWN*DOWN*) return 1 ;;
        esac
    done
}

fetch_text() {
    local _url="$1"
    local _bb
    _bb=$(resolve_busybox)
    if command -v curl >/dev/null 2>&1; then
        curl -fsSL --connect-timeout 10 --max-time 20 "${_url}" 2>/dev/null && return 0
    fi
    if [ -n "${_bb}" ]; then
        "${_bb}" wget -qO- -T 20 "${_url}" 2>/dev/null && return 0
    fi
    return 1
}

download_file() {
    local _url="$1"
    local _out="$2"
    local _bb
    _bb=$(resolve_busybox)
    rm -f "${_out}" 2>/dev/null || true
    if command -v curl >/dev/null 2>&1; then
        curl -fsSL --connect-timeout 15 --max-time 180 -o "${_out}" "${_url}" 2>/dev/null && [ -s "${_out}" ] && return 0
    fi
    if [ -n "${_bb}" ]; then
        "${_bb}" wget -q -T 180 -O "${_out}" "${_url}" 2>/dev/null && [ -s "${_out}" ] && return 0
    fi
    rm -f "${_out}" 2>/dev/null || true
    return 1
}

install_apk_file() {
    local _src="$1"
    local _tmp="/data/local/tmp/MountX_action_install.apk"
    cp -f "${_src}" "${_tmp}" 2>/dev/null || return 1
    chmod 644 "${_tmp}" 2>/dev/null
    local _out
    _out=$(pm install -r "${_tmp}" 2>&1 || pm install "${_tmp}" 2>&1)
    rm -f "${_tmp}" 2>/dev/null || true
    if echo "${_out}" | grep -qi "Success"; then
        case "${_src}" in
            "${MODDIR}/MountX.apk"|"/data/adb/modules_update/MountX/MountX.apk"|"/data/local/tmp/MountX_dl.apk")
                rm -f "${_src}" 2>/dev/null || true
                ;;
        esac
        return 0
    fi
    return 1
}

launch_app() {
    local _pkg="$1"
    am start -n "${_pkg}/app.mountx.MainActivity" >/dev/null 2>&1 || \
        monkey -p "${_pkg}" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 || true
}

confirm_and_launch_after_install() {
    start_service_daemon
    hr
    if [ "${USE_ID}" -eq 1 ]; then
        ui_print "  [OK] MountX berhasil dipasang!"
        ui_print "  Buka aplikasi sekarang?"
        ui_print "  [Vol +] Ya   |   [Vol -] Selesai"
    else
        ui_print "  [OK] MountX installed!"
        ui_print "  Open app now?"
        ui_print "  [Vol +] Yes  |   [Vol -] Done"
    fi
    hr
    choose_vol_key 10
    if [ $? -eq 0 ]; then
        if [ "${USE_ID}" -eq 1 ]; then
            ui_print "  -> Membuka MountX..."
        else
            ui_print "  -> Opening MountX..."
        fi
        launch_app "app.mountx"
    fi
}

start_service_daemon() {
    rm -f "${MODDIR}/disable" "${MODDIR}/remove" 2>/dev/null || true
    if ! pgrep -f "${MODDIR}/service.sh" >/dev/null 2>&1 && [ -f "${MODDIR}/service.sh" ]; then
        touch /dev/.mountx_booted 2>/dev/null || true
        nohup /system/bin/sh "${MODDIR}/service.sh" >/dev/null 2>&1 &
        sleep 2
    fi
}

count_mounts() {
    local _active=0 _ready=0 _missing=0 _p _c _s _d _pm _u _uid _d1 _d2 _pm_cache=" " _pm_miss=" " _live_apk _live_dir
    [ -f "${MP_FILE}" ] || { echo "0 0 0"; return 0; }
    local _mi_snap
    _mi_snap=$(awk '{m=$5; gsub(/\\040/," ",m); print m}' /proc/1/mountinfo 2>/dev/null)
    while IFS='|' read -r _p _c _s _d _pm _u _uid || [ -n "${_p}" ]; do
        case "${_p}" in ""|\#*) continue ;; esac
        _p=$(echo "${_p}" | tr -d '\r')
        _c=$(echo "${_c}" | tr -d '\r')
        _s=$(echo "${_s}" | tr -d '\r')
        _d=$(echo "${_d}" | tr -d '\r')
        [ -z "${_d}" ] && continue

        # Skip uninstalled / broken packages and detached external disks when computing expected mounts
        if [ -n "${_p}" ] && [ "${_c}" != "CUSTOM" ]; then
            case "${_pm_miss}" in
                *" ${_p} "*) continue ;;
            esac
            case "${_pm_cache}" in
                *" ${_p} "*) ;;
                *)
                    if pm path "${_p}" >/dev/null 2>&1; then
                        _pm_cache="${_pm_cache}${_p} "
                    else
                        _pm_miss="${_pm_miss}${_p} "
                        continue
                    fi
                    ;;
            esac
        fi
        [ -n "${_s}" ] && [ ! -e "${_s}" ] && continue

        _d1="${_d%/}"
        if [ "${_c}" = "APP_PACKAGE" ] && [ -n "${_p}" ]; then
            _live_apk=$(pm path "${_p}" 2>/dev/null | head -n 1 | sed -n 's/^package://p' | tr -d '\r')
            case "${_live_apk}" in
                ""|*==deleted==*|*/vmdl*) continue ;;
                /*)
                    _live_dir=$(dirname "${_live_apk}")
                    case "${_d1}" in
                        */lib/*|*/lib)
                            _d1="${_live_dir}/$(echo "${_d1}" | sed 's|.*/lib|lib|')"
                            [ -z "$(find "${_s}" -maxdepth 2 -name '*.so' 2>/dev/null | head -n 1)" ] && continue
                            ;;
                        *)
                            _d1="${_live_dir}"
                            [ ! -f "${_s}/base.apk" ] || [ ! -s "${_s}/base.apk" ] && continue
                            ;;
                    esac
                    ;;
            esac
        elif [ "${_c}" = "PRIVATE_INTERNAL" ] || [ "${_c}" = "CACHE_SHADERS" ]; then
            if [ -z "$(find "${_s}" -type f -size +0c ! -name '.nomedia' ! -name '.mountx_canary' ! -name '.mountx_perms_ok' ! -name '*.lck' 2>/dev/null | head -n 1)" ]; then
                continue
            fi
        fi

        _ready=$((_ready + 1))
        _d2=""
        case "${_d1}" in
            /data/media/*) _d2="/storage/emulated/${_d1#/data/media/}" ;;
            /storage/emulated/*) _d2="/data/media/${_d1#/storage/emulated/}" ;;
        esac
        if printf '%s\n' "${_mi_snap}" | grep -qxF "${_d1}" || { [ -n "${_d2}" ] && printf '%s\n' "${_mi_snap}" | grep -qxF "${_d2}"; }; then
            _active=$((_active + 1))
        else
            _missing=$((_missing + 1))
        fi
    done < "${MP_FILE}"
    echo "${_active} ${_ready} ${_missing}"
}

if is_id_locale; then
    USE_ID=1
else
    USE_ID=0
fi

MOD_VER=$(grep -E '^version=' "${MODDIR}/module.prop" 2>/dev/null | cut -d= -f2 | tr -d '\r\n')
[ -z "${MOD_VER}" ] && MOD_VER="v2.2.50"

hr
ui_print "  MountX  (${MOD_VER})"
hr

PKG=$(find_installed_pkg)
if [ -n "${PKG}" ]; then
    start_service_daemon

    SD_BASE="/data/sdext2"
    [ -f "${CONF_FILE}" ] && SD_BASE=$(grep -E '^SD_BASE=' "${CONF_FILE}" | cut -d= -f2 | tr -d '\r\n"')
    [ -z "${SD_BASE}" ] && SD_BASE="/data/sdext2"

    FREE_MB=""
    if awk -v t="${SD_BASE%/}" '{m=$5; gsub(/\\040/," ",m); if(m==t){f=1; exit}} END{exit (f?0:1)}' /proc/1/mountinfo 2>/dev/null; then
        FREE_MB=$(df -Pk "${SD_BASE}" 2>/dev/null | awk 'NR==2 {print int($4/1024)}')
        SD_STATE="${SD_BASE} (${FREE_MB:-0} MB)"
    else
        if [ "${USE_ID}" -eq 1 ]; then
            SD_STATE="Terlepas (${SD_BASE})"
        else
            SD_STATE="Detached (${SD_BASE})"
        fi
    fi

    MNT_STAT=$(count_mounts)
    ACT_MNT=$(echo "${MNT_STAT}" | cut -d' ' -f1)
    RDY_MNT=$(echo "${MNT_STAT}" | cut -d' ' -f2)
    MISS_MNT=$(echo "${MNT_STAT}" | cut -d' ' -f3)

    if [ "${MISS_MNT}" -gt 0 ] && [ -n "${FREE_MB}" ]; then
        if [ "${USE_ID}" -eq 1 ]; then
            ui_print "  Sinkronisasi ulang mount..."
        else
            ui_print "  Re-syncing dropped mounts..."
        fi
        touch /dev/.mountx_booted 2>/dev/null || true
        nohup /system/bin/sh "${MODDIR}/service.sh" >/dev/null 2>&1 &
        sleep 4
        MNT_STAT=$(count_mounts)
        ACT_MNT=$(echo "${MNT_STAT}" | cut -d' ' -f1)
        RDY_MNT=$(echo "${MNT_STAT}" | cut -d' ' -f2)
    fi

    WD_PID=$(cat "${MODDIR}/watchdog.pid" 2>/dev/null | tr -d ' \r\n')
    if [ -z "${WD_PID}" ] || [ ! -d "/proc/${WD_PID}" ]; then
        WD_PID=$(pgrep -f "${MODDIR}/service.sh" 2>/dev/null | head -n 1)
    fi
    APP_VER=$(dumpsys package "${PKG}" 2>/dev/null | awk -F= '/versionName=/{print $2; exit}' | tr -d '\r ')

    if [ "${USE_ID}" -eq 1 ]; then
        if [ -n "${WD_PID}" ]; then
            WD_STR="Aktif (PID ${WD_PID})"
        else
            WD_STR="Memulai..."
        fi
        ui_print "  Aplikasi : Terpasang (v${APP_VER:-?})"
        ui_print "  Storage  : ${SD_STATE}"
        ui_print "  Mounts   : ${ACT_MNT}/${RDY_MNT} aktif"
        ui_print "  Watchdog : ${WD_STR}"
        hr
        ui_print "  Buka aplikasi MountX sekarang?"
        ui_print "  [Vol +] Ya, buka aplikasi"
        ui_print "  [Vol -] Tutup   (10 dtk)"
    else
        if [ -n "${WD_PID}" ]; then
            WD_STR="Running (PID ${WD_PID})"
        else
            WD_STR="Starting..."
        fi
        ui_print "  App      : Installed (v${APP_VER:-?})"
        ui_print "  Storage  : ${SD_STATE}"
        ui_print "  Mounts   : ${ACT_MNT}/${RDY_MNT} active"
        ui_print "  Watchdog : ${WD_STR}"
        hr
        ui_print "  Open MountX app now?"
        ui_print "  [Vol +] Yes, open app"
        ui_print "  [Vol -] Close   (10s)"
    fi
    hr

    choose_vol_key 10
    _res=$?
    if [ "${_res}" -eq 0 ]; then
        if [ "${USE_ID}" -eq 1 ]; then
            ui_print "  -> Membuka MountX..."
        else
            ui_print "  -> Opening MountX..."
        fi
        launch_app "${PKG}"
    else
        if [ "${USE_ID}" -eq 1 ]; then
            ui_print "  -> Selesai."
        else
            ui_print "  -> Done."
        fi
    fi
    hr
    exit 0
fi

# ── Companion App Missing Flow ───────────────────────────────────────────────
if [ "${USE_ID}" -eq 1 ]; then
    ui_print "  Aplikasi : Belum terpasang"
    ui_print "  Status   : Menunggu aplikasi MountX"
else
    ui_print "  App      : Not installed"
    ui_print "  Status   : Waiting for MountX app"
fi
hr

LOCAL_APK=$(find_local_apk)
if [ -n "${LOCAL_APK}" ]; then
    APK_NAME=$(basename "${LOCAL_APK}")
    if [ "${USE_ID}" -eq 1 ]; then
        ui_print "  APK lokal ditemukan:"
        ui_print "  ${APK_NAME}"
        ui_print ""
        ui_print "  Pasang aplikasi sekarang?"
        ui_print "  [Vol +] Ya, pasang APK"
        ui_print "  [Vol -] Batal   (12 dtk)"
    else
        ui_print "  Local APK found:"
        ui_print "  ${APK_NAME}"
        ui_print ""
        ui_print "  Install MountX now?"
        ui_print "  [Vol +] Yes, install APK"
        ui_print "  [Vol -] Cancel  (12s)"
    fi
    hr

    choose_vol_key 12
    if [ $? -eq 0 ]; then
        if [ "${USE_ID}" -eq 1 ]; then
            ui_print "  -> Memasang ${APK_NAME}..."
        else
            ui_print "  -> Installing ${APK_NAME}..."
        fi
        if install_apk_file "${LOCAL_APK}"; then
            confirm_and_launch_after_install
        else
            if [ "${USE_ID}" -eq 1 ]; then
                ui_print "  [ERR] Gagal memasang APK via pm."
            else
                ui_print "  [ERR] Failed to install APK via pm."
            fi
            hr
            exit 1
        fi
    else
        if [ "${USE_ID}" -eq 1 ]; then
            ui_print "  -> Dibatalkan."
        else
            ui_print "  -> Cancelled."
        fi
    fi
    hr
    exit 0
fi

# ── No Local APK: Offer Direct Download & Install ────────────────────────────
if [ "${USE_ID}" -eq 1 ]; then
    ui_print "  APK lokal tidak tersedia."
    ui_print "  Unduh rilis resmi dari GitHub?"
    ui_print ""
    ui_print "  [Vol +] Ya, unduh & pasang APK"
    ui_print "  [Vol -] Batal   (12 dtk)"
else
    ui_print "  No local APK found."
    ui_print "  Download latest release from GitHub?"
    ui_print ""
    ui_print "  [Vol +] Yes, download & install"
    ui_print "  [Vol -] Cancel  (12s)"
fi
hr

choose_vol_key 12
if [ $? -ne 0 ]; then
    if [ "${USE_ID}" -eq 1 ]; then
        ui_print "  -> Dibatalkan."
    else
        ui_print "  -> Cancelled."
    fi
    hr
    exit 0
fi

if [ "${USE_ID}" -eq 1 ]; then
    ui_print "  -> Mengambil info rilis terbaru..."
else
    ui_print "  -> Fetching latest release info..."
fi

REL_JSON=$(fetch_text "${GITHUB_API}")
APK_URL=$(echo "${REL_JSON}" | grep -oE 'https://[^"]*\.apk' | head -n 1)
REL_TAG=$(echo "${REL_JSON}" | sed -n 's/.*"tag_name"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)

if [ -z "${APK_URL}" ]; then
    if [ "${USE_ID}" -eq 1 ]; then
        ui_print "  [ERR] Gagal memeriksa rilis GitHub."
        ui_print "  Periksa koneksi internet Anda."
    else
        ui_print "  [ERR] Failed to query GitHub release."
        ui_print "  Please check your internet connection."
    fi
    hr
    exit 1
fi

DL_APK="/data/local/tmp/MountX_dl.apk"
if [ "${USE_ID}" -eq 1 ]; then
    ui_print "  -> Mengunduh ${REL_TAG:-MountX}..."
else
    ui_print "  -> Downloading ${REL_TAG:-MountX}..."
fi

if ! download_file "${APK_URL}" "${DL_APK}"; then
    if [ "${USE_ID}" -eq 1 ]; then
        ui_print "  [ERR] Unduhan APK gagal."
    else
        ui_print "  [ERR] APK download failed."
    fi
    hr
    exit 1
fi

case "$(dd if="${DL_APK}" bs=2 count=1 2>/dev/null)" in
    PK*) ;;
    *)
        rm -f "${DL_APK}" 2>/dev/null || true
        if [ "${USE_ID}" -eq 1 ]; then
            ui_print "  [ERR] Berkas unduhan tidak valid."
        else
            ui_print "  [ERR] Downloaded APK is invalid."
        fi
        hr
        exit 1
        ;;
esac

DL_MB=$(awk -v b="$(stat -c%s "${DL_APK}" 2>/dev/null || echo 0)" 'BEGIN{printf "%.1f", b/1048576}')
hr
if [ "${USE_ID}" -eq 1 ]; then
    ui_print "  Unduhan selesai (${DL_MB} MB)"
    ui_print "  Pasang MountX ${REL_TAG:-APK} sekarang?"
    ui_print ""
    ui_print "  [Vol +] Ya, pasang sekarang"
    ui_print "  [Vol -] Batal & hapus file (12 dtk)"
else
    ui_print "  Download ready (${DL_MB} MB)"
    ui_print "  Install MountX ${REL_TAG:-APK} now?"
    ui_print ""
    ui_print "  [Vol +] Yes, install now"
    ui_print "  [Vol -] Cancel & delete   (12s)"
fi
hr

choose_vol_key 12
if [ $? -ne 0 ]; then
    rm -f "${DL_APK}" 2>/dev/null || true
    if [ "${USE_ID}" -eq 1 ]; then
        ui_print "  -> Dibatalkan. File sementara dihapus."
    else
        ui_print "  -> Cancelled. Temp file removed."
    fi
    hr
    exit 0
fi

if [ "${USE_ID}" -eq 1 ]; then
    ui_print "  -> Memasang aplikasi..."
else
    ui_print "  -> Installing app..."
fi

if install_apk_file "${DL_APK}"; then
    confirm_and_launch_after_install
else
    rm -f "${DL_APK}" 2>/dev/null || true
    if [ "${USE_ID}" -eq 1 ]; then
        ui_print "  [ERR] Pemasangan gagal."
    else
        ui_print "  [ERR] Installation failed."
    fi
    hr
    exit 1
fi

hr
exit 0
