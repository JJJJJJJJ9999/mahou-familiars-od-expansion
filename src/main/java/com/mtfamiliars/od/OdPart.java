package com.mtfamiliars.od;

/** The four body parts Od can be channelled into. The order is also the order used in packets and saved data. */
public enum OdPart {
    HEAD("head"),
    TORSO("torso"),
    ARMS("arms"),
    LEGS("legs");

    public final String key;

    OdPart(String key) {
        this.key = key;
    }

    public String langKey() {
        return "od.mahou_familiars.part." + key;
    }

    public static OdPart byId(int id) {
        OdPart[] v = values();
        return id >= 0 && id < v.length ? v[id] : HEAD;
    }
}
