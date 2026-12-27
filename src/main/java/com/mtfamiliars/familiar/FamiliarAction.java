package com.mtfamiliars.familiar;

/** Actions the client can request from the familiar inventory / control panel. */
public enum FamiliarAction {
    SUMMON(false),
    DISMISS(false),
    CALL_BACK(true),
    FOLLOW(true),
    STAY(true),
    NEUTRAL(true),
    DEFENSIVE(true),
    AGGRESSIVE(true),
    EXCHANGE(false),
    EXPERIENCE(false),
    RELEASE(false),
    STOP_EXPERIENCE(false),
    /** Inventory-wide: summon every resting familiar (fallen ones appear as ghosts). */
    SUMMON_ALL(false),
    /** Inventory-wide: send every familiar on the field back to its parchment. */
    DISMISS_ALL(false),
    /** Inventory-wide: revive every fallen familiar, paying mahou for each. */
    REVIVE_ALL(false);

    /** Whether the action may be sent without a familiar id to apply to every familiar on the field. */
    public final boolean bulk;

    FamiliarAction(boolean bulk) {
        this.bulk = bulk;
    }

    public boolean global() {
        return this == SUMMON_ALL || this == DISMISS_ALL || this == REVIVE_ALL;
    }

    public static FamiliarAction byId(int id) {
        FamiliarAction[] v = values();
        return id >= 0 && id < v.length ? v[id] : STOP_EXPERIENCE;
    }
}
