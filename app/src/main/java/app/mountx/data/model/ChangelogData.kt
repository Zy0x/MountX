package app.mountx.data.model

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import app.mountx.ui.theme.ElectricIndigo
import app.mountx.ui.theme.ElectricIndigoLight
import app.mountx.ui.theme.adaptiveAmber
import app.mountx.ui.theme.adaptiveCrimson
import app.mountx.ui.theme.adaptiveCyan
import app.mountx.ui.theme.adaptiveEmerald
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.luminance

enum class ChangeCategoryType(
    val icon: String,
    val displayName: String
) {
    ADDED("✨", "Added"),
    IMPROVED("🚀", "Improved"),
    FIXED("🐛", "Fixed"),
    UI_UX("🎨", "UI/UX"),
    SYSTEM("⚙️", "System");

    @Composable
    @ReadOnlyComposable
    fun accentColor(): Color {
        val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        return when (this) {
            ADDED -> adaptiveCyan()
            IMPROVED -> adaptiveEmerald()
            FIXED -> adaptiveCrimson()
            UI_UX -> if (isDark) ElectricIndigo else ElectricIndigoLight
            SYSTEM -> adaptiveAmber()
        }
    }
}

data class FeatureChange(
    val title: String,
    val details: List<String>
)

data class CategoryChange(
    val category: ChangeCategoryType,
    val features: List<FeatureChange>
)

data class ChangelogRelease(
    val version: String,
    val releaseDate: String,
    val summary: String,
    val isLatest: Boolean = false,
    val categories: List<CategoryChange>
)

