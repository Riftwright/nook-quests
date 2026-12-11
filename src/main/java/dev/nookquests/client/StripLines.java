package dev.nookquests.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.minecraft.util.FormattedCharSequence;

/**
 * The lines the strip over the book's map shows under a name: each text on lines of its own, as many rows as there are,
 * the last ending in an ellipsis when anything is left out (the page says it whole). Of plain strings, so a test can
 * try it.
 */
public final class StripLines {
    private StripLines() {}

    public static final String ELLIPSIS = "…";

    /** A line shown: which of the texts it is from, and its words. */
    public record Line(int text, String words) {}

    /**
     * {@code texts} broken by {@code wrap} into lines, the first {@code rows} of them; if any are left out, the last one
     * shown ends in an ellipsis, cut short so it is no wider than {@code width} as {@code measure} measures.
     */
    public static List<Line> fold(List<String> texts, int rows, Function<String, List<String>> wrap, ToIntFunction<String> measure, int width) {
        List<Line> all = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            for (String words : wrap.apply(texts.get(i))) {
                all.add(new Line(i, words));
            }
        }
        if (all.size() <= rows) {
            return all;
        }
        List<Line> shown = new ArrayList<>(all.subList(0, rows));
        if (rows > 0) {
            Line last = shown.getLast();
            String words = last.words().stripTrailing();
            while (!words.isEmpty() && measure.applyAsInt(words + ELLIPSIS) > width) {
                words = words.substring(0, words.offsetByCodePoints(words.length(), -1)).stripTrailing();
            }
            shown.set(rows - 1, new Line(last.text(), words + ELLIPSIS));
        }
        return shown;
    }

    /** The characters of a line the game broke, without their styles. */
    static String plain(FormattedCharSequence line) {
        StringBuilder words = new StringBuilder();
        line.accept((index, style, codePoint) -> {
            words.appendCodePoint(codePoint);
            return true;
        });
        return words.toString();
    }
}
