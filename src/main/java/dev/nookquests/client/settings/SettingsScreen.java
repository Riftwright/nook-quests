package dev.nookquests.client.settings;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;

import dev.nookquests.client.settings.SettingsModel;
import dev.nookquests.client.settings.SettingsModel.Entry;
import dev.nookquests.client.settings.SettingsModel.Group;
import dev.nookquests.client.settings.SettingsModel.Header;
import dev.nookquests.client.settings.SettingsModel.Link;
import dev.nookquests.client.settings.SettingsModel.Opt;
import dev.nookquests.client.settings.SettingsModel.Scope;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

/**
 * The series' settings screen: every setting of a mod's configs in groups by what it is about, on the workshop's wall
 * ({@link SettingsLook}). The groups down the left under a box that searches them all; the group's settings on the right,
 * a switch, a choice or a slider each, with a small arrow back to the default beside what was changed; under them the one
 * the pointer is on, with its explanation, where it is kept and its default.
 * <p>
 * The world's settings follow NeoForge's rules for a synced config: changed in a world of one's own, not while on a
 * server or with the world open to LAN - they are the server's then, shown but not changed. Out of a world (the title
 * screen) NeoForge has not loaded them at all: their defaults are shown, greyed, and nothing reads or writes them (it
 * threw and closed the game, the 1.8 review). Changes are written as the screen closes; one read at start says so.
 * NeoForge's own list stays one button away.
 * <p>
 * Nothing here is Nookworks' own: a mod gives its groups and {@code texts} (the prefix of this screen's words in its
 * language files) and overrides what it does differently. The add-ons carry a copy.
 */
public abstract class SettingsScreen extends ListScreen {
    private static final int MAX_H = 330;
    private static final int CONTROL_H = 14;

    private final ModContainer mod;
    private final @Nullable Screen parent;
    private final String texts;
    private final List<Group> groups;
    private int group;
    private String query = "";
    private @Nullable Entry shown;
    private final Set<ModConfigSpec> changed = new HashSet<>();
    private @Nullable EditBox search;
    /** The arrow back is to come or go beside a setting: the rows are made again once the pointer lets go. */
    private boolean later;

    /** The heading each setting on show stands under, to name it whole. */
    private final Map<Entry, Component> under = new IdentityHashMap<>();

    // the rooms, set as the screen is laid out
    private int top;
    private int bottom;
    private int left;
    private int groupW;

    protected SettingsScreen(ModContainer mod, @Nullable Screen parent, Component title, String texts, List<Group> groups) {
        super(title);
        this.mod = mod;
        this.parent = parent;
        this.texts = texts;
        this.groups = groups;
    }

    /** This screen opened on the group {@code id}, where there is one. */
    public SettingsScreen showing(String id) {
        for (int i = 0; i < this.groups.size(); i++) {
            if (this.groups.get(i).id().equals(id)) {
                this.group = i;
            }
        }
        return this;
    }

    // ---- what a mod may do its own way

    /** An on/off setting was switched: {@link #set} it, after asking where that needs asking. */
    protected void switchTo(Opt opt, boolean on) {
        this.set(opt, on);
    }

    /** A {@link Link}'s button was pressed. */
    protected void open(Link link) {}

    /** Why a link opens nothing now, or null when it does. */
    protected @Nullable Component shut(Link link) {
        return null;
    }

    /** Draws a setting's picture {@code h} high with its top left at (x, y); how wide it came out, 0 for none. */
    protected int picture(GuiGraphicsExtractor g, Opt opt, int x, int y, int h) {
        return 0;
    }

    /** Whether something read at the game's start now differs from what the game started with. */
    protected boolean restartNeeded() {
        return false;
    }

    // ---- laying it out

    protected Component text(String key, Object... args) {
        return Component.translatable(this.texts + key, args);
    }