object ChangelogHistory {
    val releases: List<ChangelogRelease> = listOf(
        // ── v2.3.1 (Latest) ──
        ChangelogRelease(
            version = "v2.3.1",
            releaseDate = "02 Jan 2027",
            summary = "Simplified Chinese Localization, Reliable OS Locale Sync, DPI-Immune Display Scaling, Watchdog Backoff, Detached Mountpoint Isolation & Security Hardening",
            isLatest = true,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.ADDED,
                    features = listOf(
                        FeatureChange(
                            title = "Simplified Chinese (zh-CN) Localization & Per-App Language Support",
                            details = listOf(
                                "Added complete Simplified Chinese localization contributed by @xiaoniao427 with 1:1 parity across 1,500 string keys (EN, ID, IN, zh-CN).",
                                "Added Android per-app language metadata (locales_config.xml) and updated the Settings selector cleanly for EN, ID, and Chinese."
                            )
                        ),
                        FeatureChange(
                            title = "DPI-Immune Display Scaling & Adaptive Layout",
                            details = listOf(
                                "Added MountXDisplayScale with Locked, Compact, Large, and System modes in Settings for consistent proportions across varying DPI settings.",
                                "Added AdaptiveLayout metrics, unlocked screen rotation, and capped landscape width at 760dp on Settings, About, and Backup & Restore."
                            )
                        ),
                        FeatureChange(
                            title = "Configuration Import Validation & Localized Preview",
                            details = listOf(
                                "Added SD base path validation and a localized import preview dialog before applying imported snapshots."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.IMPROVED,
                    features = listOf(
                        FeatureChange(
                            title = "Serialized Locale Reconciliation & Notification Channel Refresh",
                            details = listOf(
                                "Serialized locale sync across MountXApp and MainActivity with cancellation guards, cold-start caching, live configuration tracking, and OS system-default reset support.",
                                "Refreshed notification channels and active mount notifications immediately on OS locale change."
                            )
                        ),
                        FeatureChange(
                            title = "Watchdog Remount Backoff, F2FS Fallbacks & I/O Alignment",
                            details = listOf(
                                "Added exponential remount backoff (15s to 300s), single-attempt probing after repeated failures, and graceful TERM-before-KILL watchdog termination.",
                                "Enforced nodiscard and fsync_mode=nobarrier across F2FS fallback/remount paths, deduplicated missing-UUID warnings, and aligned StorageManager I/O scheduler tuning with service.sh."
                            )
                        ),
                        FeatureChange(
                            title = "Accessibility, Touch Targets & Narrow-Screen Polish",
                            details = listOf(
                                "Upgraded 70+ buttons, icon buttons, and segmented controls to at least 44dp touch targets and added missing accessibility labels.",
                                "Fixed 320dp navigation bar label clipping, refined segmented language row layout, and added a trailing newline to default config.conf."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.FIXED,
                    features = listOf(
                        FeatureChange(
                            title = "Detached Mountpoint Isolation",
                            details = listOf(
                                "Isolated detached/stale mountpoint rows in AppRepository.refreshMountStatuses() so they never unmount healthy attached targets or trigger a 60-second watchdog remount loop."
                            )
                        ),
                        FeatureChange(
                            title = "Updater Verification & Pre-Release Comparison",
                            details = listOf(
                                "Enforced an HTTPS host allowlist, redirect validation, pre-release/RC version comparison, and installed signing-certificate verification before executing root pm install in UpdateChecker."
                            )
                        ),
                        FeatureChange(
                            title = "SELinux, Mount Safety & Permission Hardening",
                            details = listOf(
                                "Narrowed SELinux policies, scoped uninstall/rescue unmounts to SD_BASE and loop containers, protected internal broadcasts with a signature permission, and lowered chmod 777 permissions to 775.",
                                "Validated mount preconditions before force-stopping apps, isolated detach-time stops to affected mountpoints, and fixed root/module detection and BackupRestoreScreen status state."
                            )
                        )
                    )
                )
            )
        ),
        // ── v2.3.0 ──
        ChangelogRelease(
            version = "v2.3.0",
            releaseDate = "04 Dec 2026",
            summary = "Two-Way App/Module Auto-Sync, Zero-Residue Cleanup, Smart Volume-Key Action Panel, Material 3 Action Icon, Atomic Boot Serialization & Verified I/O Profiles",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.ADDED,
                    features = listOf(
                        FeatureChange(
                            title = "Interactive Volume-Key Module Action Panel & Companion Bundle",
                            details = listOf(
                                "Unified module control into an interactive English Action panel supporting physical Volume+ / Volume- confirmation across Magisk, KernelSU, and APatch.",
                                "Added dynamic multi-storage discovery (MicroSD, USB OTG/SSD, External drives) with live free-space readout alongside per-app mount health status.",
                                "Bundled MountX.apk inside the release module archive with automatic local detection and fallback GitHub APK download/install when missing."
                            )
                        ),
                        FeatureChange(
                            title = "Two-Way App/Module Auto-Sync & Mismatch Alerts",
                            details = listOf(
                                "Added automatic bidirectional sync on in-app updates, APK package replacements, action triggers, and boot/service checks while preserving config.conf, gamelist.conf, and mountpoints.conf.",
                                "Added unified version mismatch detection and action alerts across the Dashboard banner, persistent notification channel, module.prop status description, and action.sh (with anti-downgrade protection and remote update checks)."
                            )
                        ),
                        FeatureChange(
                            title = "Root Manager Banner & Material 3 Action Icon",
                            details = listOf(
                                "Declared banner=banner.png and actionIcon=action_icon.png in module.prop alongside a bespoke 512x512 Material 3 rounded squircle action_icon.png asset synced via SHA-256 verification."
                            )
                        ),
                        FeatureChange(
                            title = "Full-App SD Protection & Direct Split-APK Support",
                            details = listOf(
                                "Protected external APK and native library bindings read-only/executable while keeping a writable oat/ bind for ART optimization.",
                                "Added multi-APK and split-APK installation from external backups alongside automatic ghost package recovery."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.IMPROVED,
                    features = listOf(
                        FeatureChange(
                            title = "Atomic Cold-Boot Serialization, Vold Settlement & Verified I/O Profiles",
                            details = listOf(
                                "Added atomic mount cycle locking across Watchdog, live-reload service runs, and action triggers to prevent overlapping bind-mount passes.",
                                "Scoped emulated storage settlement checks cleanly to storage roots and prioritized FBE user unlock handling ahead of deep-sleep checks for fast, single-pass post-unlock mounting.",
                                "Replaced legacy 2048KB defaults with Gaming Ultra (64KB read-ahead, 128KB max_sectors_kb, 8ms read_expire), Balanced (256KB, mq-deadline, NR=128), and Default (128KB) presets plus F2FS ram_thresh/readdir_ra and wbt_lat_usec optimizations."
                            )
                        ),
                        FeatureChange(
                            title = "Zero-Residue Module Directory Cleanup",
                            details = listOf(
                                "Hardened post-install, boot-sync, and in-app cleanup across customize.sh, service.sh, and ModuleManager to remove installer metadata, legacy .bak*/.tmp backups, watchdog logs, and deferred APK copies once version-aligned."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.FIXED,
                    features = listOf(
                        FeatureChange(
                            title = "Multi-Disk Notification Labeling, I/O Preset Fidelity & Shell Hardening",
                            details = listOf(
                                "Fixed notification disk resolution matching internal dm-* nested sub-mounts as spurious External Drives instead of the app's true external storage device.",
                                "Fixed I/O preset buttons in Disk Tools to apply full nr_requests, rq_affinity, vfs_cache_pressure, and max_sectors_kb values rather than only read-ahead and scheduler.",
                                "Replaced external USAP termination signals with mount-namespace deduplication to prevent Zygote POLLHUP CPU spikes.",
                                "Fixed mksh delimiter parsing in storage I/O health probes, prevented module asset downgrades, and ensured action prompts exit cleanly on timeout."
                            )
                        )
                    )
                )
            )
        ),
        // ── v2.2.50 ──
        ChangelogRelease(
            version = "v2.2.50",
            releaseDate = "26 Nov 2026",
            summary = "High-Throughput F2FS MicroSD Mount Pipeline (nodiscard + fsync_mode=nobarrier), 1024KB DMA Burst Unlock & mq-deadline Auto-Mapping",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.IMPROVED,
                    features = listOf(
                        FeatureChange(
                            title = "F2FS MicroSD Sustained Write & Read Throughput Boost",
                            details = listOf(
                                "Updated post-fs-data.sh and service.sh F2FS mount flags to use nodiscard and fsync_mode=nobarrier with graceful multi-kernel fallbacks, eliminating synchronous consumer SD FTL discard/barrier write stalls (boosted 64MB synced writes from 1.4-8.8 MB/s up to 16 MB/s on Helio G96).",
                                "Added automatic live F2FS remount upgrade when /data/sdext2 is already mounted with legacy discard or fsync_mode=posix flags.",
                                "Unlocked hardware block queue max_sectors_kb up to 1024KB (clamped safely to max_hw_sectors_kb) and auto-mapped legacy 'deadline' config to 'mq-deadline' on Linux 4.19+ kernels for unsplit AUTOCMD23 DMA bursts."
                            )
                        )
                    )
                )
            )
        ),
        // ── v2.2.49 ──
        ChangelogRelease(
            version = "v2.2.49",
            releaseDate = "26 Nov 2026",
            summary = "Auto-Unsuspend Across All Mount Categories (OBB/Data/Private/APK), Watchdog Suspended Self-Heal, Launcher Suspended Indicator Badges & 1-Tap Unlock in App Detail",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.ADDED,
                    features = listOf(
                        FeatureChange(
                            title = "Launcher Suspended Status Indicator & 1-Tap Unsuspend Control",
                            details = listOf(
                                "Added live suspended-state detection across registered apps combining fast PackageManager FLAG_SUSPENDED probing and authoritative root inspection.",
                                "Added an inline amber 'Suspended / Dijeda' lock badge directly on app cards in the main Apps list and in the App Detail header row.",
                                "Added a dedicated Suspended Alert Banner with a 48dp 1-tap 'Unlock App (Unsuspend)' action button in App Detail to immediately restore greyed-out/unavailable launcher apps."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.FIXED,
                    features = listOf(
                        FeatureChange(
                            title = "Universal Auto-Unsuspend for OBB & External Data Mounted Apps",
                            details = listOf(
                                "Fixed a bug where MountX service.sh only ran pm unsuspend on APP_PACKAGE targets, leaving OBB/EXTERNAL_DATA-only games (such as Genshin Impact and Honkai: Star Rail) stuck in suspended=true after boot or storage recovery.",
                                "Added post-mount auto-unsuspend across all verified mount categories and Watchdog heartbeat self-healing so active mounted apps never stay locked in the Android launcher."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.48 ──
        ChangelogRelease(
            version = "v2.2.48",
            releaseDate = "04 Nov 2026",
            summary = "Spotify Loop Container, 100% Bilingual Parity, Zero-Reboot Module Sync & Adaptive I/O Booster Stability across eMMC, MicroSD, SSD & UFS Storage",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.ADDED,
                    features = listOf(
                        FeatureChange(
                            title = "Spotify & Private Data Loop Container Engine",
                            details = listOf(
                                "Implemented sparse virtual ext4/f2fs loop container images (.mountx/containers/<pkg>_data.img) for large private application storage (/data/data/<pkg>).",
                                "Added automated SELinux context restoration (u:object_r:app_data_file:s0:c...) and POSIX UID/GID ownership realignment, permanently resolving SQLite and database permission denials for offline music libraries (Spotify) and sensitive app caches.",
                                "Implemented streaming data migration pipeline (tar -c | tar -x) for zero-loss transfer of complex internal directories directly to loop containers without intermediate archive space exhaustion.",
                                "Long backing file paths exceeding 64 characters safely leverage busybox losetup to prevent kernel string truncation."
                            )
                        ),
                        FeatureChange(
                            title = "Zero-Reboot Silent Module Sync & Live Daemon Reload",
                            details = listOf(
                                "Introduced seamless root module synchronization on app cold-start (checkAndSyncModuleSilently), copying updated scripts and binaries from APK assets to root storage without requiring Magisk/KernelSU/APatch re-flashing.",
                                "Added graceful daemon termination via /dev/.mountx_service.pid to avoid shell byte-offset corruption during script updates.",
                                "Implemented live daemon reload (nohup sh service.sh &) that immediately adopts updated watchdog supervisor logic while keeping all active mounts intact without requiring a system reboot.",
                                "Added dormant daemon watchdog revival guard to automatically restart the background supervisor if terminated by system memory constraints."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.IMPROVED,
                    features = listOf(
                        FeatureChange(
                            title = "100% Strict Bilingual Parity (Zero Hardcoded Strings)",
                            details = listOf(
                                "Eliminated all Indonesian text leaks in English system locales across the entire application interface.",
                                "Synchronized values/strings.xml (natural English) and values-id/strings.xml (natural Indonesian) with 1,170 identical translation keys (1:1 parity).",
                                "Cleaned and refactored string resolution across ViewModels, root managers, and Jetpack Compose screens."
                            )
                        ),
                        FeatureChange(
                            title = "Adaptive I/O Booster Stability across Storage Hardware",
                            details = listOf(
                                "Refined kernel block queue and read-ahead tuning to strictly target the designated block device BDI (/sys/class/block/<disk>/bdi/read_ahead_kb), preventing memory bloat and swap thrashing on zram.",
                                "Added kernel scheduler compatibility verification before applying requested schedulers (such as none, mq-deadline, bfq), preventing kernel write rejections across diverse device kernels.",
                                "Improved queue depth and I/O scheduler presets for budget eMMC 5.1, low/high-class MicroSD (UHS-I, A1/A2), external USB SSDs, and UFS 2.x/3.x/4.0 storage."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Dynamic Storage Branding & UI Polish",
                            details = listOf(
                                "Replaced static badges with dynamic hardware titles (e.g. Samsung MicroSD YD4QD, USB, etc.) across donut chart legends and category cards.",
                                "Replaced nested pager swipe in application detail view with responsive segmented capsules ([ Media | Details ]), resolving infinite height measurement crashes.",
                                "Eliminated false-positive ANOMALY diagnostics triggered by standard Android OS Low Memory Killer (LMK) background cache cleanup.",
                                "Verified seamless Google Play Store package update compatibility (e.g., Genshin Impact 39 GB update retaining all 18 active mount endpoints)."
                            )
                        )
                    )
                )
            )
        ),
        // ── v2.2.47 ──
        ChangelogRelease(
            version = "v2.2.47",
            releaseDate = "31 Oct 2026",
            summary = "Immortal Watchdog Daemon & Storage Engine 3.0: Resilient Process Supervisor, 5s Namespace Canary Recovery, EXDEV Elimination, Sub-Second Cold-Start & Multi-Storage Support",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Immortal Watchdog Daemon & Resilient Process Supervisor",
                            details = listOf(
                                "Eliminated the legacy 24-hour timeout in service.sh, allowing the background daemon to run continuously across multi-day device uptimes.",
                                "Implemented an immortal supervisor loop that automatically detects unexpected terminations and respawns the watchdog within 3 seconds.",
                                "Added rapid runtime namespace canary monitoring running in 5-second slices to detect dropped user-facing mount points and recover within <= 5 seconds.",
                                "Implemented comprehensive runtime namespace sweeping before remounting, permanently eliminating sdcardfs cross-device link (EXDEV) errors that caused game storage path warnings."
                            )
                        ),
                        FeatureChange(
                            title = "Storage Engine 3.0 & Multi-Storage Pipeline",
                            details = listOf(
                                "Introduced adaptive hybrid mounting pipeline supporting MicroSD, external USB SSDs, and OTG drives.",
                                "Added orphaned game data cleaner and permanent external data purging options.",
                                "Added Google Play Store install protection that automatically unmounts uninstalled packages to prevent INSTALL_FAILED_INTERNAL_ERROR."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.IMPROVED,
                    features = listOf(
                        FeatureChange(
                            title = "Cold-Start & Initialization Performance",
                            details = listOf(
                                "Implemented pre-warming for the libsu root shell, Room database, DataStore preferences, and icon cache during app initialization for instantaneous startup.",
                                "Optimized storage scan performance by batching disk probes, caching repository states, and filtering internal UFS/eMMC devices, reducing load times from 5-8s to sub-second.",
                                "Eliminated process fork overhead in Zygote PID detection."
                            )
                        ),
                        FeatureChange(
                            title = "Mount & Notification Synchronization",
                            details = listOf(
                                "Hardened mount propagation for Android 14 through Android 17.",
                                "Enhanced real-time notification shade synchronization with active kernel mount states.",
                                "Protected heavy file migrations with WakeLock and background safety checks."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "System Integration & UX Polish",
                            details = listOf(
                                "Added Quick Settings Tile for one-tap mount status toggle and system monitoring.",
                                "Added Android App Shortcuts for rapid game access and storage management.",
                                "Implemented Safe Launch Guard with low storage headroom warnings and pre-launch integrity checks.",
                                "Added native pull-to-refresh gestures across application and storage detail screens.",
                                "Added clean in-app update overlay dialog with GitHub release navigation."
                            )
                        )
                    )
                )
            )
        ),
        // ── v2.2.46 ──
        ChangelogRelease(
            version = "v2.2.46",
            releaseDate = "06 Oct 2026",
            summary = "Storage Disconnect Sentinel & Zygote Subsystem Recovery: Proactive Hardware Ejection Detection, Zombie Mount Purging, Zygote Soft-Restart Mount Re-binding & Notification Formatting",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Proactive Physical Storage Disconnect Sentinel",
                            details = listOf(
                                "Implemented continuous physical backing block device validation across watchdog daemon (service.sh) and background sentinel (SystemSyncMonitor), immediately detecting hardware ejections even when Linux VFS retains stale mount points.",
                                "Added automated emergency lazy unmount (umount -l) across all runtime namespaces when backing storage is detached, preventing applications from freezing or encountering kernel I/O stalls.",
                                "Added dedicated contextual alert banner for disconnected external storage with one-tap Emergency Unmount and Storage Rescan actions."
                            )
                        ),
                        FeatureChange(
                            title = "Zygote Soft Restart Detection & Namespace Recovery",
                            details = listOf(
                                "Implemented Zygote64 PID tracking in the watchdog daemon to detect system server / Zygote soft restarts occurring without a full kernel reboot.",
                                "Automated re-application of per-app runtime bind-mount namespaces upon Zygote restart, preventing newly launched games from reading empty internal storage."
                            )
                        ),
                        FeatureChange(
                            title = "Storage Status Integrity & False Mounted State Elimination",
                            details = listOf(
                                "Refactored AppRepository mount state resolution to strictly require physical block device existence before declaring an app MOUNTED, cleanly transitioning applications to DISK_DETACHED when storage is absent.",
                                "Overhauled Dashboard Master Control card to display a prominent Red Storage Disconnected badge and alert headline rather than misleading green All Apps Mounted indicators when storage is detached.",
                                "Improved DashboardViewModel health evaluation to transition cleanly to DISCONNECTED when configured external drives are missing."
                            )
                        ),
                        FeatureChange(
                            title = "MediaTek Runtime Power Management Filter",
                            details = listOf(
                                "Refined watchdog kernel dmesg probe to filter out benign MediaTek msdc idle power-saving logs ([msdc]msdc1 power off), preventing false-positive hardware I/O error alarms."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Notification Block Device Label Formatting",
                            details = listOf(
                                "Enhanced notification drawer disk label resolver to prioritize sysfs hardware device names (e.g. YD4QD) and models over raw block device paths (/dev/block/mmcblk*)."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.45 ──
        ChangelogRelease(
            version = "v2.2.45",
            releaseDate = "23 Sep 2026",
            summary = "Core Reliability & Engine Overhaul: Intelligent Mount Watchdog Daemon, Hot-Plug Auto-Remount with Status Alerts, Magisk/KSU Update Engine & Vector Icon Polish",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Intelligent Mount Watchdog Daemon (service.sh)",
                            details = listOf(
                                "Implemented event-driven background sentinel powered by inotifywait on /proc/mounts with conservative loop fallback (120s baseline, exponential backoff up to 600s).",
                                "Integrated dynamic battery capacity threshold guard (bypasses heavy checks when battery < 10%) and 24-hour execution lifecycle.",
                                "Added automated SD partition recovery and mountpoints re-binding upon lost mounts or FUSE layer crashes."
                            )
                        ),
                        FeatureChange(
                            title = "Hot-Plug Storage Auto-Remount & Status Bar Notifications",
                            details = listOf(
                                "Added seamless external storage reconnect handling in SystemSyncMonitor (ACTION_MEDIA_MOUNTED).",
                                "Integrated volume settle delay followed by automated re-mounting of all DISK_DETACHED applications.",
                                "Added real-time status bar notification alerts informing users of restored applications."
                            )
                        ),
                        FeatureChange(
                            title = "Module Update Engine & Manager Auto-Update (updateJson)",
                            details = listOf(
                                "Added direct compatibility with Magisk Manager, KernelSU Manager, and APatch Manager auto-updater via updateJson manifest.",
                                "Synchronized update manifests in root module and in-app assets for seamless one-tap updates from root managers."
                            )
                        ),
                        FeatureChange(
                            title = "Expanded KernelSU & Root Variants Discovery",
                            details = listOf(
                                "Added multi-path directory resolution supporting KSU-Next, KoWsu, SuKiSu, ReSuKiSu, and APatch (/data/adb/ksu, /data/adb/ksud, /data/adb/ap)."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Vector Silhouette Notification Icon & Localization Parity",
                            details = listOf(
                                "Added clean monochrome vector silhouette drawable (ic_notification.xml) strictly adhering to Android 5+ notification guidelines, eliminating solid white block rendering bugs.",
                                "Verified 100% bilingual string parity across English and Indonesian localizations."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.44 ──
        ChangelogRelease(
            version = "v2.2.44",
            releaseDate = "22 Sep 2026",
            summary = "Light Theme Aesthetic Overhaul: Zero Neon Glare, Elimination of Pitch-Black Containers in MT-Manager File Picker & Harmonized Storage Badges",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "MT-Manager Style File Picker Light Mode Harmonization",
                            details = listOf(
                                "Eliminated pitch-black container leaks in RootDirectoryPickerSheet bottom action bar, path container box, and quick access chips when Light theme is active.",
                                "Switched color resolution from isSystemInDarkTheme() to dynamic surface luminance detection, resolving inverted theme bugs when device system night mode is active.",
                                "Refactored High Risk directory warning dialog to use semantic Warm Crimson tokens."
                            )
                        ),
                        FeatureChange(
                            title = "Storage Screen & Sub-sections Neon Glare Elimination",
                            details = listOf(
                                "Replaced harsh neon cyan, emerald, and crimson colors across StorageScreen with soft, high-contrast semantic tokens (BadgeMounted, WarmCrimson, SlateCyanLight).",
                                "Refactored interactive partition slider bar and draggable handle pill to render Soft Warm Sandstone surfaces and subtle slate borders in Light mode.",
                                "Updated partition cards, recommended badges, filesystem selector chips, and destructive repartition warnings to gracefully adapt to both Light and Dark themes."
                            )
                        ),
                        FeatureChange(
                            title = "Universal Operation Overlay & Sheet Polishing",
                            details = listOf(
                                "Overhauled OperationProgressOverlay progress indicators, technical log views, and action buttons for accessible contrast and zero black container bleed.",
                                "Refactored DiskToolsBottomSheet, PartitionToolsBottomSheet, DiskDetailView, and BackupRestoreScreen to eliminate harsh neon badges and ensure cohesive Sandstone aesthetics."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.43 ──
        ChangelogRelease(
            version = "v2.2.43",
            releaseDate = "22 Sep 2026",
            summary = "Soft Warm Sandstone & Earthy Mineral Visual Refactor, Tight Emblem Scaling, Compact Typography & Responsive Changelog Modal",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Soft Warm Sandstone & Earthy Mineral Refactor",
                            details = listOf(
                                "Eliminated cyan and neon gradients across Light Mode in favor of solid Electric Indigo, Forest Emerald, Warm Amber, and Warm Crimson.",
                                "Refactored input fields and directory browser to use Sandstone card surfaces (#FAF8F5) with neutral borders (#D6D3CD).",
                                "Standardized secondary action buttons with Outlined Neutral and destructive operations with Outlined Crimson."
                            )
                        ),
                        FeatureChange(
                            title = "Tight In-App Emblem Proportions",
                            details = listOf(
                                "Re-rendered master in-app emblem with tight cropping to eliminate 32% empty transparent padding.",
                                "Enlarged emblem display across TopBar and About Screen to 28dp and 54dp for crisp visual prominence."
                            )
                        ),
                        FeatureChange(
                            title = "Responsive Height Changelog Modal",
                            details = listOf(
                                "Replaced fixed modal height with dynamic wrap-content sizing (heightIn max 680dp) to prevent empty vertical gaps on initial releases.",
                                "Balanced typography hierarchy with 11sp bold all-caps category chips, 12sp semi-bold titles, and 11.5sp descriptions."
                            )
                        ),
                        FeatureChange(
                            title = "Search Bar Spacing & Logs Streamlining",
                            details = listOf(
                                "Added 10dp spacer between header and search bar in Add App Sheet.",
                                "Removed redundant auto-refresh toggle card in LogsScreen, setting auto-refresh as the seamless default."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "English Changelog Standardization",
                            details = listOf(
                                "Fully translated the complete changelog history to English and established an English-only documentation directive in AGENTS.md.",
                                "Bumped application version to v2.2.43 across build configuration and root module properties."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.42 ──
        ChangelogRelease(
            version = "v2.2.42",
            releaseDate = "21 Sep 2026",
            summary = "Master Icon Refresh, Compact Changelog Redesign & Earthy Mineral Terminal",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Master Transparent App Icon",
                            details = listOf(
                                "Regenerated all launcher assets, emblem, and mipmaps from the ultra-high-resolution master.",
                                "Eliminated border artifacts to deliver a clean crystal silhouette matching the design theme."
                            )
                        ),
                        FeatureChange(
                            title = "Compact Changelog Dialog Redesign",
                            details = listOf(
                                "Streamlined layout grouped directly by category without nested cards or excessive hierarchy.",
                                "Moved close button to top-right corner (X) and added incremental pagination loading 2 versions per click."
                            )
                        ),
                        FeatureChange(
                            title = "Earthy Mineral Terminal Console",
                            details = listOf(
                                "Deep Stone container (#1C1917) with eye-friendly semantic token highlighting.",
                                "Dynamic header subtitle displaying live active entry counts."
                            )
                        ),
                        FeatureChange(
                            title = "Sandstone Navbar Color Harmonization",
                            details = listOf(
                                "Navbar dock background color harmonized with Sandstone card surface (#FAF8F5).",
                                "Soft, eye-friendly navigation color transitions for light mode."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Tagline & Version Modernization",
                            details = listOf(
                                "Updated application subtitle to 'Seamless storage redirection & external bind engine'.",
                                "Bumped application version to v2.2.42 in build gradle and root module."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.41 ──
        ChangelogRelease(
            version = "v2.2.41",
            releaseDate = "21 Sep 2026",
            summary = "Pure Silhouette Emblem, Standard 5-Category Changelog & Platform Brand Support",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Pure Silhouette Transparent Emblem",
                            details = listOf(
                                "Removed outer squircle frame, hairline borders, and white halos around the SD card icon.",
                                "Pure SD card silhouette blends seamlessly inside Light and Dark mode surfaces."
                            )
                        ),
                        FeatureChange(
                            title = "Structured 5-Category Changelog System",
                            details = listOf(
                                "Standardized release categories: Added, Improved, Fixed, UI/UX, and System.",
                                "Clean categorized view with semantic accent colors."
                            )
                        ),
                        FeatureChange(
                            title = "Official Brand Support Buttons",
                            details = listOf(
                                "Updated support links for Ko-fi, Saweria, and PayPal.",
                                "Official vector icons and brand colors styled as Soft Tonal Buttons."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.FIXED,
                    features = listOf(
                        FeatureChange(
                            title = "Canvas Border Artifact Removal",
                            details = listOf(
                                "Eliminated residual boundary lines across outer canvas edges.",
                                "Symmetrically centered 1024x1024 transparent canvas without scratch lines."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Changelog Data Model Architecture",
                            details = listOf(
                                "Decoupled update history into modular ChangelogData model.",
                                "Supports scalable release history without bloating UI components."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.40 ──
        ChangelogRelease(
            version = "v2.2.40",
            releaseDate = "21 Sep 2026",
            summary = "Deep Earthy Light Mode Calibration & Component Contrast Fixes",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Anti-Glare Deep Earthy Color Palette",
                            details = listOf(
                                "Desaturated bright neon tones into Forest Green, Warm Amber, Slate Cyan, and Terracotta Red.",
                                "Badges and telemetry containers use gentle transparency (8–12% alpha) that is easy on the eyes.",
                                "Preserved futuristic Cyber Neon palette when switching to Dark Mode."
                            )
                        ),
                        FeatureChange(
                            title = "Switch & Badge Polish",
                            details = listOf(
                                "Active switch tracks use soft Forest Green without glaring against the white thumb.",
                                "Mounted application card borders calibrated to natural green tones."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.FIXED,
                    features = listOf(
                        FeatureChange(
                            title = "Left Icon Border Artifact Fix",
                            details = listOf(
                                "Removed isolated 4px border fragment on the left side of the raster icon."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.39 ──
        ChangelogRelease(
            version = "v2.2.39",
            releaseDate = "21 Sep 2026",
            summary = "Soft Warm Sandstone Light Mode, System Audit & Adaptive Dialogs",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Sandstone Light Mode Design",
                            details = listOf(
                                "Sandstone background (#F2EFE9) and card surfaces (#FAF8F5) with solid 1.dp borders.",
                                "All confirmation, delete, migration, and license dialogs use high-contrast adaptive containers."
                            )
                        ),
                        FeatureChange(
                            title = "App Terminology Standardization",
                            details = listOf(
                                "Standardized all UI labels from 'Games' to 'Apps' across the entire interface."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Race Condition Mitigation & Canary Verification",
                            details = listOf(
                                "Canary verification validates data, obb, and custom mount point integrity.",
                                "Screen-on watchdog equipped with 30-second throttle to prevent remount loops.",
                                "Pre-flight reserve check guarantees at least 1 GB internal storage buffer before restoration."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.38 ──
        ChangelogRelease(
            version = "v2.2.38",
            releaseDate = "21 Sep 2026",
            summary = "App Deletion Teardown System, Clean Apps Migration & Root Mutex",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.ADDED,
                    features = listOf(
                        FeatureChange(
                            title = "App Deletion Teardown",
                            details = listOf(
                                "Delete button in app detail header and long-press gesture on main app list.",
                                "Two action options: Restore to Internal & Delete, or Unmount Only & Delete.",
                                "Automatic force-stop before unmount and clean internal directory regeneration."
                            )
                        ),
                        FeatureChange(
                            title = "Settings Configuration Portability Hub",
                            details = listOf(
                                "Full JSON snapshot backup covering preferences, disk paths, and mount points.",
                                "Smart import dialog with options to Merge or Replace All."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Root Mutex Protection & Database v4",
                            details = listOf(
                                "RootExecutionMutex prevents race conditions between concurrent mount/unmount operations.",
                                "Room DB v4 migration (MIGRATION_3_4) unifies games table into apps."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.37 ──
        ChangelogRelease(
            version = "v2.2.37",
            releaseDate = "21 Sep 2026",
            summary = "Multi-User Namespace Isolation, Pre-Flight Hard-Lock & Scoped Media Handling",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Universal Multi-User Namespace Isolation",
                            details = listOf(
                                "Added support for Xiaomi Dual Apps (User 999) and work profiles (User 10+).",
                                "Dedicated bind-mount targets directed into each user's specific runtime namespace."
                            )
                        ),
                        FeatureChange(
                            title = "Pre-Flight Unmount Hard-Lock",
                            details = listOf(
                                "Verifies physical unmount (isMountpoint) prior to TO_INTERNAL data transfer.",
                                "Prevents self-copy hazards and MicroSD cleanup rejection while targets remain bound."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.IMPROVED,
                    features = listOf(
                        FeatureChange(
                            title = "Mount All Guardrail & Media Scoping",
                            details = listOf(
                                "Mount All button automatically bypasses apps with Need Migration status.",
                                "Removed aggressive .nomedia at MountX root so system media gallery indexes properly."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.36 ──
        ChangelogRelease(
            version = "v2.2.36",
            releaseDate = "21 Sep 2026",
            summary = "Smart Migration Guardrail & Linux Mounts Ground Truth Reconciliation",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Anti-Occlusion Hazard Protection",
                            details = listOf(
                                "Rejects bind-mount if MicroSD directory is empty regardless of internal data size.",
                                "Automatic NEED_MIGRATION status detection for unmounted apps with internal data."
                            )
                        ),
                        FeatureChange(
                            title = "Linux Mounts Ground Truth Reconciliation",
                            details = listOf(
                                "Synchronizes mount status directly from kernel /proc/mounts.",
                                "Separated onMount and onUnmount callbacks for rock-solid status transitions."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.35 ──
        ChangelogRelease(
            version = "v2.2.35",
            releaseDate = "21 Sep 2026",
            summary = "Root Picker Guardrail, Multi-Target Pipeline & Space Guard",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Root Module Multi-Target Pipeline",
                            details = listOf(
                                "POSIX parser reads mountpoints.conf without external dependencies.",
                                "Android multi-namespace binding guarantees file access following system reboot."
                            )
                        ),
                        FeatureChange(
                            title = "Pre-Flight Space Guard",
                            details = listOf(
                                "Remaining space check with safety margin of maxOf(500MB, 5% data).",
                                "Preserves dotfiles (.config, .save) intact during migration without file loss."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Root Picker Guardrails",
                            details = listOf(
                                "Blocks selection of virtual kernel directories (/dev, /proc, /sys, /apex).",
                                "Critical system risk dialog warning for core root filesystem paths."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.34 ──
        ChangelogRelease(
            version = "v2.2.34",
            releaseDate = "21 Sep 2026",
            summary = "2-Way Root Module Sync, MicroSD Restructuring & Root File Explorer",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.ADDED,
                    features = listOf(
                        FeatureChange(
                            title = "MT-Manager Style Root File Explorer",
                            details = listOf(
                                "Root directory bottom sheet explorer with breadcrumbs and quick shortcuts.",
                                "Precise custom folder selection with real-time size calculations."
                            )
                        ),
                        FeatureChange(
                            title = "Multi-Pattern MicroSD Restructuring",
                            details = listOf(
                                "Detects app folders in MountX/Android/, legacy Android/, and non-standard paths.",
                                "Transparent atomic restructuring with automatic permission and SELinux context fixes."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Silent Root Module Sync",
                            details = listOf(
                                "Automatic zero-reboot updates for service.sh and module.prop.",
                                "Graceful DISK_DETACHED state handling when MicroSD is removed."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.33 ──
        ChangelogRelease(
            version = "v2.2.33",
            releaseDate = "21 Sep 2026",
            summary = "MicroSD Multi-Path Cleanup & Elimination of Phantom Internal Data",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.FIXED,
                    features = listOf(
                        FeatureChange(
                            title = "Thorough Category Data Deletion",
                            details = listOf(
                                "Targeted deletion across all modern and custom physical MicroSD paths.",
                                "Mounted category allocates 0 B in internal storage calculation to prevent phantom deletions."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Directory Permission Reconciliation",
                            details = listOf(
                                "Local internal directories are always regenerated with package UID and chmod 775."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.29 ──
        ChangelogRelease(
            version = "v2.2.29",
            releaseDate = "20 Sep 2026",
            summary = "Zero-Loss Data Protection, Config Portability v2 & Adaptive Launcher Icon",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.SYSTEM,
                    features = listOf(
                        FeatureChange(
                            title = "Zero-Loss Conflict Protection",
                            details = listOf(
                                "Rejects destructive overwrite if source folder is empty while destination holds real data.",
                                "Self-conflict guard detects data that already resides on the target MicroSD."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Adaptive Launcher Icon",
                            details = listOf(
                                "Launcher icon conforms to Android system masking (circle, squircle, pebble)."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.28 ──
        ChangelogRelease(
            version = "v2.2.28",
            releaseDate = "20 Sep 2026",
            summary = "Real-Time Kernel Transfer Progress & Launcher Icon Safe Zone",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.IMPROVED,
                    features = listOf(
                        FeatureChange(
                            title = "Real-Time Kernel Transfer Progress",
                            details = listOf(
                                "Monitors Linux kernel I/O bytes (/proc/\$PID/io) at 300ms intervals.",
                                "Displays real transfer speed (MB/s) and estimated time of arrival (ETA)."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.27 ──
        ChangelogRelease(
            version = "v2.2.27",
            releaseDate = "20 Sep 2026",
            summary = "Centralized MountX Directory, Access Indicators & Markdown Changelog",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.ADDED,
                    features = listOf(
                        FeatureChange(
                            title = "Centralized Directory Migration",
                            details = listOf(
                                "Safely migrates legacy data into centralized MountX/Android/ storage structure.",
                                "Automatic empty legacy folder cleanup following successful verification."
                            )
                        )
                    )
                ),
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Permission Green Checkmark Indicators",
                            details = listOf(
                                "Green checkmarks and Active badge display when all system permissions are satisfied."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.26 ──
        ChangelogRelease(
            version = "v2.2.26",
            releaseDate = "20 Sep 2026",
            summary = "Modern Dialog Polish, High-Contrast Inputs & Suggestion Chips",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.UI_UX,
                    features = listOf(
                        FeatureChange(
                            title = "Modern Dialogs & High-Contrast Inputs",
                            details = listOf(
                                "All dialogs styled with modern 24dp corner radius.",
                                "Custom directory input field with bold borders and 1-tap recommendation chips."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.15 ──
        ChangelogRelease(
            version = "v2.2.15",
            releaseDate = "18 Sep 2026",
            summary = "8-Screen Storage Management Revamp & Multi-Step Progress Stepper",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.ADDED,
                    features = listOf(
                        FeatureChange(
                            title = "8-Screen Storage Management Architecture",
                            details = listOf(
                                "Step-by-step workflow: Overview, Category Details, Select Data, Select Storage, and Progress.",
                                "Transparent 5-stage visual progress stepper for bind-mount operations and file transfers."
                            )
                        )
                    )
                )
            )
        ),

        // ── v2.2.11 ──
        ChangelogRelease(
            version = "v2.2.11",
            releaseDate = "16 Sep 2026",
            summary = "Active App Dashboard Preview, Adaptive Emblem Icon & Live Telemetry",
            isLatest = false,
            categories = listOf(
                CategoryChange(
                    category = ChangeCategoryType.ADDED,
                    features = listOf(
                        FeatureChange(
                            title = "MountX Core Feature Initialization",
                            details = listOf(
                                "Active app previews displayed directly on the main dashboard card.",
                                "Bind-mount redirection support linking internal application storage to external MicroSD."
                            )
                        )
                    )
                )
            )
        )
    )
}
