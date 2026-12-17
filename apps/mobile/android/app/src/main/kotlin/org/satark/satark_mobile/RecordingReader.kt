package org.satark.satark_mobile

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Keep one PCM segment in memory. Speaker IDs are local to each segment. */
internal class RecordingSegments(private val seconds: Int = 120) {
    private val buffer = ByteBuffer.allocate(seconds * 32000).order(ByteOrder.LITTLE_ENDIAN)
    private var phase = 0
    private var sum = 0L
    private var count = 0
    private var total = 0
    val full get() = !buffer.hasRemaining()
    val size get() = buffer.position()

    fun add(input: ByteBuffer, rate: Int, channels: Int) {
        require(rate in 8000..192000 && channels in 1..8)
        input.order(ByteOrder.LITTLE_ENDIAN)
        while (!full && input.remaining() >= channels * 2) {
            var mono = 0
            repeat(channels) { mono += input.short.toInt() }
            sum += mono / channels
            count++
            phase += 16000
            if (phase >= rate) {
                val sample = (sum / count).toShort()
                while (phase >= rate && !full) {
                    require(++total <= 3600 * 16000) { "Recording exceeds one hour" }
                    buffer.putShort(sample)
                    phase -= rate
                }
                sum = 0
                count = 0
            }
        }
    }

    fun wav(): ByteArray {
        val length = size
        require(length > 0)
        val out = ByteBuffer.allocate(44+length).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36+length).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(16000).putInt(32000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(length)
        out.put(buffer.array(),0,length)
        buffer.clear()
        return out.array()
    }
}

internal class RecordingReader : AutoCloseable {
    private val extractor = MediaExtractor()
    private var codec: MediaCodec? = null
    private val segments = RecordingSegments()
    private val info = MediaCodec.BufferInfo()
    private var rate = 0
    private var channels = 0
    private var inputDone = false
    private var outputDone = false
    private var pending = ByteBuffer.allocate(0)

    fun open(context: Context, uri: Uri) {
        extractor.setDataSource(context,uri,null)
        val track = (0 until extractor.trackCount).first {
            extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
        }
        val format = extractor.getTrackFormat(track)
        if (format.containsKey(MediaFormat.KEY_DURATION)) require(format.getLong(MediaFormat.KEY_DURATION) <= 3601000000L)
        extractor.selectTrack(track)
        val mime = requireNotNull(format.getString(MediaFormat.KEY_MIME))
        if (mime == "audio/raw") configure(format) else {
            codec = MediaCodec.createDecoderByType(mime)
            codec!!.configure(format,null,null,0)
            codec!!.start()
        }
    }

    private fun configure(format: MediaFormat) {
        if (format.containsKey(MediaFormat.KEY_PCM_ENCODING))
            require(format.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
        rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
    }

    private val raw = ByteBuffer.allocateDirect(256 * 1024)
    private fun readFrame() {
        val decoder = codec
        if (decoder == null) {
            raw.clear()
            val n = extractor.readSampleData(raw,0)
            if (n < 0) { outputDone = true; return }
            raw.position(0)
            raw.limit(n)
            pending = raw
            extractor.advance()
            return
        }
        if (!inputDone) {
            val index = decoder.dequeueInputBuffer(10000)
            if (index >= 0) {
                val data = requireNotNull(decoder.getInputBuffer(index))
                data.clear()
                val n = extractor.readSampleData(data,0)
                if (n < 0) {
                    decoder.queueInputBuffer(index,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    inputDone = true
                } else {
                    decoder.queueInputBuffer(index,0,n,extractor.sampleTime,0)
                    extractor.advance()
                }
            }
        }
        val out = decoder.dequeueOutputBuffer(info,10000)
        if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) configure(decoder.outputFormat)
        if (out >= 0) {
            if (info.size > 0) {
                if (rate == 0) configure(decoder.outputFormat)
                val data = requireNotNull(decoder.getOutputBuffer(out))
                pending = ByteBuffer.wrap(ByteArray(info.size).also { data.get(it) })
            }
            outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            decoder.releaseOutputBuffer(out,false)
        }
    }

    fun next(): ByteArray? {
        val deadline = android.os.SystemClock.elapsedRealtime()+60000
        while (!segments.full && (pending.hasRemaining() || !outputDone)) {
            check(android.os.SystemClock.elapsedRealtime() < deadline)
            if (!pending.hasRemaining()) readFrame()
            if (pending.hasRemaining()) {
                require(pending.remaining() % (channels * 2) == 0)
                segments.add(pending,rate,channels)
            }
        }
        return if (segments.size == 0) null else segments.wav()
    }

    override fun close() {
        try { codec?.release() } finally { extractor.release() }
    }
}
