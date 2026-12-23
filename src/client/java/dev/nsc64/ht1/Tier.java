package dev.nsc64.ht1;

import java.util.Locale;

/**
 * How strong the bot is: HT1 (max power) down to LT5 (barely a bot).
 * Higher rank = better. Each tier gates techniques and scales aim,
 * reaction time and error rate.
 */
public enum Tier {
    HT1(10), HT2(9), HT3(8), HT4(7), HT5(6),
    LT1(5), LT2(4), LT3(3), LT4(2), LT5(1);

    /** Strongest first. */
    public static final Tier[] LADDER = {HT1, HT2, HT3, HT4, HT5, LT1, LT2, LT3, LT4, LT5};

    public final int rank;

    Tier(int rank) {
        this.rank = rank;
    }

    public static Tier byName(String name) {
        try {
            return valueOf(name.toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return HT1;
        }
    }

    private int index() {
        for (int i = 0; i < LADDER.length; i++) {
            if (LADDER[i] == this) {
                return i;
            }
        }
        return 0;
    }

    /** Next weaker tier (wraps around to HT1 from LT5). */
    public Tier weaker() {
        return LADDER[(index() + 1) % LADDER.length];
    }

    /** Next stronger tier. */
    public Tier stronger() {
        return LADDER[(index() + LADDER.length - 1) % LADDER.length];
    }

    /** True when this tier is at least as good as the given rank. */
    public boolean allows(int rankNeeded) {
        return rank >= rankNeeded;
    }

    // ---- scaling ----

    public double aimCap() {
        return 6 + rank * 2.6; // LT5 ~8.6 deg/tick, HT1 32
    }

    public int reactionMin() {
        return 2 + (10 - rank);
    }

    public int reactionMax() {
        return reactionMin() + 3 + (10 - rank);
    }

    /** Chance per tick to deliberately hesitate instead of swinging. */
    public double missChance() {
        return (10 - rank) * 0.02;
    }

    @Override
    public String toString() {
        return name();
    }
}
