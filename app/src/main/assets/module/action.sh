#!/system/bin/sh
# MountX Module Action Button Handler (Magisk v28+ / KernelSU / APatch)

MODDIR="${0%/*}"
[ -z "${MODDIR}" ] && MODDIR="/data/adb/modules/MountX"
CONF_FILE="${MODDIR}/config.conf"
MP_FILE="${MODDIR}/mountpoints.conf"
GITHUB_API="https://api.github.com/repos/Zy0x/MountX/releases/latest"
VERSION_RAW_URL="https://raw.githubusercontent.com/Zy0x/MountX/main/version.json"
VERSION_CDN_URL="https://cdn.jsdelivr.net/gh/Zy0x/MountX@main/version.json"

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
    getevent -p 2>/dev/null | awk '
        /^add device [0-9]+:/ { dev=$4 }
        /0072|0073|KEY_VOLUMEDOWN|KEY_VOLUMEUP/ {
            if (dev != "" && seen[dev] != 1) {
                seen[dev]=1; out=(out=="" ? dev : out " " dev)
            }
        }
        END { print out }'
}

# Wait up to N seconds for physical Volume+ or Volume- press (0=Vol+, 1=Vol-, 2=timeout)
choose_vol_key() {
    local _wait_sec="${1:-10}"
    local _now _deadline _rem _devs _ev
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
                _ev=$(timeout -s KILL "${_rem}" getevent -qlc 1 2>/dev/null)
                ;;
            *)
                _ev=$(timeout -s KILL "${_rem}" getevent -qlc 1 "${_devs}" 2>/dev/null)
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
    local _to="${2:-20}"
    local _cto="${3:-10}"
    local _bb
    _bb=$(resolve_busybox)
    if command -v curl >/dev/null 2>&1; then
        curl -fsSL --connect-timeout "${_cto}" --max-time "${_to}" "${_url}" 2>/dev/null && return 0
    fi
    if [ -n "${_bb}" ]; then
        "${_bb}" wget -qO- -T "${_to}" "${_url}" 2>/dev/null && return 0
    fi
    return 1
}

download_and_install_github_apk() {
    local _after_action="${1:-launch}"
    ui_print "  -> Fetching latest release info..."
    local _rel_json _apk_url _rel_tag
    _rel_json=$(fetch_text "${GITHUB_API}" 15 8)
    _apk_url=$(echo "${_rel_json}" | grep -oE 'https://[^"]*\.apk' | head -n 1)
    _rel_tag=$(echo "${_rel_json}" | sed -n 's/.*"tag_name"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1)

    if [ -z "${_apk_url}" ]; then
        ui_print "  [ERR] Failed to query GitHub release."
        ui_print "  Please check your internet connection."
        return 1
    fi

    local _dl_apk="/data/local/tmp/MountX_dl.apk"
    ui_print "  -> Downloading ${_rel_tag:-MountX}..."
    if ! download_file "${_apk_url}" "${_dl_apk}"; then
        ui_print "  [ERR] APK download failed."
        return 1
    fi

    case "$(dd if="${_dl_apk}" bs=2 count=1 2>/dev/null)" in
        PK*) ;;
        *)
            rm -f "${_dl_apk}" 2>/dev/null || true
            ui_print "  [ERR] Downloaded APK is invalid."
            return 1
            ;;
    esac

    local _dl_mb
    _dl_mb=$(awk -v b="$(stat -c%s "${_dl_apk}" 2>/dev/null || echo 0)" 'BEGIN{printf "%.1f", b/1048576}')
    hr
    ui_print "  Download ready (${_dl_mb} MB)"
    ui_print "  Install MountX ${_rel_tag:-APK} now?"
    ui_print ""
    ui_print "  [Vol +] Yes, install & sync"
    ui_print "  [Vol -] Cancel & delete (12s)"
    hr

    choose_vol_key 12
    if [ $? -ne 0 ]; then
        rm -f "${_dl_apk}" 2>/dev/null || true
        ui_print "  -> Cancelled. Temp file removed."
        return 2
    fi

    ui_print "  -> Installing app..."
    if install_apk_file "${_dl_apk}"; then
        if [ "${_after_action}" = "sync" ]; then
            sync_module_via_app "${PKG:-app.mountx}"
        else
            confirm_and_launch_after_install
        fi
        return 0
    else
        rm -f "${_dl_apk}" 2>/dev/null || true
        ui_print "  [ERR] Installation failed."
        return 1
    fi
}

