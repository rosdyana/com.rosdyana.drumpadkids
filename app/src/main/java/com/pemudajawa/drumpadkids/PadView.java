package com.pemudajawa.drumpadkids;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.os.Build;

import java.util.Random;

/** The whole UI: 6 big pads, a mode-switch button, and touch effects. No text anywhere. */
final class PadView extends View {
    private static final int PADS = 6;
    private static final int SWITCH_SOUND = 24;
    private static final int[] DRUM_COL = {0xFFE53935, 0xFF1E88E5, 0xFFFDD835, 0xFF8E24AA, 0xFFFB8C00, 0xFF43A047};
    private static final int[] SYN_COL = {0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047, 0xFF1E88E5, 0xFF8E24AA};
    private static final int[] ANI_COL = {0xFFFF8F00, 0xFFEC407A, 0xFF8D6E63, 0xFFFFCA28, 0xFF26A69A, 0xFF42A5F5};
    private static final int[] VEH_COL = {0xFF1E88E5, 0xFF43A047, 0xFFE53935, 0xFF7E57C2, 0xFF26A69A, 0xFFFB8C00};
    private static final int[][] COL = {DRUM_COL, SYN_COL, ANI_COL, VEH_COL};
    private static final int[] BG = {0xFF2B1A12, 0xFF191535, 0xFF12261A, 0xFF162236};
    private static final int MODES = COL.length;
    // first index into shapes[] for each mode (drums and synth share the 6 geometric shapes)
    private static final int[] SHAPE_BASE = {0, 0, PADS, 2 * PADS};
    private static final int T_CIRCLE = 0, T_STAR = 1, T_NOTE = 2, T_HEART = 3, T_CLOUD = 4;
    private static final long MODE_MS = 250, PAD_MS = 450, RIPPLE_MS = 650, PART_MS = 700, NOTE_MS = 1200;
    private static final int MAXP = 300, MAXR = 16;

    private final Mixer mixer;
    private final float dp;
    private final Random rnd = new Random(7);

    // layout
    private final RectF[] rect = new RectF[PADS];
    private float swX, swY, swR;
    private int cols = 2;
    private int insL, insT, insR, insB; // display-cutout safe area (punch-hole camera)

    // state
    private int mode;     // 0 drums, 1 synth, 2 animals, 3 vehicles
    private int prevMode; // cross-fade source
    private long modeStart = -1000;
    private final long[] padHit = new long[PADS];

    // pools
    private final float[] px = new float[MAXP], py = new float[MAXP], pvx = new float[MAXP], pvy = new float[MAXP], psz = new float[MAXP], prot = new float[MAXP];
    private final long[] pt0 = new long[MAXP];
    private final int[] pcol = new int[MAXP], ptype = new int[MAXP];
    private final boolean[] pon = new boolean[MAXP];
    private final float[] rx = new float[MAXR], ry = new float[MAXR], rmax = new float[MAXR];
    private final long[] rt0 = new long[MAXR];
    private final int[] rcol = new int[MAXR];
    private final boolean[] ron = new boolean[MAXR];

    // paints and shapes (preallocated)
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shapeP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF tmp = new RectF();
    private final Path[] shapes = new Path[PADS * 3]; // 0-5 drums/synth, 6-11 animals, 12-17 vehicles
    private final Paint animalP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint outlineP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix mat = new Matrix();
    private final Path star = new Path();
    private final Path note = new Path();
    private final Path cloud = new Path();

    PadView(Context c, Mixer m) {
        super(c);
        mixer = m;
        dp = c.getResources().getDisplayMetrics().density;
        for (int i = 0; i < PADS; i++) { rect[i] = new RectF(); padHit[i] = -100000; }
        fill.setStyle(Paint.Style.FILL);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        shapeP.setStyle(Paint.Style.FILL_AND_STROKE);
        shapeP.setStrokeJoin(Paint.Join.ROUND);
        shapeP.setStrokeWidth(0.12f); // unit space; canvas is scaled when drawing
        shapeP.setColor(0xF2FFFFFF);
        animalP.setStyle(Paint.Style.FILL);
        animalP.setColor(0xF2FFFFFF);
        outlineP.setStyle(Paint.Style.STROKE);
        outlineP.setStrokeJoin(Paint.Join.ROUND);
        outlineP.setStrokeWidth(0.05f);
        outlineP.setColor(0x55000000);
        buildShapes();
        setKeepScreenOn(true);
    }

    // ---------------- shapes (unit space, roughly -1..1) ----------------

