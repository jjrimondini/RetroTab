package com.retrotab.game

import android.graphics.Color
import android.graphics.RectF
import android.view.KeyEvent
import com.retrotab.library.Console
import com.swordfish.radialgamepad.library.config.ButtonConfig
import com.swordfish.radialgamepad.library.config.CrossConfig
import com.swordfish.radialgamepad.library.config.PrimaryDialConfig
import com.swordfish.radialgamepad.library.config.RadialGamePadTheme

/** A single touch control. */
sealed interface PadControl {
    /** Round control drawn by RadialGamePad: cross, stick or action buttons. */
    data class Dial(val config: PrimaryDialConfig) : PadControl

    /** A button on its own, such as L or START. */
    data class Button(val id: Int, val label: String) : PadControl
}

/**
 * Where a group is on the screen. [x] and [y] are the center of the group in units of the screen height, so
 * the layout does not depend on the aspect ratio; [x] is measured from the side edge the group belongs to.
 */
data class Placement(val x: Float, val y: Float, val scale: Float = 1f)

/**
 * Controls that are moved and resized together. If [mirrored] is not null it is the twin of [control] on the
 * other side of the screen: same size, mirrored position. [width] and [height] are in units of the screen height.
 */
data class PadGroup(
    val id: String,
    val control: PadControl,
    val mirrored: PadControl?,
    val width: Float,
    val height: Float,
    val default: Placement,
    /** The control sits on the right side, so x is measured from the right edge (single controls only). */
    val fromRight: Boolean = false,
) {
    /** Keeps the group inside the screen; the two halves of a pair never cross the middle. */
    fun clamp(p: Placement, screenW: Float, screenH: Float): Placement {
        val scale = p.scale.coerceIn(MIN_SCALE, MAX_SCALE)
        if (screenW <= 0f || screenH <= 0f) return p.copy(scale = scale)
        val aspect = screenW / screenH
        val halfW = width * scale / 2
        val halfH = height * scale / 2
        val maxX = (if (mirrored != null) aspect / 2 else aspect) - halfW
        return Placement(p.x.coerceIn(halfW, maxOf(halfW, maxX)), p.y.coerceIn(halfH, maxOf(halfH, 1f - halfH)), scale)
    }

    /** Bounds in pixels of [control] and, for a pair, of [mirrored]. */
    fun bounds(placement: Placement, screenW: Float, screenH: Float): List<RectF> {
        val p = clamp(placement, screenW, screenH)
        val halfW = width * p.scale * screenH / 2
        val halfH = height * p.scale * screenH / 2
        val fromEdge = p.x * screenH
        fun at(cx: Float) = RectF(cx - halfW, p.y * screenH - halfH, cx + halfW, p.y * screenH + halfH)
        val first = at(if (fromRight) screenW - fromEdge else fromEdge)
        return if (mirrored == null) listOf(first) else listOf(first, at(screenW - fromEdge))
    }

    companion object {
        const val MIN_SCALE = 0.5f
        const val MAX_SCALE = 2f
    }
}

/**
 * Touch control layouts. Button ids are Android keycodes, which LibretroDroid maps
 * to RetroPad buttons (KEYCODE_BUTTON_A -> RetroPad A, and so on).
 */
object PadLayouts {
    const val ID_DPAD = 1000
    const val ID_LEFT_STICK = 1001
    const val ID_C_BUTTONS = 1002
    const val ID_MENU = KeyEvent.KEYCODE_BUTTON_MODE

    val theme = RadialGamePadTheme(
        normalColor = Color.argb(90, 255, 255, 255),
        pressedColor = Color.argb(160, 255, 255, 255),
        textColor = Color.argb(220, 255, 255, 255),
        backgroundColor = Color.argb(40, 0, 0, 0),
        lightColor = Color.argb(60, 255, 255, 255),
        normalStrokeColor = Color.argb(60, 0, 0, 0),
        lightStrokeColor = Color.argb(40, 0, 0, 0),
        backgroundStrokeColor = Color.argb(30, 0, 0, 0),
    )

    private fun btn(id: Int, label: String) = ButtonConfig(id = id, label = label)

    private val dpad = PadControl.Dial(PrimaryDialConfig.Cross(CrossConfig(ID_DPAD)))
    /** On N64 and 3DS the D-pad is a secondary control, without diagonals. */
    private val smallDpad = PadControl.Dial(PrimaryDialConfig.Cross(CrossConfig(ID_DPAD, useDiagonals = false)))
    private val cButtons = PadControl.Dial(PrimaryDialConfig.Cross(CrossConfig(ID_C_BUTTONS, useDiagonals = false)))
    private val stick = PadControl.Dial(PrimaryDialConfig.Stick(ID_LEFT_STICK))

    private fun buttons(rotation: Float, vararg dials: ButtonConfig) =
        PadControl.Dial(PrimaryDialConfig.PrimaryButtons(dials = dials.toList(), rotationInDegrees = rotation))

