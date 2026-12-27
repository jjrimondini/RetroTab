package com.retrotab.library

import androidx.annotation.StringRes
import com.retrotab.R
import com.swordfish.libretrodroid.Variable

/**
 * The supported consoles, with the libretro core and the core options used for each one.
 * The option names were checked against the strings in the core binaries.
 */
enum class Console(
    val label: String,
    val extensions: Set<String>,
    val coreLibrary: String,
    val needsGles3: Boolean,
    val variables: List<Variable>,
    /** Delay before restoring a state at startup (some cores must run a frame first). */
    val stateRestoreDelayMs: Long,
    /** The console has a touch screen: touches on the image are sent to the core. */
    val touchScreen: Boolean = false,
    /** Support is not reliable yet: the app warns about it when a game starts. */
    val experimental: Boolean = false,
    /** False if the core writes its own saves in core-saves/, so there is no .sav file to import or export. */
    val batterySave: Boolean = true,
    /** Note shown in the empty library, for example about the required formats. */
    @StringRes val importHint: Int? = null,
) {
    GBA(
        label = "GBA",
        extensions = setOf("gba"),
        coreLibrary = "libmgba_libretro_android.so",
        needsGles3 = false,
        variables = emptyList(),
        stateRestoreDelayMs = 0,
    ),
    GBC(
        label = "GB / GBC",
        extensions = setOf("gb", "gbc", "sgb"),
        coreLibrary = "libgambatte_libretro_android.so",
        needsGles3 = false,
        variables = listOf(
            // Original Game Boy games are colorized with the GBC palette.
            Variable("gambatte_gb_colorization", "auto"),
        ),
        stateRestoreDelayMs = 0,
    ),
    N64(
        label = "N64",
        extensions = setOf("z64", "n64", "v64"),
        coreLibrary = "libmupen64plus_next_gles3_libretro_android.so",
        needsGles3 = true,
        variables = listOf(
            Variable("mupen64plus-rdp-plugin", "gliden64"),
            Variable("mupen64plus-rsp-plugin", "hle"),
            Variable("mupen64plus-cpucore", "dynamic_recompiler"),
            Variable("mupen64plus-43screensize", "640x480"),
            Variable("mupen64plus-pak1", "memory"),
        ),
        stateRestoreDelayMs = 100,
    ),
    NDS(
        label = "DS",
        extensions = setOf("nds"),
        coreLibrary = "libdesmume_libretro_android.so",
        needsGles3 = false,
        variables = listOf(
            // Screens stacked vertically: in landscape the game sits in the middle and the pads on the sides.
            Variable("desmume_screens_layout", "top/bottom"),
            Variable("desmume_pointer_type", "touch"),
            Variable("desmume_frameskip", "0"),
        ),
        stateRestoreDelayMs = 0,
        touchScreen = true,
    ),
    N3DS(
        label = "3DS",
        extensions = setOf("3ds", "cci", "cxi", "3dsx"),
        coreLibrary = "libcitra_libretro_android.so",
        needsGles3 = true,
        variables = listOf(
            Variable("citra_layout_option", "Default Top-Bottom Screen"),
            Variable("citra_use_cpu_jit", "enabled"),
            Variable("citra_use_shader_jit", "enabled"),
            Variable("citra_use_hw_shaders", "enabled"),
            Variable("citra_use_hw_shader_cache", "enabled"),
            Variable("citra_resolution_factor", "1x (Native)"),
            Variable("citra_touch_touchscreen", "enabled"),
            Variable("citra_mouse_touchscreen", "disabled"),
            Variable("citra_use_libretro_save_path", "LibRetro Default"),
            Variable("citra_use_virtual_sd", "enabled"),
        ),
        stateRestoreDelayMs = 200,
        touchScreen = true,
        experimental = true,
        importHint = R.string.hint_3ds,
    ),
    PSP(
        label = "PSP",
        extensions = setOf("iso", "cso", "chd", "pbp"),
        coreLibrary = "libppsspp_libretro_android.so",
        needsGles3 = true,
        variables = listOf(
            Variable("ppsspp_internal_resolution", "960x544"),
        ),
        stateRestoreDelayMs = 200,
        experimental = true,
        batterySave = false,
    );

    companion object {
        fun fromFileName(name: String): Console? {
            val ext = name.substringAfterLast('.', "").lowercase()
            return entries.firstOrNull { ext in it.extensions }
        }
    }
}