    private void buildShapes() {
        Path drum = new Path();
        drum.addCircle(0, 0, 0.85f, Path.Direction.CW);
        drum.addCircle(0, 0, 0.58f, Path.Direction.CCW);
        drum.addCircle(0, 0, 0.28f, Path.Direction.CW);
        shapes[0] = drum;

        starPath(star, 0.88f, 0.4f);
        shapes[1] = star;

        Path moon = new Path();
        moon.addCircle(0, 0, 0.85f, Path.Direction.CW);
        Path cut = new Path();
        cut.addCircle(0.45f, -0.25f, 0.72f, Path.Direction.CW);
        moon.op(cut, Path.Op.DIFFERENCE);
        shapes[2] = moon;

        Path heart = new Path();
        heart.moveTo(0, 0.85f);
        heart.cubicTo(-1.25f, 0.05f, -0.85f, -0.95f, 0, -0.35f);
        heart.cubicTo(0.85f, -0.95f, 1.25f, 0.05f, 0, 0.85f);
        heart.close();
        shapes[3] = heart;

        Path tri = new Path();
        tri.moveTo(0, -0.8f);
        tri.lineTo(0.85f, 0.65f);
        tri.lineTo(-0.85f, 0.65f);
        tri.close();
        shapes[4] = tri;

        Path flower = new Path();
        for (int k = 0; k < 5; k++) {
            double a = k * 2 * Math.PI / 5 - Math.PI / 2;
            flower.addCircle((float) Math.cos(a) * 0.5f, (float) Math.sin(a) * 0.5f, 0.38f, Path.Direction.CW);
        }
        flower.addCircle(0, 0, 0.4f, Path.Direction.CW);
        Path hole = new Path();
        hole.addCircle(0, 0, 0.17f, Path.Direction.CW);
        flower.op(hole, Path.Op.DIFFERENCE);
        shapes[5] = flower;

        buildAnimals();
        buildVehicles();
        cloud.addCircle(-0.5f, 0.15f, 0.42f, Path.Direction.CW);
        cloud.addCircle(0.0f, -0.1f, 0.55f, Path.Direction.CW);
        cloud.addCircle(0.52f, 0.15f, 0.4f, Path.Direction.CW);

        // little confetti star (reuses the star shape at small size)
        // music note glyph
        tmp.set(-0.65f, 0.35f, 0.05f, 0.8f);
        note.addOval(tmp, Path.Direction.CW);
        tmp.set(-0.02f, -0.85f, 0.12f, 0.6f);
        note.addRect(tmp, Path.Direction.CW);
        note.moveTo(0.1f, -0.85f);
        note.cubicTo(0.1f, -0.35f, 0.75f, -0.45f, 0.65f, 0.1f);
        note.lineTo(0.55f, 0.1f);
        note.cubicTo(0.6f, -0.3f, 0.2f, -0.3f, 0.1f, -0.5f);
        note.close();
    }

    private void oval(Path p, float cx, float cy, float rx, float ry, float deg) {
        Path o = new Path();
        tmp.set(cx - rx, cy - ry, cx + rx, cy + ry);
        o.addOval(tmp, Path.Direction.CW);
        if (deg != 0) { mat.setRotate(deg, cx, cy); o.transform(mat); }
        p.op(o, Path.Op.UNION);
    }

    private void cutOval(Path p, float cx, float cy, float rx, float ry, float deg) {
        Path o = new Path();
        tmp.set(cx - rx, cy - ry, cx + rx, cy + ry);
        o.addOval(tmp, Path.Direction.CW);
        if (deg != 0) { mat.setRotate(deg, cx, cy); o.transform(mat); }
        p.op(o, Path.Op.DIFFERENCE);
    }

    private static void tri(Path p, float x1, float y1, float x2, float y2, float x3, float y3) {
        Path t = new Path();
        t.moveTo(x1, y1); t.lineTo(x2, y2); t.lineTo(x3, y3); t.close();
        p.op(t, Path.Op.UNION);
    }

    private static void cutLine(Path p, float x1, float y1, float x2, float y2, float w) {
        float dx = x2 - x1, dy = y2 - y1, l = (float) Math.sqrt(dx * dx + dy * dy);
        float nx = -dy / l * w / 2, ny = dx / l * w / 2;
        Path q = new Path();
        q.moveTo(x1 + nx, y1 + ny); q.lineTo(x2 + nx, y2 + ny);
        q.lineTo(x2 - nx, y2 - ny); q.lineTo(x1 - nx, y1 - ny); q.close();
        p.op(q, Path.Op.DIFFERENCE);
    }

