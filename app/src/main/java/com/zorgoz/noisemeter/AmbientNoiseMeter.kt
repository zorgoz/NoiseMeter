package com.zorgoz.noisemeter

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

class AmbientNoiseMeter(
    private val onLevel: (Float) -> Unit,
    private val onError: (Int) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val runningAverage = RunningDbAverage()

    @Volatile
    private var running = false

    @Volatile
    private var recorder: AudioRecord? = null

    private var worker: Thread? = null

    fun start() {
        if (running) return

        runningAverage.clear()
        running = true
        worker = Thread(::captureLoop, "ambient-noise-meter").apply { start() }
    }

    fun stop() {
        if (!running && worker == null) return

        running = false
        runCatching { recorder?.stop() }
        worker?.join(STOP_TIMEOUT_MS)
        worker = null
    }

    private fun captureLoop() {
        try {
            val audioRecord = createRecorder() ?: run {
                notifyError(R.string.status_microphone_unavailable)
                return
            }
            recorder = audioRecord
            if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                notifyError(R.string.status_microphone_unavailable)
                return
            }

            val samples = ShortArray(bufferSizeFor(READ_DURATION_MS))
            audioRecord.startRecording()
            if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                notifyError(R.string.status_microphone_start_failed)
                return
            }

            while (running) {
                val count = audioRecord.read(samples, 0, samples.size)
                if (count > 0) {
                    val level = NoiseMath.measuredLevelDb(samples, count)
                    val averagedLevel = runningAverage.add(SystemClock.elapsedRealtime(), level)
                    mainHandler.post { if (running) onLevel(averagedLevel) }
                } else if (count < 0) {
                    notifyError(R.string.status_microphone_read_error)
                    return
                }
            }
        } catch (_: SecurityException) {
            notifyError(R.string.status_audio_permission_missing)
        } catch (_: IllegalStateException) {
            notifyError(R.string.status_microphone_busy)
        } finally {
            runCatching { recorder?.release() }
            recorder = null
            running = false
            runningAverage.clear()
        }
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(): AudioRecord? {
        val minimumBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minimumBuffer <= 0) return null

        return AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minimumBuffer.coerceAtLeast(bufferSizeFor(READ_DURATION_MS))
        )
    }

    private fun bufferSizeFor(durationMs: Int): Int =
        (SAMPLE_RATE * durationMs / 1000).coerceAtLeast(1)

    private fun notifyError(messageRes: Int) {
        mainHandler.post { onError(messageRes) }
    }

    private companion object {
        const val SAMPLE_RATE = 44_100
        const val READ_DURATION_MS = 100
        const val STOP_TIMEOUT_MS = 1_000L
    }
}
