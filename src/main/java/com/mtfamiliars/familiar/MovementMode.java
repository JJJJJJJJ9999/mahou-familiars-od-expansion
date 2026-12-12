package com.mtfamiliars.familiar;

public enum MovementMode {
    FOLLOW,
    STAY;

    public String translationKey() {
        return "gui.mahou_familiars.movement." + name().toLowerCase();
    }

    public static MovementMode byId(int id) {
        MovementMode[] v = values();
        return id >= 0 && id < v.length ? v[id] : FOLLOW;
    }
}
