package com.mtfamiliars.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** All keys can be rebound in Options > Controls > Key Binds > "Mahou Tsukai: Familiars". */
public final class Keybinds {
    public static final String CATEGORY = "key.categories.mahou_familiars";

    /** Opens the familiar inventory. Default: G */
    public static final KeyMapping OPEN_INVENTORY = new KeyMapping("key.mahou_familiars.open_inventory",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY);

    /** Look at an entity and press to order NEUTRAL familiars to attack it. Default: V */
    public static final KeyMapping SIGNAL_ATTACK = new KeyMapping("key.mahou_familiars.signal_attack",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);

    /** Leaves "Experience" (remote control) and returns to your body. Default: B */
    public static final KeyMapping EXIT_EXPERIENCE = new KeyMapping("key.mahou_familiars.exit_experience",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY);

    /** Fly down while riding a flying familiar (Shift still dismounts). Default: Left Alt */
    public static final KeyMapping DESCEND = new KeyMapping("key.mahou_familiars.descend",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, CATEGORY);

    /** Switches Od flow on / off. Default: H */
    public static final KeyMapping OD_FLOW = new KeyMapping("key.mahou_familiars.od_flow",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, CATEGORY);

    /** Opens the Od Flow section (body allocation). Default: U */
    public static final KeyMapping OD_SCREEN = new KeyMapping("key.mahou_familiars.od_screen",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, CATEGORY);

    /** Hold to pick how your Od looks from outside (No Leakage / Contained / Mana Leak). Default: Y */
    public static final KeyMapping OD_WHEEL = new KeyMapping("key.mahou_familiars.od_wheel",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Y, CATEGORY);

    private Keybinds() {}
}