sync_module_via_app() {
    local _target_pkg="${1:-app.mountx}"
    ui_print "  -> Syncing module with app..."
    am broadcast -a app.mountx.ACTION_SYNC_MODULE -p "${_target_pkg}" >/dev/null 2>&1 || true
    local _w=0 _new_mvc _cur_avc
    _cur_avc=$(dumpsys package "${_target_pkg}" 2>/dev/null | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -n 1)
    while [ "${_w}" -lt 6 ]; do
        sleep 1
        _new_mvc=$(grep -E '^versionCode=' "${MODDIR}/module.prop" 2>/dev/null | cut -d= -f2 | tr -d ' \r\t\n')
        if [ -n "${_new_mvc}" ] && [ -n "${_cur_avc}" ] && [ "${_new_mvc}" = "${_cur_avc}" ]; then
            ui_print "  [OK] App & Module synced (${_new_mvc})!"
            return 0
        fi
        _w=$((_w + 1))
    done
    ui_print "  -> Opening app to finalize module sync..."
    launch_app "${_target_pkg}"
    sleep 3
    return 0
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

is_mount_cycle_active() {
    local _lf _lp
    for _lf in /dev/.mountx_boot_active /dev/.mountx_apply.lock /dev/.mountx_apply.d/pid; do
        [ -f "${_lf}" ] || continue
        _lp=$(cat "${_lf}" 2>/dev/null | tr -d ' \r\t\n')
        case "${_lp}" in
            ""|*[!0-9]*) ;;
            *)
                [ -d "/proc/${_lp}" ] && return 0
                ;;
        esac
    done
    return 1
}

wait_active_mount_cycle() {
    local _max_wait="${1:-25}"
    local _w=0 _noted=0
    while [ "${_w}" -lt "${_max_wait}" ]; do
        if ! is_mount_cycle_active; then
            return 0
        fi
        if [ "${_noted}" -eq 0 ]; then
            ui_print "  Mount sync in progress..."
            _noted=1
        fi
        sleep 1
        _w=$((_w + 1))
    done
    return 1
}

start_service_daemon() {
    rm -f "${MODDIR}/disable" "${MODDIR}/remove" 2>/dev/null || true
    if ! pgrep -f "${MODDIR}/service.sh" >/dev/null 2>&1 && [ -f "${MODDIR}/service.sh" ]; then
        touch /dev/.mountx_booted 2>/dev/null || true
        nohup /system/bin/sh "${MODDIR}/service.sh" >/dev/null 2>&1 &
        sleep 2
        wait_active_mount_cycle 15
    fi
}

confirm_and_launch_after_install() {
    start_service_daemon
    hr
    ui_print "  [OK] MountX installed!"
    ui_print "  Open MountX app now?"
    ui_print "  [Vol +] Yes   |   [Vol -] Done (10s)"
    hr
    choose_vol_key 10
    if [ $? -eq 0 ]; then
        ui_print "  -> Opening MountX..."
        launch_app "app.mountx"
    fi
}

