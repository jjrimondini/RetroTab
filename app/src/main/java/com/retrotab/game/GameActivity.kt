package com.retrotab.game

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.input.InputManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.retrotab.R
import com.retrotab.library.Console
import com.retrotab.library.RomEntry
import com.retrotab.ui.ControlSlot
import com.retrotab.ui.ControlsEditor
import com.retrotab.ui.PauseMenu
import com.retrotab.ui.RetroTabTheme
import com.retrotab.ui.controlSlotName
import com.swordfish.libretrodroid.RetroException
import com.swordfish.libretrodroid.session.InitialState
import com.swordfish.libretrodroid.session.LibretroDroidSession
import com.swordfish.libretrodroid.session.SessionConfig
import com.swordfish.libretrodroid.session.SessionState
import com.swordfish.radialgamepad.library.event.Event
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

class GameActivity : ComponentActivity() {

    companion object {
        private const val TAG = "RetroTab"
        private const val EXTRA_CONSOLE = "console"
        private const val EXTRA_ROM = "rom"
        private const val EXTRA_RESUME = "resume"
        private const val SRAM_AUTOSAVE_MS = 30_000L

        fun intent(context: Context, rom: RomEntry, resume: Boolean) =
            Intent(context, GameActivity::class.java)
                .putExtra(EXTRA_CONSOLE, rom.console.name)
                .putExtra(EXTRA_ROM, rom.file.absolutePath)
                .putExtra(EXTRA_RESUME, resume)
    }

    private val session = LibretroDroidSession
    private lateinit var rom: RomEntry
    private lateinit var saves: SaveManager
    private lateinit var controls: ControlsStore
    private lateinit var padView: PadView
    private var hasGamepad = false

    private var lastSram: ByteArray? = null
    /** True if the core did not accept the save on disk: in that case it is never overwritten. */
    private var sramProtected = false
    private var sessionCreated = false
    private var exiting = false

    // State observed by the pause menu (Compose).
    private var menuOpen by mutableStateOf(false)
    private var slotVersion by mutableStateOf(0)
    private var controlsVersion by mutableStateOf(0)
    /** Control slot being edited, or null. The menu stays open (and the game paused) underneath. */
    private var editingSlot by mutableStateOf<Int?>(null)
    private var selectedGroup by mutableStateOf<String?>(null)
    private var selectedScale by mutableStateOf(1f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val console = Console.valueOf(intent.getStringExtra(EXTRA_CONSOLE)!!)
        rom = RomEntry(console, File(intent.getStringExtra(EXTRA_ROM)!!))
        saves = SaveManager(this, rom)
        controls = ControlsStore(this, console)
        val resume = intent.getBooleanExtra(EXTRA_RESUME, false)

        enterImmersiveMode()

        val root = FrameLayout(this)
        val surface = SurfaceView(this).apply { keepScreenOn = true }
        root.addView(surface, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        if (console.touchScreen) attachTouchScreen(surface)

        buildTouchPads(console)
        root.addView(padView, FrameLayout.LayoutParams(MATCH, MATCH))

        root.addView(
            ComposeView(this).apply {
                setContent {
                    RetroTabTheme {
                        PauseMenu(
                            open = menuOpen,
                            hidden = editingSlot != null,
                            title = rom.title,
                            slots = (1..SaveManager.MANUAL_SLOTS).map { saves.slotInfo(it) },
                            slotVersion = slotVersion,
                            onResume = ::closeMenu,
                            onSave = ::saveToSlot,
                            onLoad = ::loadFromSlot,
                            onReset = ::resetGame,
                            onExit = ::exitGame,
                            controls = remember(controlsVersion) { controlSlots() },
                            onUseControls = ::useControls,
                            onEditControls = ::editControls,
                            onRenameControls = { slot, name -> writeControls { controls.rename(slot, name) } },
                        )
                        editingSlot?.let { slot ->
                            ControlsEditor(
                                title = controlSlotName(slot, controls.name(slot)),
                                scale = selectedScale.takeIf { selectedGroup != null },
                                onScale = ::resizeSelected,
                                onSave = ::saveControls,
                                onCancel = ::stopEditing,
                                onReset = {
                                    padView.placements = PadLayouts.defaults(console)
                                    selectedScale = 1f
                                },
                            )
                        }
                    }
                }
            },
            FrameLayout.LayoutParams(MATCH, MATCH),
        )
        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = toggleMenu()
        })

