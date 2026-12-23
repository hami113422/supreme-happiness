package com.arcreactor.launcher;

/** Paced breathing: 4 seconds in, 4 seconds hold, 6 seconds out. Pure maths, no Android. */
public final class Breathing {
    public static final int IN = 0, HOLD = 1, OUT = 2;
    static final float IN_S = 4f, HOLD_S = 4f, OUT_S = 6f;
    static final float CYCLE = IN_S + HOLD_S + OUT_S;

    private Breathing() {}

    private static float pos(float seconds) {
        float p = seconds % CYCLE;
        return p < 0 ? p + CYCLE : p;
    }

    public static int phase(float seconds) {
        float p = pos(seconds);
        if (p < IN_S) return IN;
        if (p < IN_S + HOLD_S) return HOLD;
        return OUT;
    }

    /** How "full" the breath is, 0 (empty) to 1 (full). Eased so it feels smooth. */
    public static float scale(float seconds) {
        float p = pos(seconds);
        float x;
        if (p < IN_S) x = p / IN_S;
        else if (p < IN_S + HOLD_S) return 1f;
        else x = 1f - (p - IN_S - HOLD_S) / OUT_S;
        return (float) (0.5 - 0.5 * Math.cos(Math.PI * x));
    }

    public static int secondsLeft(float seconds) {
        float p = pos(seconds);
        float end = p < IN_S ? IN_S : p < IN_S + HOLD_S ? IN_S + HOLD_S : CYCLE;
        return (int) Math.ceil(end - p);
    }

    public static String label(int phase) {
        switch (phase) {
            case IN: return "Breathe in";
            case HOLD: return "Hold";
            default: return "Breathe out";
        }
    }
}