_disk_base_from_source() {
    local _s="${1%/}"
    case "${_s}" in
        /mnt/media_rw/*) echo "${_s}" | cut -d/ -f1-4 ;;
        /mnt/pass_through/*) echo "${_s}" | cut -d/ -f1-5 ;;
        /mnt/expand/*) echo "${_s}" | cut -d/ -f1-3 ;;
        /data/sdext*) echo "${_s}" | cut -d/ -f1-3 ;;
        *)
            if [ -n "${PRIMARY_SD}" ] && { [ "${_s}" = "${PRIMARY_SD}" ] || [ "${_s#${PRIMARY_SD}/}" != "${_s}" ]; }; then
                echo "${PRIMARY_SD}"
            fi
            ;;
    esac
}

_classify_block_label() {
    local _dev="$1"
    local _path="$2"
    local _bname _disk _sys _real _rot _dtype
    if [ -n "${_dev}" ]; then
        _bname=$(basename "${_dev}")
        case "${_bname}" in
            mmcblk*p[0-9]*|nvme*n*p[0-9]*) _disk="${_bname%p[0-9]*}" ;;
            *) _disk=$(echo "${_bname}" | sed 's/[0-9]*$//') ;;
        esac
        _sys="/sys/block/${_disk}"
        _real=$(readlink -f "${_sys}" 2>/dev/null)
        case "${_disk}" in
            nvme*) echo "NVMe SSD"; return 0 ;;
            mmcblk*)
                _dtype=$(cat "${_sys}/device/type" 2>/dev/null | tr -d '\r\n')
                [ "${_dtype}" = "SD" ] && echo "MicroSD" || echo "MMC Card"
                return 0
                ;;
            sd*)
                case "${_real}" in
                    */usb*)
                        _rot=$(cat "${_sys}/queue/rotational" 2>/dev/null | tr -d '\r\n')
                        [ "${_rot}" = "0" ] && echo "USB/SSD" || echo "USB Drive"
                        return 0
                        ;;
                esac
                echo "Ext Disk"
                return 0
                ;;
        esac
    fi
    case "${_path}" in
        /mnt/media_rw/*) echo "External" ;;
        /mnt/expand/*) echo "Adoptable" ;;
        /data/sdext*) echo "MicroSD/Ext" ;;
        *) echo "Storage" ;;
    esac
}

collect_storage_specs() {
    local _specs="" _p _c _s _d _pm _u _uid _b
    if [ -n "${PRIMARY_SD}" ]; then
        _specs="${PRIMARY_SD}="
    fi

    # 1. Include every external storage root & UUID referenced in mountpoints.conf
    if [ -f "${MP_FILE}" ]; then
        while IFS='|' read -r _p _c _s _d _pm _u _uid || [ -n "${_p}" ]; do
            case "${_p}" in ""|\#*) continue ;; esac
            _s=$(echo "${_s}" | tr -d '\r')
            _u=$(echo "${_u}" | tr -d '\r')
            _b=$(_disk_base_from_source "${_s}")
            [ -z "${_b}" ] && continue
            case " ${_specs} " in
                *" ${_b}="*)
                    if [ -n "${_u}" ]; then
                        local _rebuilt="" _it
                        for _it in ${_specs}; do
                            if [ "${_it}" = "${_b}=" ]; then
                                _rebuilt="${_rebuilt} ${_b}=${_u}"
                            else
                                _rebuilt="${_rebuilt} ${_it}"
                            fi
                        done
                        _specs="${_rebuilt# }"
                    fi
                    ;;
                *)
                    _specs="${_specs} ${_b}=${_u}"
                    ;;
            esac
        done < "${MP_FILE}"
    fi

    # 2. Include any extra live mounted external storages (/data/sdext*, /mnt/media_rw/*, /mnt/expand/*)
    for _m in $(awk '$2 ~ /^(\/data\/sdext[^\/]*|\/mnt\/media_rw\/[^\/]+|\/mnt\/expand\/[^\/]+)$/ {print $2}' /proc/mounts 2>/dev/null); do
        _m="${_m%/}"
        case " ${_specs} " in
            *" ${_m}="*) ;;
            *) _specs="${_specs} ${_m}=" ;;
        esac
    done

    STORAGE_SPECS="${_specs# }"
}

print_storages_report() {
    local _mi_snap _blk_snap _entry _path _uuid _line _dev _ro _free_mb _label _short
    _mi_snap=$(cat /proc/1/mountinfo 2>/dev/null)
    _blk_snap=$(blkid 2>/dev/null)
    [ -z "${_blk_snap}" ] && _blk_snap=$(toybox blkid 2>/dev/null)

    ui_print "  Storages"
    if [ -z "${STORAGE_SPECS}" ]; then
        ui_print "    - None configured"
        return 0
    fi

    for _entry in ${STORAGE_SPECS}; do
        _path="${_entry%%=*}"
        _uuid="${_entry#*=}"
        _line=$(printf '%s\n' "${_mi_snap}" | awk -v t="${_path}" '{m=$5; gsub(/\\040/," ",m); if(m==t){print; exit}}')
        if [ -n "${_line}" ]; then
            _dev=$(printf '%s\n' "${_line}" | awk -F ' - ' '{split($2,R," "); print R[2]}')
            _label=$(_classify_block_label "${_dev}" "${_path}")
            _free_mb=$(df -Pk "${_path}" 2>/dev/null | awk 'NR==2 {print int($4/1024)}')
            _ro=$(printf '%s\n' "${_line}" | awk '{if($6 ~ /(^|,)ro(,|$)/) print 1}')
            ui_print "    * ${_label} (${_path})"
            if [ "${_ro}" = "1" ]; then
                ui_print "      ${_free_mb:-0} MB left [READ-ONLY!]"
            else
                ui_print "      ${_free_mb:-0} MB left"
            fi
        else
            _dev=""
            if [ -n "${_uuid}" ] && [ -n "${_blk_snap}" ]; then
                _dev=$(printf '%s\n' "${_blk_snap}" | grep -i "UUID=\"${_uuid}\"" | head -n 1 | cut -d: -f1)
            fi
            _label=$(_classify_block_label "${_dev}" "${_path}")
            _short="${_uuid:-${_path}}"
            if [ -n "${_dev}" ] && [ -b "${_dev}" ]; then
                ui_print "    * ${_label} (${_short})"
                ui_print "      Unmounted (block ready)"
            else
                ui_print "    * ${_label} (${_short})"
                ui_print "      Detached"
            fi
        fi
    done
}

# Inspect every package in mountpoints.conf -> compute healthy/issue counts and build report lines.
# Sets global APP_HEALTH_REPORT, HEALTHY_APPS, ISSUE_APPS, NEED_RESYNC
evaluate_apps_health() {
    local _mi_paths _blk_snap _pkgs="" _p _c _s _d _pm _u _uid
    _mi_paths=$(awk '{m=$5; gsub(/\\040/," ",m); print m}' /proc/1/mountinfo 2>/dev/null)
    _blk_snap=$(blkid 2>/dev/null)
    [ -z "${_blk_snap}" ] && _blk_snap=$(toybox blkid 2>/dev/null)

    HEALTHY_APPS=0
    ISSUE_APPS=0
    NEED_RESYNC=0
    APP_HEALTH_REPORT=""

    [ -f "${MP_FILE}" ] || return 0

    while IFS='|' read -r _p _c _s _d _pm _u _uid || [ -n "${_p}" ]; do
        case "${_p}" in ""|\#*) continue ;; esac
        _p=$(echo "${_p}" | tr -d '\r')
        case " ${_pkgs} " in
            *" ${_p} "*) ;;
            *) _pkgs="${_pkgs} ${_p}" ;;
        esac
    done < "${MP_FILE}"

    for _app in ${_pkgs}; do
        local _tot=0 _act=0 _detached_uuid="" _missing_src=0 _apk_missing=0 _skel_guard=0 _dropped=0 _is_custom_only=1
        local _live_apk="" _live_dir="" _app_installed=1 _d1 _d2 _base _dev

        while IFS='|' read -r _p _c _s _d _pm _u _uid || [ -n "${_p}" ]; do
            case "${_p}" in ""|\#*) continue ;; esac
            _p=$(echo "${_p}" | tr -d '\r')
            [ "${_p}" = "${_app}" ] || continue
            _c=$(echo "${_c}" | tr -d '\r')
            _s=$(echo "${_s}" | tr -d '\r')
            _d=$(echo "${_d}" | tr -d '\r')
            _u=$(echo "${_u}" | tr -d '\r')
            [ -z "${_d}" ] && continue
            _tot=$((_tot + 1))
            [ "${_c}" != "CUSTOM" ] && _is_custom_only=0

            # Query PMS once when first non-CUSTOM row encountered
            if [ "${_is_custom_only}" -eq 0 ] && [ -z "${_live_apk}" ] && [ "${_app_installed}" -eq 1 ]; then
                _live_apk=$(pm path "${_app}" 2>/dev/null | head -n 1 | sed -n 's/^package://p' | tr -d '\r')
                case "${_live_apk}" in
                    ""|*==deleted==*|*/vmdl*) _app_installed=0 ;;
                    /*) _live_dir=$(dirname "${_live_apk}") ;;
                esac
            fi

            if [ -n "${_u}" ]; then
                _base=$(_disk_base_from_source "${_s}")
                if [ -n "${_base}" ] && ! printf '%s\n' "${_mi_paths}" | grep -qxF "${_base}"; then
                    if [ -z "${_blk_snap}" ] || ! printf '%s\n' "${_blk_snap}" | grep -qi "UUID=\"${_u}\""; then
                        _detached_uuid="${_u}"
                        continue
                    fi
                fi
            fi

            if [ -n "${_s}" ] && [ ! -e "${_s}" ]; then
                _missing_src=$((_missing_src + 1))
                continue
            fi

            _d1="${_d%/}"
            if [ "${_c}" = "APP_PACKAGE" ] && [ "${_app_installed}" -eq 1 ] && [ -n "${_live_dir}" ]; then
                case "${_d1}" in
                    */lib/*|*/lib)
                        _d1="${_live_dir}/$(echo "${_d1}" | sed 's|.*/lib|lib|')"
                        [ -z "$(find "${_s}" -maxdepth 2 -name '*.so' 2>/dev/null | head -n 1)" ] && { _apk_missing=1; continue; }
                        ;;
                    *)
                        _d1="${_live_dir}"
                        [ ! -f "${_s}/base.apk" ] || [ ! -s "${_s}/base.apk" ] && { _apk_missing=1; continue; }
                        ;;
                esac
            elif [ "${_c}" = "PRIVATE_INTERNAL" ] || [ "${_c}" = "CACHE_SHADERS" ]; then
                if [ -n "${_s}" ] && [ -z "$(find "${_s}" -type f -size +0c ! -name '.nomedia' ! -name '.mountx_canary' ! -name '.mountx_perms_ok' ! -name '*.lck' 2>/dev/null | head -n 1)" ]; then
                    if [ -d "${_d1}" ] && [ "$(du -sk "${_d1}" 2>/dev/null | cut -f1)" -gt 96 ] 2>/dev/null; then
                        _skel_guard=1
                        continue
                    fi
                fi
            fi

            _d2=""
            case "${_d1}" in
                /data/media/*) _d2="/storage/emulated/${_d1#/data/media/}" ;;
                /storage/emulated/*) _d2="/data/media/${_d1#/storage/emulated/}" ;;
            esac
            if printf '%s\n' "${_mi_paths}" | grep -qxF "${_d1}" || { [ -n "${_d2}" ] && printf '%s\n' "${_mi_paths}" | grep -qxF "${_d2}"; }; then
                _act=$((_act + 1))
            else
                _dropped=$((_dropped + 1))
            fi
        done < "${MP_FILE}"

        [ "${_tot}" -eq 0 ] && continue

        local _reason=""
        if [ "${_is_custom_only}" -eq 0 ] && [ "${_app_installed}" -eq 0 ]; then
            if [ -f "${PRIMARY_SD}/MountX/app/${_app}/base.apk" ]; then
                _reason="App not installed (APK on SD)"
            else
                _reason="App not installed (data kept)"
            fi
        elif [ -n "${_detached_uuid}" ]; then
            _reason="Disk ${_detached_uuid} detached (${_act}/${_tot})"
        elif [ "${_missing_src}" -gt 0 ]; then
            _reason="SD source missing (${_act}/${_tot})"
        elif [ "${_apk_missing}" -gt 0 ] || [ "${_skel_guard}" -gt 0 ]; then
            _reason="Protected: incomplete SD/APK (${_act}/${_tot})"
        elif [ "${_dropped}" -gt 0 ]; then
            NEED_RESYNC=1
            _reason="Mount dropped (${_act}/${_tot})"
        fi

        if [ -z "${_reason}" ] && [ "${_act}" -eq "${_tot}" ]; then
            # Auto-unsuspend verified mounted app if unexpectedly paused
            if dumpsys package "${_app}" 2>/dev/null | grep -q 'suspended=true'; then
                pm unsuspend --user 0 "${_app}" >/dev/null 2>&1 || pm unsuspend "${_app}" >/dev/null 2>&1 || true
            fi
            HEALTHY_APPS=$((HEALTHY_APPS + 1))
            APP_HEALTH_REPORT="${APP_HEALTH_REPORT}
    [OK] ${_app} (${_act}/${_tot})"
        else
            ISSUE_APPS=$((ISSUE_APPS + 1))
            APP_HEALTH_REPORT="${APP_HEALTH_REPORT}
    [!] ${_app}
        ${_reason:-Inactive (${_act}/${_tot})}"
        fi
    done
}

MOD_VER=$(grep -E '^version=' "${MODDIR}/module.prop" 2>/dev/null | cut -d= -f2 | tr -d ' \r\t\n')
MOD_VC=$(grep -E '^versionCode=' "${MODDIR}/module.prop" 2>/dev/null | cut -d= -f2 | tr -d ' \r\t\n')
[ -z "${MOD_VER}" ] && MOD_VER="v2.3.0"
[ -z "${MOD_VC}" ] && MOD_VC=0

PRIMARY_SD="/data/sdext2"
[ -f "${CONF_FILE}" ] && PRIMARY_SD=$(grep -E '^SD_BASE=' "${CONF_FILE}" | cut -d= -f2 | tr -d '\r\n"')
[ -z "${PRIMARY_SD}" ] && PRIMARY_SD="/data/sdext2"
PRIMARY_SD="${PRIMARY_SD%/}"

hr
ui_print "  MountX Control  (${MOD_VER})"
hr

PKG=$(find_installed_pkg)
if [ -n "${PKG}" ]; then
    APP_DUMP=$(dumpsys package "${PKG}" 2>/dev/null)
    APP_VER=$(echo "${APP_DUMP}" | awk -F= '/versionName=/{print $2; exit}' | tr -d ' \r\t\n')
    APP_VC=$(echo "${APP_DUMP}" | sed -n 's/.*versionCode=\([0-9]*\).*/\1/p' | head -n 1)
    [ -z "${APP_VC}" ] && APP_VC=0

    start_service_daemon
    wait_active_mount_cycle 25
    collect_storage_specs
    evaluate_apps_health

    if [ "${NEED_RESYNC}" -gt 0 ]; then
        if is_mount_cycle_active; then
            wait_active_mount_cycle 25
        else
            ui_print "  Re-syncing dropped mounts..."
            touch /dev/.mountx_booted 2>/dev/null || true
            nohup /system/bin/sh "${MODDIR}/service.sh" >/dev/null 2>&1 &
            sleep 2
            wait_active_mount_cycle 20
        fi
        collect_storage_specs
        evaluate_apps_health
    fi

    WD_PID=$(cat "${MODDIR}/watchdog.pid" 2>/dev/null | tr -d ' \r\n')
    if [ -z "${WD_PID}" ] || [ ! -d "/proc/${WD_PID}" ]; then
        WD_PID=$(pgrep -f "${MODDIR}/service.sh" 2>/dev/null | head -n 1)
    fi

    ui_print "  App      : v${APP_VER:-?} (${APP_VC})"
    ui_print "  Module   : ${MOD_VER} (${MOD_VC})"
    if [ "${APP_VC}" -gt 0 ] && [ "${MOD_VC}" -gt 0 ] && [ "${APP_VC}" -ne "${MOD_VC}" ]; then
        ui_print "  [!] VERSION MISMATCH DETECTED!"
    fi
    if [ -n "${WD_PID}" ]; then
        ui_print "  Watchdog : Running (PID ${WD_PID})"
    else
        ui_print "  Watchdog : Starting..."
    fi
    hr
    print_storages_report
    hr
    ui_print "  Apps (${HEALTHY_APPS} healthy, ${ISSUE_APPS} attention)"
    if [ -n "${APP_HEALTH_REPORT}" ]; then
        printf '%s\n' "${APP_HEALTH_REPORT}" | sed '/^$/d'
    else
        ui_print "    - No registered apps"
    fi

    # 1. Local Version Mismatch Resolution (Bidirectional)
    if [ "${APP_VC}" -gt 0 ] && [ "${MOD_VC}" -gt 0 ] && [ "${APP_VC}" -ne "${MOD_VC}" ]; then
        hr
        if [ "${MOD_VC}" -gt "${APP_VC}" ]; then
            ui_print "  [!] App v${APP_VER} < Module ${MOD_VER}"
            LOCAL_APK=$(find_local_apk)
            if [ -n "${LOCAL_APK}" ]; then
                ui_print "  [Vol +] Install bundled/local APK"
                ui_print "  [Vol -] Skip (10s)"
                choose_vol_key 10
                if [ $? -eq 0 ]; then
                    if install_apk_file "${LOCAL_APK}"; then
                        sync_module_via_app "${PKG}"
                    else
                        ui_print "  [ERR] Failed to install APK."
                    fi
                fi
            else
                ui_print "  [Vol +] Download matching APK from GitHub"
                ui_print "  [Vol -] Skip (10s)"
                choose_vol_key 10
                [ $? -eq 0 ] && download_and_install_github_apk "sync"
            fi
        else
            ui_print "  [!] Module ${MOD_VER} < App v${APP_VER}"
            ui_print "  [Vol +] Sync module to match App now"
            ui_print "  [Vol -] Skip (10s)"
            choose_vol_key 10
            [ $? -eq 0 ] && sync_module_via_app "${PKG}"
        fi
    fi

    # 2. Fast Lightweight Online Update Check (<= 3s timeout; silent when offline/latest)
    REM_JSON=$(fetch_text "${VERSION_RAW_URL}" 3 2)
    [ -z "${REM_JSON}" ] && REM_JSON=$(fetch_text "${VERSION_CDN_URL}" 3 2)
    REM_VER=$(echo "${REM_JSON}" | sed -n 's/.*"version"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' | head -n 1 | tr -d 'v\r ')
    REM_VC=$(echo "${REM_JSON}" | sed -n 's/.*"versionCode"[[:space:]]*:[[:space:]]*\([0-9]*\).*/\1/p' | head -n 1)
    if [ -n "${REM_VC}" ] && { [ "${REM_VC}" -gt "${APP_VC}" ] || [ "${REM_VC}" -gt "${MOD_VC}" ]; } 2>/dev/null; then
        hr
        ui_print "  Update   : v${REM_VER} (${REM_VC}) available!"
        ui_print "  [Vol +] Update App & Module now"
        ui_print "  [Vol -] Skip (8s)"
        hr
        choose_vol_key 8
        if [ $? -eq 0 ]; then
            download_and_install_github_apk "sync"
            hr
            exit 0
        fi
    fi

    hr
    ui_print "  Open MountX app now?"
    ui_print "  [Vol +] Yes, open app"
    ui_print "  [Vol -] Close (10s)"
    hr

    choose_vol_key 10
    if [ $? -eq 0 ]; then
        ui_print "  -> Opening MountX..."
        launch_app "${PKG}"
    else
        ui_print "  -> Done."
    fi
    hr
    exit 0
