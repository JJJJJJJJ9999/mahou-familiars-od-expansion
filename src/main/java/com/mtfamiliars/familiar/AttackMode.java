package com.mtfamiliars.familiar;

public enum AttackMode {
    /** Only attacks what the owner signals with the attack-signal keybind. */
    NEUTRAL,
    /** Only attacks entities that have attacked the owner. */
    DEFENSIVE,
    /** Attacks every hostile mob nearby. */
    AGGRESSIVE;

    public String translationKey() {
        return "gui.mahou_familiars.attack." + name().toLowerCase();
    }

    public static AttackMode byId(int id) {
        AttackMode[] v = values();
        return id >= 0 && id < v.length ? v[id] : NEUTRAL;
    }
}