    @Override
    protected void init() {
        this.clearWidgets();
        this.lines.clear();
        int w = Math.min(this.width - 2 * PAD, MAX_W);
        int h = Math.min(this.height - SettingsLook.TOP - PAD, MAX_H);
        this.left = (this.width - w) / 2;
        this.top = SettingsLook.TOP + (this.height - SettingsLook.TOP - PAD - h) / 2;
        this.bottom = this.top + h;
        this.groupW = Math.max(98, Math.min(144, w * 31 / 100));
        int note = Math.max(66, Math.min(86, h * 28 / 100)); // (four lines of an explanation in a small window)
        this.frame(this.left + this.groupW + 5, w - this.groupW - 5, this.top + 7, this.bottom - 6, note);

        int x = this.left + 6;
        int inner = this.groupW - 12;
        this.search = new EditBox(this.font, x + 13, this.top + 10, inner - 16, 10, this.text("search"));
        this.search.setBordered(false);
        this.search.setMaxLength(40);
        this.search.setValue(this.query);
        this.search.setHint(this.text("search").copy().withStyle(ChatFormatting.DARK_GRAY));
        this.search.setResponder(value -> {
            if (!value.equals(this.query)) {
                this.query = value;
                this.scroll = 0;
                this.shown = null;
                this.rows();
            }
        });
        this.addRenderableWidget(this.search);
        int foot = this.bottom - 6 - 16;
        int y = this.top + 25;
        int step = Math.min(19, (foot - 4 - y) / Math.max(1, this.groups.size()));
        for (int i = 0; i < this.groups.size(); i++) {
            Group g = this.groups.get(i);
            int index = i;
            this.addRenderableWidget(new SettingsLook.GroupKey(x, y, inner, step, this.text("group." + g.id()), stack(g.icon()),
                    () -> this.group == index && this.query.isBlank(), () -> this.show(index)));
            y += step;
        }
        SettingsLook.ListKey all = new SettingsLook.ListKey(x, foot, 16, this.text("all"),
                () -> this.minecraft.gui.setScreen(new ConfigurationScreen(this.mod, this)));
        all.setTooltip(Tooltip.create(this.text("all.tooltip")));
        this.addRenderableWidget(all);
        this.addRenderableWidget(new SettingsLook.Key(x + 19, foot, inner - 19, 16, CommonComponents.GUI_DONE, this::onClose));
        this.rows();
    }

    private void show(int index) {
        this.group = index;
        this.scroll = 0;
        this.shown = null;
        this.query = "";
        if (this.search != null) {
            this.search.setValue("");
        }
        this.rows();
    }

    /** The list's rows again: another group, another search, or a setting put back. */
    private void rows() {
        this.clearLines();
        this.under.clear();
        String wanted = this.query.strip().toLowerCase(Locale.ROOT);
        if (!wanted.isEmpty()) {
            for (Group g : this.groups) {
                this.group(g, wanted);
            }
        } else if (!this.groups.isEmpty()) {
            this.group(this.groups.get(this.group), wanted);
        }
        this.linesDone();
    }

    /** Adds a group's rows under those there are: all of them, or while searching ({@code wanted}) the ones found. */
    private void group(Group g, String wanted) {
        boolean searching = !wanted.isEmpty();
        Component groupName = this.text("group." + g.id());
        Header header = null;
        Header written = null;
        boolean any = false;
        int y = this.contentH();
        int col = 0;
        for (Entry entry : g.entries()) {
            if (entry instanceof Header h) {
                header = h;
                continue;
            }
            if (searching && !this.matches(entry, header, groupName, wanted)) {
                continue;
            }
            Component headerName = header == null ? null : Component.translatable(header.key());
            if (header != written || searching && !any) {
                y += col == 1 ? ROW : 0;
                col = 0;
                y += y == 0 ? 0 : 3; // a little air over each heading but the first
                Component words = headerName == null ? groupName : searching ? groupName.copy().append(" › ").append(headerName) : headerName;
                String icon = header != null && header.icon() != null ? header.icon() : searching ? g.icon() : null;
                this.lines.add(new Line(null, words, icon, true, null, null, this.listX, this.listW, y, HEADING));
                y += HEADING;
                written = header;
            }
            any = true;
            if (headerName != null) {
                this.under.put(entry, headerName);
            }
            boolean half = g.columns() && entry instanceof Opt opt && opt.value() instanceof ModConfigSpec.BooleanValue
                    && this.fitsHalf(Component.translatable(opt.key()));
            if (!half && col == 1) {
                y += ROW;
                col = 0;
            }
            int w = half ? this.halfW() : this.listW;
            this.lines.add(this.line(entry, this.listX + (col == 1 ? w + 8 : 0), w, y));
            if (half && col == 0) {
                col = 1;
            } else {
                col = 0;
                y += ROW;
            }
        }
    }

