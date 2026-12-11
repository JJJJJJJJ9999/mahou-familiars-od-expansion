package com.mtfamiliars.od;

/** How your Od looks from the outside (chosen with the Y wheel). */
public enum LeakMode {
    /** Zero Od overlaps your body: no aura, and other players' Mana Leak can't detect you. */
    NONE("none"),
    /** Od flows over your body (the mana armour aura is visible). */
    CONTAINED("contained"),
    /** Od keeps expanding around you and reveals every creature inside it, even through walls. */
    LEAK("leak");

    public final String key;

    LeakMode(String key) {
        this.key = key;
    }

    public String langKey() {
        return "od.mahou_familiars.mode." + key;
    }

    public static LeakMode byId(int id) {
        LeakMode[] v = values();
        return id >= 0 && id < v.length ? v[id] : CONTAINED;
    }
}
