package com.nuvio.app.features.dub

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Small audio tools for AI Dub: resampling, time-stretching, loudness. */
internal object DubDsp {

    /** Band-limited resampling (windowed sinc from a table), good enough for speech models and mixing. */
    fun resample(input: FloatArray, fromRate: Int, toRate: Int): FloatArray {
        if (fromRate == toRate || input.isEmpty()) return input.copyOf()
        val ratio = toRate.toDouble() / fromRate
        val outLength = (input.size * ratio).roundToInt().coerceAtLeast(1)
        val out = FloatArray(outLength)
        // Below the lower Nyquist frequency, with a little room.
        val cutoff = min(1.0, ratio) * 0.95
        val reach = (8 / cutoff).toInt() + 1
        val steps = 256
        val table = FloatArray(reach * steps + 2) { index ->
            val d = index.toDouble() / steps
            val x = d * cutoff
            val sinc = if (x < 1e-9) 1.0 else sin(PI * x) / (PI * x)
            val window = if (d >= reach) 0.0 else 0.5 + 0.5 * cos(PI * d / reach)
            (sinc * window).toFloat()
        }
        for (i in 0 until outLength) {
            val center = i / ratio
            val first = floor(center).toInt() - reach + 1
            var sum = 0f
            var weight = 0f
            for (j in first until first + reach * 2) {
                if (j < 0 || j >= input.size) continue
                val position = abs(center - j) * steps
                val index = position.toInt()
                if (index >= table.size - 1) continue
                val f = (position - index).toFloat()
                val w = table[index] + (table[index + 1] - table[index]) * f
                sum += input[j] * w
                weight += w
            }
            out[i] = if (weight > 1e-6f) sum / weight else 0f
        }
        return out
    }

    /**
     * Changes the length of speech without changing its pitch (WSOLA): [factor] above 1 makes it
     * shorter (faster), below 1 longer.
     */
    fun timeStretch(input: FloatArray, sampleRate: Int, factor: Float): FloatArray {
        if (abs(factor - 1f) < 0.02f || input.size < sampleRate / 10) return input
        val frame = (sampleRate * 0.030).toInt() // 30 ms windows
        val hopOut = frame / 2
        val hopIn = (hopOut * factor).roundToInt().coerceAtLeast(1)
        val search = (sampleRate * 0.012).toInt()
        val window = FloatArray(frame) { (0.5 - 0.5 * cos(2 * PI * it / (frame - 1))).toFloat() }
        val outLength = (input.size / factor).roundToInt() + frame
        val out = FloatArray(outLength)
        val norm = FloatArray(outLength)
        var inPos = 0
        var outPos = 0
        var previous = 0
        while (inPos + frame + search < input.size && outPos + frame < outLength) {
            // Find the shift that best continues the previous frame's waveform.
            var best = 0
            if (outPos > 0) {
                var bestScore = Double.NEGATIVE_INFINITY
                val natural = previous + hopOut
                for (shift in -search..search) {
                    val start = inPos + shift
                    if (start < 0 || start + frame >= input.size || natural + frame >= input.size) continue
                    var score = 0.0
                    var k = 0
                    while (k < hopOut) {
                        score += input[start + k] * input[natural + k]
                        k += 4
                    }
                    if (score > bestScore) { bestScore = score; best = shift }
                }
            }
            val start = (inPos + best).coerceIn(0, input.size - frame)
            for (k in 0 until frame) {
                out[outPos + k] += input[start + k] * window[k]
                norm[outPos + k] += window[k]
            }
            previous = start
            inPos += hopIn
            outPos += hopOut
        }
        val length = min(outPos + frame, outLength)
        val result = FloatArray(length)
        for (i in 0 until length) result[i] = if (norm[i] > 1e-3f) out[i] / norm[i] else out[i]
        return result
    }

    fun rms(samples: FloatArray, from: Int = 0, to: Int = samples.size): Float {
        if (to <= from) return 0f
        var sum = 0.0
        for (i in from until to) sum += samples[i] * samples[i]
        return sqrt(sum / (to - from)).toFloat()
    }

    /** Loudness of the voice itself: the louder half of 20 ms frames, so pauses don't count. */
    fun speechLevel(samples: FloatArray, sampleRate: Int): Float {
        val frame = max(1, sampleRate / 50)
        val levels = ArrayList<Float>()
        var i = 0
        while (i + frame <= samples.size) {
            levels += rms(samples, i, i + frame)
            i += frame
        }
        if (levels.isEmpty()) return rms(samples)
        levels.sortDescending()
        val top = levels.subList(0, max(1, levels.size / 2))
        return top.average().toFloat()
    }

    /** Removes leading and trailing near-silence (generated speech often has some). */
    fun trimSilence(samples: FloatArray, sampleRate: Int, threshold: Float = 0.01f): FloatArray {
        val frame = max(1, sampleRate / 100)
        var start = 0
        while (start + frame < samples.size && rms(samples, start, start + frame) < threshold) start += frame
        var end = samples.size
        while (end - frame > start && rms(samples, end - frame, end) < threshold) end -= frame
        val pad = sampleRate / 50
        return samples.copyOfRange(max(0, start - pad), min(samples.size, end + pad))
    }

    fun cosine(a: FloatArray, b: FloatArray): Float {
        var dot = 0.0; var na = 0.0; var nb = 0.0
        for (i in a.indices) { dot += a[i] * b[i]; na += a[i] * a[i]; nb += b[i] * b[i] }
        return if (na <= 0 || nb <= 0) 0f else (dot / (sqrt(na) * sqrt(nb))).toFloat()
    }
}

/** A second-order filter section (RBJ cookbook), for the mixer's voice band. */
internal class DubBiquad {
    private var b0 = 1f; private var b1 = 0f; private var b2 = 0f; private var a1 = 0f; private var a2 = 0f
    private var z1 = 0f; private var z2 = 0f

    fun highPass(sampleRate: Int, hz: Double, q: Double = 0.707) = design(sampleRate, hz, q, true)
    fun lowPass(sampleRate: Int, hz: Double, q: Double = 0.707) = design(sampleRate, hz, q, false)

    private fun design(sampleRate: Int, hz: Double, q: Double, high: Boolean): DubBiquad {
        val w = 2 * PI * hz / sampleRate
        val alpha = sin(w) / (2 * q)
        val c = cos(w)
        val a0 = 1 + alpha
        if (high) {
            b0 = ((1 + c) / 2 / a0).toFloat(); b1 = (-(1 + c) / a0).toFloat(); b2 = b0
        } else {
            b0 = ((1 - c) / 2 / a0).toFloat(); b1 = ((1 - c) / a0).toFloat(); b2 = b0
        }
        a1 = (-2 * c / a0).toFloat()
        a2 = ((1 - alpha) / a0).toFloat()
        z1 = 0f; z2 = 0f
        return this
    }

    fun reset() { z1 = 0f; z2 = 0f }

    fun process(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }
}
