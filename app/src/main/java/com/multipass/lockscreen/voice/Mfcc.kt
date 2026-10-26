package com.multipass.lockscreen.voice

import kotlin.math.max
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow

/**
 * Minimal, dependency-free MFCC front-end (offline, works on Tecno Spark 30C / Android Go).
 * Input: 16 kHz mono FloatArray PCM. Output: averaged MFCC feature vector.
 */
object Mfcc {

    const val NUM_CEPSTRAL = 8        // keep small for weak hardware
    const val NUM_FILTERS = 24
    const val FFT_SIZE = 512
    const val HOP = 256               // 16 ms at 16 kHz
    const val FRAME = 512

    fun melFilterbank(sampleRate: Int, fftSize: Int, numFilters: Int): Array<FloatArray> {
        val minHz = 50f
        val maxHz = sampleRate / 2f
        fun hz2mel(hz: Float) = 2590f * log10(1.0 + hz.toDouble() / 700.0).toFloat()
        fun mel2hz(mel: Float) = 700f * (10.0.pow((mel / 2590f).toDouble()) - 1.0).toFloat()
        val melMin = hz2mel(minHz); val melMax = hz2mel(maxHz)
        val points = IntArray(numFilters + 2) { i ->
            (mel2hz(melMin + (melMax - melMin) * i.toFloat() / (numFilters + 1)).toDouble() * fftSize / sampleRate).toInt()
        }
        return Array(numFilters) { m ->
            FloatArray(fftSize / 2 + 1).apply {
                val lo = points[m]; val c = points[m + 1]; val hi = points[m + 2]
                for (k in indices) {
                    val f = k * sampleRate / fftSize.toFloat()
                    this[k] = when {
                        f in lo.toFloat()..c.toFloat() && c > lo -> (f - lo) / (c - lo)
                        f in c.toFloat()..hi.toFloat() && hi > c -> (hi - f) / (hi - c)
                        else -> 0f
                    }
                }
            }
        }
    }

    /** In-place radix-2 Cooley-Tukey FFT on interleaved real/imag arrays. */
    fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j or bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * Math.PI / len
            val wr = Math.cos(ang).toFloat(); val wi = Math.sin(ang).toFloat()
            var start = 0
            while (start < n) {
                var cr = 1f; var ci = 0f
                for (k in 0 until len / 2) {
                    val a = start + k; val b = a + len / 2
                    val yr = re[b] * cr - im[b] * ci
                    val yi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - yr; im[b] = im[a] - yi
                    re[a] += yr; im[a] += yi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr; cr = ncr
                }
                start += len
            }
            len = len shl 1
        }
    }

    private fun dct(coeffs: FloatArray, numOut: Int): FloatArray {
        val out = FloatArray(numOut)
        val n = coeffs.size
        for (k in 0 until numOut) {
            var sum = 0.0
            for (m in 0 until n) sum += coeffs[m] * Math.cos(Math.PI * k * (2.0 * m + 1.0) / (2.0 * n))
            out[k] = sum.toFloat()
        }
        return out
    }

    /** Extract an averaged MFCC vector from a recorded word ("delta cepstrum lite"). */
    fun features(pcm: FloatArray, sampleRate: Int = 16000): FloatArray {
        if (pcm.isEmpty()) return FloatArray(NUM_CEPSTRAL)
        val fb = melFilterbank(sampleRate, FFT_SIZE, NUM_FILTERS)
        val hann = FloatArray(FRAME) { i ->
            (0.5f - 0.5f * Math.cos(2.0 * Math.PI * i / (FRAME - 1)).toFloat())
        }
        val frames = ArrayList<FloatArray>()
        var pos = 0
        while (pos + FRAME <= pcm.size) {
            val re = FloatArray(FFT_SIZE); val im = FloatArray(FFT_SIZE)
            for (i in 0 until FRAME) re[i] = pcm[pos + i] * hann[i]
            fft(re, im)
            val power = FloatArray(FFT_SIZE / 2 + 1) { k ->
                re[k] * re[k] + im[k] * im[k]
            }
            val energies = FloatArray(NUM_FILTERS) { m ->
                var e = 0f
                val row = fb[m]
                for (k in row.indices) e += row[k] * power[k]
                log10(max(e, 1e-10f))
            }
            frames.add(dct(energies, NUM_CEPSTRAL))
            pos += HOP
        }
        if (frames.isEmpty()) return FloatArray(NUM_CEPSTRAL)
        // Average over frames, then L2-normalize so loudness doesn't matter.
        val avg = FloatArray(NUM_CEPSTRAL) { c ->
            frames.sumOf { it[c].toDouble() }.toFloat() / frames.size
        }
        val norm = sqrtSumSq(avg)
        return if (norm > 1e-6f) FloatArray(NUM_CEPSTRAL) { avg[it] / norm } else avg
    }

    /** Cosine similarity in [-1, 1]; ~1.0 means same speaker + same word shape. */
    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val denom = (sqrtSumSq(a) * sqrtSumSq(b)).coerceAtLeast(1e-6f)
        var dot = 0f
        for (i in a.indices) dot += a[i] * b[i]
        return (dot / denom).coerceIn(-1f, 1f)
    }

    private fun sqrtSumSq(v: FloatArray): Float {
        var s = 0f; for (x in v) s += x * x; return Math.sqrt(s.toDouble()).toFloat()
    }
}