    /** Six cute white-ish animal faces: dog, cat, cow, duck, sheep, bird. */
    private void buildAnimals() {
        Path dog = new Path();
        oval(dog, 0, 0.1f, 0.56f, 0.56f, 0);
        oval(dog, -0.66f, -0.02f, 0.2f, 0.46f, 18);
        oval(dog, 0.66f, -0.02f, 0.2f, 0.46f, -18);
        cutOval(dog, -0.2f, 0.0f, 0.07f, 0.08f, 0);
        cutOval(dog, 0.2f, 0.0f, 0.07f, 0.08f, 0);
        cutOval(dog, 0, 0.26f, 0.15f, 0.1f, 0);
        cutLine(dog, 0, 0.34f, 0, 0.5f, 0.04f);
        shapes[6] = dog;

        Path cat = new Path();
        oval(cat, 0, 0.14f, 0.62f, 0.56f, 0);
        tri(cat, -0.62f, 0.0f, -0.56f, -0.88f, -0.08f, -0.38f);
        tri(cat, 0.62f, 0.0f, 0.56f, -0.88f, 0.08f, -0.38f);
        cutOval(cat, -0.23f, 0.04f, 0.07f, 0.09f, 0);
        cutOval(cat, 0.23f, 0.04f, 0.07f, 0.09f, 0);
        Path nose = new Path();
        nose.moveTo(-0.07f, 0.2f); nose.lineTo(0.07f, 0.2f); nose.lineTo(0, 0.29f); nose.close();
        cat.op(nose, Path.Op.DIFFERENCE);
        cutLine(cat, -0.2f, 0.36f, -0.5f, 0.3f, 0.035f);
        cutLine(cat, -0.2f, 0.43f, -0.5f, 0.5f, 0.035f);
        cutLine(cat, 0.2f, 0.36f, 0.5f, 0.3f, 0.035f);
        cutLine(cat, 0.2f, 0.43f, 0.5f, 0.5f, 0.035f);
        shapes[7] = cat;

        Path cow = new Path();
        oval(cow, 0, 0.12f, 0.5f, 0.62f, 0);
        oval(cow, -0.66f, -0.22f, 0.24f, 0.12f, 22);
        oval(cow, 0.66f, -0.22f, 0.24f, 0.12f, -22);
        tri(cow, -0.4f, -0.4f, -0.5f, -0.88f, -0.16f, -0.52f);
        tri(cow, 0.4f, -0.4f, 0.5f, -0.88f, 0.16f, -0.52f);
        cutOval(cow, 0, 0.45f, 0.44f, 0.3f, 0);
        oval(cow, 0, 0.45f, 0.37f, 0.23f, 0);
        cutOval(cow, -0.15f, 0.46f, 0.06f, 0.07f, 0);
        cutOval(cow, 0.15f, 0.46f, 0.06f, 0.07f, 0);
        cutOval(cow, -0.22f, -0.06f, 0.07f, 0.08f, 0);
        cutOval(cow, 0.22f, -0.06f, 0.07f, 0.08f, 0);
        cutOval(cow, 0.28f, -0.3f, 0.12f, 0.09f, 20);
        cutOval(cow, -0.3f, 0.06f, 0.07f, 0.12f, 10);
        shapes[8] = cow;

        Path duck = new Path();
        oval(duck, -0.12f, -0.02f, 0.62f, 0.62f, 0);
        oval(duck, -0.14f, -0.68f, 0.1f, 0.14f, -20);
        oval(duck, 0.6f, 0.14f, 0.4f, 0.16f, 0);
        cutOval(duck, 0.02f, -0.2f, 0.08f, 0.09f, 0);
        cutLine(duck, 0.36f, 0.14f, 0.96f, 0.14f, 0.035f);
        shapes[9] = duck;

        Path sheep = new Path();
        oval(sheep, 0, -0.05f, 0.5f, 0.5f, 0);
        for (int k = 0; k < 9; k++) {
            double a = k * 2 * Math.PI / 9 - Math.PI / 2;
            oval(sheep, (float) Math.cos(a) * 0.52f, -0.05f + (float) Math.sin(a) * 0.52f, 0.3f, 0.3f, 0);
        }
        cutOval(sheep, 0, 0.2f, 0.4f, 0.5f, 0);
        oval(sheep, 0, 0.2f, 0.34f, 0.43f, 0);
        cutOval(sheep, -0.14f, 0.12f, 0.06f, 0.07f, 0);
        cutOval(sheep, 0.14f, 0.12f, 0.06f, 0.07f, 0);
        cutOval(sheep, 0, 0.4f, 0.07f, 0.045f, 0);
        shapes[10] = sheep;

        Path bird = new Path();
        oval(bird, 0.05f, 0.05f, 0.7f, 0.68f, 0);
        tri(bird, -0.6f, -0.1f, -1.0f, 0.05f, -0.6f, 0.2f);
        tri(bird, -0.1f, -0.6f, -0.02f, -0.95f, 0.14f, -0.6f);
        cutOval(bird, -0.28f, -0.2f, 0.08f, 0.09f, 0);
        cutOval(bird, 0.22f, 0.22f, 0.36f, 0.2f, -25);
        oval(bird, 0.22f, 0.22f, 0.28f, 0.12f, -25);
        shapes[11] = bird;
    }

    private static void poly(Path p, Path.Op op, float... xy) {
        Path t = new Path();
        t.moveTo(xy[0], xy[1]);
        for (int k = 2; k < xy.length; k += 2) t.lineTo(xy[k], xy[k + 1]);
        t.close();
        p.op(t, op);
    }

