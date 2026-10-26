package com.multipass.lockscreen.voice

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Records a single spoken word as 16 kHz mono PCM entirely offline.
 * Uses AudioRecord (not SpeechRecognizer) so no Google services / network needed —
 * ideal for the Tecno Spark 30C (HiOS, Android Go class hardware).
 */
class WordRecorder {

    @Volatile private var recording = false
    private var audioRecord: AudioRecord? = null

    val isRecording: Boolean get() = recording

    /**
     * Records for [durationMs], returns normalized Float PCM.
     * Throws IllegalStateException if mic permission missing or busy.
     */
    suspend fun recordWord(durationMs: Long = 2500L): FloatArray = withContext(Dispatchers.IO) {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        val recorder = try {
            @Suppress("MissingPermission") // permission checked by caller via ActivityResult
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2
            )
        } catch (e: SecurityException) {
            throw IllegalStateException("RECORD_AUDIO permission required", e)
        }
        check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone unavailable" }
        audioRecord = recorder
        recording = true

        val totalSamples = (sampleRate * durationMs / 1000).toInt()
        val shorts = ShortArray(totalSamples)
        try {
            recorder.startRecording()
            var read = 0
            val chunk = 512
            while (read < totalSamples && recording) {
                val n = recorder.read(shorts, read, chunk.coerceAtMost(totalSamples - read))
                if (n > 0) read += n else if (n < 0) break
            }
            // Trim leading silence so enrollment and unlock recordings align.
            val pcm = FloatArray(read) { shorts[it] / 32768f }
            trimSilence(pcm)
        } finally {
            recording = false
            runCatching { recorder.stop() }
            runCatching { recorder.release() }
            audioRecord = null
        }
    }

    fun cancel() { recording = false }

    /** Simple energy-based endpointing: find first/last frame above threshold. */
    private fun trimSilence(pcm: FloatArray): FloatArray {
        if (pcm.size < Mfcc.FRAME) return pcm
        val rmsWindow = 256
        var peak = 0f
        for (i in 0 until pcm.size - rmsWindow step rmsWindow) {
            var s = 0f
            for (j in 0 until rmsWindow) s += abs(pcm[i + j])
            peak = maxOf(peak, s / rmsWindow)
        }
        val thresh = peak * 0.12f
        if (thresh <= 0f) return pcm
        var start = 0
        outer@ for (i in 0 until pcm.size - rmsWindow step rmsWindow) {
            var s = 0f
            for (j in 0 until rmsWindow) s += abs(pcm[i + j])
            if (s / rmsWindow >= thresh) { start = i; break@outer }
        }
        var end = pcm.size
        outer2@ for (i in (pcm.size - rmsWindow) downTo start step rmsWindow) {
            var s = 0f
            for (j in 0 until rmsWindow) s += abs(pcm[i + j])
            if (s / rmsWindow >= thresh) { end = i + rmsWindow; break@outer2 }
        }
        return pcm.copyOfRange(start, end.coerceAtLeast(start + Mfcc.FRAME))
    }

    companion object {
        /** Small helper used by UI to animate a countdown while recording. */
        suspend inline fun countdown(seconds: Int, onTick: (Int) -> Unit) {
            for (s in seconds downTo 1) { onTick(s); delay(1000) }
        }
    }
}
