package com.swordfish.lemuroid.lib.library

import com.swordfish.lemuroid.lib.BuildConfig
import com.swordfish.lemuroid.lib.R
import com.swordfish.lemuroid.lib.core.CoreVariable

/** Native expansions use the existing library/game screen. Enabled independently in engineering APKs. */
object NativeGameSystems {
    const val SUSPENDED = BuildConfig.SUSPENDED_SYSTEM

    fun active(system: String) = system != SUSPENDED

    val ps3Active get() = active(SystemID.PLAYSTATION_3.dbname)

    fun enabled(): List<GameSystem> {
        val requested = BuildConfig.NATIVE_SYSTEMS.split(",").toSet()
        // The shelf is a game collection, even when Xenia is not in this APK.
        // Launch remains blocked by NativeEngineRegistry's real binary/manifest gate.
        // Other experimental native systems stay gated by the packaged build.
        return configurations().filter {
            it.id in setOf(SystemID.XBOX360, SystemID.WII_U, SystemID.PLAYSTATION_3, SystemID.PLAYSTATION_VITA) ||
                it.id.dbname in requested
        }.filter { active(it.id.dbname) }
    }

    fun configurations(): List<GameSystem> =
        listOf(
            GameSystem(
                SystemID.PLAYSTATION_VITA,
                "Sony - PlayStation Vita",
                R.string.game_system_title_vita,
                R.string.game_system_abbr_vita,
                systemCoreConfigs = emptyList(),
                uniqueExtensions = emptyList(),
                supportedExtensions = emptyList(),
                hasTouchScreen = true,
                fastForwardSupport = false,
                nativeBackend = "vita3k",
                scanOptions =
                    GameSystem.Companion.ScanOptions(
                        scanByPathAndSupportedExtensions = false,
                        scanByFilename = false,
                        scanByPathAndFilename = false,
                    ),
            ),
            GameSystem(
                SystemID.PLAYSTATION_3, "Sony - PlayStation 3",
                R.string.game_system_title_ps3, R.string.game_system_abbr_ps3,
                systemCoreConfigs = emptyList(), uniqueExtensions = emptyList(),
                supportedExtensions = listOf("iso", "sfo", "pkg"),
                fastForwardSupport = false, nativeBackend = "ps3",
                scanOptions =
                    GameSystem.Companion.ScanOptions(
                        scanByPathAndSupportedExtensions = false,
                        scanByFilename = false,
                        scanByPathAndFilename = false,
                    ),
            ),
            // Index Wii U cartridges even while the Vulkan engine remains an
            // unreleased private test. Discovery is NOT an emulator support claim.
            // Only WUA/WUD/WUX have console-exclusive extensions; ELF/RPX/TMD
            // must carry an explicit Wii U folder to prevent false matches.
            GameSystem(
                SystemID.WII_U, "Nintendo - Wii U",
                R.string.game_system_title_wiiu, R.string.game_system_abbr_wiiu,
                systemCoreConfigs = emptyList(),
                uniqueExtensions = listOf("wua", "wud", "wux"),
                supportedExtensions = listOf("wua", "wud", "wux", "rpx", "elf", "tmd"),
                hasTouchScreen = true, fastForwardSupport = false, nativeBackend = "cemu",
                scanOptions =
                    GameSystem.Companion.ScanOptions(
                        scanByPathAndSupportedExtensions = false,
                        scanByFilename = false,
                        scanByPathAndFilename = false,
                    ),
            ),
            GameSystem(
                SystemID.XBOX360, "Microsoft - Xbox 360",
                R.string.game_system_title_xbox360, R.string.game_system_abbr_xbox360,
                systemCoreConfigs = emptyList(), uniqueExtensions = emptyList(),
                supportedExtensions = listOf("iso", "xex", "xcp", "zar"),
                fastForwardSupport = false, nativeBackend = "xenia",
                scanOptions =
                    GameSystem.Companion.ScanOptions(
                        scanByPathAndSupportedExtensions = false,
                        scanByFilename = false,
                        scanByPathAndFilename = false,
                    ),
            ),
            GameSystem(
                SystemID.XBOX, "Microsoft - Xbox",
                R.string.game_system_title_xbox, R.string.game_system_abbr_xbox,
                systemCoreConfigs = emptyList(),
                uniqueExtensions = emptyList(),
                supportedExtensions = listOf("iso", "xiso"),
                fastForwardSupport = false,
                nativeBackend = "hakux",
                scanOptions =
                    GameSystem.Companion.ScanOptions(
                        scanByPathAndSupportedExtensions = false,
                        scanByFilename = false,
                        scanByPathAndFilename = false,
                    ),
            ),
            GameSystem(
                SystemID.DREAMCAST, "Sega - Dreamcast",
                R.string.game_system_title_dc, R.string.game_system_abbr_dc,
                listOf(
                    SystemCoreConfig(
                        CoreID.FLYCAST_MODERN,
                        controllerConfigs = hashMapOf(0 to arrayListOf(ControllerConfigs.DREAMCAST)),
                        defaultSettings =
                            listOf(
                                CoreVariable("reicast_hle_bios", "enabled"),
                                CoreVariable("reicast_internal_resolution", "640x480"),
                                CoreVariable("reicast_threaded_rendering", "disabled"),
                                CoreVariable("reicast_vblank_pacing", "enabled"),
                                CoreVariable("reicast_auto_skip_frame", "disabled"),
                                CoreVariable("reicast_enable_dsp", "enabled"),
                                CoreVariable("reicast_per_content_vmus", "All VMUs"),
                            ),
                        exposedAdvancedSettings =
                            listOf(
                                ExposedSetting("reicast_threaded_rendering", R.string.setting_flycast_threaded),
                                ExposedSetting("reicast_internal_resolution", R.string.setting_engine_resolution),
                            ),
                        exposedSettings =
                            listOf(
                                ExposedSetting(
                                    "reicast_analog_stick_deadzone",
                                    R.string.setting_dc_core_deadzone,
                                    arrayListOf(
                                        ExposedSetting.Value("0%", R.string.value_dc_deadzone_0),
                                        ExposedSetting.Value("5%", R.string.value_dc_deadzone_5),
                                        ExposedSetting.Value("10%", R.string.value_dc_deadzone_10),
                                        ExposedSetting.Value("15%", R.string.value_dc_deadzone_15),
                                        ExposedSetting.Value("20%", R.string.value_dc_deadzone_20),
                                        ExposedSetting.Value("25%", R.string.value_dc_deadzone_25),
                                        ExposedSetting.Value("30%", R.string.value_dc_deadzone_30),
                                    ),
                                ),
                            ),
                        supportedOnlyArchitectures = setOf("arm64-v8a"),
                        skipDuplicateFrames = false,
                    ),
                ),
                uniqueExtensions = listOf("gdi", "cdi"),
                supportedExtensions = listOf("gdi", "cue", "chd", "m3u", "cdi"),
                hasMultiDiskSupport = true,
                scanOptions =
                    GameSystem.Companion.ScanOptions(
                        scanByPathAndSupportedExtensions = false,
                        scanByFilename = false,
                        scanByPathAndFilename = false,
                    ),
            ),
            GameSystem(
                SystemID.GAMECUBE,
                "Nintendo - GameCube",
                R.string.game_system_title_gc,
                R.string.game_system_abbr_gc,
                listOf(
                    SystemCoreConfig(
                        CoreID.DOLPHIN_MODERN,
                        controllerConfigs = hashMapOf(0 to arrayListOf(ControllerConfigs.GAMECUBE)),
                        defaultSettings =
                            listOf(
                                CoreVariable("dolphin_renderer", "Hardware"),
                                CoreVariable("dolphin_cpu_core", "4"),
                            ),
                        exposedAdvancedSettings =
                            listOf(
                                ExposedSetting(
                                    "dolphin_efb_scale",
                                    R.string.setting_engine_resolution,
                                    arrayListOf(
                                        ExposedSetting.Value("1", R.string.value_engine_native),
                                        ExposedSetting.Value("2", R.string.value_engine_double),
                                        ExposedSetting.Value("3", R.string.value_engine_triple),
                                    ),
                                ),
                                ExposedSetting(
                                    "dolphin_shader_compilation_mode",
                                    R.string.setting_dolphin_shader_compilation,
                                    arrayListOf(
                                        ExposedSetting.Value("0", R.string.value_dolphin_shader_sync),
                                        ExposedSetting.Value("1", R.string.value_dolphin_shader_uber_sync),
                                        ExposedSetting.Value("2", R.string.value_dolphin_shader_uber_async),
                                    ),
                                ),
                            ),
                        supportedOnlyArchitectures = setOf("arm64-v8a"),
                        skipDuplicateFrames = false,
                    ),
                ),
                uniqueExtensions = listOf("gcm"),
                supportedExtensions = listOf("gcm", "iso", "rvz", "gcz", "ciso", "tgc"),
                scanOptions =
                    GameSystem.Companion.ScanOptions(
                        scanByPathAndSupportedExtensions = false,
                        scanByFilename = false,
                        scanByPathAndFilename = false,
                    ),
            ),
            GameSystem(
                SystemID.WII,
                "Nintendo - Wii",
                R.string.game_system_title_wii,
                R.string.game_system_abbr_wii,
                listOf(
                    SystemCoreConfig(
                        CoreID.DOLPHIN_MODERN,
                        controllerConfigs =
                            hashMapOf(
                                0 to
                                    arrayListOf(
                                        // A bare Wii Remote held sideways is the safe first-launch
                                        // default. Explicit saved controller choices still win.
                                        ControllerConfigs.WII_SIDEWAYS,
                                        ControllerConfigs.WII_CLASSIC,
                                        ControllerConfigs.WII_NUNCHUK,
                                        // Dolphin GC-on-Wii device 1537: only usable in Wii software that
                                        // explicitly supports GameCube controller input.
                                        ControllerConfigs.WII_GAMECUBE,
                                    ),
                            ),
                        supportedOnlyArchitectures = setOf("arm64-v8a"),
                        skipDuplicateFrames = false,
                        defaultSettings =
                            listOf(
                                CoreVariable("dolphin_renderer", "Hardware"),
                                CoreVariable("dolphin_cpu_core", "4"),
                                // Pre-C07-C05 startup contract: let the pinned core choose
                                // resolution/shader defaults unless the user explicitly sets them.
                                CoreVariable("dolphin_ir_mode", "2"),
                            ),
                        exposedAdvancedSettings =
                            listOf(
                                ExposedSetting(
                                    "dolphin_efb_scale",
                                    R.string.setting_engine_resolution,
                                    arrayListOf(
                                        ExposedSetting.Value("1", R.string.value_engine_native),
                                        ExposedSetting.Value("2", R.string.value_engine_double),
                                        ExposedSetting.Value("3", R.string.value_engine_triple),
                                    ),
                                ),
                                ExposedSetting(
                                    "dolphin_shader_compilation_mode",
                                    R.string.setting_dolphin_shader_compilation,
                                    arrayListOf(
                                        ExposedSetting.Value("0", R.string.value_dolphin_shader_sync),
                                        ExposedSetting.Value("1", R.string.value_dolphin_shader_uber_sync),
                                        ExposedSetting.Value("2", R.string.value_dolphin_shader_uber_async),
                                    ),
                                ),
                            ),
                        exposedSettings =
                            listOf(
                                ExposedSetting(
                                    "dolphin_ir_mode",
                                    R.string.setting_wii_pointer,
                                    arrayListOf(
                                        ExposedSetting.Value("2", R.string.value_wii_pointer_touch),
                                        ExposedSetting.Value("1", R.string.value_wii_pointer_stick),
                                        ExposedSetting.Value("0", R.string.value_wii_pointer_relative),
                                    ),
                                ),
                            ),
                    ),
                ),
                uniqueExtensions = emptyList(),
                supportedExtensions = listOf("iso", "wbfs", "rvz", "ciso"),
                hasTouchScreen = true,
                fastForwardSupport = false,
                scanOptions =
                    GameSystem.Companion.ScanOptions(
                        scanByPathAndSupportedExtensions = false,
                        scanByFilename = false,
                        scanByPathAndFilename = false,
                    ),
            ),
            GameSystem(
                SystemID.PLAYSTATION_2,
                "Sony - PlayStation 2",
                R.string.game_system_title_ps2,
                R.string.game_system_abbr_ps2,
                listOf(
                    SystemCoreConfig(
                        CoreID.PLAY_MODERN,
                        controllerConfigs =
                            hashMapOf(
                                0 to arrayListOf(ControllerConfigs.NATIVE_ANALOG.copy(libretroId = 257)),
                            ),
                        supportedOnlyArchitectures = setOf("arm64-v8a"),
                        statesSupported = false,
                        skipDuplicateFrames = false,
                        defaultSettings =
                            listOf(
                                CoreVariable("play_res_multi", "1x"),
                                CoreVariable("play_presentation_mode", "Fit Screen"),
                                CoreVariable("play_bilinear_filtering", "false"),
                            ),
                        exposedAdvancedSettings =
                            listOf(
                                ExposedSetting("play_res_multi", R.string.setting_engine_resolution),
                                ExposedSetting("play_bilinear_filtering", R.string.setting_engine_bilinear),
                            ),
                    ),
                ),
                uniqueExtensions = emptyList(),
                supportedExtensions = listOf("iso", "chd", "cso", "isz"),
                scanOptions =
                    GameSystem.Companion.ScanOptions(
                        scanByPathAndSupportedExtensions = false,
                        scanByFilename = false,
                        scanByPathAndFilename = false,
                    ),
            ),
        )
}
