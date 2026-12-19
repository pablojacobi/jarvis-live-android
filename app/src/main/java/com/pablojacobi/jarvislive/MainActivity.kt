package com.pablojacobi.jarvislive

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var statusView: TextView
    private lateinit var countView: TextView
    private lateinit var thresholdView: TextView
    private lateinit var startButton: Button
    private lateinit var batteryView: TextView

    private val detectionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                WakeWordService.ACTION_DETECTED -> {
                    val count = intent.getIntExtra(
                        WakeWordService.EXTRA_COUNT,
                        Settings.count(this@MainActivity),
                    )
                    val score = intent.getFloatExtra(WakeWordService.EXTRA_SCORE, 0f)
                    countView.text = getString(R.string.count_label, count)
                    statusView.text = getString(R.string.last_detection, score)
                }
                WakeWordService.ACTION_STATE -> refresh()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        requestNotificationPermissionIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(WakeWordService.ACTION_DETECTED).apply {
            addAction(WakeWordService.ACTION_STATE)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(detectionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(detectionReceiver, filter)
        }
        refresh()
    }

    override fun onPause() {
        runCatching { unregisterReceiver(detectionReceiver) }
        super.onPause()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) refresh()
    }

    private fun buildUi(): ScrollView {
        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            setBackgroundColor(Color.WHITE)
        }

        root.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 26f
            setTextColor(Color.BLACK)
        })
        root.addView(TextView(this).apply {
            text = getString(R.string.subtitle)
            textSize = 15f
            setTextColor(Color.DKGRAY)
        })

        statusView = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.BLACK)
            setPadding(0, pad, 0, 0)
        }
        root.addView(statusView)

        countView = TextView(this).apply {
            textSize = 44f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#1A73E8"))
        }
        root.addView(countView)

        startButton = Button(this).apply {
            text = getString(R.string.start)
            setOnClickListener { toggleListening() }
        }
        root.addView(startButton)

        val resetButton = Button(this).apply {
            text = getString(R.string.reset_counter)
            setOnClickListener {
                Settings.resetCount(this@MainActivity)
                refresh()
            }
        }
        root.addView(resetButton)

        thresholdView = TextView(this).apply {
            textSize = 16f
            setPadding(0, pad, 0, 0)
        }
        root.addView(thresholdView)

        val seek = SeekBar(this).apply {
            max = (999 - 500)
            progress = ((Settings.threshold(this@MainActivity) * 1000).toInt() - 500)
                .coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val value = (progress + 500) / 1000f
                    Settings.setThreshold(this@MainActivity, value)
                    thresholdView.text = getString(R.string.threshold_label, value)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        root.addView(seek)

        batteryView = TextView(this).apply {
            textSize = 14f
            setPadding(0, pad / 2, 0, 0)
        }
        root.addView(batteryView)

        root.addView(Button(this).apply {
            text = getString(R.string.battery_button)
            setOnClickListener { requestBatteryExemption() }
        })

        root.addView(TextView(this).apply {
            text = getString(R.string.howto)
            textSize = 13f
            setTextColor(Color.DKGRAY)
            setPadding(0, pad, 0, 0)
        })

        return ScrollView(this).apply { addView(root) }
    }

    private fun toggleListening() {
        if (WakeWordService.isRunning) {
            WakeWordService.stop(this)
            statusView.text = getString(R.string.stopped)
            startButton.text = getString(R.string.start)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }
        requestNotificationPermissionIfNeeded()
        WakeWordService.start(this)
        statusView.text = getString(R.string.starting)
        startButton.text = getString(R.string.stop)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
    }

    private fun requestBatteryExemption() {
        val power = getSystemService(POWER_SERVICE) as PowerManager
        if (power.isIgnoringBatteryOptimizations(packageName)) {
            batteryView.text = getString(R.string.battery_ok)
            return
        }
        runCatching {
            startActivity(
                Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:$packageName")),
            )
        }.onFailure {
            startActivity(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        }
    }

    private fun refresh() {
        countView.text = getString(R.string.count_label, Settings.count(this))
        thresholdView.text = getString(
            R.string.threshold_label,
            Settings.threshold(this),
        )
        statusView.text = when {
            WakeWordService.isRunning -> getString(R.string.listening)
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                getString(R.string.need_mic)
            else -> getString(R.string.stopped)
        }
        startButton.text = if (WakeWordService.isRunning) {
            getString(R.string.stop)
        } else {
            getString(R.string.start)
        }
        val power = getSystemService(POWER_SERVICE) as PowerManager
        batteryView.text = if (power.isIgnoringBatteryOptimizations(packageName)) {
            getString(R.string.battery_ok)
        } else {
            getString(R.string.battery_pending)
        }
    }

    private fun getString(id: Int, value: Float): String =
        getString(id, String.format(Locale.US, "%.3f", value))

    companion object {
        private const val REQUEST_MIC = 100
        private const val REQUEST_NOTIFICATIONS = 101
    }
}
