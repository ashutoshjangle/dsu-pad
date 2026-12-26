package com.dsupad

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import com.dsupad.dsu.Battery
import com.dsupad.dsu.DsuDialect
import com.dsupad.dsu.DsuProtocol
import com.dsupad.dsu.DsuServer
import com.dsupad.dsu.PadIdentity
import com.dsupad.input.HapticStrength
import com.dsupad.input.Haptics
import com.dsupad.input.MotionSource
import com.dsupad.input.PadState
import com.dsupad.skin.SkinBackground
import com.dsupad.skin.SkinStore
import com.dsupad.ui.PadView
import com.dsupad.ui.SkinPicker
import java.io.IOException

/** The pad, with the server's address in the middle. The server runs while this screen is showing. */
class MainActivity : Activity() {
    private val state = PadState()
    private lateinit var motion: MotionSource
    private lateinit var haptics: Haptics
    private lateinit var settings: Settings
    private lateinit var skins: SkinStore
    private lateinit var content: FrameLayout
    private lateinit var pad: PadView
    private lateinit var address: TextView
    private lateinit var status: TextView
    private lateinit var resetGyro: Button
    private lateinit var openSkins: Button
    private lateinit var openSettings: Button
    private lateinit var wifiLock: WifiManager.WifiLock

    private var session: PadSession? = null
    private var error: String? = null
    @Volatile private var battery = Battery.UNKNOWN

    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() {
            showStatus()
            handler.postDelayed(this, 1000)
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) = readRotation()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        motion = MotionSource(this)
        settings = Settings.load(this)
        skins = SkinStore(this)
        haptics = Haptics(this).apply { strength = settings.haptics }
        val mode = if (Build.VERSION.SDK_INT >= 29) WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        else @Suppress("DEPRECATION") WifiManager.WIFI_MODE_FULL_HIGH_PERF
        wifiLock = applicationContext.getSystemService(WifiManager::class.java).createWifiLock(mode, "dsu-pad")
        wifiLock.setReferenceCounted(false)
        content = createContent()
        setContentView(content)
        wear(skins.get(settings.skin))
    }

    override fun onStart() {
        super.onStart()
        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, handler)
        readRotation()
        wifiLock.acquire()
        startSession()
        handler.post(refresh)
    }

    override fun onStop() {
        handler.removeCallbacks(refresh)
        stopSession()
        wifiLock.release()
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        super.onStop()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars() else pad.release()
    }

    private fun startSession() {
        val useMotion = settings.motion && motion.available
        motion.dialect = settings.dialect
        resetGyro.visibility = if (useMotion) View.VISIBLE else View.GONE
        readBattery()
        try {
            val identity = PadIdentity(settings.slot, Settings.mac(this), useMotion)
            session = PadSession(DsuServer(settings.port, identity, settings.dialect, { battery }), state, motion.takeIf { useMotion })
            error = null
        } catch (e: IOException) {
            error = e.message ?: e.javaClass.simpleName
        }
    }

    private fun stopSession() {
        session?.close()
        session = null
    }

    private fun showStatus() {
        readBattery()
        val clients = session?.clientCount ?: 0
        val ip = localAddress()
        val slot = settings.slot
        address.show(if (error == null && ip != null) getString(R.string.address, ip, settings.port) else "")
        val message = when {
            error != null -> getString(R.string.status_error, settings.port, error)
            ip == null -> getString(R.string.no_network)
            clients == 0 -> getString(R.string.status_waiting, slot)
            else -> resources.getQuantityString(R.plurals.status_connected, clients, slot, clients)
        }
        status.show(message)
        // While someone plays, turning the phone must steer the game and not flip the screen.
        val orientation = if (clients > 0) ActivityInfo.SCREEN_ORIENTATION_LOCKED
        else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (requestedOrientation != orientation) requestedOrientation = orientation
    }

    /** Sets the text only when it changes, so screen readers are not told every second. */
    private fun TextView.show(new: String) {
        if (text.toString() != new) text = new
        visibility = if (new.isEmpty()) View.GONE else View.VISIBLE
    }

    @Suppress("DEPRECATION")
    private fun readRotation() {
        motion.rotation = windowManager.defaultDisplay.rotation
    }

    private fun readBattery() {
        val now = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = now.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = now.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        battery = Battery.of(level * 100 / scale, now.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
    }

    private fun createContent(): FrameLayout {
        pad = PadView(this, state, haptics, skins.get(settings.skin).skin)
        address = TextView(this).apply {
            textSize = 18f
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextIsSelectable(false)
        }
        status = TextView(this).apply {
            textSize = 13f
            gravity = Gravity.CENTER
        }
        resetGyro = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            setText(R.string.reset_gyro)
            isAllCaps = false
            setOnClickListener {
                haptics.press()
                motion.reset()
            }
        }
        openSkins = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            setText(R.string.skins)
            isAllCaps = false
            setOnClickListener { showSkins() }
        }
        openSettings = Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            setText(R.string.settings)
            isAllCaps = false
            setOnClickListener { showSettings() }
        }
        val center = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(address, WRAP_CONTENT, WRAP_CONTENT)
            addView(status, WRAP_CONTENT, WRAP_CONTENT)
            addView(resetGyro, WRAP_CONTENT, WRAP_CONTENT)
            addView(openSkins, WRAP_CONTENT, WRAP_CONTENT)
            addView(openSettings, WRAP_CONTENT, WRAP_CONTENT)
        }
        pad.onLayout = { layout ->
            val width = layout.centerWidth.toInt()
            if (center.layoutParams.width != width) center.post {
                center.layoutParams = center.layoutParams.apply { this.width = width }
            }
        }
        return FrameLayout(this).apply {
            isMotionEventSplittingEnabled = true
            addView(pad, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(center, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        }
    }

    /** Puts a skin on the screen and remembers it. The connection to the game is not touched. */
    private fun wear(entry: SkinStore.Entry) {
        val skin = entry.skin
        content.background = SkinBackground(skin)
        pad.setSkin(skin)
        for (view in listOf(address, resetGyro, openSkins, openSettings)) view.setTextColor(skin.text)
        status.setTextColor(skin.text and 0xFFFFFF or (0xBF shl 24))
        if (entry.id != settings.skin) settings = settings.copy(skin = entry.id).also { it.save(this) }
    }

    private fun showSkins(): Unit = SkinPicker.show(
        this, skins.all(), skins.get(settings.skin).id,
        choose = ::wear,
        remove = { entry ->
            skins.remove(entry)
            if (entry.id == settings.skin) wear(skins.get(null))
            showSkins()
        },
        addFile = {
            // Phones do not know the .skin file type, so every file can be picked and is checked when it is read.
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            try {
                startActivityForResult(pick, PICK_SKIN)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, R.string.skin_no_picker, Toast.LENGTH_LONG).show()
            }
        },
    )

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        val uri = data?.data
        if (request != PICK_SKIN || result != RESULT_OK || uri == null) return
        val problem = try {
            wear(skins.add(uri))
            return
        } catch (e: IOException) {
            e.message
        } catch (e: IllegalArgumentException) {
            e.message
        } catch (e: SecurityException) {
            e.message
        }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.skin_failed)
            .setMessage(getString(R.string.skin_failed_why, problem))
            .setPositiveButton(R.string.close, null)
            .show()
    }

    private fun showSettings() {
        val port = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(settings.port.toString())
        }
        val slot = Spinner(this).apply {
            adapter = ArrayAdapter(
                context, android.R.layout.simple_spinner_dropdown_item,
                (0 until DsuProtocol.SLOTS).map { getString(R.string.slot_name, it) },
            )
            setSelection(settings.slot)
        }
        val useMotion = Switch(this).apply {
            setText(if (motion.available) R.string.motion else R.string.motion_missing)
            isChecked = settings.motion && motion.available
            isEnabled = motion.available
        }
        val dialect = Spinner(this).apply {
            adapter = ArrayAdapter(
                context, android.R.layout.simple_spinner_dropdown_item,
                DsuDialect.entries.map {
                    getString(if (it == DsuDialect.NATIVE) R.string.dialect_native else R.string.dialect_standard)
                },
            )
            setSelection(settings.dialect.ordinal)
        }
        val strength = Spinner(this).apply {
            adapter = ArrayAdapter(
                context, android.R.layout.simple_spinner_dropdown_item, resources.getStringArray(R.array.haptic_strengths),
            )
            setSelection(settings.haptics.ordinal)
        }
        val gap = (12 * resources.displayMetrics.density).toInt()
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(2 * gap, gap, 2 * gap, 0)
            fun add(view: View) = addView(view, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = gap })
            addView(TextView(context).apply { setText(R.string.port); labelFor = View.generateViewId().also { port.id = it } })
            add(port)
            addView(TextView(context).apply { setText(R.string.slot); labelFor = View.generateViewId().also { slot.id = it } })
            add(slot)
            add(useMotion)
            addView(TextView(context).apply { setText(R.string.dialect); labelFor = View.generateViewId().also { dialect.id = it } })
            add(dialect)
            if (haptics.available) {
                addView(TextView(context).apply { setText(R.string.haptics); labelFor = View.generateViewId().also { strength.id = it } })
                add(strength)
            }
        }
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle(R.string.settings)
            .setView(ScrollView(this).apply { addView(form) })
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.save, null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val number = port.text.toString().toIntOrNull()
            if (number == null || number !in Settings.PORTS) {
                port.error = getString(R.string.port_invalid)
                return@setOnClickListener
            }
            settings = settings.copy(
                port = number, slot = slot.selectedItemPosition,
                motion = if (motion.available) useMotion.isChecked else settings.motion,
                dialect = DsuDialect.entries[dialect.selectedItemPosition],
                haptics = HapticStrength.entries[strength.selectedItemPosition],
            ).also { it.save(this) }
            haptics.strength = settings.haptics
            stopSession()
            startSession()
            showStatus()
            dialog.dismiss()
        }
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.apply {
                hide(WindowInsets.Type.systemBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
    }

    private companion object {
        const val PICK_SKIN = 1
    }
}