    private static void rrect(Path p, Path.Op op, float l, float t, float r, float b, float rad) {
        Path q = new Path();
        q.addRoundRect(new RectF(l, t, r, b), rad, rad, Path.Direction.CW);
        p.op(q, op);
    }

    private static void circ(Path p, Path.Op op, float cx, float cy, float r) {
        Path q = new Path();
        q.addCircle(cx, cy, r, Path.Direction.CW);
        p.op(q, op);
    }

    private static void bar(Path p, Path.Op op, float x1, float y1, float x2, float y2, float w) {
        float dx = x2 - x1, dy = y2 - y1, l = (float) Math.sqrt(dx * dx + dy * dy);
        float nx = -dy / l * w / 2, ny = dx / l * w / 2;
        Path q = new Path();
        q.moveTo(x1 + nx, y1 + ny); q.lineTo(x2 + nx, y2 + ny);
        q.lineTo(x2 - nx, y2 - ny); q.lineTo(x1 - nx, y1 - ny); q.close();
        p.op(q, op);
    }

    /** Wheel with a gap cut into whatever is already in p, plus a hub hole. */
    private static void wheel(Path p, float cx, float cy, float r, float hub) {
        circ(p, Path.Op.DIFFERENCE, cx, cy, r + 0.07f);
        circ(p, Path.Op.UNION, cx, cy, r);
        circ(p, Path.Op.DIFFERENCE, cx, cy, hub);
    }

    /** Six cute white-ish side views, all facing right: car, train, fire truck, airplane, boat, bicycle. */
    private void buildVehicles() {
        final Path.Op U = Path.Op.UNION, D = Path.Op.DIFFERENCE;

        Path car = new Path();
        rrect(car, U, -0.95f, -0.05f, 0.95f, 0.5f, 0.2f);
        poly(car, U, -0.62f, 0.0f, -0.36f, -0.52f, 0.3f, -0.52f, 0.62f, 0.0f);
        poly(car, D, -0.46f, -0.06f, -0.29f, -0.42f, -0.03f, -0.42f, -0.03f, -0.06f);
        poly(car, D, 0.07f, -0.06f, 0.07f, -0.42f, 0.27f, -0.42f, 0.47f, -0.06f);
        wheel(car, -0.5f, 0.5f, 0.26f, 0.1f);
        wheel(car, 0.5f, 0.5f, 0.26f, 0.1f);
        car.offset(0, -0.12f);
        shapes[12] = car;

        Path train = new Path();
        rrect(train, U, -0.4f, -0.25f, 0.85f, 0.45f, 0.25f);
        rrect(train, U, -0.95f, -0.55f, -0.3f, 0.45f, 0.08f);
        rrect(train, U, -1.0f, -0.67f, -0.25f, -0.5f, 0.05f);
        rrect(train, D, -0.8f, -0.4f, -0.48f, -0.05f, 0.05f);
        poly(train, U, 0.42f, -0.25f, 0.38f, -0.62f, 0.72f, -0.62f, 0.68f, -0.25f);
        rrect(train, U, 0.3f, -0.76f, 0.8f, -0.6f, 0.07f);
        rrect(train, U, -0.95f, 0.38f, 0.95f, 0.52f, 0.05f);
        wheel(train, -0.6f, 0.55f, 0.24f, 0.08f);
        wheel(train, 0.0f, 0.55f, 0.24f, 0.08f);
        wheel(train, 0.6f, 0.55f, 0.24f, 0.08f);
        train.offset(0, -0.02f);
        shapes[13] = train;

        Path fire = new Path();
        rrect(fire, U, -0.95f, -0.15f, 0.95f, 0.5f, 0.1f);
        rrect(fire, U, 0.3f, -0.5f, 0.95f, 0.0f, 0.12f);
        rrect(fire, D, 0.5f, -0.4f, 0.85f, -0.1f, 0.05f);
        rrect(fire, U, -0.9f, -0.6f, 0.2f, -0.12f, 0.04f);
        rrect(fire, D, -0.8f, -0.5f, -0.6f, -0.22f, 0.02f);
        rrect(fire, D, -0.5f, -0.5f, -0.3f, -0.22f, 0.02f);
        rrect(fire, D, -0.2f, -0.5f, 0.0f, -0.22f, 0.02f);
        bar(fire, D, -0.9f, 0.12f, 0.2f, 0.12f, 0.05f);
        circ(fire, U, 0.62f, -0.6f, 0.11f);
        rrect(fire, U, 0.56f, -0.6f, 0.68f, -0.45f, 0.01f);
        wheel(fire, -0.5f, 0.5f, 0.27f, 0.1f);
        wheel(fire, 0.6f, 0.5f, 0.27f, 0.1f);
        fire.offset(0, -0.1f);
        shapes[14] = fire;

        Path plane = new Path();
        oval(plane, 0, 0, 0.95f, 0.25f, 0);
        poly(plane, U, -0.9f, -0.05f, -0.95f, -0.7f, -0.65f, -0.7f, -0.35f, -0.05f);
        poly(plane, U, -0.1f, 0.05f, 0.3f, 0.05f, -0.15f, 0.72f, -0.45f, 0.72f);
        poly(plane, U, -0.9f, 0.1f, -0.6f, 0.1f, -0.8f, 0.35f, -0.95f, 0.35f);
        for (int k = 0; k < 4; k++) circ(plane, D, -0.4f + k * 0.28f, -0.03f, 0.07f);
        circ(plane, D, 0.72f, -0.05f, 0.09f);
        plane.offset(0, -0.02f);
        shapes[15] = plane;

        Path boat = new Path();
        poly(boat, U, -0.95f, 0.15f, 0.95f, 0.15f, 0.62f, 0.68f, -0.62f, 0.68f);
        bar(boat, U, 0, -0.9f, 0, 0.1f, 0.08f);
        poly(boat, U, 0.1f, -0.6f, 0.1f, 0.02f, 0.78f, 0.02f);
        poly(boat, U, -0.1f, -0.45f, -0.1f, 0.02f, -0.58f, 0.02f);
        poly(boat, U, 0.0f, -0.92f, 0.3f, -0.8f, 0.0f, -0.68f);
        for (int k = -1; k <= 1; k++) circ(boat, D, k * 0.4f, 0.4f, 0.08f);
        boat.offset(0, 0.0f);
        shapes[16] = boat;

        Path bike = new Path();
        for (int k = -1; k <= 1; k += 2) {
            circ(bike, U, k * 0.62f, 0.3f, 0.42f);
            circ(bike, D, k * 0.62f, 0.3f, 0.31f);
            circ(bike, U, k * 0.62f, 0.3f, 0.07f);
        }
        bar(bike, U, -0.62f, 0.3f, -0.05f, 0.3f, 0.09f);
        bar(bike, U, -0.05f, 0.3f, -0.22f, -0.28f, 0.09f);
        bar(bike, U, -0.62f, 0.3f, -0.22f, -0.28f, 0.09f);
        bar(bike, U, -0.22f, -0.28f, 0.38f, -0.3f, 0.09f);
        bar(bike, U, -0.05f, 0.3f, 0.38f, -0.3f, 0.09f);
        bar(bike, U, 0.38f, -0.3f, 0.62f, 0.3f, 0.09f);
        bar(bike, U, 0.38f, -0.3f, 0.48f, -0.52f, 0.09f);
        bar(bike, U, 0.4f, -0.52f, 0.74f, -0.52f, 0.09f);
        bar(bike, U, -0.22f, -0.28f, -0.25f, -0.4f, 0.09f);
        rrect(bike, U, -0.46f, -0.5f, 0.0f, -0.38f, 0.06f);
        circ(bike, U, -0.05f, 0.3f, 0.1f);
        bike.offset(0, 0.0f);
        shapes[17] = bike;
    }

