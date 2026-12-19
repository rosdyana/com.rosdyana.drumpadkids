package com.pemudajawa.drumpadkids;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.os.Build;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;

/** Decodes a bundled Ogg Vorbis asset to mono 16-bit PCM at 44.1 kHz. Never throws. */
final class AssetAudio {
    private static final String TAG = "AssetAudio";
    private static final int SR = 44100;
    private static final double MAX_PEAK = 0.70 * 32767;

    private AssetAudio() { }

    static short[] decode(Context ctx, String assetPath) {
        MediaExtractor ex = null;
        MediaCodec codec = null;
        try {
            File f = copyToCache(ctx, assetPath);
            ex = new MediaExtractor();
            ex.setDataSource(f.getAbsolutePath());
            int track = -1;
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat tf = ex.getTrackFormat(i);
                String mime = tf.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) { track = i; fmt = tf; break; }
            }
            if (track < 0) throw new IllegalStateException("no audio track");
            ex.selectTrack(track);
            codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            codec.configure(fmt, null, null, 0);
            codec.start();

            int channels = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
            int rate = fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : SR;
            if (channels < 1) channels = 1;

            short[] pcm = new short[SR];
            int n = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inDone = false, outDone = false;
            int spins = 0;
            while (!outDone) {
                if (!inDone) {
                    int ii = codec.dequeueInputBuffer(10000);
                    if (ii >= 0) {
                        ByteBuffer ib = Build.VERSION.SDK_INT >= 21 ? codec.getInputBuffer(ii) : codec.getInputBuffers()[ii];
                        int sz = ex.readSampleData(ib, 0);
                        if (sz < 0) {
                            codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inDone = true;
                        } else {
                            codec.queueInputBuffer(ii, 0, sz, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int oi = codec.dequeueOutputBuffer(info, 10000);
                if (oi >= 0) {
                    spins = 0;
                    ByteBuffer ob = codec.getOutputBuffer(oi);
                    if (ob != null && info.size > 0) {
                        ob.position(info.offset);
                        ob.limit(info.offset + info.size);
                        java.nio.ShortBuffer sb = ob.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer();
                        int frames = sb.remaining() / channels;
                        if (n + frames > pcm.length) {
                            pcm = java.util.Arrays.copyOf(pcm, Math.max(pcm.length * 2, n + frames));
                        }
                        for (int k = 0; k < frames; k++) {
                            int sum = 0;
                            for (int ch = 0; ch < channels; ch++) sum += sb.get();
                            pcm[n++] = (short) (sum / channels);
                        }
                    }
                    codec.releaseOutputBuffer(oi, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outDone = true;
                } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = codec.getOutputFormat();
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) channels = Math.max(1, of.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
                    if (of.containsKey(MediaFormat.KEY_SAMPLE_RATE)) rate = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                } else if (oi == MediaCodec.INFO_TRY_AGAIN_LATER && inDone && ++spins > 300) {
                    throw new IllegalStateException("decoder stalled");
                }
            }
            if (n == 0) throw new IllegalStateException("no samples");

            short[] mono = java.util.Arrays.copyOf(pcm, n);
            if (rate != SR) mono = resample(mono, rate);

            int peak = 0;
            for (short s : mono) peak = Math.max(peak, Math.abs((int) s));
            if (peak > MAX_PEAK) {
                double g = MAX_PEAK / peak;
                for (int i = 0; i < mono.length; i++) mono[i] = (short) Math.round(mono[i] * g);
            }
            return mono;
        } catch (Exception | LinkageError e) {
            Log.w(TAG, "decode failed: " + assetPath, e);
            return new short[1];
        } finally {
            if (codec != null) {
                try { codec.stop(); } catch (Exception ignored) { }
                try { codec.release(); } catch (Exception ignored) { }
            }
            if (ex != null) {
                try { ex.release(); } catch (Exception ignored) { }
            }
        }
    }

    private static short[] resample(short[] in, int rate) {
        int outLen = (int) ((long) in.length * SR / rate);
        if (outLen < 1) return new short[1];
        short[] out = new short[outLen];
        double step = rate / (double) SR;
        for (int i = 0; i < outLen; i++) {
            double p = i * step;
            int i0 = (int) p;
            int i1 = Math.min(i0 + 1, in.length - 1);
            double fr = p - i0;
            out[i] = (short) Math.round(in[Math.min(i0, in.length - 1)] * (1 - fr) + in[i1] * fr);
        }
        return out;
    }

    private static File copyToCache(Context ctx, String assetPath) throws Exception {
        File f = new File(ctx.getCacheDir(), assetPath.replace('/', '_'));
        long len = -1;
        try (android.content.res.AssetFileDescriptor afd = ctx.getAssets().openFd(assetPath)) {
            len = afd.getLength();
        } catch (java.io.IOException compressed) {
            // openFd fails for compressed assets; fall through and always copy
        }
        if (len >= 0 && f.exists() && f.length() == len) return f;
        try (InputStream in = ctx.getAssets().open(assetPath);
             FileOutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[16384];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
        }
        return f;
    }
}
