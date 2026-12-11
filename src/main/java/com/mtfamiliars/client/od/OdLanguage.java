package com.mtfamiliars.client.od;

import net.minecraft.client.resources.language.I18n;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renames "mana" to "Od" everywhere in Mahou Tsukai's text (items, spells, compendium, advancements). Wraps the
 * loaded language after every resource reload, so it follows language changes; other mods' text is untouched.
 */
public final class OdLanguage extends Language {
    private static final Pattern MANA = Pattern.compile("(?:(?<=%n)|\\b)(Mana|mana|MANA)\\b");
    private final Language inner;

    private OdLanguage(Language inner) {
        this.inner = inner;
    }

    public static void install() {
        Language current = Language.getInstance();
        if (current instanceof OdLanguage) return;
        OdLanguage wrapped = new OdLanguage(current);
        Language.inject(wrapped);
        // I18n.get(...) keeps its own reference to the language.
        try {
            for (Field f : I18n.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && Language.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    f.set(null, wrapped);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean applies(String key) {
        return key.contains("mahoutsukai") || key.startsWith("advancements.");
    }

    public static String rename(String text) {
        if (text == null || text.isEmpty()) return text;
        Matcher m = MANA.matcher(text);
        if (!m.find()) return text;
        StringBuilder sb = new StringBuilder(text.length());
        do {
            String w = m.group(1);
            String od = w.equals("MANA") ? "OD" : (Character.isUpperCase(w.charAt(0)) ? "Od" : "od");
            m.appendReplacement(sb, od);
        } while (m.find());
        m.appendTail(sb);
        return sb.toString();
    }

    @Override
    public String getOrDefault(String key, String fallback) {
        String v = inner.getOrDefault(key, fallback);
        return applies(key) ? rename(v) : v;
    }

    @Override
    public boolean has(String key) {
        return inner.has(key);
    }

    @Override
    public boolean isDefaultRightToLeft() {
        return inner.isDefaultRightToLeft();
    }

    @Override
    public FormattedCharSequence getVisualOrder(FormattedText text) {
        return inner.getVisualOrder(text);
    }
}
