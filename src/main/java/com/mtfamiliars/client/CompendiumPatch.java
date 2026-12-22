package com.mtfamiliars.client;

import com.mtfamiliars.MahouFamiliars;
import net.minecraft.client.gui.screens.Screen;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.*;

/**
 * Adds the "Familiarise" and "Spawn Boundary" spell pages to the Mahou Tsukai Knowledge Compendium.
 * <p>
 * The compendium ({@code stepsword.mahoutsukai.item.guide.GuidebookInstance}) builds its page list every time the
 * book is opened. When its first screen ({@code PageGui}) is about to open, we append a real Mahou Tsukai
 * {@code SpellPage} (so it shows the catalyst icons and "Cloth Required" exactly like built-in spells) and rebuild
 * the table-of-contents pages so the entry is listed and clickable.
 */
public final class CompendiumPatch {
    private static final int ENTRIES_PER_CONTENTS_PAGE = 28; // matches Mahou Tsukai's own contents layout
    private static final Set<Object> PATCHED = Collections.newSetFromMap(new WeakHashMap<>());

    private static boolean initialised;
    private static boolean available;
    private static Class<?> pageGuiClass;
    private static Method getGuidebook;
    private static Method getPages;
    private static Method getContentsCount;
    private static Method makeRecipe;
    private static Field needsCloth;
    private static Field powderedGold;
    private static Field powderedEye;
    private static Field powderedEmerald;
    private static Field powderedEnder;
    private static Constructor<?> spellPageCtor;
    private static Constructor<?> contentsPageCtor;

    private CompendiumPatch() {}

    private static void init() {
        if (initialised) return;
        initialised = true;
        try {
            pageGuiClass = Class.forName("stepsword.mahoutsukai.render.gui.guide.PageGui");
            getGuidebook = pageGuiClass.getMethod("getGuidebook");
            Class<?> book = Class.forName("stepsword.mahoutsukai.item.guide.GuidebookInstance");
            getPages = book.getMethod("getPages");
            getContentsCount = book.getMethod("getContentsCount");
            Class<?> registrar = Class.forName("stepsword.mahoutsukai.block.spells.MahoujinRecipeRegistrar");
            makeRecipe = registrar.getMethod("makeRecipe", String.class, String.class, String.class);
            needsCloth = registrar.getField("needsCloth");
            powderedGold = registrar.getField("POWDERED_GOLD");
            powderedEye = registrar.getField("POWDERED_EYE");
            powderedEmerald = registrar.getField("POWDERED_EMERALD");
            powderedEnder = registrar.getField("POWDERED_ENDER");
            Class<?> list = Class.forName("stepsword.mahoutsukai.util.UnorderedList");
            spellPageCtor = Class.forName("stepsword.mahoutsukai.item.guide.SpellPage").getConstructor(String.class, list, String.class);
            contentsPageCtor = Class.forName("stepsword.mahoutsukai.item.guide.ContentsPage").getConstructor(ArrayList.class, int.class, int.class);
            available = true;
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.warn("Could not hook the Mahou Tsukai compendium; the Familiarise page will be missing", t);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void onScreenOpening(Screen screen) {
        if (screen == null) return;
        init();
        if (!available || !pageGuiClass.isInstance(screen)) return;
        try {
            Object book = getGuidebook.invoke(screen);
            if (book == null || PATCHED.contains(book)) return;
            PATCHED.add(book);

            int contents = (Integer) getContentsCount.invoke(book);
            if (contents < 4) return; // the "Mandated Funbook" uses the same classes; only patch the real compendium

            ArrayList pages = (ArrayList) getPages.invoke(book);
            String gold = (String) powderedGold.get(null);
            String eye = (String) powderedEye.get(null);
            Object recipe = makeRecipe.invoke(null, gold, gold, eye);
            // Only used by the page to show "Cloth Required"; no spell block is registered for this recipe.
            ((Map) needsCloth.get(null)).put(recipe, Boolean.TRUE);

            Object page = spellPageCtor.newInstance("mahou_familiars.book.familiarise.name", recipe, "mahou_familiars.book.familiarise.desc");
            pages.add(page);

            // Spawn boundary: cloth optional (with it you get the scroll, without it the circle activates in place).
            Object spawnRecipe = makeRecipe.invoke(null, powderedEmerald.get(null), powderedEnder.get(null), gold);
            ((Map) needsCloth.get(null)).put(spawnRecipe, Boolean.FALSE);
            pages.add(spellPageCtor.newInstance("mahou_familiars.book.spawn.name", spawnRecipe, "mahou_familiars.book.spawn.desc"));

            // Rebuild the table of contents so the new page is listed.
            ArrayList nonContents = new ArrayList(pages.subList(contents, pages.size()));
            for (int i = 0; i < contents; i++) {
                pages.set(i, contentsPageCtor.newInstance(nonContents, i * ENTRIES_PER_CONTENTS_PAGE, (i + 1) * ENTRIES_PER_CONTENTS_PAGE));
            }
        } catch (Throwable t) {
            MahouFamiliars.LOGGER.warn("Failed to add the Familiarise page to the Mahou Tsukai compendium", t);
            available = false;
        }
    }
}