    private val twoButtons = buttons(30f, btn(KeyEvent.KEYCODE_BUTTON_A, "A"), btn(KeyEvent.KEYCODE_BUTTON_B, "B"))

    /** Nintendo-style A/B/X/Y diamond: A on the right, X on top, Y on the left, B at the bottom. */
    private val diamond = buttons(
        0f,
        btn(KeyEvent.KEYCODE_BUTTON_A, "A"),
        btn(KeyEvent.KEYCODE_BUTTON_X, "X"),
        btn(KeyEvent.KEYCODE_BUTTON_Y, "Y"),
        btn(KeyEvent.KEYCODE_BUTTON_B, "B"),
    )

    // Mupen64Plus-Next: RetroPad B = N64 A, RetroPad Y = N64 B, L2 = Z, right stick = C buttons.
    private val n64Buttons = buttons(210f, btn(KeyEvent.KEYCODE_BUTTON_B, "A"), btn(KeyEvent.KEYCODE_BUTTON_Y, "B"))

    // PPSSPP: RetroPad A = circle, X = triangle, Y = square, B = cross.
    private val pspButtons = buttons(
        0f,
        btn(KeyEvent.KEYCODE_BUTTON_A, "○"),
        btn(KeyEvent.KEYCODE_BUTTON_X, "△"),
        btn(KeyEvent.KEYCODE_BUTTON_Y, "□"),
        btn(KeyEvent.KEYCODE_BUTTON_B, "✕"),
    )

    private fun main(left: PadControl, right: PadControl, y: Float) =
        PadGroup("main", left, right, 0.22f, 0.22f, Placement(0.19f, y))

    private fun shoulders(x: Float, y: Float) = PadGroup(
        "shoulders",
        PadControl.Button(KeyEvent.KEYCODE_BUTTON_L1, "L"),
        PadControl.Button(KeyEvent.KEYCODE_BUTTON_R1, "R"),
        0.17f, 0.085f, Placement(x, y),
    )

    private fun selectStart(x: Float, y: Float) = PadGroup(
        "select_start",
        PadControl.Button(KeyEvent.KEYCODE_BUTTON_SELECT, "SELECT"),
        PadControl.Button(KeyEvent.KEYCODE_BUTTON_START, "START"),
        0.12f, 0.06f, Placement(x, y),
    )

    private val menu = PadGroup("menu", PadControl.Button(ID_MENU, "≡"), null, 0.075f, 0.075f, Placement(0.07f, 0.93f))

    /** The groups of a console with their default placement. The ids are stored on disk: do not rename them. */
    fun groups(console: Console): List<PadGroup> = when (console) {
        Console.GBA -> listOf(main(dpad, twoButtons, 0.70f), shoulders(0.15f, 0.47f), selectStart(0.26f, 0.92f), menu)
        Console.GBC -> listOf(main(dpad, twoButtons, 0.70f), selectStart(0.26f, 0.92f), menu)
        Console.NDS -> listOf(main(dpad, diamond, 0.70f), shoulders(0.15f, 0.47f), selectStart(0.26f, 0.92f), menu)
        Console.N64 -> listOf(
            main(stick, n64Buttons, 0.66f),
            PadGroup("dpad", smallDpad, cButtons, 0.17f, 0.17f, Placement(0.36f, 0.87f)),
            shoulders(0.15f, 0.42f),
            PadGroup("z", PadControl.Button(KeyEvent.KEYCODE_BUTTON_L2, "Z"), null, 0.12f, 0.085f, Placement(0.36f, 0.42f)),
            PadGroup(
                "start", PadControl.Button(KeyEvent.KEYCODE_BUTTON_START, "START"), null,
                0.12f, 0.06f, Placement(0.12f, 0.92f), fromRight = true,
            ),
            menu,
        )
        // Citra: left stick = Circle Pad, L2/R2 = ZL/ZR.
        Console.N3DS -> listOf(
            main(stick, diamond, 0.56f),
            shoulders(0.13f, 0.36f),
            PadGroup(
                "triggers",
                PadControl.Button(KeyEvent.KEYCODE_BUTTON_L2, "ZL"),
                PadControl.Button(KeyEvent.KEYCODE_BUTTON_R2, "ZR"),
                0.17f, 0.085f, Placement(0.13f, 0.25f),
            ),
            PadGroup("dpad", smallDpad, null, 0.17f, 0.17f, Placement(0.19f, 0.79f)),
            selectStart(0.24f, 0.94f),
            menu,
        )
        Console.PSP -> listOf(
            main(dpad, pspButtons, 0.56f),
            shoulders(0.13f, 0.36f),
            PadGroup("stick", stick, null, 0.17f, 0.17f, Placement(0.24f, 0.80f)),
            selectStart(0.24f, 0.94f),
            menu,
        )
    }

    fun defaults(console: Console): Map<String, Placement> = groups(console).associate { it.id to it.default }
}
