package com.nightcapture.lab;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.view.Surface;
import java.io.FileDescriptor;
import java.nio.ByteBuffer;

/**
 * H.264 encoder fed by an input Surface (frames drawn by the GL pipeline) and
 * written to MP4 with MediaMuxer. Must be used from a single thread (the GL thread).
 */
final class ProcessedVideoEncoder {
    private final MediaCodec codec;
    private final MediaMuxer muxer;
    private final Surface input;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private int track = -1;
    private boolean muxerStarted = false;
    private long framesWritten = 0;
    private long lastPtsUs = -1;

    ProcessedVideoEncoder(FileDescriptor fd, int width, int height, int fps, int bitrate, int orientation)
            throws Exception {
        MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
        f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        f.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        f.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
        f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
        MediaCodec c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        try {
            c.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        } catch (Exception e) {
            c.release();
            throw e;
        }
        codec = c;
        input = codec.createInputSurface();
        codec.start();
        muxer = new MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        muxer.setOrientationHint(orientation);
    }

    Surface inputSurface() { return input; }
    long framesWritten() { return framesWritten; }

    /** Moves finished frames from the codec to the MP4. Non-blocking unless endOfStream. */
    void drain(boolean endOfStream) {
        if (endOfStream) codec.signalEndOfInputStream();
        long deadline = System.nanoTime() + 3_000_000_000L;
        while (true) {
            int index = codec.dequeueOutputBuffer(info, endOfStream ? 10_000 : 0);
            if (index == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream || System.nanoTime() > deadline) return;
            } else if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                if (muxerStarted) throw new IllegalStateException("Formato do codificador mudou duas vezes");
                track = muxer.addTrack(codec.getOutputFormat());
                muxer.start();
                muxerStarted = true;
            } else if (index >= 0) {
                ByteBuffer data = codec.getOutputBuffer(index);
                boolean config = (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                if (data != null && info.size > 0 && !config && muxerStarted
                        && info.presentationTimeUs > lastPtsUs) {
                    data.position(info.offset);
                    data.limit(info.offset + info.size);
                    muxer.writeSampleData(track, data, info);
                    lastPtsUs = info.presentationTimeUs;
                    framesWritten++;
                }
                codec.releaseOutputBuffer(index, false);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
            }
        }
    }

    /** Stops everything; returns true when the MP4 was finalized with at least one frame. */
    boolean finish() {
        boolean ok = true;
        try { drain(true); } catch (Exception e) { ok = false; }
        try { codec.stop(); } catch (Exception ignored) { }
        try { codec.release(); } catch (Exception ignored) { }
        try { input.release(); } catch (Exception ignored) { }
        if (muxerStarted) {
            try { muxer.stop(); } catch (Exception e) { ok = false; }
        } else ok = false;
        try { muxer.release(); } catch (Exception ignored) { }
        return ok && framesWritten > 0;
    }
}
