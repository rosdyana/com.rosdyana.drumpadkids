import com.pemudajawa.drumpadkids.Synth;

public class SynthTest {
    static int fails = 0;

    static void check(boolean ok, String msg) {
        System.out.println((ok ? "PASS " : "FAIL ") + msg);
        if (!ok) fails++;
    }

    public static void main(String[] a) {
        short[][] s = Synth.renderAll();
        check(s.length == 12, "12 sounds rendered");
        for (int i = 0; i < s.length; i++) {
            int peak = 0;
            for (short v : s[i]) peak = Math.max(peak, Math.abs((int) v));
            check(s[i].length > 0, "sound " + i + " non-empty (" + s[i].length + " samples)");
            check(peak > 0 && peak <= 0.71 * 32767, "sound " + i + " peak " + peak + " <= " + (int) (0.71 * 32767));
        }
        // short[] cannot hold NaN; also guard the double->short path against saturation wrap
        for (int i = 0; i < s.length; i++) {
            int clipped = 0;
            for (short v : s[i]) if (v == 32767 || v == -32768) clipped++;
            check(clipped == 0, "sound " + i + " has no saturated samples");
        }

        // kick: zero-crossing rate -> dominant frequency < 200 Hz
        int zc = 0;
        for (int i = 1; i < s[0].length; i++) if ((s[0][i - 1] < 0) != (s[0][i] < 0)) zc++;
        double hz = zc / 2.0 / (s[0].length / (double) Synth.SR);
        check(hz < 200, "kick zero-crossing frequency " + String.format("%.1f", hz) + " Hz < 200");

        // notes: autocorrelation fundamental within 2%
        for (int i = 0; i < 6; i++) {
            double est = fundamental(s[6 + i], 2000, 10000);
            double want = Synth.NOTE_HZ[i];
            double err = Math.abs(est - want) / want;
            check(err < 0.02, String.format("note %d fundamental %.2f Hz vs %.2f (err %.2f%%)", i, est, want, err * 100));
            int len = s[6 + i].length;
            check(len > 0.85 * Synth.SR && len < 0.95 * Synth.SR, "note " + i + " length " + len);
        }

        // mixInto / clip
        int[] acc = new int[4];
        Synth.mixInto(acc, new short[]{30000, -30000, 5, 0}, 0, 4);
        Synth.mixInto(acc, new short[]{9, 30000, -30000, 7, 0}, 1, 4);
        // second call mixes src[1..4]=30000,-30000,7,0 on top of 30000,-30000,5,0 (acc[2] = 5+7)
        check(acc[0] == 60000 && acc[1] == -60000 && acc[2] == 12 && acc[3] == 0, "mixInto sums at offset");
        check(Synth.clip(60000) == 32767, "clip +");
        check(Synth.clip(-60000) == -32768, "clip -");
        check(Synth.clip(1234) == 1234 && Synth.clip(-1234) == -1234, "clip passthrough");

        System.out.println(fails == 0 ? "ALL PASSED" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }

    /** Smallest lag whose normalized autocorrelation is >= 0.95 of the best; parabolic refinement. */
    static double fundamental(short[] x, int start, int len) {
        int minLag = 40, maxLag = 400;
        double[] r = new double[maxLag + 2];
        for (int lag = minLag - 1; lag <= maxLag + 1; lag++) {
            double c = 0, e1 = 0, e2 = 0;
            for (int i = start; i < start + len; i++) {
                c += x[i] * (double) x[i + lag];
                e1 += x[i] * (double) x[i];
                e2 += x[i + lag] * (double) x[i + lag];
            }
            r[lag] = c / Math.sqrt(e1 * e2);
        }
        double best = -2;
        for (int lag = minLag; lag <= maxLag; lag++) best = Math.max(best, r[lag]);
        for (int lag = minLag; lag <= maxLag; lag++) {
            if (r[lag] >= 0.95 * best && r[lag] >= r[lag - 1] && r[lag] >= r[lag + 1]) {
                double d = r[lag - 1] - 2 * r[lag] + r[lag + 1];
                double off = d != 0 ? 0.5 * (r[lag - 1] - r[lag + 1]) / d : 0;
                return Synth.SR / (lag + off);
            }
        }
        return 0;
    }
}
