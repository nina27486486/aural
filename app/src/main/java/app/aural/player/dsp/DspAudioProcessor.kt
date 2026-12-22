package app.aural.player.dsp

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import app.aural.player.data.DspSettings
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh

class DspAudioProcessor : BaseAudioProcessor() {
    @Volatile
    var settings: DspSettings = DspSettings()

    private var sampleRate = 44100
    private var channels = 2
    private val eqState = Array(2) { Array(10) { Biquad() } }
    private val lowCutState = Array(2) { Biquad() }
    private val crossfeedState = Array(2) { Biquad() }
    private var limiterGain = 1.0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        sampleRate = inputAudioFormat.sampleRate
        channels = inputAudioFormat.channelCount
        rebuild()
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val output = replaceOutputBuffer(remaining)
        val current = settings
        if (!current.enabled || channels < 1) {
            output.put(inputBuffer)
            output.flip()
            return
        }
        rebuildIfNeeded(current)
        val frames = remaining / (2 * channels)
        repeat(frames) {
            var left = inputBuffer.short / 32768.0
            var right = if (channels > 1) inputBuffer.short / 32768.0 else left
            if (channels > 2) {
                repeat(channels - 2) { inputBuffer.short }
            }
            val processed = processFrame(left, right, current)
            left = processed.first
            right = processed.second
            output.putShort((left.coerceIn(-1.0, 1.0) * 32767).toInt().toShort())
            if (channels > 1) output.putShort((right.coerceIn(-1.0, 1.0) * 32767).toInt().toShort())
            if (channels > 2) repeat(channels - 2) { output.putShort(0) }
        }
        output.flip()
    }

    private var lastSettings: DspSettings? = null

    private fun rebuildIfNeeded(current: DspSettings) {
        if (lastSettings != current) {
            rebuild()
            lastSettings = current
        }
    }

    private fun rebuild() {
        val current = settings
        EQ_FREQS.forEachIndexed { index, freq ->
            val gain = if (current.eqEnabled) current.eqDb.getOrElse(index) { 0f }.toDouble() else 0.0
            eqState.forEach { it[index].setPeaking(sampleRate.toDouble(), freq, 1.0, gain) }
        }
        lowCutState.forEach { it.setHighPass(sampleRate.toDouble(), 45.0) }
        crossfeedState.forEach { it.setLowPass(sampleRate.toDouble(), 700.0) }
    }

    private fun processFrame(rawLeft: Double, rawRight: Double, current: DspSettings): Pair<Double, Double> {
        var left = rawLeft
        var right = rawRight
        when (current.channelMode) {
            1 -> { val tmp = left; left = right; right = tmp }
            2 -> right = left
            3 -> left = right
            4 -> { val mono = (left + right) * 0.5; left = mono; right = mono }
        }
        val balance = current.balance.coerceIn(-1f, 1f)
        if (balance < 0) right *= (1 + balance) else if (balance > 0) left *= (1 - balance)
        val gain = 10.0.pow(current.gainDb / 20.0)
        left *= gain
        right *= gain
        if (current.lowCut) {
            left = lowCutState[0].process(left)
            right = lowCutState[1].process(right)
        }
        if (current.eqEnabled) {
            for (i in 0 until 10) {
                left = eqState[0][i].process(left)
                right = eqState[1][i].process(right)
            }
        }
        if (current.crossfeed) {
            val feed = 10.0.pow(-4.5 / 20.0)
            val leftFeed = crossfeedState[0].process(left) * feed
            val rightFeed = crossfeedState[1].process(right) * feed
            val mixedLeft = left + rightFeed
            val mixedRight = right + leftFeed
            left = mixedLeft
            right = mixedRight
        }
        if (current.limiter) {
            val peak = maxOf(abs(left), abs(right), 1e-9)
            val ceiling = 0.966
            val target = if (peak > ceiling) ceiling / peak else 1.0
            limiterGain = if (target < limiterGain) target else limiterGain + (1.0 - limiterGain) * 0.02
            left *= limiterGain
            right *= limiterGain
        }
        return left to right
    }

    companion object {
        val EQ_FREQS = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
    }
}

private class Biquad {
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private var z1 = 0.0
    private var z2 = 0.0

    fun process(x: Double): Double {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun setPeaking(fs: Double, freq: Double, q: Double, gainDb: Double) {
        if (freq >= fs * 0.45 || abs(gainDb) < 0.01) {
            setIdentity(); return
        }
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2 * PI * freq / fs
        val alpha = sin(w0) / (2 * q)
        val cosw = cos(w0)
        set((1 + alpha * a), (-2 * cosw), (1 - alpha * a), (1 + alpha / a), (-2 * cosw), (1 - alpha / a))
    }

    fun setHighPass(fs: Double, freq: Double) {
        val w0 = 2 * PI * freq / fs
        val alpha = sin(w0) / (2 * 0.707)
        val cosw = cos(w0)
        set((1 + cosw) / 2, -(1 + cosw), (1 + cosw) / 2, 1 + alpha, -2 * cosw, 1 - alpha)
    }

    fun setLowPass(fs: Double, freq: Double) {
        val w0 = 2 * PI * freq / fs
        val alpha = sin(w0) / (2 * 0.707)
        val cosw = cos(w0)
        set((1 - cosw) / 2, 1 - cosw, (1 - cosw) / 2, 1 + alpha, -2 * cosw, 1 - alpha)
    }

    private fun setIdentity() {
        b0 = 1.0; b1 = 0.0; b2 = 0.0; a1 = 0.0; a2 = 0.0
    }

    private fun set(nb0: Double, nb1: Double, nb2: Double, na0: Double, na1: Double, na2: Double) {
        b0 = nb0 / na0; b1 = nb1 / na0; b2 = nb2 / na0; a1 = na1 / na0; a2 = na2 / na0
    }
}

@Suppress("unused")
private fun softClip(x: Double) = tanh(x)
@Suppress("unused")
private fun expDecay(x: Double) = exp(x)
