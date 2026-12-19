package com.pemudajawa.drumpadkids;

import java.util.Random;

/** Pure-Java PCM generators (mono, 44.1 kHz). No android.* imports so it runs on a plain JVM. */
public final class Synth {
    public static final int SR = 44100;
    public static final int COUNT = 12;
    /** Peak of every rendered sound, as a fraction of full scale (about -3 dB). */
    public static final double PEAK = 0.70;
    public static final double[] NOTE_HZ = {261.63, 293.66, 329.63, 392.00, 440.00, 523.25};

    private Synth() {}

    /** Sounds 0-5 drums (kick, snare, hat, clap, tom, cymbal), 6-11 pentatonic notes. */
    public static short[][] renderAll() {
        short[][] s = new short[COUNT][];
        s[0] = kick();
        s[1] = snare();
        s[2] = hat();
        s[3] = clap();
        s[4] = tom();
        s[5] = cymbal();
        for (int i = 0; i < 6; i++) s[6 + i] = note(NOTE_HZ[i]);
        return s;
    }

    /** Adds src[srcPos .. srcPos+n) into acc[0 .. n). */
    public static void mixInto(int[] acc, short[] src, int srcPos, int n) {
        for (int i = 0; i < n; i++) acc[i] += src[srcPos + i];
    }

    public static short clip(int v) {
        if (v > 32767) return 32767;
        if (v < -32768) return -32768;
        return (short) v;
    }

    // ---- drums ----

    static short[] kick() {
        int n = (int) (0.5 * SR);
        double[] x = new double[n];
        double ph = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double f = 50 + 100 * Math.exp(-t * 28);
            ph += 2 * Math.PI * f / SR;
            x[i] = Math.sin(ph) * Math.exp(-t * 7) * fadeTail(i, n);
        }
        return norm(x);
    }

    static short[] snare() {
        int n = (int) (0.25 * SR);
        double[] x = new double[n];
        Random r = new Random(1);
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double noise = (r.nextDouble() * 2 - 1) * Math.exp(-t * 20);
            double tone = Math.sin(2 * Math.PI * 180 * t) * Math.exp(-t * 28);
            x[i] = (0.8 * noise + 0.6 * tone) * fadeTail(i, n);
        }
        return norm(x);
    }

    static short[] hat() {
        int n = (int) (0.09 * SR);
        double[] x = new double[n];
        Random r = new Random(2);
        double prev = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double w = r.nextDouble() * 2 - 1;
            x[i] = (w - prev) * Math.exp(-t * 55) * fadeTail(i, n);
            prev = w;
        }
        return norm(x);
    }

    static short[] clap() {
        int n = (int) (0.3 * SR);
        double[] x = new double[n];
        Random r = new Random(3);
        double lp = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double env;
            if (t < 0.036) env = Math.exp(-((t % 0.012) * 300)); // three quick bursts
            else env = 0.6 * Math.exp(-(t - 0.036) * 18);        // tail
            lp += 0.5 * ((r.nextDouble() * 2 - 1) - lp);          // soften the noise
            x[i] = lp * env * fadeTail(i, n);
        }
        return norm(x);
    }

    static short[] tom() {
        int n = (int) (0.45 * SR);
        double[] x = new double[n];
        double ph = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double f = 110 + 100 * Math.exp(-t * 14);
            ph += 2 * Math.PI * f / SR;
            x[i] = Math.sin(ph) * Math.exp(-t * 8) * fadeTail(i, n);
        }
        return norm(x);
    }

    static short[] cymbal() {
        int n = (int) (1.0 * SR);
        double[] x = new double[n];
        Random r = new Random(4);
        double prev = 0;
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double w = r.nextDouble() * 2 - 1;
            double hp = w - 0.7 * prev;
            prev = w;
            x[i] = hp * Math.exp(-t * 4.5) * Math.min(1, t * 400) * fadeTail(i, n);
        }
        return norm(x);
    }

    // ---- synth notes ----

    /** Soft square + triangle (first odd harmonics only), ADSR with 0.6 s release; ~0.9 s total. */
    static short[] note(double hz) {
        int n = (int) (0.9 * SR);
        double a = 0.006, d = 0.08, sus = 0.6, relStart = 0.3, rel = 0.6;
        double[] x = new double[n];
        for (int i = 0; i < n; i++) {
            double t = (double) i / SR;
            double w = 2 * Math.PI * hz * t;
            double sq = Math.sin(w) + Math.sin(3 * w) / 3 + Math.sin(5 * w) / 5;
            double tri = Math.sin(w) - Math.sin(3 * w) / 9 + Math.sin(5 * w) / 25;
            double wave = 0.4 * sq + 0.6 * tri;
            double env;
            if (t < a) env = t / a;
            else if (t < a + d) env = 1 - (1 - sus) * (t - a) / d;
            else if (t < relStart) env = sus;
            else env = sus * Math.max(0, 1 - (t - relStart) / rel);
            x[i] = wave * env;
        }
        return norm(x);
    }

    // ---- helpers ----

    private static double fadeTail(int i, int n) {
        int f = 64;
        return i > n - f ? (double) (n - i) / f : 1;
    }

    private static short[] norm(double[] x) {
        double max = 0;
        for (double v : x) max = Math.max(max, Math.abs(v));
        double g = max > 0 ? PEAK * 32767 / max : 0;
        short[] s = new short[x.length];
        for (int i = 0; i < x.length; i++) s[i] = (short) Math.round(x[i] * g);
        return s;
    }
}
