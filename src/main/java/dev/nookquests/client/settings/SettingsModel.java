package dev.nookquests.client.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import org.jspecify.annotations.Nullable;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * What a settings screen of the series ({@code client.gui.settings.SettingsScreen}) shows: groups of settings, each with
 * its config, its row's picture and how its number is shown, and the round steps a number is chosen from. No client
 * class is touched here, so the GameTests read it on a server. Nothing of Nookworks either: the add-ons carry a copy of
 * this file beside their copy of the screen, so that their settings look and work the same with no newer Nookworks asked.
 */
public final class SettingsModel {
    private SettingsModel() {}

    /** Which config a setting is kept in, which says who may change it and when it takes hold. */
    public enum Scope { WORLD, CLIENT, STARTUP }

    /** How a number is shown. */
    public enum Unit { PLAIN, BLOCKS, TIMES, PERCENT, CHANCE, TICKS, STACKS }

    /** A row of a group: a heading over the settings after it, a setting, or a button that opens something. */
    public sealed interface Entry permits Header, Opt, Link {}

    /** A heading, with the picture of what the settings under it are about. */
    public record Header(String key, @Nullable String icon) implements Entry {}

    /** One setting: its value, its config, its row's picture (an item id, or none) and how a number of it is shown. */
    public record Opt(ModConfigSpec.ConfigValue<?> value, ModConfigSpec spec, Scope scope, @Nullable String icon, Unit unit) implements Entry {
        public String key() {
            return this.value.getSpec().getTranslationKey();
        }
    }

    /** A row with a button that opens another screen: its name, with {@code .desc} its explanation; the screen knows what it opens. */
    public record Link(String key, @Nullable String icon) implements Entry {}

    /** A group of settings, under an item's picture: its rows, headings among them; {@code columns}: its switches two abreast. */
    public record Group(String id, String icon, List<Entry> entries, boolean columns) {
        public Group(String id, String icon, List<Entry> entries) {
            this(id, icon, entries, false);
        }

        public List<Opt> opts() {
            return this.entries.stream().filter(e -> e instanceof Opt).map(e -> (Opt) e).toList();
        }
    }

    /** Round values from a setting's least to its most: whole steps for a short range, 1-2-5 for a long one. */
    public static List<Double> steps(Opt opt) {
        ModConfigSpec.Range<?> range = opt.value().getSpec().getRange();
        double min = ((Number) range.getMin()).doubleValue();
        double max = ((Number) range.getMax()).doubleValue();
        boolean whole = opt.value() instanceof ModConfigSpec.IntValue;
        TreeSet<Double> out = new TreeSet<>();
        out.add(min);
        out.add(max);
        out.add(((Number) opt.value().getDefault()).doubleValue());
        if (opt.spec().isLoaded()) {
            out.add(((Number) opt.value().get()).doubleValue()); // (a client config is not loaded on a server)
        }
        if (opt.unit() == Unit.CHANCE) {
            for (int i = 0; i <= 20; i++) {
                out.add(min + (max - min) * i / 20.0);
            }
        } else if (whole && max - min <= 40) {
            for (double v = min; v <= max; v++) {
                out.add(v);
            }
        } else if (opt.unit() == Unit.PERCENT) {
            for (double v = Math.ceil(min / 5) * 5; v <= max; v += 5) {
                out.add(v);
            }
        } else if (!whole && max / Math.max(min, 1e-9) <= 4) {
            for (double v = Math.ceil(min * 4) / 4; v <= max + 1e-9; v += 0.25) {
                out.add(Math.round(v * 100) / 100.0);
            }
        } else {
            for (double decade = 1e-2; decade <= max * 10; decade *= 10) {
                for (double m : new double[] {1, 1.5, 2, 3, 5, 7.5}) {
                    double v = m * decade;
                    if (v >= min && v <= max && (!whole || v == Math.rint(v))) {
                        out.add(v);
                    }
                }
            }
        }
        return new ArrayList<>(out);
    }
}