    private static void starPath(Path p, float ro, float ri) {
        p.reset();
        for (int k = 0; k < 10; k++) {
            double a = k * Math.PI / 5 - Math.PI / 2;
            float r = (k & 1) == 0 ? ro : ri;
            float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r;
            if (k == 0) p.moveTo(x, y); else p.lineTo(x, y);
        }
        p.close();
    }

    // ---------------- layout ----------------

    @Override
    public WindowInsets onApplyWindowInsets(WindowInsets in) {
        int l = 0, t = 0, r = 0, b = 0;
        if (Build.VERSION.SDK_INT >= 28 && in.getDisplayCutout() != null) {
            l = in.getDisplayCutout().getSafeInsetLeft();
            t = in.getDisplayCutout().getSafeInsetTop();
            r = in.getDisplayCutout().getSafeInsetRight();
            b = in.getDisplayCutout().getSafeInsetBottom();
        }
        if (l != insL || t != insT || r != insR || b != insB) {
            insL = l; insT = t; insR = r; insB = b;
            if (getWidth() > 0) { layoutPads(getWidth(), getHeight()); invalidate(); }
        }
        return in;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        layoutPads(w, h);
    }

    /** Lays out inside the cutout-safe area; the background still fills the whole screen. */
    private void layoutPads(int fullW, int fullH) {
        int w = fullW - insL - insR, h = fullH - insT - insB;
        boolean portrait = h >= w;
        float m = Math.min(w, h) * 0.035f;
        float x0, y0, x1 = w, y1 = h;
        int rows;
        if (portrait) {
            cols = 2; rows = 3;
            float strip = Math.min(h * 0.14f, w * 0.26f);
            swR = strip * 0.40f; swX = w / 2f; swY = strip / 2f;
            x0 = 0; y0 = strip;
        } else {
            cols = 3; rows = 2;
            float strip = Math.min(w * 0.14f, h * 0.30f);
            swR = strip * 0.40f; swX = strip / 2f; swY = h / 2f;
            x0 = strip; y0 = 0;
        }
        float cw = (x1 - x0 - m) / cols, ch = (y1 - y0 - m) / rows;
        for (int i = 0; i < PADS; i++) {
            int cc = i % cols, rr = i / cols;
            rect[i].set(x0 + m + cc * cw, y0 + m + rr * ch, x0 + (cc + 1) * cw, y0 + (rr + 1) * ch);
            rect[i].offset(insL, insT);
        }
        swX += insL; swY += insT;
    }