        val coreFile = File(applicationInfo.nativeLibraryDir, console.coreLibrary)
        val sram = saves.readSram()
        lastSram = sram
        val initialState = if (resume) {
            saves.readState(SaveManager.AUTO_SLOT)?.let {
                InitialState(it, restoreDelayMillis = console.stateRestoreDelayMs)
            }
        } else null

        val config = SessionConfig(
            coreFilePath = coreFile.absolutePath,
            game = SessionConfig.GameSource.Path(rom.file.absolutePath),
            systemDirectory = File(filesDir, "system").apply { mkdirs() }.absolutePath,
            savesDirectory = File(filesDir, "core-saves").apply { mkdirs() }.absolutePath,
            variables = console.variables.toTypedArray(),
            glesVersion = glesVersion(console),
            refreshRate = displayRefreshRate(),
        )

        session.create(config, initialSram = sram, initialState = initialState)
        session.attach(surface)
        sessionCreated = true

        observeSession()
        if (sram != null && initialState == null) verifySramLoaded(sram)
        startSramAutosave()
        watchGamepads()
        if (console.experimental && savedInstanceState == null) {
            Toast.makeText(this, getString(R.string.experimental_warning, console.label), Toast.LENGTH_LONG).show()
        }
    }

    override fun onStart() {
        super.onStart()
        if (!menuOpen) session.start()
    }

    override fun onStop() {
        session.stop()
        super.onStop()
    }

    override fun onPause() {
        super.onPause()
        // From here on the user may kill the app: save the SRAM and the automatic state right away.
        if (!exiting && isReady()) {
            runBlocking { withTimeoutOrNull(3_000) { saveEverything() } }
        }
    }

    override fun onDestroy() {
        if (sessionCreated) {
            session.detach()
            session.destroy()
        }
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersiveMode()
    }

    // ---------- Session ----------

    private fun isReady() = session.state.value == SessionState.Ready

    private fun observeSession() {
        lifecycleScope.launch {
            val failed = session.state.first { it is SessionState.Failed } as SessionState.Failed
            Log.e(TAG, "Emulator error", failed.error)
            val code = (failed.error as? RetroException)?.errorCode
            val msg = when (code) {
                LibretroDroidSession.ERROR_LOAD_LIBRARY -> getString(R.string.err_load_core)
                LibretroDroidSession.ERROR_LOAD_GAME -> getString(R.string.err_load_rom)
                LibretroDroidSession.ERROR_GL_NOT_COMPATIBLE -> getString(R.string.err_gl)
                else -> getString(R.string.err_emulator, failed.error.message.orEmpty())
            }
            Toast.makeText(this@GameActivity, msg, Toast.LENGTH_LONG).show()
            exiting = true
            finish()
        }
    }

    /**
     * LibretroDroid silently drops an SRAM larger than the core's. Check that the save was really
     * loaded; otherwise protect it, so the autosave does not replace it with an empty memory.
     */
    private fun verifySramLoaded(expected: ByteArray) {
        lifecycleScope.launch {
            session.state.first { it == SessionState.Ready }
            fun loaded(actual: ByteArray) =
                actual.size >= expected.size && actual.copyOf(expected.size).contentEquals(expected)
            if (loaded(session.serializeSRAM())) return@launch
            val retried = runCatching { session.unserializeSRAM(expected) }.getOrDefault(false)
            if (retried && loaded(session.serializeSRAM())) {
                Log.w(TAG, "SRAM loaded on the second attempt")
                return@launch
            }
            sramProtected = true
            Log.e(TAG, "SRAM rejected by the core: ${expected.size} bytes")
            Toast.makeText(this@GameActivity, R.string.sram_rejected, Toast.LENGTH_LONG).show()
        }
    }

    /** Activity.getDisplay() exists only from API 30; on Android 10 use the default display. */
    @Suppress("DEPRECATION")
    private fun displayRefreshRate(): Float =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else windowManager.defaultDisplay)
            ?.refreshRate ?: 60f

    private fun glesVersion(console: Console): SessionConfig.GlesVersion {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val supports3 = am.deviceConfigurationInfo.reqGlEsVersion >= 0x30000
        return if (supports3 || console.needsGles3) SessionConfig.GlesVersion.GLES_3 else SessionConfig.GlesVersion.GLES_2
    }

    // ---------- Saves ----------

    private fun startSramAutosave() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (isActive) {
                    delay(SRAM_AUTOSAVE_MS)
                    if (isReady()) saveSramIfChanged()
                }
            }
        }
    }

    private suspend fun saveSramIfChanged() {
        if (sramProtected) return
        val data = session.serializeSRAM()
        if (data.isEmpty() || data.contentEquals(lastSram)) return
        withContext(Dispatchers.IO) { saves.writeSram(data) }
        lastSram = data
    }

    private suspend fun saveState(slot: Int) {
        val state = session.serializeState()
        val shot: Bitmap? = runCatching { session.takeScreenshot(480, 360) }.getOrNull()
        withContext(Dispatchers.IO) { saves.writeState(slot, state, shot) }
    }

    private suspend fun saveEverything() {
        runCatching { saveSramIfChanged() }.onFailure { Log.e(TAG, "SRAM not saved", it) }
        // With a protected SRAM, an automatic state would contain the empty memory: skip it.
        if (sramProtected) return
        runCatching { saveState(SaveManager.AUTO_SLOT) }.onFailure { Log.e(TAG, "Automatic state not saved", it) }
    }

    private fun saveToSlot(slot: Int) {
        lifecycleScope.launch {
            runCatching { saveState(slot) }
                .onSuccess { toast(getString(R.string.state_saved, slot)) }
                .onFailure { toast(getString(R.string.state_save_failed)) }
            slotVersion++
            closeMenu()
        }
    }

    private fun loadFromSlot(slot: Int) {
        lifecycleScope.launch {
            val data = withContext(Dispatchers.IO) { saves.readState(slot) }
            val ok = data != null && runCatching { session.unserializeState(data) }.getOrDefault(false)
            toast(getString(if (ok) R.string.state_loaded else R.string.state_load_failed, slot))
            closeMenu()
        }
    }

    private fun resetGame() {
        lifecycleScope.launch {
            session.reset()
            closeMenu()
        }
    }

    private fun exitGame() {
        if (exiting) return
        exiting = true
        lifecycleScope.launch {
            withContext(NonCancellable) {
                if (isReady()) withTimeoutOrNull(5_000) { saveEverything() }
            }
            finish()
        }
    }

    // ---------- Menu ----------

    /** Back gesture or gamepad menu button. */
    private fun toggleMenu() {
        when {
            editingSlot != null -> stopEditing()
            menuOpen -> closeMenu()
            else -> openMenu()
        }
    }

    private fun openMenu() {
        if (menuOpen || exiting) return
        menuOpen = true
        session.stop()
    }

    private fun closeMenu() {
        if (!menuOpen) return
        menuOpen = false
        session.start()
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    // ---------- Input ----------

    private fun buildTouchPads(console: Console) {
        padView = PadView(this, console, ::handlePadEvent)
        padView.placements = controls.placements()
        padView.onSelection = { id ->
            selectedGroup = id
            selectedScale = id?.let(padView::scaleOf) ?: 1f
        }
        padView.dials.forEach { pad ->
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    pad.events().collect { handlePadEvent(it) }
                }
            }
        }
    }

    // ---------- Touch control configurations ----------

    private fun controlSlots() = (0..ControlsStore.SLOTS).map { slot ->
        ControlSlot(slot, controls.name(slot), controls.exists(slot), active = slot == controls.active)
    }

    private fun useControls(slot: Int) {
        writeControls { controls.select(slot) }
        padView.placements = controls.placements()
    }

    /** An empty slot starts from the layout in use. */
    private fun editControls(slot: Int) {
        padView.placements = controls.placements(if (controls.exists(slot)) slot else controls.active)
        padView.editing = true
        editingSlot = slot
        updatePadVisibility()
    }

    private fun saveControls() {
        val slot = editingSlot ?: return
        if (writeControls { controls.save(slot, padView.placements) }) toast(getString(R.string.controls_saved))
        stopEditing()
    }

    /** Leaves the editor and shows the active configuration: whatever was not saved is lost. */
    private fun stopEditing() {
        padView.editing = false
        padView.placements = controls.placements()
        editingSlot = null
        updatePadVisibility()
    }

    private fun resizeSelected(scale: Float) {
        val id = selectedGroup ?: return
        padView.setScale(id, scale)
        selectedScale = padView.scaleOf(id)
    }

    /** False if the file could not be written, for example because the storage is full. */
    private fun writeControls(block: () -> Unit): Boolean {
        val ok = runCatching(block).onFailure { Log.e(TAG, "Controls not saved", it) }.isSuccess
        if (!ok) toast(getString(R.string.state_save_failed))
        controlsVersion++
        return ok
    }

    private fun handlePadEvent(event: Event) {
        when (event) {
            is Event.Button -> when {
                event.id == PadLayouts.ID_MENU -> if (event.action == KeyEvent.ACTION_UP) openMenu()
                else -> session.sendKeyEvent(event.action, event.id)
            }
            is Event.Direction -> {
                val source = when (event.id) {
                    PadLayouts.ID_LEFT_STICK -> LibretroDroidSession.MOTION_SOURCE_ANALOG_LEFT
                    PadLayouts.ID_C_BUTTONS -> LibretroDroidSession.MOTION_SOURCE_ANALOG_RIGHT
                    else -> LibretroDroidSession.MOTION_SOURCE_DPAD
                }
                session.sendMotionEvent(source, event.xAxis, event.yAxis)
            }
        }
    }

    /**
     * Forwards touches on the image to the core (DS/3DS bottom screen).
     * LibretroDroid expects coordinates normalized to [-1, 1] with Y pointing down
     * (see VideoLayout::getRelativePosition); a point outside the image means "finger lifted".
     */
    private fun attachTouchScreen(surface: SurfaceView) {
        surface.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    if (!menuOpen && view.width > 0 && view.height > 0) {
                        session.sendTouchEvent(2f * ev.x / view.width - 1f, 2f * ev.y / view.height - 1f)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> session.sendTouchEvent(-10f, -10f)
            }
            true
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = handleKey(keyCode, event) || super.onKeyDown(keyCode, event)

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = handleKey(keyCode, event) || super.onKeyUp(keyCode, event)

    private fun handleKey(keyCode: Int, event: KeyEvent): Boolean {
        val fromGamepad = event.isFromSource(InputDevice.SOURCE_GAMEPAD) || event.isFromSource(InputDevice.SOURCE_JOYSTICK)
        if (!fromGamepad) return false
        if (keyCode == KeyEvent.KEYCODE_BUTTON_MODE || keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) toggleMenu()
            return true
        }
        if (menuOpen) return false // let the gamepad navigate the menu
        session.sendKeyEvent(event.action, retroPadKey(keyCode))
        return true
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || menuOpen) return super.onGenericMotionEvent(event)
        session.sendMotionEvent(LibretroDroidSession.MOTION_SOURCE_DPAD, event.getAxisValue(MotionEvent.AXIS_HAT_X), event.getAxisValue(MotionEvent.AXIS_HAT_Y))
        session.sendMotionEvent(LibretroDroidSession.MOTION_SOURCE_ANALOG_LEFT, event.getAxisValue(MotionEvent.AXIS_X), event.getAxisValue(MotionEvent.AXIS_Y))
        session.sendMotionEvent(LibretroDroidSession.MOTION_SOURCE_ANALOG_RIGHT, event.getAxisValue(MotionEvent.AXIS_Z), event.getAxisValue(MotionEvent.AXIS_RZ))
        return true
    }

    private fun updatePadVisibility() {
        padView.visibility = if (hasGamepad && editingSlot == null) View.GONE else View.VISIBLE
    }

    /** Hides the touch controls while a physical gamepad is connected. */
    private fun watchGamepads() {
        val im = getSystemService(INPUT_SERVICE) as InputManager
        fun refresh() {
            hasGamepad = InputDevice.getDeviceIds().any { id ->
                val dev = InputDevice.getDevice(id) ?: return@any false
                !dev.isVirtual && (dev.sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD
            }
            updatePadVisibility()
        }
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) = refresh()
            override fun onInputDeviceRemoved(deviceId: Int) = refresh()
            override fun onInputDeviceChanged(deviceId: Int) = refresh()
        }
        im.registerInputDeviceListener(listener, null)
        lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
            override fun onDestroy(owner: androidx.lifecycle.LifecycleOwner) = im.unregisterInputDeviceListener(listener)
        })
        refresh()
    }

    private fun enterImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT

/** On Android gamepads A/B and X/Y are swapped compared to the RetroPad (A = bottom button). */
private fun retroPadKey(keyCode: Int) = when (keyCode) {
    KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_BUTTON_B
    KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BUTTON_A
    KeyEvent.KEYCODE_BUTTON_X -> KeyEvent.KEYCODE_BUTTON_Y
    KeyEvent.KEYCODE_BUTTON_Y -> KeyEvent.KEYCODE_BUTTON_X
    else -> keyCode
}
