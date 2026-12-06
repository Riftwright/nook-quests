package dev.nookquests.client;

import java.io.Reader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.gson.JsonParser;

import dev.nookquests.NookQuests;
import dev.nookquests.ThemeFile;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

/**
 * The book's colors from resource packs: every {@code assets/nookquests/nookquests/theme.json}, the lowest pack first,
 * sets {@link Look}'s colors by name; what none sets keeps the mod's own.
 */
final class Theme implements ResourceManagerReloadListener {
    static final Identifier ID = NookQuests.id("theme");

    /** Look's colors: every static int field that is not final. */
    private static final Map<String, Field> FIELDS = new LinkedHashMap<>();
    private static final Map<String, Integer> DEFAULTS = new LinkedHashMap<>();

    static {
        for (Field field : Look.class.getDeclaredFields()) {
            int modifiers = field.getModifiers();
            if (field.getType() == int.class && Modifier.isStatic(modifiers) && !Modifier.isFinal(modifiers)) {
                field.setAccessible(true);
                String name = field.getName().toLowerCase(Locale.ROOT);
                FIELDS.put(name, field);
                try {
                    DEFAULTS.put(name, field.getInt(null));
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        }
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<String, Integer> colors = new LinkedHashMap<>(DEFAULTS);
        List<String> names = new ArrayList<>(FIELDS.keySet());
        for (Resource resource : manager.getResourceStack(NookQuests.id(ThemeFile.PATH))) {
            try (Reader reader = resource.openAsReader()) {
                colors.putAll(ThemeFile.read(JsonParser.parseReader(reader).getAsJsonObject(), names,
                        why -> NookQuests.LOGGER.warn("Book colors in {}: {}", resource.sourcePackId(), why)));
            } catch (Exception e) {
                NookQuests.LOGGER.warn("Book colors in {} cannot be read: {}", resource.sourcePackId(), e.toString());
            }
        }
        ClientQuests.relabel(); // (the language may be what changed)
        // a pack that recolors the brass and not the chosen row's tint has the row follow its brass (not stay gold)
        if (colors.get("row_chosen").equals(DEFAULTS.get("row_chosen")) && !colors.get("brass_lit").equals(DEFAULTS.get("brass_lit"))) {
            colors.put("row_chosen", 0x50000000 | colors.get("brass_lit") & 0xFFFFFF);
        }
        colors.forEach((name, color) -> {
            try {
                FIELDS.get(name).setInt(null, color);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        });
    }
}
