package com.mtfamiliars.client.od;

import net.minecraft.client.Minecraft;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Your own Od Leak display options (Od Flow menu), saved in config/mahou_familiars-client.properties. */
public final class OdClientSettings {
    /** Most creatures Od Leak marks at once, nearest first; 0 means all of them. */
    public static int espCap = 0;
    /** Show Od Leak films (yours and other players'). */
    public static boolean film = true;
    /** Most Mahou Tsukai blood circles drawn at once, nearest first; 0 means all of them. */
    public static int circleCap = 3;
    /** Furthest Od Leak senses, in blocks; 0 means as far as your max mahou allows. Never beyond that. */
    public static int espRange = 0;

    private static boolean loaded;

    private OdClientSettings() {}

    private static Path file() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("mahou_familiars-client.properties");
    }

    public static void load() {
        if (loaded) return;
        loaded = true;
        try {
            Path f = file();
            if (!Files.exists(f)) return;
            Properties p = new Properties();
            try (Reader r = Files.newBufferedReader(f)) {
                p.load(r);
            }
            espCap = Math.max(0, Integer.parseInt(p.getProperty("espCap", "0").trim()));
            film = Boolean.parseBoolean(p.getProperty("film", "true").trim());
            circleCap = Math.max(0, Integer.parseInt(p.getProperty("circleCap", "3").trim()));
            espRange = Math.max(0, Integer.parseInt(p.getProperty("espRange", "0").trim()));
        } catch (Exception ignored) {
        }
    }

    public static void save() {
        try {
            Path f = file();
            Files.createDirectories(f.getParent());
            Properties p = new Properties();
            p.setProperty("espCap", Integer.toString(espCap));
            p.setProperty("film", Boolean.toString(film));
            p.setProperty("circleCap", Integer.toString(circleCap));
            p.setProperty("espRange", Integer.toString(espRange));
            try (Writer w = Files.newBufferedWriter(f)) {
                p.store(w, "Mahou Familiars client options (Od Flow menu)");
            }
        } catch (Exception ignored) {
        }
    }
}
