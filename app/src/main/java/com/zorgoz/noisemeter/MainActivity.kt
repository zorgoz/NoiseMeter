package com.zorgoz.noisemeter

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import android.view.WindowManager

class MainActivity : Activity() {
    private lateinit var preferences: NoisePreferences
    private lateinit var gauge: DbGaugeView
    private lateinit var levelText: TextView
    private lateinit var statusText: TextView
    private lateinit var customZones: CheckBox
    private lateinit var keepScreenOn: CheckBox
    private lateinit var editLevelsButton: Button
    private lateinit var calibrationButton: Button

    private var rawMeasuredDb: Float? = null
    private var calibrationMeasuredText: TextView? = null
    private var permissionDenied = false
    private var started = false

    private val noiseMeter = AmbientNoiseMeter(
        onLevel = ::onMeasuredLevel,
        onError = ::onMeasurementError
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        preferences = NoisePreferences(this)
        gauge = findViewById(R.id.dbGauge)
        levelText = findViewById(R.id.levelText)
        statusText = findViewById(R.id.statusText)
        customZones = findViewById(R.id.customZones)
        keepScreenOn = findViewById(R.id.keepScreenOn)
        editLevelsButton = findViewById(R.id.editLevels)
        calibrationButton = findViewById(R.id.calibrate)

        calibrationButton.setOnClickListener { showCalibrationDialog() }
        editLevelsButton.setOnClickListener { showThresholdDialog() }
        customZones.setOnCheckedChangeListener { _, enabled ->
            preferences.useCustomThresholds = enabled
            updateThresholdControls()
            applyThresholds()
        }
        keepScreenOn.setOnCheckedChangeListener { _, enabled ->
            preferences.keepScreenOn = enabled
            if (started) updateKeepScreenOn()
        }

        renderPreferences()
    }

    override fun onStart() {
        super.onStart()
        started = true
        updateKeepScreenOn()
        if (hasMicrophonePermission()) {
            permissionDenied = false
            startMeasurement()
        } else if (!permissionDenied) {
            requestMicrophonePermission()
        } else {
            showPermissionDenied()
        }
    }

    override fun onStop() {
        started = false
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        noiseMeter.stop()
        super.onStop()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != RECORD_AUDIO_REQUEST) return

        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            permissionDenied = false
            startMeasurement()
        } else {
            permissionDenied = true
            showPermissionDenied()
        }
    }

    private fun startMeasurement() {
        rawMeasuredDb = null
        statusText.text = getString(R.string.status_listening)
        noiseMeter.start()
    }

    private fun onMeasuredLevel(measuredDb: Float) {
        rawMeasuredDb = measuredDb
        val calibratedDb = NoiseMath.applyCorrection(measuredDb, preferences.correctionDb)
        levelText.text = getString(R.string.db_value, calibratedDb)
        gauge.levelDb = calibratedDb
        calibrationMeasuredText?.text =
            getString(R.string.calibration_measured, measuredDb)
        statusText.text = getString(R.string.status_listening)
    }

    private fun onMeasurementError(messageRes: Int) {
        rawMeasuredDb = null
        statusText.text = getString(messageRes)
        levelText.text = getString(R.string.no_db_value)
    }

    private fun hasMicrophonePermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestMicrophonePermission() {
        statusText.text = getString(R.string.status_permission_required)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO),
                RECORD_AUDIO_REQUEST
            )
        }
    }

    private fun showPermissionDenied() {
        noiseMeter.stop()
        rawMeasuredDb = null
        levelText.text = getString(R.string.no_db_value)
        statusText.text = getString(R.string.status_permission_denied)
    }

    private fun showCalibrationDialog() {
        val measured = rawMeasuredDb
        if (measured == null) {
            Toast.makeText(this, R.string.calibration_unavailable, Toast.LENGTH_SHORT).show()
            return
        }

        val view = layoutInflater.inflate(R.layout.dialog_calibration, null)
        val measuredText: TextView = view.findViewById(R.id.calibrationMeasured)
        val referenceInput: EditText = view.findViewById(R.id.calibrationReference)
        measuredText.text = getString(
            R.string.calibration_measured,
            measured
        )
        calibrationMeasuredText = measuredText

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.calibration_title)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .setNeutralButton(R.string.reset) { _, _ ->
                preferences.correctionDb = 0f
                Toast.makeText(this, R.string.calibration_reset, Toast.LENGTH_SHORT).show()
            }
            .create()
        dialog.setOnDismissListener { calibrationMeasuredText = null }
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val referenceDb = referenceInput.text.toString().toFloatOrNull()
                if (referenceDb == null ||
                    referenceDb !in Thresholds.MINIMUM_DB..Thresholds.MAXIMUM_DB
                ) {
                    referenceInput.error = getString(
                        R.string.reference_range,
                        Thresholds.MINIMUM_DB.toInt(),
                        Thresholds.MAXIMUM_DB.toInt()
                    )
                    return@setOnClickListener
                }

                rawMeasuredDb?.let { currentRaw ->
                    preferences.correctionDb = NoiseMath.correctionFor(referenceDb, currentRaw)
                }
                Toast.makeText(this, R.string.calibration_saved, Toast.LENGTH_SHORT).show()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showThresholdDialog() {
        val saved = preferences.thresholds()
        val view = layoutInflater.inflate(R.layout.dialog_thresholds, null)
        val minimumInput: EditText = view.findViewById(R.id.gaugeMinimum)
        val orangeInput: EditText = view.findViewById(R.id.orangeBoundary)
        val redInput: EditText = view.findViewById(R.id.redBoundary)
        val maximumInput: EditText = view.findViewById(R.id.gaugeMaximum)
        minimumInput.setText(formatBoundary(saved.minimumDb))
        orangeInput.setText(formatBoundary(saved.orangeDb))
        redInput.setText(formatBoundary(saved.redDb))
        maximumInput.setText(formatBoundary(saved.maximumDb))

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.thresholds_title)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val thresholds = Thresholds(
                    minimumInput.text.toString().toFloatOrNull() ?: Float.NaN,
                    orangeInput.text.toString().toFloatOrNull() ?: Float.NaN,
                    redInput.text.toString().toFloatOrNull() ?: Float.NaN,
                    maximumInput.text.toString().toFloatOrNull() ?: Float.NaN
                )
                if (!thresholds.isValid) {
                    Toast.makeText(
                        this,
                        R.string.thresholds_invalid,
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }

                saveCustomZones(thresholds)
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun saveCustomZones(thresholds: Thresholds) {
        if (!preferences.saveThresholds(thresholds)) {
            Toast.makeText(this, R.string.thresholds_invalid, Toast.LENGTH_SHORT).show()
            return
        }
        applyThresholds()
        Toast.makeText(this, R.string.thresholds_saved, Toast.LENGTH_SHORT).show()
    }

    private fun renderPreferences() {
        customZones.isChecked = preferences.useCustomThresholds
        keepScreenOn.isChecked = preferences.keepScreenOn
        updateThresholdControls()
        applyThresholds()
    }

    private fun updateKeepScreenOn() {
        if (keepScreenOn.isChecked) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun updateThresholdControls() {
        editLevelsButton.isEnabled = customZones.isChecked
    }

    private fun applyThresholds() {
        gauge.setThresholds(
            if (customZones.isChecked) preferences.thresholds() else Thresholds.DEFAULT
        )
    }

    private fun formatBoundary(value: Float): String =
        if (value % 1f == 0f) value.toInt().toString() else value.toString()

    private companion object {
        const val RECORD_AUDIO_REQUEST = 1001
    }
}
