package dev.nookquests;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * A resource pack's {@code assets/nookquests/nookquests/theme.json}: the book's colors by name, {@code "#RRGGBB"}
 * or {@code "#AARRGGBB"} ({@code "brass_dark": "#6E5424"}). Read on the player's side; kept here, apart from the screen,
 * so the server's tests can read one too.
 */
public final class ThemeFile {
    private ThemeFile() {}

    public static final String PATH = "nookquests/theme.json";

    /** The colors {@code json} sets, among {@code names} (lower case); a word in {@code warn} for each it cannot read. */
    public static Map<String, Integer> read(JsonObject json, List<String> names, Consumer<String> warn) {
        Map<String, Integer> colors = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
            String name = entry.getKey().toLowerCase(Locale.ROOT);
            if (!names.contains(name)) {
                warn.accept("the book has no color \"" + entry.getKey() + "\"");
                continue;
            }
            Integer color = entry.getValue().isJsonPrimitive() ? color(entry.getValue().getAsString()) : null;
            if (color == null) {
                warn.accept("\"" + entry.getKey() + "\" is not a color written #RRGGBB or #AARRGGBB: " + entry.getValue());
                continue;
            }
            colors.put(name, color);
        }
        return colors;
    }

    static Integer color(String text) {
        if (!text.startsWith("#") || (text.length() != 7 && text.length() != 9)) {
            return null;
        }
        try {
            long value = Long.parseLong(text.substring(1), 16);
            return (int) (text.length() == 7 ? 0xFF000000L | value : value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
