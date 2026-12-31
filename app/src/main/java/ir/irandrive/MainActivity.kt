package ir.irandrive

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private val input = Input()
    private val car = Car()
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private lateinit var gl: GLSurfaceView
    private lateinit var renderer: GameRenderer
    private lateinit var hud: TextView
    private lateinit var subHud: TextView

    private val tick = object : Runnable {
        override fun run() {
            val gear = car.gearLabel()
            hud.text = "${car.speedKmh()} کیلومتر/ساعت  |  دنده $gear"
            val spec = VehicleCatalog.byId(renderer.requestedVehicleId)
            val assetNote = if (renderer.loadedVehicleStatus == AssetStatus.READY) "GLB آماده" else "مدل GLB موجود نیست"
            subHud.text = "${spec.name} ($assetNote)  •  ${renderer.requestedBiome.displayFa}  •  ${renderer.currentFps} FPS"
            ui.postDelayed(this, 100)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = getSharedPreferences(GraphicsSettingsStore.PREFS_NAME, Context.MODE_PRIVATE)

        renderer = GameRenderer(this, car, input)
        restorePreferences()

        gl = GLSurfaceView(this).apply {
            setEGLContextClientVersion(3)
            setRenderer(renderer)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }

        val root = FrameLayout(this)
        root.addView(gl)

        // Center Speed & Telemetry HUD
        val hudBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(12, 8, 12, 4)
        }
        hud = TextView(this).apply {
            textSize = 22f
            setTextColor(Color.WHITE)
            setShadowLayer(4f, 0f, 0f, Color.BLACK)
        }
        subHud = TextView(this).apply {
            textSize = 12f
            setTextColor(Color.rgb(230, 236, 244))
            setShadowLayer(3f, 0f, 0f, Color.BLACK)
        }
        hudBox.addView(hud)
        hudBox.addView(subHud)
        root.addView(
            hudBox,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
                .apply { topMargin = dp(44) }
        )

        // Top compact scrollable toolbar
        val barScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }

        fun barBtn(initial: String, onClick: (Button) -> Unit): Button {
            val b = Button(this).apply {
                text = initial
                textSize = 11f
                isAllCaps = false
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setBackgroundColor(Color.argb(165, 24, 28, 36))
                setTextColor(Color.WHITE)
                setOnClickListener { onClick(this) }
            }
            topBar.addView(b, LinearLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(36)).apply {
                marginEnd = dp(6)
            })
            return b
        }

        barBtn(if (car.preset == Preset.ARCADE) "آرکید" else "شبیه‌ساز") { b ->
            car.preset = if (car.preset == Preset.ARCADE) Preset.SIMULATION else Preset.ARCADE
            b.text = if (car.preset == Preset.ARCADE) "آرکید" else "شبیه‌ساز"
        }
        barBtn("دوربین: ${renderer.camera.mode.displayFa}") { b ->
            renderer.camera.mode = renderer.camera.mode.next()
            prefs.edit().putString(GraphicsSettingsStore.KEY_CAMERA, renderer.camera.mode.name).apply()
            b.text = "دوربین: ${renderer.camera.mode.displayFa}"
        }
        barBtn("محیط: ${renderer.requestedBiome.displayFa}") { b ->
            renderer.requestedBiome = renderer.requestedBiome.next()
            prefs.edit().putString(GraphicsSettingsStore.KEY_BIOME, renderer.requestedBiome.name).apply()
            b.text = "محیط: ${renderer.requestedBiome.displayFa}"
        }
        barBtn("زمان: ${renderer.timeOfDay.displayFa}") { b ->
            renderer.timeOfDay = renderer.timeOfDay.next()
            prefs.edit().putString(GraphicsSettingsStore.KEY_TIME, renderer.timeOfDay.name).apply()
            b.text = "زمان: ${renderer.timeOfDay.displayFa}"
        }
        barBtn("هوا: ${renderer.weather.displayFa}") { b ->
            renderer.weather = renderer.weather.next()
            prefs.edit().putString(GraphicsSettingsStore.KEY_WEATHER, renderer.weather.name).apply()
            b.text = "هوا: ${renderer.weather.displayFa}"
        }
        barBtn("گرافیک: ${renderer.quality.displayFa}") { b ->
            renderer.quality = renderer.quality.next()
            prefs.edit().putString(GraphicsSettingsStore.KEY_QUALITY, renderer.quality.name).apply()
            b.text = "گرافیک: ${renderer.quality.displayFa}"
        }
        barBtn(if (renderer.manualHeadlights) "چراغ: روشن" else "چراغ: خودکار") { b ->
            renderer.manualHeadlights = !renderer.manualHeadlights
            b.text = if (renderer.manualHeadlights) "چراغ: روشن" else "چراغ: خودکار"
        }
        barBtn("گاراژ (۵۱)") { _ -> showGarageDialog() }

        barScroll.addView(topBar)
        root.addView(barScroll, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // Touch driving controls (preserved from Phase 1)
        fun driveButton(label: String, g: Int, mx: Int, my: Int, set: (Boolean) -> Unit) {
            val b = Button(this).apply {
                text = label
                textSize = 14f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.argb(150, 30, 34, 42))
            }
            b.setOnTouchListener { v: View, e: MotionEvent ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { set(true); v.alpha = 0.72f }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { set(false); v.alpha = 1.0f }
                }
                true
            }
            root.addView(
                b,
                FrameLayout.LayoutParams(dp(92), dp(68), g).apply {
                    setMargins(dp(mx), dp(my), dp(mx), dp(my))
                }
            )
        }

        val bl = Gravity.BOTTOM or Gravity.LEFT
        val br = Gravity.BOTTOM or Gravity.RIGHT
        driveButton("◀", bl, 16, 16) { input.left = it }
        driveButton("▶", bl, 118, 16) { input.right = it }
        driveButton("گاز", br, 16, 16) { input.gas = it }
        driveButton("ترمز / عقب", br, 118, 16) { input.brake = it }
        driveButton("دستی", br, 16, 94) { input.hand = it }

        setContentView(root)
    }

    private fun showGarageDialog() {
        val list = VehicleCatalog.allVehicles
        val labels = list.map { v ->
            val exists = GltfLoader.assetExists(this, v.assetPath)
            val status = if (exists) "GLB موجود" else "نیازمند GLB"
            "${v.name} — ${v.category.displayFa} ($status) | ${v.maxSpeedKmh} km/h"
        }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("گاراژ و شخصی‌سازی (${list.size} خودرو)")
            .setItems(labels) { _, which ->
                val chosen = list[which]
                renderer.requestedVehicleId = chosen.id
                prefs.edit().putString(GraphicsSettingsStore.KEY_VEHICLE, chosen.id).apply()
                showPaintDialog(chosen)
            }
            .setNegativeButton("بستن", null)
            .show()
    }

    private fun showPaintDialog(spec: VehicleSpec) {
        val paints = VehicleCatalog.paintPalette.map { it.nameFa }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("رنگ بدنه — ${spec.name}")
            .setItems(paints) { _, idx ->
                renderer.customization = renderer.customization.copy(paintIndex = idx)
                prefs.edit().putInt(GraphicsSettingsStore.KEY_PAINT, idx).apply()
            }
            .setPositiveButton("اسپویلر / رینگ") { _, _ -> showTuningDialog(spec) }
            .setNegativeButton("تایید", null)
            .show()
    }

    private fun showTuningDialog(spec: VehicleSpec) {
        val options = arrayOf(
            "اسپویلر: ${if (renderer.customization.spoilerEnabled) "دارد" else "ندارد"}",
            "کیت بدنه: ${if (renderer.customization.bodyKitEnabled) "دارد" else "ندارد"}",
            "رینگ: ${VehicleCatalog.rimStylesFa[renderer.customization.rimIndex % VehicleCatalog.rimStylesFa.size]}"
        )
        AlertDialog.Builder(this)
            .setTitle("تیونینگ ظاهری — ${spec.name}")
            .setItems(options) { _, which ->
                val c = renderer.customization
                val updated = when (which) {
                    0 -> c.copy(spoilerEnabled = !c.spoilerEnabled)
                    1 -> c.copy(bodyKitEnabled = !c.bodyKitEnabled)
                    else -> c.copy(rimIndex = (c.rimIndex + 1) % VehicleCatalog.rimStylesFa.size)
                }
                renderer.customization = updated
                prefs.edit()
                    .putBoolean(GraphicsSettingsStore.KEY_SPOILER, updated.spoilerEnabled)
                    .putBoolean(GraphicsSettingsStore.KEY_BODYKIT, updated.bodyKitEnabled)
                    .putInt(GraphicsSettingsStore.KEY_RIM, updated.rimIndex)
                    .apply()
            }
            .setPositiveButton("بستن", null)
            .show()
    }

    private fun restorePreferences() {
        val qName = prefs.getString(GraphicsSettingsStore.KEY_QUALITY, GraphicsQuality.MEDIUM.name)
        renderer.quality = runCatching { GraphicsQuality.valueOf(qName ?: "MEDIUM") }.getOrDefault(GraphicsQuality.MEDIUM)
        val bName = prefs.getString(GraphicsSettingsStore.KEY_BIOME, Biome.TEHRAN.name)
        renderer.requestedBiome = runCatching { Biome.valueOf(bName ?: "TEHRAN") }.getOrDefault(Biome.TEHRAN)
        val tName = prefs.getString(GraphicsSettingsStore.KEY_TIME, TimeOfDay.SUNSET.name)
        renderer.timeOfDay = runCatching { TimeOfDay.valueOf(tName ?: "SUNSET") }.getOrDefault(TimeOfDay.SUNSET)
        val wName = prefs.getString(GraphicsSettingsStore.KEY_WEATHER, WeatherType.CLEAR.name)
        renderer.weather = runCatching { WeatherType.valueOf(wName ?: "CLEAR") }.getOrDefault(WeatherType.CLEAR)
        val cName = prefs.getString(GraphicsSettingsStore.KEY_CAMERA, CameraMode.CHASE_CLOSE.name)
        renderer.camera.mode = runCatching { CameraMode.valueOf(cName ?: "CHASE_CLOSE") }.getOrDefault(CameraMode.CHASE_CLOSE)
        renderer.requestedVehicleId = prefs.getString(GraphicsSettingsStore.KEY_VEHICLE, VehicleCatalog.allVehicles.first().id)
            ?: VehicleCatalog.allVehicles.first().id
        renderer.customization = VehicleCustomization(
            paintIndex = prefs.getInt(GraphicsSettingsStore.KEY_PAINT, 0),
            rimIndex = prefs.getInt(GraphicsSettingsStore.KEY_RIM, 0),
            spoilerEnabled = prefs.getBoolean(GraphicsSettingsStore.KEY_SPOILER, false),
            bodyKitEnabled = prefs.getBoolean(GraphicsSettingsStore.KEY_BODYKIT, false)
        )
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onResume() {
        super.onResume()
        gl.onResume()
        ui.post(tick)
    }

    override fun onPause() {
        super.onPause()
        gl.onPause()
        ui.removeCallbacks(tick)
        input.left = false; input.right = false; input.gas = false; input.brake = false; input.hand = false
    }

    override fun onDestroy() {
        super.onDestroy()
        renderer.release()
    }
}
