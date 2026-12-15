package dev.nookquests.client;

import java.util.Locale;
import java.util.function.Predicate;

/** The name of a new quest's file: what may stand in one, and one to begin with. */
public final class QuestNames {
    public static final int LONGEST = 40;

    private QuestNames() {}

    /** {@code typed} as a file's name may be: lower case letters, figures, {@code _} and {@code -}; spaces become {@code _}, the rest goes. */
    public static String fit(String typed) {
        String name = typed.toLowerCase(Locale.ROOT).replaceAll("\\s+", "_").replaceAll("[^a-z0-9_-]", "");
        return name.length() > LONGEST ? name.substring(0, LONGEST) : name;
    }

    /** A free name made of a quest's {@code title} where its letters can stand in one, else {@code quest_1}, {@code quest_2}... */
    public static String from(String title, Predicate<String> taken) {
        String name = fit(title.strip());
        boolean worded = name.length() >= 2 && title.strip().chars().allMatch(c -> c < 128);
        if (worded && !taken.test(name)) {
            return name;
        }
        String stem = worded ? name.substring(0, Math.min(name.length(), LONGEST - 4)) : "quest";
        int n = worded ? 2 : 1;
        while (taken.test(stem + "_" + n)) {
            n++;
        }
        return stem + "_" + n;
    }
}
