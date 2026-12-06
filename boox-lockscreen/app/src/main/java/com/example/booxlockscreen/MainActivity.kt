package com.example.booxlockscreen

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.InputType
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.booxlockscreen.data.NetworkLocationClient
import com.example.booxlockscreen.data.ReaderSource
import com.example.booxlockscreen.data.RegionPreset
import com.example.booxlockscreen.data.RegionPresets
import com.example.booxlockscreen.data.WeatherCache
import com.example.booxlockscreen.refresh.DashboardGenerator
import com.example.booxlockscreen.refresh.RenderWorker
import com.example.booxlockscreen.refresh.Trigger
import com.example.booxlockscreen.render.CardText
import com.example.booxlockscreen.render.ScreensaverFile
import com.example.booxlockscreen.screensaver.BooxScreensaver
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val prefs by lazy {
        applicationContext.getSharedPreferences(DashboardGenerator.SETTINGS_PREFS, Context.MODE_PRIVATE)
    }
    private val previewGeneration = AtomicLong(0L)
    private val localRenderExecutor = Executors.newSingleThreadExecutor()

    private lateinit var storageBannerView: TextView
    private lateinit var grantStorageButton: Button
    private lateinit var regionSpinner: Spinner
    private lateinit var detectLocationButton: Button
    private lateinit var latitudeInput: EditText
    private lateinit var longitudeInput: EditText
    private lateinit var refreshButton: Button
    private lateinit var registerButton: Button
    private lateinit var readerSourceGroup: RadioGroup
    private lateinit var neoReaderRadio: RadioButton
    private lateinit var koreaderRadio: RadioButton
    private lateinit var autoRadio: RadioButton
    private lateinit var blackModeSwitch: Switch
    private lateinit var booxClockSpaceSwitch: Switch
    private lateinit var periodicSwitch: Switch
    private lateinit var statusView: TextView
    private lateinit var previewView: ImageView

    private var restoringRegion = false
    private var lastSyncedRegionPosition = -1

    private val regionSelectedListener = object : AdapterView.OnItemSelectedListener {
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
            if (restoringRegion || position == lastSyncedRegionPosition) return
            lastSyncedRegionPosition = position
            val preset = RegionPresets.all.getOrNull(position) ?: return
            selectRegionPreset(preset)
        }

        override fun onNothingSelected(parent: AdapterView<*>?) = Unit
    }

    private val readerSourceListener = RadioGroup.OnCheckedChangeListener { _, checkedId ->
        val source = when (checkedId) {
            koreaderRadio.id -> ReaderSource.KOREADER
            autoRadio.id -> ReaderSource.AUTO
            else -> ReaderSource.NEOREADER
        }
        prefs.edit().putString(DashboardGenerator.KEY_READER_SOURCE, source.prefValue).apply()
        if (hasStorageAccess()) {
            rerenderLocal()
        }
    }

    private val blackModeListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
        prefs.edit().putBoolean(DashboardGenerator.KEY_BLACK_MODE, isChecked).apply()
        if (hasStorageAccess()) {
            rerenderLocal()
        }
    }

    private val booxClockSpaceListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
        prefs.edit().putBoolean(DashboardGenerator.KEY_BOOX_CLOCK_SPACE, isChecked).apply()
        if (hasStorageAccess()) {
            rerenderLocal()
        }
    }

    private val periodicListener = CompoundButton.OnCheckedChangeListener { _, isChecked ->
        prefs.edit().putBoolean(KEY_PERIODIC_ENABLED, isChecked).apply()
        val workManager = WorkManager.getInstance(applicationContext)
        if (isChecked) {
            val request = PeriodicWorkRequestBuilder<RenderWorker>(6, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            workManager.enqueueUniquePeriodicWork(
                DashboardGenerator.UNIQUE_PERIODIC,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        } else {
            workManager.cancelUniqueWork(DashboardGenerator.UNIQUE_PERIODIC)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = dp(32)
        val gap = dp(12)
        val sectionGap = dp(16)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(pad, pad, pad, pad)
        }

        val titleView = TextView(this).apply {
            text = getString(R.string.app_title)
            textSize = 24f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.BLACK)
        }
        root.addView(titleView, fullWidthParams())

        storageBannerView = TextView(this).apply {
            text = getString(R.string.storage_banner)
            textSize = 15f
            setTextColor(Color.BLACK)
        }
        root.addView(storageBannerView, fullWidthParams(topMargin = sectionGap))

        grantStorageButton = actionButton(R.string.grant_storage_access) {
            openStorageAccessSettings()
        }
        root.addView(grantStorageButton, fullWidthParams(topMargin = dp(8)))

        val regionLabel = TextView(this).apply {
            text = getString(R.string.region_label)
            textSize = 16f
            setTextColor(Color.BLACK)
        }
        root.addView(regionLabel, fullWidthParams(topMargin = sectionGap))

        val regionItems = RegionPresets.all.map { it.label } + getString(R.string.region_custom)
        regionSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, regionItems)
        }
        root.addView(regionSpinner, fullWidthParams(topMargin = dp(4)))

        detectLocationButton = actionButton(R.string.detect_location_button) {
            detectLocation()
        }
        root.addView(detectLocationButton, fullWidthParams(topMargin = dp(8)))

        latitudeInput = coordinateInput(
            hintRes = R.string.latitude_hint,
            initial = prefs.getString(DashboardGenerator.KEY_LATITUDE, DEFAULT_LATITUDE) ?: DEFAULT_LATITUDE,
        )
        root.addView(latitudeInput, fullWidthParams(topMargin = dp(8)))

        longitudeInput = coordinateInput(
            hintRes = R.string.longitude_hint,
            initial = prefs.getString(DashboardGenerator.KEY_LONGITUDE, DEFAULT_LONGITUDE) ?: DEFAULT_LONGITUDE,
        )
        root.addView(longitudeInput, fullWidthParams(topMargin = dp(8)))

        val saveLocationButton = actionButton(R.string.save_location) {
            saveLocation()
        }
        root.addView(saveLocationButton, fullWidthParams(topMargin = dp(8)))

        syncRegionSpinner(savedLatitude(), savedLongitude())
        regionSpinner.onItemSelectedListener = regionSelectedListener

        refreshButton = actionButton(R.string.refresh_now) {
            refreshNow()
        }
        root.addView(refreshButton, fullWidthParams(topMargin = sectionGap))

        registerButton = actionButton(R.string.set_boox_screensaver) {
            registerScreensaver()
        }
        root.addView(registerButton, fullWidthParams(topMargin = gap))

        val readerSourceLabel = TextView(this).apply {
            text = getString(R.string.reader_source_label)
            textSize = 16f
            setTextColor(Color.BLACK)
        }
        root.addView(readerSourceLabel, fullWidthParams(topMargin = sectionGap))

        neoReaderRadio = readerRadioButton(R.string.reader_neoreader)
        koreaderRadio = readerRadioButton(R.string.reader_koreader)
        autoRadio = readerRadioButton(R.string.reader_auto)
        readerSourceGroup = RadioGroup(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(neoReaderRadio, radioButtonParams())
            addView(koreaderRadio, radioButtonParams())
            addView(autoRadio, radioButtonParams())
        }
        root.addView(readerSourceGroup, fullWidthParams(topMargin = dp(4)))

        blackModeSwitch = Switch(this).apply {
            text = getString(R.string.black_mode_label)
            textSize = 16f
            setTextColor(Color.BLACK)
        }
        root.addView(blackModeSwitch, fullWidthParams(topMargin = sectionGap))

        booxClockSpaceSwitch = Switch(this).apply {
            text = getString(R.string.boox_clock_space_switch)
            textSize = 16f
            setTextColor(Color.BLACK)
        }
        root.addView(booxClockSpaceSwitch, fullWidthParams(topMargin = sectionGap))

        periodicSwitch = Switch(this).apply {
            text = getString(R.string.periodic_refresh_label)
            textSize = 16f
            setTextColor(Color.BLACK)
        }
        root.addView(periodicSwitch, fullWidthParams(topMargin = sectionGap))

        statusView = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.BLACK)
        }
        root.addView(statusView, fullWidthParams(topMargin = sectionGap))

        previewView = ImageView(this).apply {
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = getString(R.string.preview_description)
            visibility = View.GONE
        }
        root.addView(previewView, fullWidthParams(topMargin = sectionGap))

        val scrollView = ScrollView(this).apply {
            setBackgroundColor(Color.WHITE)
            isFillViewport = true
            addView(
                root,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        setContentView(scrollView)
    }

    override fun onResume() {
        super.onResume()
        val storageVisibility = if (hasStorageAccess()) View.GONE else View.VISIBLE
        storageBannerView.visibility = storageVisibility
        grantStorageButton.visibility = storageVisibility

        syncRegionSpinner(savedLatitude(), savedLongitude())

        readerSourceGroup.setOnCheckedChangeListener(null)
        val source = ReaderSource.fromPref(prefs.getString(DashboardGenerator.KEY_READER_SOURCE, null))
        readerSourceGroup.check(
            when (source) {
                ReaderSource.NEOREADER -> neoReaderRadio.id
                ReaderSource.KOREADER -> koreaderRadio.id
                ReaderSource.AUTO -> autoRadio.id
            },
        )
        readerSourceGroup.setOnCheckedChangeListener(readerSourceListener)

        blackModeSwitch.setOnCheckedChangeListener(null)
        blackModeSwitch.isChecked = prefs.getBoolean(DashboardGenerator.KEY_BLACK_MODE, false)
        blackModeSwitch.setOnCheckedChangeListener(blackModeListener)

        booxClockSpaceSwitch.setOnCheckedChangeListener(null)
        booxClockSpaceSwitch.isChecked = prefs.getBoolean(DashboardGenerator.KEY_BOOX_CLOCK_SPACE, true)
        booxClockSpaceSwitch.setOnCheckedChangeListener(booxClockSpaceListener)

        periodicSwitch.setOnCheckedChangeListener(null)
        periodicSwitch.isChecked = prefs.getBoolean(KEY_PERIODIC_ENABLED, false)
        periodicSwitch.setOnCheckedChangeListener(periodicListener)

        statusView.text = prefs.getString(KEY_LAST_STATUS, "")
        loadPreviewAsync()
    }

    override fun onDestroy() {
        localRenderExecutor.shutdown()
        super.onDestroy()
    }

    private fun hasStorageAccess(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    private fun openStorageAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:$packageName"),
            )
            startActivity(intent)
        }
    }

    private fun savedLatitude(): Double =
        prefs.getString(DashboardGenerator.KEY_LATITUDE, DEFAULT_LATITUDE)
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() }
            ?: DEFAULT_LATITUDE.toDouble()

    private fun savedLongitude(): Double =
        prefs.getString(DashboardGenerator.KEY_LONGITUDE, DEFAULT_LONGITUDE)
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() }
            ?: DEFAULT_LONGITUDE.toDouble()

    private fun syncRegionSpinner(latitude: Double, longitude: Double) {
        val matched = RegionPresets.findMatching(latitude, longitude)
        val targetPosition = matched?.let { RegionPresets.all.indexOf(it) } ?: RegionPresets.all.size
        restoringRegion = true
        lastSyncedRegionPosition = targetPosition
        regionSpinner.setSelection(targetPosition, false)
        restoringRegion = false
    }

    private fun selectRegionPreset(preset: RegionPreset) {
        latitudeInput.setText(preset.latitude.toString())
        longitudeInput.setText(preset.longitude.toString())
        prefs.edit()
            .putString(DashboardGenerator.KEY_LATITUDE, preset.latitude.toString())
            .putString(DashboardGenerator.KEY_LONGITUDE, preset.longitude.toString())
            .putString(DashboardGenerator.KEY_LOCATION_LABEL, preset.label)
            .apply()
        WeatherCache(applicationContext).clear()
        if (hasStorageAccess()) {
            renderInBackground(fetchWeather = true)
        }
    }

    private fun detectLocation() {
        detectLocationButton.isEnabled = false
        val appContext = applicationContext
        thread(name = "boox-lock-detect") {
            try {
                val detected = try {
                    NetworkLocationClient().detect()
                } catch (e: IOException) {
                    Log.w(DashboardGenerator.TAG, "network location detection failed", e)
                    onUiAlive {
                        showToast(getString(R.string.detect_location_failed))
                    }
                    return@thread
                }
                prefs.edit()
                    .putString(DashboardGenerator.KEY_LATITUDE, detected.latitude.toString())
                    .putString(DashboardGenerator.KEY_LONGITUDE, detected.longitude.toString())
                    .putString(DashboardGenerator.KEY_LOCATION_LABEL, detected.label)
                    .apply()
                WeatherCache(appContext).clear()
                onUiAlive {
                    latitudeInput.setText(detected.latitude.toString())
                    longitudeInput.setText(detected.longitude.toString())
                    syncRegionSpinner(detected.latitude, detected.longitude)
                    showToast(getString(R.string.location_detected, detected.label))
                }
                if (hasStorageAccess()) {
                    val generation = previewGeneration.incrementAndGet()
                    try {
                        val result = DashboardGenerator(appContext).generate(Trigger.MANUAL, fetchWeather = true)
                        val status = CardText.statusText(result.renderedAt, result.weatherSource, result.bookTitle)
                        prefs.edit().putString(KEY_LAST_STATUS, status).apply()
                        val preview = decodePreview(result.file)
                        onUiAlive {
                            if (previewGeneration.get() == generation) {
                                statusView.text = status
                                applyPreview(preview)
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(DashboardGenerator.TAG, "refresh after detect failed", e)
                        onUiAlive {
                            showToast(getString(R.string.refresh_failed))
                        }
                    }
                }
            } finally {
                onUiAlive {
                    detectLocationButton.isEnabled = true
                }
            }
        }
    }

    private fun saveLocation() {
        val latitude = latitudeInput.text.toString().trim().toDoubleOrNull()
            ?.takeIf { it.isFinite() && it in -90.0..90.0 }
        val longitude = longitudeInput.text.toString().trim().toDoubleOrNull()
            ?.takeIf { it.isFinite() && it in -180.0..180.0 }
        if (latitude == null || longitude == null) {
            showToast(getString(R.string.invalid_coordinates))
            return
        }
        val matchedLabel = RegionPresets.findMatching(latitude, longitude)?.label.orEmpty()
        prefs.edit()
            .putString(DashboardGenerator.KEY_LATITUDE, latitude.toString())
            .putString(DashboardGenerator.KEY_LONGITUDE, longitude.toString())
            .putString(DashboardGenerator.KEY_LOCATION_LABEL, matchedLabel)
            .apply()
        WeatherCache(applicationContext).clear()
        syncRegionSpinner(latitude, longitude)
        showToast(getString(R.string.location_saved))
    }

    private fun rerenderLocal() {
        renderInBackground(fetchWeather = false)
    }

    private fun renderInBackground(fetchWeather: Boolean) {
        val appContext = applicationContext
        val generation = previewGeneration.incrementAndGet()
        localRenderExecutor.execute {
            try {
                val result = DashboardGenerator(appContext).generate(Trigger.MANUAL, fetchWeather = fetchWeather)
                val status = CardText.statusText(result.renderedAt, result.weatherSource, result.bookTitle)
                prefs.edit().putString(KEY_LAST_STATUS, status).apply()
                val preview = decodePreview(result.file)
                onUiAlive {
                    if (previewGeneration.get() == generation) {
                        statusView.text = status
                        applyPreview(preview)
                    }
                }
            } catch (e: Exception) {
                Log.w(DashboardGenerator.TAG, "background render failed", e)
                onUiAlive {
                    showToast(getString(R.string.refresh_failed))
                }
            }
        }
    }

    private fun refreshNow() {
        if (!hasStorageAccess()) {
            showToast(getString(R.string.grant_storage_first))
            return
        }
        refreshButton.isEnabled = false
        val appContext = applicationContext
        val generation = previewGeneration.incrementAndGet()
        thread(name = "boox-lock-manual") {
            try {
                val result = DashboardGenerator(appContext).generate(Trigger.MANUAL, fetchWeather = true)
                val status = CardText.statusText(result.renderedAt, result.weatherSource, result.bookTitle)
                prefs.edit().putString(KEY_LAST_STATUS, status).apply()
                val preview = decodePreview(result.file)
                onUiAlive {
                    statusView.text = status
                    if (previewGeneration.get() == generation) {
                        applyPreview(preview)
                    }
                }
            } catch (e: Exception) {
                Log.w(DashboardGenerator.TAG, "manual refresh failed", e)
                onUiAlive {
                    showToast(getString(R.string.refresh_failed))
                }
            } finally {
                onUiAlive {
                    refreshButton.isEnabled = true
                }
            }
        }
    }

    private fun registerScreensaver() {
        if (!hasStorageAccess()) {
            showToast(getString(R.string.grant_storage_first))
            return
        }
        registerButton.isEnabled = false
        val appContext = applicationContext
        val refusedMessage = appContext.getString(R.string.screensaver_refused)
        val registeredMessage = appContext.getString(R.string.screensaver_registered)
        thread(name = "boox-lock-register") {
            try {
                val target = ScreensaverFile.target()
                var renderedStatus: String? = null
                var preview: Bitmap? = null
                var generation: Long? = null
                if (!target.exists()) {
                    generation = previewGeneration.incrementAndGet()
                    val result = DashboardGenerator(appContext).generate(Trigger.MANUAL, fetchWeather = true)
                    renderedStatus = CardText.statusText(result.renderedAt, result.weatherSource, result.bookTitle)
                    prefs.edit().putString(KEY_LAST_STATUS, renderedStatus).apply()
                    preview = decodePreview(result.file)
                }
                val registered = BooxScreensaver.register(appContext, target)
                if (!registered) {
                    prefs.edit().putString(KEY_LAST_STATUS, refusedMessage).apply()
                }
                onUiAlive {
                    if (preview != null && generation != null && previewGeneration.get() == generation) {
                        applyPreview(preview)
                    }
                    if (registered) {
                        if (renderedStatus != null) {
                            statusView.text = renderedStatus
                        }
                        showToast(registeredMessage)
                    } else {
                        statusView.text = refusedMessage
                        showToast(refusedMessage)
                    }
                }
            } catch (e: Exception) {
                Log.w(DashboardGenerator.TAG, "screensaver registration failed", e)
                onUiAlive {
                    showToast(getString(R.string.refresh_failed))
                }
            } finally {
                onUiAlive {
                    registerButton.isEnabled = true
                }
            }
        }
    }

    private fun loadPreviewAsync() {
        val generation = previewGeneration.incrementAndGet()
        if (!hasStorageAccess()) {
            applyPreview(null)
            return
        }
        thread(name = "boox-lock-preview") {
            val preview = decodePreview(ScreensaverFile.target())
            onUiAlive {
                if (previewGeneration.get() == generation) {
                    applyPreview(preview)
                }
            }
        }
    }

    private fun decodePreview(file: File): Bitmap? {
        if (!file.isFile) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = 2
        }
        return BitmapFactory.decodeFile(file.absolutePath, options)
    }

    private fun applyPreview(bitmap: Bitmap?) {
        if (bitmap != null) {
            previewView.setImageBitmap(bitmap)
            previewView.visibility = View.VISIBLE
        } else {
            previewView.setImageDrawable(null)
            previewView.visibility = View.GONE
        }
    }

    private fun coordinateInput(hintRes: Int, initial: String): EditText = EditText(this).apply {
        hint = getString(hintRes)
        setText(initial)
        setTextColor(Color.BLACK)
        setHintTextColor(HINT_GRAY)
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        isSingleLine = true
    }

    private fun actionButton(labelRes: Int, onClick: () -> Unit): Button = Button(this).apply {
        text = getString(labelRes)
        isAllCaps = false
        setTextColor(Color.BLACK)
        setOnClickListener { onClick() }
    }

    private fun readerRadioButton(labelRes: Int): RadioButton = RadioButton(this).apply {
        id = View.generateViewId()
        text = getString(labelRes)
        textSize = 15f
        setTextColor(Color.BLACK)
    }

    private fun radioButtonParams(): RadioGroup.LayoutParams =
        RadioGroup.LayoutParams(
            0,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            1f,
        )

    private fun fullWidthParams(topMargin: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            this.topMargin = topMargin
        }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private inline fun onUiAlive(crossinline block: () -> Unit) {
        runOnUiThread {
            if (!isDestroyed && !isFinishing) {
                block()
            }
        }
    }

    companion object {
        private const val KEY_PERIODIC_ENABLED = "periodic_enabled"
        private const val KEY_LAST_STATUS = "last_status"
        private const val DEFAULT_LATITUDE = "22.4445"
        private const val DEFAULT_LONGITUDE = "114.0222"
        private const val HINT_GRAY = 0xFF555555.toInt()
    }
}