    // ---------------- touch ----------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_POINTER_DOWN) {
            int idx = e.getActionIndex();
            hit(e.getX(idx), e.getY(idx));
        }
        return true;
    }

    private void hit(float x, float y) {
        long now = SystemClock.uptimeMillis();
        float dx = x - swX, dy = y - swY, rr = swR * 1.3f;
        if (dx * dx + dy * dy <= rr * rr) {
            prevMode = mode;
            mode = (mode + 1) % MODES;
            modeStart = now;
            mixer.trigger(SWITCH_SOUND);
            spawnRipple(swX, swY, 0xFFFFFFFF, swR * 3, now, 0);
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            invalidate();
            return;
        }
        for (int i = 0; i < PADS; i++) {
            RectF r = rect[i];
            if (x >= r.left - 4 * dp && x <= r.right + 4 * dp && y >= r.top - 4 * dp && y <= r.bottom + 4 * dp) {
                mixer.trigger(mode * PADS + i);
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                padHit[i] = now;
                int col = COL[mode][i];
                float big = Math.min(r.width(), r.height()) * 0.7f;
                spawnRipple(x, y, col, big, now, 0);
                spawnRipple(x, y, 0xFFFFFFFF, big * 0.8f, now, 90);
                burst(x, y, col, now);
                invalidate();
                return;
            }
        }
    }

    private void spawnRipple(float x, float y, int col, float max, long now, long delay) {
        for (int i = 0; i < MAXR; i++) {
            if (!ron[i]) {
                ron[i] = true; rx[i] = x; ry[i] = y; rcol[i] = col; rmax[i] = max; rt0[i] = now + delay;
                return;
            }
        }
    }

    private void burst(float x, float y, int col, long now) {
        int n = 8 + rnd.nextInt(5);
        for (int k = 0; k < n; k++) {
            int s = freeParticle();
            if (s < 0) break;
            double ang = rnd.nextDouble() * Math.PI * 2;
            float sp = (120 + rnd.nextFloat() * 380) * dp;
            pon[s] = true; px[s] = x; py[s] = y;
            pvx[s] = (float) Math.cos(ang) * sp; pvy[s] = (float) Math.sin(ang) * sp - 150 * dp;
            psz[s] = (5 + rnd.nextFloat() * 7) * dp;
            prot[s] = rnd.nextFloat() * 360;
            pcol[s] = (k % 3 == 0) ? 0xFFFFFFFF : col;
            ptype[s] = (k % 3 == 1) ? T_STAR : T_CIRCLE;
            pt0[s] = now;
        }
        if (mode >= 1) {
            int s = freeParticle();
            if (s >= 0) {
                pon[s] = true; px[s] = x; py[s] = y - 10 * dp;
                pvx[s] = (rnd.nextFloat() - 0.5f) * 60 * dp; pvy[s] = -150 * dp;
                psz[s] = (mode == 1 ? 22 : mode == 2 ? 14 : 20) * dp; prot[s] = 0;
                pcol[s] = mode == 2 ? 0xFFFF80AB : 0xFFFFFFFF;
                ptype[s] = mode == 1 ? T_NOTE : mode == 2 ? T_HEART : T_CLOUD; pt0[s] = now;
            }
        }
    }

    private int freeParticle() {
        for (int i = 0; i < MAXP; i++) if (!pon[i]) return i;
        return -1;
    }

    // ---------------- drawing ----------------

    /** Eased cross-fade progress prevMode -> mode, 0..1. */
    private float modeT(long now) {
        float t = (now - modeStart) / (float) MODE_MS;
        if (t >= 1) return 1;
        if (t < 0) t = 0;
        return t * t * (3 - 2 * t);
    }

    private static int shapeIdx(int m, int i) {
        return SHAPE_BASE[m] + i;
    }

    private void drawShape(Canvas c, int idx, float a) {
        if (a <= 0.01f) return;
        if (idx >= PADS) {
            outlineP.setColor(alpha(0xFF000000, a * 0x55 / 255f));
            animalP.setColor(alpha(0xFFFFFFFF, a * 0.95f));
            c.drawPath(shapes[idx], outlineP);
            c.drawPath(shapes[idx], animalP);
        } else {
            shapeP.setColor(alpha(0xFFFFFFFF, a * 0.95f));
            c.drawPath(shapes[idx], shapeP);
        }
    }

    private static int lerp(int a, int b, float t) {
        int ar = a >>> 24, rr = (a >> 16) & 255, gg = (a >> 8) & 255, bb = a & 255;
        int br = b >>> 24, r2 = (b >> 16) & 255, g2 = (b >> 8) & 255, b2 = b & 255;
        return ((int) (ar + (br - ar) * t) << 24) | ((int) (rr + (r2 - rr) * t) << 16)
                | ((int) (gg + (g2 - gg) * t) << 8) | (int) (bb + (b2 - bb) * t);
    }

    private static int alpha(int col, float a) {
        if (a < 0) a = 0;
        if (a > 1) a = 1;
        return (col & 0xFFFFFF) | ((int) (a * 255) << 24);
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        boolean live = false;
        float mt = modeT(now);
        if (now - modeStart < MODE_MS) live = true;

        c.drawColor(lerp(BG[prevMode], BG[mode], mt));

        // pads
        for (int i = 0; i < PADS; i++) {
            RectF r = rect[i];
            long e = now - padHit[i];
            float s = 1, b = 0;
            if (e < PAD_MS) {
                live = true;
                s = 1 - 0.08f * (float) (Math.exp(-e / 80.0) * Math.cos(e * 0.015));
                b = e < 150 ? 1 - e / 150f : 0;
            }
            int base = lerp(COL[prevMode][i], COL[mode][i], mt);
            int lit = lerp(base, 0xFFFFFFFF, 0.4f * b);
            float cx = r.centerX(), cy = r.centerY();
            float hw = r.width() / 2 * s, hh = r.height() / 2 * s;
            float rad = Math.min(hw, hh) * 0.28f;
            tmp.set(cx - hw, cy - hh + 5 * dp, cx + hw, cy + hh + 5 * dp);
            fill.setColor(lerp(base, 0xFF000000, 0.4f));
            c.drawRoundRect(tmp, rad, rad, fill);
            tmp.set(cx - hw, cy - hh, cx + hw, cy + hh);
            fill.setColor(lit);
            c.drawRoundRect(tmp, rad, rad, fill);
            float u = Math.min(hw, hh) * 0.5f;
            c.save();
            c.translate(cx, cy);
            c.scale(u, u);
            int sp = shapeIdx(prevMode, i), sm = shapeIdx(mode, i);
            if (sp == sm) {
                drawShape(c, sm, 1);
            } else {
                drawShape(c, sp, 1 - mt);
                drawShape(c, sm, mt);
            }
            c.restore();
        }

        // mode switch button
        fill.setColor(0x33FFFFFF);
        c.drawCircle(swX, swY, swR, fill);
        stroke.setColor(0x88FFFFFF);
        stroke.setStrokeWidth(3 * dp);
        c.drawCircle(swX, swY, swR, stroke);
        int np = (prevMode + 1) % MODES, nm = (mode + 1) % MODES; // icon = the NEXT mode
        if (np == nm) {
            drawIcon(c, nm, 1);
        } else {
            drawIcon(c, np, 1 - mt);
            drawIcon(c, nm, mt);
        }

        // ripples
        for (int i = 0; i < MAXR; i++) {
            if (!ron[i]) continue;
            long e = now - rt0[i];
            if (e > RIPPLE_MS) { ron[i] = false; continue; }
            live = true;
            if (e < 0) continue;
            float t = e / (float) RIPPLE_MS;
            float ease = 1 - (1 - t) * (1 - t);
            stroke.setColor(alpha(rcol[i], 1 - t));
            stroke.setStrokeWidth((10 * (1 - t) + 2) * dp);
            c.drawCircle(rx[i], ry[i], 12 * dp + rmax[i] * ease, stroke);
        }

        // particles
        float dt = 0;
        for (int i = 0; i < MAXP; i++) {
            if (!pon[i]) continue;
            boolean glyph = ptype[i] >= T_NOTE;
            long life = glyph ? NOTE_MS : PART_MS;
            long e = now - pt0[i];
            if (e > life) { pon[i] = false; continue; }
            live = true;
            float t = e / (float) life;
            float sec = e / 1000f;
            float x, y;
            if (glyph) {
                x = px[i] + pvx[i] * sec + (float) Math.sin(sec * 6) * 10 * dp;
                y = py[i] + pvy[i] * sec;
            } else {
                x = px[i] + pvx[i] * sec;
                y = py[i] + pvy[i] * sec + 0.5f * 1400 * dp * sec * sec;
            }
            int col = alpha(pcol[i], glyph ? Math.min(1, (1 - t) * 2.5f) : 1 - t * t);
            c.save();
            c.translate(x, y);
            if (ptype[i] == T_CIRCLE) {
                fill.setColor(col);
                c.drawCircle(0, 0, psz[i] * (1 - 0.4f * t), fill);
            } else {
                c.rotate(prot[i] + e * 0.3f);
                float sc = psz[i] * (glyph ? 1 : 1.3f);
                c.scale(sc, sc);
                shapeP.setColor(col);
                c.drawPath(ptype[i] == T_HEART ? shapes[3] : ptype[i] == T_NOTE ? note
                        : ptype[i] == T_CLOUD ? cloud : star, shapeP);
            }
            c.restore();
        }
        shapeP.setColor(0xF2FFFFFF);

        if (live) postInvalidateOnAnimation();
    }

    /** Icon of a mode (0 drum, 1 piano keys, 2 paw, 3 car), centered in the switch button, with the given opacity. */
    private void drawIcon(Canvas c, int kind, float a) {
        if (a <= 0.01f) return;
        int white = alpha(0xFFFFFFFF, a);
        float s = swR * 0.55f;
        if (kind == 2) {
            fill.setColor(white);
            tmp.set(swX - s * 0.55f, swY - s * 0.05f, swX + s * 0.55f, swY + s * 0.85f);
            c.drawOval(tmp, fill);
            float[] tx = {-0.8f, -0.3f, 0.3f, 0.8f}, ty = {-0.1f, -0.62f, -0.62f, -0.1f};
            for (int k = 0; k < 4; k++) {
                tmp.set(swX + tx[k] * s - s * 0.2f, swY + ty[k] * s - s * 0.28f, swX + tx[k] * s + s * 0.2f, swY + ty[k] * s + s * 0.28f);
                c.drawOval(tmp, fill);
            }
        } else if (kind == 1) {
            tmp.set(swX - s, swY - s * 0.8f, swX + s, swY + s * 0.8f);
            fill.setColor(white);
            c.drawRoundRect(tmp, s * 0.15f, s * 0.15f, fill);
            stroke.setColor(alpha(0xFF2B2B2B, a));
            stroke.setStrokeWidth(s * 0.07f);
            for (int k = 1; k < 4; k++) {
                float x = swX - s + k * (2 * s / 4);
                c.drawLine(x, swY - s * 0.8f, x, swY + s * 0.8f, stroke);
            }
            fill.setColor(alpha(0xFF2B2B2B, a));
            for (int k = 1; k < 4; k++) {
                if (k == 2) continue; // gap like real keys
                float x = swX - s + k * (2 * s / 4);
                tmp.set(x - s * 0.13f, swY - s * 0.8f, x + s * 0.13f, swY + s * 0.15f);
                c.drawRect(tmp, fill);
            }
        } else if (kind == 3) {
            fill.setColor(white);
            tmp.set(swX - s, swY - s * 0.05f, swX + s, swY + s * 0.55f);
            c.drawRoundRect(tmp, s * 0.25f, s * 0.25f, fill);
            tmp.set(swX - s * 0.55f, swY - s * 0.6f, swX + s * 0.55f, swY + s * 0.1f);
            c.drawRoundRect(tmp, s * 0.28f, s * 0.28f, fill);
            fill.setColor(alpha(0xFF2B2B2B, a));
            tmp.set(swX - s * 0.38f, swY - s * 0.45f, swX + s * 0.38f, swY - s * 0.05f);
            c.drawRoundRect(tmp, s * 0.12f, s * 0.12f, fill);
            for (int k = -1; k <= 1; k += 2) {
                float wx = swX + k * s * 0.55f, wy = swY + s * 0.55f;
                fill.setColor(alpha(0xFF2B2B2B, a));
                c.drawCircle(wx, wy, s * 0.3f, fill);
                fill.setColor(white);
                c.drawCircle(wx, wy, s * 0.14f, fill);
            }
        } else {
            fill.setColor(white);
            tmp.set(swX - s, swY - s * 0.45f, swX + s, swY + s * 0.2f);
            c.drawOval(tmp, fill);
            tmp.set(swX - s, swY - s * 0.1f + 0, swX + s, swY + s * 0.8f);
            c.drawRoundRect(tmp, s * 0.3f, s * 0.3f, fill);
            tmp.set(swX - s, swY - s * 0.45f, swX + s, swY + s * 0.2f);
            fill.setColor(alpha(0xFFFFD54F, a));
            c.drawOval(tmp, fill);
            stroke.setColor(white);
            stroke.setStrokeWidth(s * 0.14f);
            c.drawLine(swX - s * 0.9f, swY - s * 1.0f, swX - s * 0.1f, swY - s * 0.3f, stroke);
            c.drawLine(swX + s * 0.9f, swY - s * 1.0f, swX + s * 0.1f, swY - s * 0.3f, stroke);
        }
    }
}