fi

# ── Companion App Missing Flow ───────────────────────────────────────────────
ui_print "  App      : Not installed"
ui_print "  Module   : Active (awaiting app)"
hr
collect_storage_specs
print_storages_report
hr

LOCAL_APK=$(find_local_apk)
if [ -n "${LOCAL_APK}" ]; then
    APK_NAME=$(basename "${LOCAL_APK}")
    ui_print "  Local APK found:"
    ui_print "  ${APK_NAME}"
    ui_print ""
    ui_print "  Install MountX now?"
    ui_print "  [Vol +] Yes, install APK"
    ui_print "  [Vol -] Cancel (12s)"
    hr

    choose_vol_key 12
    if [ $? -eq 0 ]; then
        ui_print "  -> Installing ${APK_NAME}..."
        if install_apk_file "${LOCAL_APK}"; then
            confirm_and_launch_after_install
        else
            ui_print "  [ERR] Failed to install APK via pm."
            hr
            exit 1
        fi
    else
        ui_print "  -> Cancelled."
    fi
    hr
    exit 0
fi

# ── No Local APK: Offer Direct Download & Install ────────────────────────────
ui_print "  No local APK found."
ui_print "  Download latest release from GitHub?"
ui_print ""
ui_print "  [Vol +] Yes, download & install"
ui_print "  [Vol -] Cancel (12s)"
hr

choose_vol_key 12
if [ $? -ne 0 ]; then
    ui_print "  -> Cancelled."
    hr
    exit 0
fi

download_and_install_github_apk "launch"
hr
exit 0
