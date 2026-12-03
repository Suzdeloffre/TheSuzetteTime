package com.example.thesuzettetime.radio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.math.tanh

/**
 * Port of the server's `vintage_filter` (serveur/suzette/voice.py): 4th order Butterworth band-pass 300-4500 Hz
 * applied forward and backward (zero phase, like scipy sosfiltfilt), peak normalisation, soft tanh compression,
 * light filtered hiss, final normalisation to 0.9. The hiss uses a fixed seed but not numpy's generator, so it is
 * the same kind of noise at the same level, not the same samples.
 */
object RadioFilter {
    private const val ORDER = 4
    private const val LOW_HZ = 300.0
    private const val HIGH_HZ = 4500.0

    /** One biquad (a0 = 1) in transposed direct form II. */
    class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double)

    private class Cplx(val re: Double, val im: Double) {
        operator fun plus(o: Cplx) = Cplx(re + o.re, im + o.im)
        operator fun minus(o: Cplx) = Cplx(re - o.re, im - o.im)
        operator fun times(o: Cplx) = Cplx(re * o.re - im * o.im, re * o.im + im * o.re)
        operator fun times(k: Double) = Cplx(re * k, im * k)
        operator fun div(o: Cplx): Cplx { val d = o.re * o.re + o.im * o.im; return Cplx((re * o.re + im * o.im) / d, (im * o.re - re * o.im) / d) }
        fun sqrt(): Cplx {
            val m = sqrt(re * re + im * im)
            val r = sqrt((m + re) / 2)
            val i = sqrt(max(0.0, (m - re) / 2))
            return Cplx(r, if (im < 0) -i else i)
        }
    }

    /** scipy.signal.butter(4, [low, high], "bandpass", fs=rate, output="sos"): 8 poles, so 4 biquads. */
    fun bandpass(rate: Int): List<Biquad> {
        val nyq = rate / 2.0
        val high = min(HIGH_HZ, nyq * 0.95)
        // Pre-warp (scipy works with fs = 2 internally).
        val w1 = 4 * tan(PI * (LOW_HZ / nyq) / 2)
        val w2 = 4 * tan(PI * (high / nyq) / 2)
        val bw = w2 - w1
        val wo = sqrt(w1 * w2)
        // Analog low-pass prototype poles, then low-pass to band-pass.
        val poles = ArrayList<Cplx>()
        for (k in 0 until ORDER) {
            val a = PI * (2 * k + ORDER + 1) / (2.0 * ORDER)
            val p = Cplx(cos(a), sin(a)) * (bw / 2)
            val root = (p * p - Cplx(wo * wo, 0.0)).sqrt()
            poles += p + root
            poles += p - root
        }
        // Bilinear transform (fs2 = 4); the ORDER zeros at the origin map to +1, the missing ones to -1.
        val fs2 = Cplx(4.0, 0.0)
        val zPoles = poles.map { (fs2 + it) / (fs2 - it) }
        val gain = bw.pow(ORDER)
        var num = Cplx(1.0, 0.0)
        var den = Cplx(1.0, 0.0)
        repeat(ORDER) { num = num * fs2 } // the ORDER analog zeros at the origin: fs2 - 0
        for (p in poles) den = den * (fs2 - p)
        val k = gain * (num / den).re
        // Pair conjugate poles (imaginary part > 0 and its mirror) into biquads, each with zeros at +1 and -1.
        val upper = zPoles.filter { it.im > 0 }
        require(upper.size == ORDER) { "unexpected pole layout" }
        val perSection = k.pow(1.0 / ORDER)
        return upper.map { p ->
            val a1 = -2 * p.re
            val a2 = p.re * p.re + p.im * p.im
            Biquad(perSection, 0.0, -perSection, a1, a2)
        }
    }

    private fun sosfilt(sos: List<Biquad>, x: DoubleArray, initial: Boolean): DoubleArray {
        var cur = x
        for (s in sos) {
            val g = (s.b0 + s.b1 + s.b2) / (1 + s.a1 + s.a2)
            // Steady state for a constant input equal to the first sample (scipy sosfilt_zi scaled by x[0]).
            var z1 = if (initial) (g - s.b0) * cur[0] else 0.0
            var z2 = if (initial) (s.b2 - s.a2 * g) * cur[0] else 0.0
            val out = DoubleArray(cur.size)
            for (i in cur.indices) {
                val xi = cur[i]
                val y = s.b0 * xi + z1
                z1 = s.b1 * xi - s.a1 * y + z2
                z2 = s.b2 * xi - s.a2 * y
                out[i] = y
            }
            cur = out
        }
        return cur
    }

    /** Zero-phase filtering with scipy's odd padding (3 * (2 * sections + 1) samples) and steady-state start. */
    fun sosfiltfilt(sos: List<Biquad>, x: DoubleArray): DoubleArray {
        if (x.isEmpty()) return x
        val pad = min(3 * (2 * sos.size + 1), x.size - 1)
        val n = x.size
        val ext = DoubleArray(n + 2 * pad)
        for (i in 0 until pad) {
            ext[i] = 2 * x[0] - x[pad - i]
            ext[n + pad + i] = 2 * x[n - 1] - x[n - 2 - i]
        }
        x.copyInto(ext, pad)
        val forward = sosfilt(sos, ext, initial = true)
        val rev = sosfilt(sos, forward.reversedArray(), initial = true).reversedArray()
        return rev.copyOfRange(pad, pad + n)
    }

    fun vintage(audio: FloatArray, rate: Int, noiseDb: Double = -42.0, seed: Long = 1950): FloatArray {
        if (audio.isEmpty()) return audio
        val sos = bandpass(rate)
        var x = sosfiltfilt(sos, DoubleArray(audio.size) { audio[it].toDouble() })
        val peak = x.maxOf { abs(it) }.let { if (it == 0.0) 1.0 else it }
        val ratio = tanh(2.2)
        x = DoubleArray(x.size) { tanh(2.2 * x[it] / peak) / ratio }
        val rng = java.util.Random(seed)
        val hiss = sosfiltfilt(sos, DoubleArray(x.size) { rng.nextGaussian() })
        val mean = hiss.average()
        val std = sqrt(hiss.sumOf { (it - mean) * (it - mean) } / hiss.size).let { if (it == 0.0) 1.0 else it }
        val level = 10.0.pow(noiseDb / 20) / std * 0.5
        for (i in x.indices) x[i] += hiss[i] * level
        val top = x.maxOf { abs(it) }.let { if (it == 0.0) 1.0 else it }
        return FloatArray(x.size) { (0.9 * x[it] / top).toFloat() }
    }
}
