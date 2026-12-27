package com.retrotab.game

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.retrotab.library.Console
import com.swordfish.radialgamepad.library.RadialGamePad
import com.swordfish.radialgamepad.library.config.RadialGamePadConfig
import com.swordfish.radialgamepad.library.event.Event
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * All the touch controls of a console. Each control is a separate view, placed according to [placements].
 * While [editing], the controls send nothing to the game: touches select and drag the groups instead.
 */
@SuppressLint("ViewConstructor")
class PadView(context: Context, console: Console, private val onButton: (Event) -> Unit) : ViewGroup(context) {

    private val groups = PadLayouts.groups(console)

    /** The RadialGamePad views: their events are a flow, which the activity collects. */
    val dials = mutableListOf<RadialGamePad>()

    /** For each group, the views in the same order as [PadGroup.bounds]. */
    private val views = groups.map { g -> listOfNotNull(g.control, g.mirrored).map(::createView) }

    var placements: Map<String, Placement> = PadLayouts.defaults(console)
        set(value) {
            field = value
            requestLayout()
            invalidate()
        }

    var editing = false
        set(value) {
            field = value
            dragging = false
            selected = null
        }

    /** Id of the group being edited. */
    var selected: String? = null
        private set(value) {
            field = value
            invalidate()
            onSelection?.invoke(value)
        }
    var onSelection: ((String?) -> Unit)? = null

    private var dragging = false
    /** -1 while dragging a control whose x is measured from the right edge. */
    private var dragSign = 1f
    private var lastX = 0f
    private var lastY = 0f

    private val density = resources.displayMetrics.density
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2 * density
    }

    init {
        views.flatten().forEach { addView(it) }
    }

    private fun createView(control: PadControl): View = when (control) {
        is PadControl.Button -> PadButton(context, control, onButton)
        is PadControl.Dial -> DialHolder(context).apply {
            val config = RadialGamePadConfig(
                sockets = 12, primaryDial = control.config, secondaryDials = emptyList(), theme = PadLayouts.theme,
            )
            val pad = RadialGamePad(config, 1f, context)
            dials += pad
            addView(pad)
        }
    }

    private fun boundsOf(g: PadGroup) = g.bounds(placements[g.id] ?: g.default, width.toFloat(), height.toFloat())

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        groups.forEachIndexed { i, group ->
            boundsOf(group).forEachIndexed { j, rect ->
                val w = rect.width().roundToInt()
                val h = rect.height().roundToInt()
                val x = rect.left.roundToInt()
                val y = rect.top.roundToInt()
                views[i][j].measure(
                    MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
                )
                views[i][j].layout(x, y, x + w, y + h)
            }
        }
    }

    // ---------- Editing ----------

    fun scaleOf(id: String) = placements[id]?.scale ?: 1f

    fun setScale(id: String, scale: Float) = update(id) { it.copy(scale = scale) }

    private fun update(id: String, change: (Placement) -> Placement) {
        val group = groups.first { it.id == id }
        val current = placements[id] ?: group.default
        placements = placements + (id to group.clamp(change(current), width.toFloat(), height.toFloat()))
    }

    override fun onInterceptTouchEvent(ev: MotionEvent) = editing

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!editing) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> startDrag(event.x, event.y)
            MotionEvent.ACTION_MOVE -> selected?.takeIf { dragging }?.let { id ->
                val dx = (event.x - lastX) / height * dragSign
                val dy = (event.y - lastY) / height
                update(id) { it.copy(x = it.x + dx, y = it.y + dy) }
                lastX = event.x
                lastY = event.y
            }
            // Only the first finger drags: when it is lifted, event.x would jump to another one.
            MotionEvent.ACTION_POINTER_UP -> if (event.actionIndex == 0) dragging = false
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }

    private fun startDrag(x: Float, y: Float) {
        val margin = 8 * density
        // If the controls overlap, take the one whose center is closest.
        val hit = groups.flatMap { g -> boundsOf(g).mapIndexed { side, rect -> Triple(g, side, rect) } }
            .filter { (_, _, r) -> RectF(r).apply { inset(-margin, -margin) }.contains(x, y) }
            .minByOrNull { (_, _, r) -> hypot(x - r.centerX(), y - r.centerY()) }
        selected = hit?.first?.id
        dragging = hit != null
        dragSign = if (hit != null && (hit.first.fromRight || hit.second == 1)) -1f else 1f
        lastX = x
        lastY = y
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!editing) return
        for (g in groups) {
            framePaint.color = if (g.id == selected) SELECTED_COLOR else FRAME_COLOR
            boundsOf(g).forEach { canvas.drawRoundRect(it, 8 * density, 8 * density, framePaint) }
        }
    }

    private companion object {
        const val SELECTED_COLOR = 0xFFFFC857.toInt()
        const val FRAME_COLOR = 0x80FFFFFF.toInt()
    }
}

/** Lets the touches in the corners, outside the round control, reach what is underneath (e.g. the DS screen). */
private class DialHolder(context: Context) : FrameLayout(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && hypot(ev.x - width / 2f, ev.y - height / 2f) > width / 2f) return false
        return super.dispatchTouchEvent(ev)
    }
}

/** A button drawn like the RadialGamePad ones. */
@SuppressLint("ViewConstructor")
private class PadButton(context: Context, private val button: PadControl.Button, private val onEvent: (Event) -> Unit) : View(context) {

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PadLayouts.theme.textColor
        textAlign = Paint.Align.CENTER
    }
    private val rect = RectF()

    init {
        contentDescription = button.label
    }

    override fun onDraw(canvas: Canvas) {
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        fill.color = if (isPressed) PadLayouts.theme.pressedColor else PadLayouts.theme.normalColor
        canvas.drawRoundRect(rect, height / 2f, height / 2f, fill)
        text.textSize = height * 0.5f
        val available = width * 0.75f
        val measured = text.measureText(button.label)
        if (measured > available) text.textSize *= available / measured
        canvas.drawText(button.label, width / 2f, height / 2f - (text.ascent() + text.descent()) / 2, text)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isPressed = true
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                send(KeyEvent.ACTION_DOWN)
            }
            MotionEvent.ACTION_UP -> {
                isPressed = false
                send(KeyEvent.ACTION_UP)
            }
            MotionEvent.ACTION_CANCEL -> {
                isPressed = false
                // The game button must be released, but a cancelled touch must not open the menu.
                if (button.id != PadLayouts.ID_MENU) send(KeyEvent.ACTION_UP)
            }
        }
        return true
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate()
    }

    private fun send(action: Int) = onEvent(Event.Button(button.id, action, 0))
}
