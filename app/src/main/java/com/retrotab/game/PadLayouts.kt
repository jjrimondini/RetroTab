package com.retrotab.game

import android.graphics.Color
import android.view.KeyEvent
import com.retrotab.library.Console
import com.swordfish.radialgamepad.library.config.ButtonConfig
import com.swordfish.radialgamepad.library.config.CrossConfig
import com.swordfish.radialgamepad.library.config.PrimaryDialConfig
import com.swordfish.radialgamepad.library.config.RadialGamePadConfig
import com.swordfish.radialgamepad.library.config.RadialGamePadTheme
import com.swordfish.radialgamepad.library.config.SecondaryDialConfig

/**
 * Touch control layouts. Button ids are Android keycodes, which LibretroDroid maps
 * to RetroPad buttons (KEYCODE_BUTTON_A -> RetroPad A, and so on).
 * Secondary dial indexes start at 3 o'clock and grow counterclockwise (12 sockets).
 */
object PadLayouts {
    const val ID_DPAD = 1000
    const val ID_LEFT_STICK = 1001
    const val ID_C_BUTTONS = 1002
    const val ID_MENU = KeyEvent.KEYCODE_BUTTON_MODE

    private val theme = RadialGamePadTheme(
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
    private val menu = SecondaryDialConfig.SingleButton(8, 1f, 0f, btn(ID_MENU, "≡"))
    private val dpad = PrimaryDialConfig.Cross(CrossConfig(ID_DPAD))

    fun left(console: Console): RadialGamePadConfig = when (console) {
        Console.GBA -> RadialGamePadConfig(
            sockets = 12,
            primaryDial = dpad,
            secondaryDials = listOf(
                SecondaryDialConfig.DoubleButton(3, 0f, btn(KeyEvent.KEYCODE_BUTTON_L1, "L")),
                SecondaryDialConfig.SingleButton(1, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_SELECT, "SELECT")),
                menu,
            ),
            theme = theme,
        )
        Console.GBC -> RadialGamePadConfig(
            sockets = 12,
            primaryDial = dpad,
            secondaryDials = listOf(
                SecondaryDialConfig.SingleButton(1, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_SELECT, "SELECT")),
                SecondaryDialConfig.Empty(3, 2, 1f, 0f),
                menu,
            ),
            theme = theme,
        )
        Console.N64 -> RadialGamePadConfig(
            sockets = 12,
            primaryDial = PrimaryDialConfig.Stick(ID_LEFT_STICK),
            secondaryDials = listOf(
                SecondaryDialConfig.DoubleButton(3, 0f, btn(KeyEvent.KEYCODE_BUTTON_L1, "L")),
                SecondaryDialConfig.SingleButton(1, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_L2, "Z")),
                SecondaryDialConfig.Cross(10, 1, 1f, 0f, CrossConfig(ID_DPAD, useDiagonals = false)),
                menu,
            ),
            theme = theme,
        )
        Console.NDS -> RadialGamePadConfig(
            sockets = 12,
            primaryDial = dpad,
            secondaryDials = listOf(
                SecondaryDialConfig.DoubleButton(3, 0f, btn(KeyEvent.KEYCODE_BUTTON_L1, "L")),
                SecondaryDialConfig.SingleButton(1, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_SELECT, "SELECT")),
                menu,
            ),
            theme = theme,
        )
        // Citra: left stick = Circle Pad, L2/R2 = ZL/ZR.
        Console.N3DS -> RadialGamePadConfig(
            sockets = 12,
            primaryDial = PrimaryDialConfig.Stick(ID_LEFT_STICK),
            secondaryDials = listOf(
                SecondaryDialConfig.DoubleButton(3, 0f, btn(KeyEvent.KEYCODE_BUTTON_L1, "L")),
                SecondaryDialConfig.SingleButton(1, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_L2, "ZL")),
                SecondaryDialConfig.SingleButton(5, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_SELECT, "SELECT")),
                SecondaryDialConfig.Cross(10, 1, 1f, 0f, CrossConfig(ID_DPAD, useDiagonals = false)),
                menu,
            ),
            theme = theme,
        )
    }

    /** Nintendo-style A/B/X/Y diamond: A on the right, X on top, Y on the left, B at the bottom. */
    private val diamond = PrimaryDialConfig.PrimaryButtons(
        dials = listOf(
            btn(KeyEvent.KEYCODE_BUTTON_A, "A"),
            btn(KeyEvent.KEYCODE_BUTTON_X, "X"),
            btn(KeyEvent.KEYCODE_BUTTON_Y, "Y"),
            btn(KeyEvent.KEYCODE_BUTTON_B, "B"),
        ),
    )

    fun right(console: Console): RadialGamePadConfig = when (console) {
        Console.NDS -> RadialGamePadConfig(
            sockets = 12,
            primaryDial = diamond,
            secondaryDials = listOf(
                SecondaryDialConfig.DoubleButton(2, 0f, btn(KeyEvent.KEYCODE_BUTTON_R1, "R")),
                SecondaryDialConfig.SingleButton(5, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_START, "START")),
                SecondaryDialConfig.Empty(8, 1, 1f, 0f),
            ),
            theme = theme,
        )
        Console.N3DS -> RadialGamePadConfig(
            sockets = 12,
            primaryDial = diamond,
            secondaryDials = listOf(
                SecondaryDialConfig.DoubleButton(2, 0f, btn(KeyEvent.KEYCODE_BUTTON_R1, "R")),
                SecondaryDialConfig.SingleButton(4, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_R2, "ZR")),
                SecondaryDialConfig.SingleButton(7, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_START, "START")),
            ),
            theme = theme,
        )
        Console.GBA -> RadialGamePadConfig(
            sockets = 12,
            primaryDial = PrimaryDialConfig.PrimaryButtons(
                dials = listOf(btn(KeyEvent.KEYCODE_BUTTON_A, "A"), btn(KeyEvent.KEYCODE_BUTTON_B, "B")),
                rotationInDegrees = 30f,
            ),
            secondaryDials = listOf(
                SecondaryDialConfig.DoubleButton(2, 0f, btn(KeyEvent.KEYCODE_BUTTON_R1, "R")),
                SecondaryDialConfig.SingleButton(5, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_START, "START")),
                SecondaryDialConfig.Empty(8, 1, 1f, 0f),
            ),
            theme = theme,
        )
        Console.GBC -> RadialGamePadConfig(
            sockets = 12,
            primaryDial = PrimaryDialConfig.PrimaryButtons(
                dials = listOf(btn(KeyEvent.KEYCODE_BUTTON_A, "A"), btn(KeyEvent.KEYCODE_BUTTON_B, "B")),
                rotationInDegrees = 30f,
            ),
            secondaryDials = listOf(
                SecondaryDialConfig.Empty(2, 2, 1f, 0f),
                SecondaryDialConfig.SingleButton(5, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_START, "START")),
                SecondaryDialConfig.Empty(8, 1, 1f, 0f),
            ),
            theme = theme,
        )
        // Mupen64Plus-Next: RetroPad B = N64 A, RetroPad Y = N64 B, L2 = Z, right stick = C buttons.
        Console.N64 -> RadialGamePadConfig(
            sockets = 12,
            primaryDial = PrimaryDialConfig.PrimaryButtons(
                dials = listOf(btn(KeyEvent.KEYCODE_BUTTON_B, "A"), btn(KeyEvent.KEYCODE_BUTTON_Y, "B")),
                rotationInDegrees = 210f,
            ),
            secondaryDials = listOf(
                SecondaryDialConfig.DoubleButton(2, 0f, btn(KeyEvent.KEYCODE_BUTTON_R1, "R")),
                SecondaryDialConfig.Cross(4, 2, 1f, 0f, CrossConfig(ID_C_BUTTONS, useDiagonals = false)),
                SecondaryDialConfig.SingleButton(7, 1f, 0f, btn(KeyEvent.KEYCODE_BUTTON_START, "START")),
            ),
            theme = theme,
        )
    }
}