    /** Whether a search finds {@code entry}: in its name, its heading's or group's, its explanation, or its name in the file. */
    private boolean matches(Entry entry, @Nullable Header header, Component groupName, String wanted) {
        StringBuilder words = new StringBuilder(groupName.getString());
        if (header != null) {
            words.append('\n').append(Component.translatable(header.key()).getString());
        }
        String key = key(entry);
        String file = key.substring(key.indexOf('.') + 1);
        words.append('\n').append(Component.translatable(key).getString()).append('\n').append(explanation(entry).getString());
        words.append('\n').append(file).append('\n').append(file.replaceAll("([A-Z])", " $1"));
        String all = words.toString().toLowerCase(Locale.ROOT);
        return SettingsGroups.finds(all, wanted);
    }

    private Line line(Entry entry, int x, int w, int y) {
        if (!(entry instanceof Opt opt)) {
            Link link = (Link) entry;
            SettingsLook.Key key = new SettingsLook.Key(x + w - CONTROL, 0, CONTROL, CONTROL_H, this.text("open"), () -> this.open(link));
            key.active = this.shut(link) == null;
            return new Line(entry, Component.translatable(link.key()), link.icon(), false, key, null, x, w, y, ROW);
        }
        boolean editable = this.editable(opt);
        AbstractWidget widget = this.control(opt, x, w);
        widget.active = widget.active && editable;
        SettingsLook.Reset reset = null;
        if (editable && !Objects.equals(now(opt), opt.value().getDefault())) {
            int taken = widget instanceof SettingsLook.Switch ? SettingsLook.Switch.W : CONTROL;
            Component name = this.text("reset", this.valueText(opt, opt.value().getDefault()));
            reset = new SettingsLook.Reset(x + w - taken - SettingsLook.Reset.SIZE - 3, 0, name, () -> {
                this.set(opt, opt.value().getDefault());
                this.later = true;
            });
            reset.setTooltip(Tooltip.create(name));
        }
        return new Line(entry, Component.translatable(opt.key()), opt.icon(), false, widget, reset, x, w, y, ROW);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_F && event.hasControlDown() && this.search != null) {
            this.setFocused(this.search);
            return true;
        }
        return super.keyPressed(event);
    }

    // ---- the settings

    /** The world's settings are the server's while on one, or while this world is open to LAN (NeoForge's rule). */
    protected boolean editable(Opt opt) {
        return opt.spec().isLoaded() && (opt.scope() != Scope.WORLD || this.lockedWhy() == null);
    }

    private @Nullable Component lockedWhy() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCurrentServer() != null && !mc.hasSingleplayerServer()) {
            return this.text("locked.online");
        }
        // (not NeoForge's rule for a world open to LAN: this mod's rules are this game's own file, sent to no one)
        return null;
    }

    /**
     * What a setting is now: its default while its config is not loaded (the world's, out of a world); a start-up one as
     * it is set, which the game takes up at its next start.
     */
    protected static Object now(Opt opt) {
        if (!opt.spec().isLoaded()) {
            return opt.value().getDefault();
        }
        return opt.scope() == Scope.STARTUP ? opt.value().getRaw() : opt.value().get();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    protected final void set(Opt opt, Object value) {
        boolean wasDefault = Objects.equals(now(opt), opt.value().getDefault());
        ((ModConfigSpec.ConfigValue) opt.value()).set(value);
        this.changed.add(opt.spec());
        this.later |= wasDefault != Objects.equals(now(opt), opt.value().getDefault());
    }

    private static List<Enum<?>> choices(ModConfigSpec.ConfigValue<?> value, Enum<?> now) {
        List<Enum<?>> choices = new ArrayList<>();
        for (Object c : now.getDeclaringClass().getEnumConstants()) {
            if (value.getSpec().test(c)) {
                choices.add((Enum<?>) c);
            }
        }
        return choices;
    }

    private static Component enumName(Enum<?> e) {
        return e instanceof TranslatableEnum t ? t.getTranslatedName() : Component.literal(e.name().toLowerCase(Locale.ROOT));
    }

    /** A value as the screen shows it. */
    protected Component valueText(Opt opt, Object value) {
        return switch (value) {
            case Boolean on -> on ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
            case Enum<?> e -> enumName(e);
            case Number n -> this.number(opt, n.doubleValue());
            case List<?> list -> Component.literal(String.join(", ", list.stream().map(String::valueOf).toList()));
            default -> Component.literal(String.valueOf(value));
        };
    }

    private Component number(Opt opt, double v) {
        String n = opt.value() instanceof ModConfigSpec.IntValue ? String.format(Locale.ROOT, "%,d", Math.round(v)) : shortest(v);
        return switch (opt.unit()) {
            case PLAIN -> Component.literal(n);
            case BLOCKS -> this.text("unit.blocks", n);
            case TIMES -> this.text("unit.times", n);
            case PERCENT -> this.text("unit.percent", n);
            case CHANCE -> this.text("unit.percent", String.valueOf(Math.round(v * 100)));
            case TICKS -> this.text("unit.seconds", shortest(v / 20.0));
            case STACKS -> this.text("unit.stacks", n);
        };
    }

    /** At most two decimals, none that say nothing: 1, 2.5, 0.25. */
    private static String shortest(double v) {
        return java.math.BigDecimal.valueOf(Math.round(v * 100) / 100.0).stripTrailingZeros().toPlainString();
    }

    private AbstractWidget control(Opt opt, int x, int w) {
        ModConfigSpec.ConfigValue<?> value = opt.value();
        Component name = Component.translatable(opt.key());
        Object now = now(opt);
        int at = x + w - CONTROL;
        if (value instanceof ModConfigSpec.BooleanValue) {
            return new SettingsLook.Switch(x, 0, w, ROW, name, (Boolean) now, on -> this.switchTo(opt, on));
        }
        if (value instanceof ModConfigSpec.EnumValue<?>) {
            List<Enum<?>> choices = choices(value, (Enum<?>) now);
            return new SettingsLook.Choice(at, 0, CONTROL, CONTROL_H + 2, name, choices.size(), Math.max(0, choices.indexOf(now)),
                    i -> enumName(choices.get(i)), i -> this.set(opt, choices.get(i)));
        }
        if (value.getSpec().getRange() != null && now instanceof Number number) {
            List<Double> steps = SettingsModel.steps(opt);
            int index = 0;
            for (int i = 1; i < steps.size(); i++) {
                if (Math.abs(steps.get(i) - number.doubleValue()) < Math.abs(steps.get(index) - number.doubleValue())) {
                    index = i;
                }
            }
            return new SettingsLook.Slider(at, 0, CONTROL, CONTROL_H, name, steps.size(), index, i -> this.number(opt, steps.get(i)),
                    i -> this.set(opt, value instanceof ModConfigSpec.IntValue ? (Object) (int) Math.round(steps.get(i)) : steps.get(i)));
        }
        if (now instanceof List<?> list) {
            EditBox box = new EditBox(this.font, at + 4, 0, CONTROL - 8, 10, name);
            box.setBordered(false);
            box.setMaxLength(1024);
            box.setValue(String.join(", ", list.stream().map(String::valueOf).toList()));
            box.moveCursorToStart(false); // the list read from its start, not scrolled to its end
            box.setHint(this.text("list.hint").copy().withStyle(ChatFormatting.DARK_GRAY));
            box.setResponder(words -> {
                List<String> ids = new ArrayList<>();
                for (String part : words.split(",")) {
                    if (!part.isBlank()) {
                        ids.add(part.strip());
                    }
                }
                boolean good = value.getSpec().test(ids);
                if (good) {
                    this.set(opt, ids);
                }
                box.setTextColor(good ? 0xFFE0E0E0 : 0xFFFF6060);
            });
            return box;
        }
        SettingsLook.Key none = new SettingsLook.Key(at, 0, CONTROL, CONTROL_H, this.valueText(opt, now), () -> {});
        none.active = false;
        return none;
    }

    // ---- drawing

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        SettingsLook.wall(g, this.font, this.width, this.height, this.title, this.groups.size(), this.query.isBlank() ? this.group : -1);
        SettingsLook.panel(g, this.left, this.top, this.groupW, this.bottom - this.top, false);
        SettingsLook.panel(g, this.rightX, this.top, this.rightW, this.bottom - this.top, false);
        SettingsLook.well(g, this.left + 6, this.top + 6, this.groupW - 12, 15, this.search != null && this.search.isFocused());
        SettingsLook.lens(g, this.left + 9, this.top + 10);
        this.bays(g);
    }

    /** The rows made again where an arrow back came or went; the setting that had the keyboard keeps it. */
    private void freshen() {
        GuiEventListener focused = this.getFocused();
        if (focused instanceof EditBox && focused != this.search) {
            return; // a list being typed keeps its box, and its cursor, until the box is left
        }
        this.later = false;
        Object kept = null;
        for (Line line : this.lines) {
            if (focused != null && (line.widget() == focused || line.reset() == focused)) {
                kept = line.of();
            }
        }
        this.rows();
        this.focusRow(kept);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        boolean keys = this.minecraft.getLastInputType().isKeyboard(); // the pointer is hidden then, and is on nothing
        int mouseX = keys ? -1 : g.mouseX(), mouseY = keys ? -1 : g.mouseY();
        float a = g.partialTicks();
        if (this.later && !this.isDragging()) {
            this.freshen();
        }
        super.extractRenderState(g);
        if (this.lines.isEmpty()) {
            g.centeredText(this.font, this.text("search.none"), this.listX + this.listW / 2, this.listTop + 12, SettingsLook.DIM);
        }
        Line at = this.drawList(g, mouseX, mouseY, a);
        if (at != null && at.of() instanceof Entry entry) {
            this.shown = entry;
        }
        this.note(g, mouseX, mouseY);
    }

    private static String key(Entry entry) {
        return switch (entry) {
            case Opt opt -> opt.key();
            case Link link -> link.key();
            case Header header -> header.key();
        };
    }

    /** What an entry's explanation says: its tooltip's words, or nothing where its name says it all. */
    protected Component explanation(Entry entry) {
        String key = key(entry) + ".tooltip";
        return Language.getInstance().has(key) ? Component.translatable(key) : Component.empty();
    }

    /** The foot of the list: the setting the pointer is on (or was last), or what the group is. */
    private void note(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        Entry entry = this.shown;
        if (entry == null) {
            if (this.query.isBlank()) {
                String on = "group." + this.groups.get(this.group).id();
                this.note(g, mouseX, mouseY, 0, this.text(on), null, null, this.text(on + ".desc"));
            }
            return;
        }
        Component name = Component.translatable(key(entry));
        Component print = null;
        Component warning = null;
        int indent = 0;
        if (entry instanceof Opt opt) {
            int pictured = this.picture(g, opt, this.rightX + 6 + 5, this.noteTop + 5, this.noteH - 10);
            indent = pictured == 0 ? 0 : pictured + 3;
            MutableComponent kept = this.text("scope." + opt.scope().name().toLowerCase(Locale.ROOT)).copy();
            print = opt.value().getDefault() instanceof List<?> ? kept
                    : kept.append(" · ").append(this.text("default", this.valueText(opt, opt.value().getDefault())));
            warning = !opt.spec().isLoaded() ? this.text("locked.no_world") : opt.scope() == Scope.WORLD ? this.lockedWhy() : null;
        } else if (entry instanceof Link link) {
            warning = this.shut(link);
        }
        Component above = this.under.get(entry);
        MutableComponent whole = above == null ? name.copy() : above.copy().append(" › ").append(name);
        Component title = this.font.width(whole) <= this.rightW - 25 - indent ? whole : name;
        this.note(g, mouseX, mouseY, indent, title, print, warning, this.explanation(entry));
    }

    // ---- closing

    @Override
    public void onClose() {
        for (ModConfigSpec spec : this.changed) {
            if (spec.isLoaded()) {
                spec.save();
            }
        }
        this.changed.clear();
        if (this.restartNeeded()) {
            this.minecraft.gui.setScreen(new AlertScreen(() -> this.minecraft.gui.setScreen(this.parent), this.text("restart.title"), this.text("restart.message")));
            return;
        }
        this.minecraft.gui.setScreen(this.parent);
    }
}
