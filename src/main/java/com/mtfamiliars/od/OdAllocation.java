package com.mtfamiliars.od;

import java.util.Arrays;

/**
 * How Od is split between head, torso, arms and legs: whole percentages, each 0..100. Each part is set on its own;
 * the total may be under 100 (some Od left unused) but a split over 100 is never saved (see {@link #valid()}).
 * Immutable: every change returns a new allocation.
 */
public final class OdAllocation {
    public static final int PARTS = 4;
    public static final OdAllocation BALANCED = new OdAllocation(new int[]{25, 25, 25, 25});
    /** Share given to the chosen part by the focus presets; the rest is split evenly. */
    public static final int FOCUS_SHARE = 70;

    private final int[] pct;

    private OdAllocation(int[] pct) {
        this.pct = pct;
    }

    /** Exactly these 4 values (each clamped to 0..100), even if they add up to more than 100. */
    public static OdAllocation raw(int[] values) {
        if (values == null || values.length != PARTS) return BALANCED;
        int[] v = new int[PARTS];
        for (int i = 0; i < PARTS; i++) v[i] = Math.max(0, Math.min(100, values[i]));
        return new OdAllocation(v);
    }

    /** For loading saved data: like {@link #raw}, but a total over 100 is scaled down to 100. */
    public static OdAllocation of(int[] values) {
        if (values == null || values.length != PARTS) return BALANCED;
        int[] v = new int[PARTS];
        long sum = 0;
        for (int i = 0; i < PARTS; i++) {
            v[i] = Math.max(0, Math.min(100, values[i]));
            sum += v[i];
        }
        if (sum <= 100) return new OdAllocation(v);
        double[] weights = new double[PARTS];
        for (int i = 0; i < PARTS; i++) weights[i] = v[i];
        return new OdAllocation(distribute(100, weights));
    }

    /** All Od in one part bar a small, even remainder ("Arms", "Legs"... presets). */
    public static OdAllocation focus(OdPart part) {
        int[] v = new int[PARTS];
        int rest = (100 - FOCUS_SHARE) / (PARTS - 1);
        Arrays.fill(v, rest);
        v[part.ordinal()] = 100 - rest * (PARTS - 1);
        return new OdAllocation(v);
    }

    /** 100% of Od in one part (used to show what a part gives at full flow). */
    public static OdAllocation focusAll(OdPart part) {
        int[] v = new int[PARTS];
        v[part.ordinal()] = 100;
        return new OdAllocation(v);
    }

    public int get(OdPart part) {
        return pct[part.ordinal()];
    }

    /** 0..1 share of Od flowing through this part. */
    public double fraction(OdPart part) {
        return pct[part.ordinal()] / 100.0;
    }

    public int[] toArray() {
        return pct.clone();
    }

    /** Sets one part to {@code value}% and leaves the others alone (this is what dragging one slider does). */
    public OdAllocation with(OdPart part, int value) {
        int[] v = pct.clone();
        v[part.ordinal()] = Math.max(0, Math.min(100, value));
        return new OdAllocation(v);
    }

    /** Sum of all four parts. */
    public int total() {
        int t = 0;
        for (int v : pct) t += v;
        return t;
    }

    /** A split can only be used / saved if it adds up to 100% or less. */
    public boolean valid() {
        return total() <= 100;
    }

    /** Splits {@code total} into whole numbers proportional to the weights (largest remainder method). */
    private static int[] distribute(int total, double[] weights) {
        int[] out = new int[weights.length];
        double sum = 0;
        for (double w : weights) sum += w;
        if (sum <= 0 || total <= 0) return out;
        double[] rem = new double[weights.length];
        int given = 0;
        for (int i = 0; i < weights.length; i++) {
            double exact = total * weights[i] / sum;
            out[i] = (int) Math.floor(exact);
            rem[i] = weights[i] > 0 ? exact - out[i] : -1;
            given += out[i];
        }
        while (given < total) {
            int best = -1;
            for (int i = 0; i < weights.length; i++) if (rem[i] >= 0 && (best < 0 || rem[i] > rem[best])) best = i;
            if (best < 0) break;
            out[best]++;
            rem[best] = -1;
            given++;
            if (given < total && allUsed(rem)) for (int i = 0; i < weights.length; i++) if (weights[i] > 0) rem[i] = 0;
        }
        return out;
    }

    private static boolean allUsed(double[] rem) {
        for (double r : rem) if (r >= 0) return false;
        return true;
    }

    /** Which preset this matches, for highlighting the preset buttons; null if custom. */
    public String presetName() {
        if (equals(BALANCED)) return "balanced";
        for (OdPart p : OdPart.values()) if (equals(focus(p))) return p.key;
        return null;
    }

    public String shortString() {
        return "H" + pct[0] + " T" + pct[1] + " A" + pct[2] + " L" + pct[3];
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof OdAllocation a && Arrays.equals(pct, a.pct);
    }

    @Override
    public int hashCode() {
        return Arrays.hashCode(pct);
    }
}
