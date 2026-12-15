package org.fossify.voicerecorder.recorder

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.ParcelFileDescriptor
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import org.fossify.voicerecorder.extensions.config

internal fun wavHeader(size:Int): ByteArray = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
    .put("RIFF".toByteArray()).putInt(36+size).put("WAVEfmt ".toByteArray())
    .putInt(16).putShort(1).putShort(1).putInt(48000).putInt(96000)
    .putShort(2).putShort(16).put("data".toByteArray()).putInt(size).array()

@SuppressLint("MissingPermission")
class WavRecorder(context:Context) : Recorder {
    private val capacity = maxOf(9600,AudioRecord.getMinBufferSize(48000,
        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT))
    private val mic = AudioRecord(context.config.microphoneMode,48000,AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,capacity*2)
    private var out:FileOutputStream? = null
    private var worker:Thread? = null
    private val peak = AtomicInteger()
    @Volatile private var done = false
    @Volatile private var paused = false
    @Volatile private var failure:Exception? = null
    private var bytes = 0L
    override fun setOutputFile(path:String) { out = FileOutputStream(path) }
    override fun setOutputFile(parcelFileDescriptor:ParcelFileDescriptor) {
        out = ParcelFileDescriptor.AutoCloseOutputStream(ParcelFileDescriptor.dup(parcelFileDescriptor.fileDescriptor))
    }
    override fun prepare() { out!!.write(wavHeader(0)) }
    override fun start() {
        mic.startRecording()
        check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        worker = kotlin.concurrent.thread {
            val buffer = ByteArray(capacity)
            val samples = ByteBuffer.wrap(buffer).order(ByteOrder.LITTLE_ENDIAN)
            try {
                while (!done) {
                    val n = mic.read(buffer,0,buffer.size)
                    if (done) break
                    check(n>0)
                    if (paused) continue
                    var high = 0
                    for (i in 0 until n-1 step 2) high = maxOf(high, abs(samples.getShort(i).toInt()))
                    peak.set(high)
                    out!!.write(buffer,0,n)
                    bytes += n
                }
            } catch (e:Exception) { failure = e }
        }
    }
    override fun pause() { paused = true }
    override fun resume() { paused = false }
    override fun stop() {
        done = true
        mic.stop()
        worker?.join()
        failure?.let { throw it }
        check(bytes in 1..4294967259L)
        out!!.channel.position(0)
        out!!.write(wavHeader(bytes.toInt()))
    }
    override fun release() {
        done = true
        mic.release()
        out?.close()
    }
    override fun getMaxAmplitude() = peak.getAndSet(0)
}
