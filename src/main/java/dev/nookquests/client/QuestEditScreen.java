package dev.nookquests.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;

import dev.nookquests.Editing;
import dev.nookquests.net.Network;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jspecify.annotations.Nullable;

/**
 * The editor of one quest, opened from the book in its edit mode: its name and description (in the language the player
 * plays in), its look, its tasks and rewards, and the whole of it as JSON for what the form does not reach. It works on
 * the quest as its file has it with its edit over it ({@link Network.EditJson}), and saves the fields it changed: the
 * rest stays the file's, so a pack's script can go on changing them.
 */
final class QuestEditScreen extends Screen {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final List<String> SHAPES = List.of("square", "round", "diamond", "hexagon", "gear");
    private static final List<Float> SIZES = List.of(1.0F, 1.5F, 2.0F, 3.0F);
    /** The repeats the form offers; any other is shown as "other", kept, and set in the JSON. */
    private static final List<@Nullable JsonElement> REPEATS = List.of(JsonNull.INSTANCE, parse("true"), parse("{\"game_days\": 1}"),
            parse("{\"after\": \"1h\"}"), parse("{\"after\": \"1d\"}"));
    private static final String[] REPEAT_NAMES = {"none", "at_once", "game_day", "hour", "day"};
    /** The most tasks or rewards listed at once ({@link #rows}). */
    private static final int ROWS = 7;

    private enum Tab { BASIC, TASKS, REWARDS, JSON }

    private final Screen parent;
    private final Identifier id;
    private boolean exists;
    /** The quest as it was opened. */
    private JsonObject original;
    /** What was sent to be saved, while the server has not answered. */
    private @Nullable JsonObject sent;
    /** The quest as edited so far. */
    private JsonObject work;
    private final String language;
    private Tab tab = Tab.BASIC;
    private int scroll;
    /** Item slots drawn this frame: where, and what. */
    private final List<Slot> slots = new ArrayList<>();
    /** While a thing is being picked: what to do with it, and what it is picked from. */
    private @Nullable Consumer<Identifier> picking;
    private TaskForms.Pick pickFrom = TaskForms.Pick.ITEM;
    /** Whether the kinds of task to add are shown in place of the tasks. */
    private boolean adding;
    /** The advancements the server told of, by id: their names and icons, for the rows. */
    private static final Map<Identifier, Network.Unused> ADVANCEMENTS = new java.util.HashMap<>();
    private @Nullable EditBox search;
    private int pickScroll;
    private boolean focusSearch;
    private @Nullable MultiLineEditBox jsonBox;
    private @Nullable Component error;
    /** What was typed in the JSON tab, kept while the screen is built anew. */
    private @Nullable String jsonDraft;

    private record Slot(int x, int y, ItemStack stack) {}

    private int px;
    private int py;
    private int pw;
    private int ph;

    QuestEditScreen(Screen parent, Identifier id, JsonObject json, boolean exists) {
        super(Component.translatable("gui.nookquests.edit"));
        this.parent = parent;
        this.id = id;
        this.exists = exists;
        this.original = json.deepCopy();
        this.work = json.deepCopy();
        this.language = net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected();
    }

    private static JsonElement parse(String json) {
        return JsonParser.parseString(json);
    }

    // what the JSON tab may have put anywhere is read with a fallback, never trusted to be of the right kind
    private static String text(@Nullable JsonElement json, String otherwise) {
        return json != null && json.isJsonPrimitive() ? json.getAsString() : otherwise;
    }

    private static float number(@Nullable JsonElement json, float otherwise) {
        return json != null && json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber() ? json.getAsFloat() : otherwise;
    }

    private static int whole(@Nullable JsonElement json, int otherwise) {
        return json != null && json.isJsonPrimitive() && json.getAsJsonPrimitive().isNumber() ? json.getAsInt() : otherwise;
    }

    private static boolean yes(@Nullable JsonElement json) {
        return json != null && json.isJsonPrimitive() && json.getAsJsonPrimitive().isBoolean() && json.getAsBoolean();
    }

    /** The server sent a quest to edit: the editor opens on it, or shows it anew if it is open on it. */
    static void arrived(Network.EditJson edit) {
        net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
        Screen now = minecraft.gui.screen();
        if (!edit.kind().equals("quest") || !(parse(edit.json()) instanceof JsonObject json)) {
            return;
        }
        QuestEditScreen asked = now instanceof QuestEditScreen open ? open : now instanceof Leaving leaving ? leaving.editor : null;
        if (asked != null && asked.sent != null && asked.id.equals(edit.id())) {
            boolean more = !asked.work.equals(asked.sent) || asked.typed();
            asked.sent = null;
            if (more) { // (changed again before the answer came: that stays, over what is saved now)
                asked.original = json;
                asked.exists = edit.exists();
                return;
            }
            if (now instanceof Leaving) { // (saved after all: nothing is left to ask)
                minecraft.gui.setScreen(asked.parent);
                return;
            }
        }
        Screen parent = now instanceof QuestEditScreen open ? open.parent : now;
        if (now instanceof QuestScreen || now instanceof QuestEditScreen open && open.id.equals(edit.id())) {
            QuestEditScreen next = new QuestEditScreen(parent, edit.id(), json, edit.exists());
            if (now instanceof QuestEditScreen open) {
                next.tab = open.tab; // (saved: it opens again where it was)
                next.scroll = open.scroll;
            }
            minecraft.gui.setScreen(next);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        if (this.jsonBox != null && this.tab == Tab.JSON) {
            this.jsonDraft = this.jsonBox.getValue(); // (a window resized builds the screen anew: what was typed stays)
        }
        this.pw = Math.min(this.width - 12, 420);
        this.ph = Math.min(this.height - 12, 250);
        this.px = (this.width - this.pw) / 2;
        this.py = (this.height - this.ph) / 2;
        this.rebuild();
    }

    private void rebuild() {
        try {
            this.build();
        } catch (RuntimeException e) {
            // something in the JSON that no tab can show: back to the JSON tab, with what was wrong, not out of the game
            dev.nookquests.NookQuests.LOGGER.warn("The editor could not show {} on its {} tab", this.id, this.tab, e);
            this.error = Component.translatable("gui.nookquests.edit.json_bad", String.valueOf(e.getMessage()));
            this.tab = Tab.JSON;
            this.picking = null;
            this.adding = false;
            this.build();
        }
    }

    private void build() {
        this.clearWidgets();
        this.slots.clear();
        this.jsonBox = null;
        this.search = null;
        int x = this.px + 8;
        int y = this.py + 22;
        // the tabs
        int tx = x;
        for (Tab one : Tab.values()) {
            Component label = Component.translatable("gui.nookquests.edit.tab." + one.name().toLowerCase(Locale.ROOT));
            int w = this.font.width(label) + 12;
            // the tab shown is lit, and stays pressable (a press does nothing): an inactive one reads as "not for you"
            this.addRenderableWidget(BrassButton.of(label, b -> this.show(one), tx, y, w, 16, one == this.tab));
            tx += w + 2;
        }
        int top = y + 22;
        if (this.picking != null) {
            this.picker(x, top);
        } else {
            switch (this.tab) {
                case BASIC -> this.basic(x, top);
                case TASKS -> {
                    if (this.adding) {
                        this.kinds(x, top);
                    } else {
                        this.list(x, top, "tasks");
                    }
                }
                case REWARDS -> this.list(x, top, "rewards");
                case JSON -> this.json(x, top);
            }
        }
        // the foot: save and the file's again at the left; remove (asked first) apart, at the right beside close
        int by = this.py + this.ph - 22;
        int bx = x;
        Component save = Component.translatable("gui.nookquests.edit.save");
        int sw = this.font.width(save) + 16;
        this.addRenderableWidget(BrassButton.of(save, b -> this.save(), bx, by, sw, 16, this::unsaved)); // (lit while there is something to save)
        bx += sw + 4;
        Component close = Component.translatable("gui.nookquests.edit.close");
        int cw = this.font.width(close) + 16;
        int right = this.px + this.pw - 8 - cw;
        this.addRenderableWidget(BrassButton.of(close, b -> this.onClose(), right, by, cw, 16));
        if (this.exists || !this.original.entrySet().isEmpty()) {
            this.button(Component.translatable("gui.nookquests.edit.restore"), bx, by, b -> this.send(Editing.RESTORE, "{}", false));
            Component remove = Component.translatable("gui.nookquests.edit.remove");
            int rw = this.font.width(remove) + 16;
            this.addRenderableWidget(BrassButton.of(remove, b -> this.askRemove(), right - 12 - rw, by, rw, 16));
        }
    }

    private int button(Component label, int x, int y, Button.OnPress press) {
        int w = this.font.width(label) + 16;
        this.addRenderableWidget(BrassButton.of(label, press, x, y, w, 16));
        return w;
    }

    /** Takes the quest out of the book, once asked: the book's Undo brings it back. */
    private void askRemove() {
        Component name = ClientQuests.quest(this.id) != null ? ClientQuests.quest(this.id).title() : Component.literal(this.id.toString());
        this.minecraft.gui.setScreen(new net.minecraft.client.gui.screens.ConfirmScreen(sure -> {
            if (sure) {
                this.send(Editing.REMOVE, "{}", true);
            } else {
                this.minecraft.gui.setScreen(this);
            }
        }, Component.translatable("gui.nookquests.edit.remove_ask"), Component.translatable("gui.nookquests.edit.remove_ask.detail", name)));
    }

    private void show(Tab tab) {
        if (this.picking != null || this.adding) {
            this.picking = null; // (back to the tab, from what was opened over it)
            this.adding = false;
            this.rebuild();
        }
        if (tab == this.tab) {
            return;
        }
        if (this.tab == Tab.JSON && !this.takeJson()) {
            return;
        }
        this.tab = tab;
        this.scroll = 0;
        this.rebuild();
    }

    // ---- the basics

    private JsonObject texts(String field) {
        JsonObject texts = this.work.get("texts") instanceof JsonObject all ? all : new JsonObject();
        this.work.add("texts", texts);
        JsonObject byLanguage = texts.get(field) instanceof JsonObject one ? one : new JsonObject();
        texts.add(field, byLanguage);
        return byLanguage;
    }

    /** The text of {@code field} in the player's language: typed, else as the book shows it now. */
    private String text(String field) {
        if (this.work.get("texts") instanceof JsonObject texts && texts.get(field) instanceof JsonObject byLanguage
                && byLanguage.get(this.language) != null) {
            return text(byLanguage.get(this.language), "");
        }
        var quest = ClientQuests.quest(this.id);
        if (quest == null) {
            return field.equals("title") ? Component.translatable("gui.nookquests.edit.new_quest").getString() : "";
        }
        return (field.equals("title") ? quest.title() : quest.description()).getString();
    }

    /** The description box's height: lower on a short screen, so that the rows under it keep clear of the foot's buttons. */
    private int descriptionHeight() {
        return Math.clamp(this.ph - 186, 20, 44);
    }

    private void basic(int x, int y) {
        int w = this.pw - 16;
        EditBox title = new EditBox(this.font, x + 70, y, w - 70, 16, Component.translatable("gui.nookquests.edit.title"));
        title.setMaxLength(200);
        title.setValue(this.text("title"));
        title.setResponder(value -> this.texts("title").addProperty(this.language, value));
        this.addRenderableWidget(title);
        MultiLineEditBox description = MultiLineEditBox.builder().setX(x + 70).setY(y + 20)
                .build(this.font, w - 70, this.descriptionHeight(), Component.translatable("gui.nookquests.edit.description"));
        description.setCharacterLimit(2000);
        description.setValue(this.text("description"));
        description.setValueListener(value -> this.texts("description").addProperty(this.language, value));
        this.addRenderableWidget(description);
        // the icon: a slot, clicked to pick
        int iy = y + 26 + this.descriptionHeight();
        var shown = ClientQuests.quest(this.id);
        ItemStack icon = this.work.has("icon") ? this.itemOf(this.work.get("icon")) : shown != null ? shown.icon() : new ItemStack(Items.BOOK);
        this.slot(x + 70, iy, icon, TaskForms.Pick.ITEM, item -> this.work.addProperty("icon", item.toString()));
        // the look and the rest, as buttons that step through their values
        int cx = x;
        int cy = iy + 24;
        int half = (w - 4) / 2;
        String shape = SHAPES.contains(text(this.work.get("shape"), "")) ? text(this.work.get("shape"), "") : "square";
        this.cycle(Component.translatable("gui.nookquests.edit.shape", Component.translatable("gui.nookquests.edit.shape." + shape)), cx, cy, half,
                step -> this.work.addProperty("shape", SHAPES.get(Math.floorMod(SHAPES.indexOf(shape) + step, SHAPES.size()))));
        float size = number(this.work.get("size"), 1.0F);
        this.cycle(Component.translatable("gui.nookquests.edit.size", trim(size)), cx + half + 4, cy, half, step -> {
            int at = SIZES.indexOf(size);
            this.work.addProperty("size", SIZES.get(at < 0 ? 0 : Math.floorMod(at + step, SIZES.size())));
        });
        cy += 20;
        boolean optional = yes(this.work.get("optional"));
        this.cycle(Component.translatable("gui.nookquests.edit.optional", yesNo(optional)), cx, cy, half,
                step -> this.work.addProperty("optional", !optional));
        boolean hidden = yes(this.work.get("hidden"));
        this.cycle(Component.translatable("gui.nookquests.edit.hidden", yesNo(hidden)), cx + half + 4, cy, half,
                step -> this.work.addProperty("hidden", !hidden));
        cy += 20;
        JsonElement repeat = this.work.has("repeat") ? this.work.get("repeat") : JsonNull.INSTANCE;
        int at = REPEATS.indexOf(repeat);
        this.cycle(Component.translatable("gui.nookquests.edit.repeat",
                Component.translatable("gui.nookquests.edit.repeat." + (at < 0 ? "other" : REPEAT_NAMES[at]))), cx, cy, half, step -> {
            JsonElement next = REPEATS.get(Math.floorMod(Math.max(at, 0) + step, REPEATS.size()));
            if (next.isJsonNull()) {
                this.work.remove("repeat");
            } else {
                this.work.add("repeat", next.deepCopy());
            }
        });
        int needs = this.work.get("requires") instanceof JsonArray requires ? requires.size() : 0;
        int count = whole(this.work.get("requires_count"), 0);
        this.cycle(Component.translatable("gui.nookquests.edit.requires_count", count == 0
                ? Component.translatable("gui.nookquests.edit.requires_all") : Component.literal(count + " / " + needs)), cx + half + 4, cy, half, step -> {
            int next = Math.floorMod(count + step, Math.max(needs, 1)); // 0: all of them
            if (next == 0) {
                this.work.remove("requires_count");
            } else {
                this.work.addProperty("requires_count", next);
            }
        });
    }

    private static Component yesNo(boolean yes) {
        return Component.translatable(yes ? "options.on" : "options.off");
    }

    private static String trim(float size) {
        return size == Math.floor(size) ? Integer.toString((int) size) : Float.toString(size);
    }

    /** A button that steps through a field's values: a click to the next, with Shift held to the one before, as the game's. */
    private void cycle(Component label, int x, int y, int w, java.util.function.IntConsumer step) {
        this.addRenderableWidget(BrassButton.of(label, b -> {
            step.accept(BrassButton.shifted(b) ? -1 : 1);
            this.rebuild();
        }, x, y, w, 16));
    }

    // ---- tasks and rewards

    private JsonArray array(String field) {
        JsonArray list = this.work.get(field) instanceof JsonArray existing ? existing : new JsonArray();
        this.work.add(field, list);
        return list;
    }

    /** How many rows the list has room for: the row of buttons under them keeps clear of the line that says what was wrong. */
    private int rows() {
        return Math.clamp((this.ph - 44 - 16 - 36) / 20, 1, ROWS);
    }

    private void list(int x, int y, String field) {
        JsonArray list = this.array(field);
        boolean tasks = field.equals("tasks");
        int w = this.pw - 16;
        int rows = this.rows();
        this.scroll = Math.clamp(this.scroll, 0, Math.max(0, list.size() - rows));
        for (int row = 0; row < rows && this.scroll + row < list.size(); row++) {
            int index = this.scroll + row;
            int ry = y + row * 20;
            if (!(list.get(index) instanceof JsonObject one)) {
                continue;
            }
            String type = text(one.get("type"), "?").replace("nookquests:", "");
            TaskForms kind = tasks ? TaskForms.of(one) : null;
            int cx = x;
            boolean withItem = !tasks && type.equals("item");
            if (withItem) {
                this.slot(cx, ry, this.itemOf(one.get("id")), TaskForms.Pick.ITEM, item -> one.addProperty("id", item.toString()));
                cx += 22;
            } else if (kind != null && kind.pick != null) {
                this.slot(cx, ry, this.iconOf(kind, one), kind.pick, thing -> kind.name(one, thing));
                cx += 22;
            }
            String countField = type.equals("xp") && !tasks ? "points" : "count";
            if (withItem || one.has(countField) || kind != null && kind.counted || !tasks && type.equals("xp")) {
                EditBox count = new EditBox(this.font, cx, ry, 40, 16, Component.translatable("gui.nookquests.edit.count"));
                count.setValue(text(one.get(countField), "1"));
                count.setMaxLength(7);
                count.setResponder(text -> {
                    String digits = text.replaceAll("\\D", "");
                    if (!digits.isEmpty()) {
                        one.addProperty(countField, Math.max(1, Integer.parseInt(digits)));
                    }
                });
                this.addRenderableWidget(count);
                cx += 44;
            }
            Component label = tasks ? this.lineOf(one, type) : Component.translatable("gui.nookquests.edit.kind.reward." + type);
            if (tasks ? kind == null : !withItem && !type.equals("xp")) {
                label = Component.translatable("gui.nookquests.edit.in_json", tasks ? label : Component.literal(type));
            }
            int lx = cx;
            int ly = ry + 4;
            int room = x + w - 20 - cx;
            Component shown = label;
            this.renderables.add(g -> {
                int mx = Look.pointerX(g), my = Look.pointerY(g);
                if (Look.fitText(g, this.font, shown, lx, ly, room, Look.TEXT) && mx >= lx && mx < lx + room && my >= ly - 4 && my < ly + 12) {
                    g.setTooltipForNextFrame(this.font, shown, mx, my);
                }
            });
            this.addRenderableWidget(BrassButton.of(Component.literal("×"), b -> {
                list.remove(index);
                this.rebuild();
            }, x + w - 16, ry, 16, 16));
        }
        if (list.size() > rows) {
            this.addRenderableWidget(BrassButton.of(Component.literal("▲"), b -> {
                this.scroll--;
                this.rebuild();
            }, x + w - 36, y + rows * 20, 16, 14));
            this.addRenderableWidget(BrassButton.of(Component.literal("▼"), b -> {
                this.scroll++;
                this.rebuild();
            }, x + w - 18, y + rows * 20, 16, 14));
        }
        // what can be added from here
        int ay = y + rows * 20;
        int ax = x;
        if (tasks) {
            this.button(Component.translatable("gui.nookquests.edit.add_task"), ax, ay, b -> {
                this.adding = true;
                this.rebuild();
            });
        } else {
            ax += this.add("gui.nookquests.edit.add_item", ax, ay, list, "{\"type\": \"item\", \"id\": \"minecraft:bread\", \"count\": 1}") + 2;
            this.add("gui.nookquests.edit.add_xp", ax, ay, list, "{\"type\": \"xp\", \"points\": 10}");
        }
    }

    /** The kinds of task to add, side by side: a press makes one, once what it is of is picked. */
    private void kinds(int x, int y) {
        List<TaskForms> offered = java.util.Arrays.stream(TaskForms.values()).filter(one -> one.offered).toList();
        int rows = this.rows() + 1; // (no button under them)
        int columns = Math.max(2, (offered.size() + rows - 1) / rows);
        int w = (this.pw - 16 - 4 * (columns - 1)) / columns;
        for (int i = 0; i < offered.size(); i++) {
            TaskForms kind = offered.get(i);
            Component label = Component.translatable("gui.nookquests.edit.add_task." + kind.name().toLowerCase(Locale.ROOT));
            this.addRenderableWidget(BrassButton.of(label, b -> {
                if (kind.pick == null) {
                    this.added(kind.make(null));
                } else {
                    this.pick(kind.pick, thing -> this.added(kind.make(thing)));
                }
            }, x + i / rows * (w + 4), y + i % rows * 20, w, 16));
        }
    }

    private void added(JsonObject task) {
        JsonArray list = this.array("tasks");
        list.add(task);
        this.adding = false;
        this.scroll = Math.max(0, list.size() - this.rows());
        this.rebuild();
    }

    /** A task's line as the book will write it; its kind's name where it cannot be read yet. */
    private Component lineOf(JsonObject one, String type) {
        var ops = this.minecraft.level.registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
        dev.nookquests.quest.Task task = dev.nookquests.quest.Tasks.CODEC.parse(ops, one).result().orElse(null);
        if (task instanceof dev.nookquests.quest.Tasks.OfAdvancement of && of.common().text().isEmpty()) {
            // (its title is the server's to say: told with the list it is picked from, or with the book)
            Network.Unused named = ADVANCEMENTS.get(of.advancement());
            if (named != null) {
                return Component.translatable("nookquests.task.advancement", named.title());
            }
            var shown = ClientQuests.quest(this.id);
            if (shown != null) {
                for (dev.nookquests.quest.Task sent : shown.tasks()) {
                    if (sent instanceof dev.nookquests.quest.Tasks.OfAdvancement same && same.advancement().equals(of.advancement())) {
                        return same.shownLine();
                    }
                }
            }
            return Component.translatable("nookquests.task.advancement", of.advancement().toString());
        }
        return task == null ? Component.literal(type) : task.shownLine();
    }

    /** What stands in the slot of a task's thing. */
    private ItemStack iconOf(TaskForms kind, JsonObject one) {
        String thing = kind.thing(one);
        Identifier id = thing == null || thing.startsWith("#") ? null : Identifier.tryParse(thing);
        if (id == null) {
            return new ItemStack(Items.NAME_TAG);
        }
        return switch (kind.pick) {
            case ITEM -> this.itemOf(new com.google.gson.JsonPrimitive(thing));
            case BLOCK -> {
                Item item = BuiltInRegistries.BLOCK.getOptional(id).map(net.minecraft.world.level.block.Block::asItem).orElse(Items.AIR);
                yield new ItemStack(item == Items.AIR ? Items.BARRIER : item);
            }
            case LIVING, ENTITY -> egg(id);
            case ADVANCEMENT -> ADVANCEMENTS.containsKey(id) && !ADVANCEMENTS.get(id).icon().isEmpty() ? ADVANCEMENTS.get(id).icon() : new ItemStack(Items.WRITABLE_BOOK);
            case BIOME -> new ItemStack(Items.GRASS_BLOCK);
            case STRUCTURE -> new ItemStack(Items.FILLED_MAP);
            case DIMENSION -> new ItemStack(Items.ENDER_EYE);
        };
    }

    /** A creature's spawn egg, or the item of its name (a boat, an armor stand), or a name tag. */
    private static ItemStack egg(Identifier entity) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(entity.withSuffix("_spawn_egg")).or(() -> BuiltInRegistries.ITEM.getOptional(entity))
                .orElse(Items.NAME_TAG));
    }

    private int add(String key, int x, int y, JsonArray list, String json) {
        return this.button(Component.translatable(key), x, y, b -> {
            list.add(parse(json));
            this.scroll = Math.max(0, list.size() - this.rows());
            this.rebuild();
        });
    }

    // ---- the JSON

    private void json(int x, int y) {
        int w = this.pw - 16;
        this.jsonBox = MultiLineEditBox.builder().setX(x).setY(y).build(this.font, w, this.py + this.ph - 48 - y,
                Component.translatable("gui.nookquests.edit.tab.json"));
        this.jsonBox.setCharacterLimit(200000);
        this.jsonBox.setValue(this.jsonDraft != null ? this.jsonDraft : GSON.toJson(this.work));
        this.jsonDraft = null;
        this.addRenderableWidget(this.jsonBox);
    }

    /** Takes what is written in the JSON tab; false (and the reason shown) if it is not a JSON object. */
    private boolean takeJson() {
        if (this.jsonBox == null) {
            return true;
        }
        try {
            if (parse(this.jsonBox.getValue()) instanceof JsonObject json) {
                this.work = json;
                this.error = null;
                return true;
            }
            this.error = Component.translatable("gui.nookquests.edit.json_bad", "{ }");
        } catch (RuntimeException e) {
            this.error = Component.translatable("gui.nookquests.edit.json_bad", e.getMessage());
        }
        return false;
    }

    // ---- items

    private ItemStack itemOf(@Nullable JsonElement json) {
        String name = json == null ? null : json.isJsonPrimitive() ? json.getAsString()
                : json instanceof JsonObject object ? text(object.get("id"), null) : null;
        Identifier key = name == null || name.startsWith("#") ? null : Identifier.tryParse(name);
        Optional<Item> item = key == null ? Optional.empty() : BuiltInRegistries.ITEM.getOptional(key);
        return new ItemStack(item.orElse(name != null && name.startsWith("#") ? Items.NAME_TAG : Items.BARRIER));
    }

    /** Opens the list {@code from} over the tab; {@code set} is given what is picked of it. */
    private void pick(TaskForms.Pick from, Consumer<Identifier> set) {
        this.pickFrom = from;
        this.foundItems = null;
        this.choices = null;
        if (from == TaskForms.Pick.ADVANCEMENT || from == TaskForms.Pick.STRUCTURE) {
            ClientQuests.askNames(from == TaskForms.Pick.STRUCTURE ? Network.Act.STRUCTURES : Network.Act.ADVANCEMENTS);
        }
        this.picking = thing -> {
            this.picking = null;
            set.accept(thing);
            this.rebuild();
        };
        this.pickScroll = 0;
        this.rebuild();
        this.focusSearch = true; // (on the next frame: the screen gives the focus to the clicked button after this)
    }

    private void slot(int x, int y, ItemStack stack, TaskForms.Pick from, Consumer<Identifier> set) {
        this.slots.add(new Slot(x, y, stack));
        Button pick = BrassButton.of(Component.empty(), b -> this.pick(from, set), x, y, 20, 20);
        pick.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("gui.nookquests.edit.pick")));
        this.addRenderableWidget(pick);
    }

    private void picker(int x, int y) {
        this.search = new HintBox(this.font, x, y, this.pw - 16, 16, Component.translatable("gui.nookquests.edit.search"));
        this.search.setHint(Component.translatable("gui.nookquests.edit.search"));
        this.search.setResponder(text -> this.pickScroll = 0);
        this.addRenderableWidget(this.search);
        this.setInitialFocus(this.search);
    }

    private @Nullable List<Item> foundItems;
    private @Nullable String foundFor;

    /** The items whose id or name (in the player's language) holds what is typed in the search box; worked out once a search. */
    private List<Item> found() {
        String wanted = this.search == null ? "" : this.search.getValue().trim().toLowerCase(Locale.ROOT);
        if (this.foundItems != null && wanted.equals(this.foundFor)) {
            return this.foundItems;
        }
        List<Item> items = new ArrayList<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR || this.pickFrom == TaskForms.Pick.BLOCK && !(item instanceof net.minecraft.world.item.BlockItem)) {
                continue;
            }
            if (wanted.isEmpty() || BuiltInRegistries.ITEM.getKey(item).toString().contains(wanted)
                    || new ItemStack(item).getHoverName().getString().toLowerCase(Locale.ROOT).contains(wanted)) {
                items.add(item);
            }
        }
        this.foundItems = items;
        this.foundFor = wanted;
        return items;
    }

    /** A thing of a list with no item to show it whole by: a creature, a place, an advancement. */
    private record Choice(Identifier id, Component name, ItemStack icon) {}

    private @Nullable List<Choice> choices;

    /** Whether items are picked, side by side; else a list of names. */
    private boolean pickingItems() {
        return this.pickFrom == TaskForms.Pick.ITEM || this.pickFrom == TaskForms.Pick.BLOCK;
    }

    /** The names to pick from that hold what is typed; null while the server has not told them. */
    private @Nullable List<Choice> chosenFrom() {
        if (this.choices == null) {
            List<Choice> all = new ArrayList<>();
            switch (this.pickFrom) {
                case LIVING, ENTITY -> BuiltInRegistries.ENTITY_TYPE.forEach(type -> {
                    if (this.pickFrom == TaskForms.Pick.ENTITY || net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(type)) {
                        Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
                        all.add(new Choice(id, type.getDescription(), egg(id)));
                    }
                });
                case BIOME -> this.minecraft.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).keySet().forEach(id ->
                        all.add(new Choice(id, new dev.nookquests.quest.Things(id, false).biomeName(), new ItemStack(Items.GRASS_BLOCK))));
                case DIMENSION -> this.minecraft.getConnection().levels().forEach(level -> all.add(new Choice(level.identifier(),
                        new dev.nookquests.quest.PlayTasks.Place(Optional.of(level), Optional.empty(), Optional.empty()).name(), new ItemStack(Items.ENDER_EYE))));
                default -> {
                    List<Network.Unused> told = ClientQuests.names();
                    if (told == null) {
                        return null;
                    }
                    for (Network.Unused one : told) {
                        all.add(new Choice(one.id(), one.title(), one.icon()));
                        if (this.pickFrom == TaskForms.Pick.ADVANCEMENT) {
                            ADVANCEMENTS.put(one.id(), one);
                        }
                    }
                }
            }
            all.sort(java.util.Comparator.comparing(one -> one.id().toString()));
            this.choices = all;
        }
        String wanted = this.search == null ? "" : this.search.getValue().trim().toLowerCase(Locale.ROOT);
        return wanted.isEmpty() ? this.choices : this.choices.stream().filter(one -> one.id().toString().contains(wanted)
                || one.name().getString().toLowerCase(Locale.ROOT).contains(wanted)).toList();
    }

    private int pickColumns() {
        return Math.max(1, (this.pw - 16) / 18);
    }

    private int pickRows() {
        return Math.max(1, (this.ph - 22 - 22 - 20 - 30) / 18);
    }

    // ---- saving

    private JsonObject changes() {
        return EditChanges.of(this.original, this.work, this.language);
    }

    /** Whether there is anything to save: a field changed, or something typed in the JSON tab. */
    private boolean unsaved() {
        return this.typed() || !this.changes().entrySet().isEmpty();
    }

    /** Whether the JSON tab holds something not yet taken into the quest. */
    private boolean typed() {
        return this.tab == Tab.JSON && this.jsonBox != null && !this.jsonBox.getValue().equals(GSON.toJson(this.work));
    }

    /** "Changes not saved", asked of {@link #editor}: known by its own class, as the server's answer to a save may come while it is up. */
    private static final class Leaving extends net.minecraft.client.gui.screens.ConfirmScreen {
        private final QuestEditScreen editor;

        Leaving(QuestEditScreen editor) {
            super(leave -> editor.minecraft.gui.setScreen(leave ? editor.parent : editor),
                    Component.translatable("gui.nookquests.edit.unsaved"), Component.translatable("gui.nookquests.edit.unsaved.detail"),
                    Component.translatable("gui.nookquests.edit.unsaved.leave"), Component.translatable("gui.nookquests.edit.unsaved.stay"));
            this.editor = editor;
        }
    }

    private void save() {
        if (this.tab == Tab.JSON && !this.takeJson()) {
            return;
        }
        JsonObject changes = this.changes();
        if (!this.exists && !changes.has("chapter") && this.original.has("chapter")) {
            changes.add("chapter", this.original.get("chapter"));
        }
        if (changes.entrySet().isEmpty()) {
            this.leave();
            return;
        }
        this.send(Editing.CHANGE, changes.toString(), false);
    }

    private void send(int action, String json, boolean close) {
        ClientQuests.forgetSaid(Network.Said.EDITOR);
        this.sent = action == Editing.CHANGE ? this.work.deepCopy() : null;
        ClientPacketDistributor.sendToServer(new Network.EditAsk(action, "quest", this.id, json));
        if (close) {
            this.leave();
        }
    }

    @Override
    public void onClose() {
        if (!this.unsaved()) {
            this.minecraft.gui.setScreen(this.parent);
            return;
        }
        this.minecraft.gui.setScreen(new Leaving(this));
    }

    /** Leaves at once, whatever is not saved (after a save, or a remove). */
    private void leave() {
        this.minecraft.gui.setScreen(this.parent);
    }

    // ---- drawing and the mouse

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float a = g.partialTicks();
        super.extractBackground(g);
        Look.panel(g, this.px, this.py, this.pw, this.ph);
        Look.fitText(g, this.font, Component.translatable("gui.nookquests.edit.heading", this.id.toString()), this.px + 10, this.py + 8, this.pw - 20, Look.TITLE);
        int ly = this.py + 44;
        if (this.picking == null && this.tab == Tab.BASIC) {
            g.text(this.font, Component.translatable("gui.nookquests.edit.title"), this.px + 8, ly + 4, Look.DIM, false);
            g.text(this.font, Component.translatable("gui.nookquests.edit.description"), this.px + 8, ly + 24, Look.DIM, false);
            g.text(this.font, Component.translatable("gui.nookquests.edit.icon"), this.px + 8, ly + 32 + this.descriptionHeight(), Look.DIM, false);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = Look.pointerX(g), mouseY = Look.pointerY(g);
        float a = g.partialTicks();
        if (this.focusSearch && this.search != null) {
            this.focusSearch = false;
            this.setFocused(this.search);
        }
        super.extractRenderState(g);
        g.nextStratum();
        if (this.picking != null && !this.pickingItems()) {
            this.drawChoices(g, mouseX, mouseY);
        } else if (this.picking != null) {
            List<Item> items = this.found();
            int columns = this.pickColumns();
            int rows = this.pickRows();
            this.pickScroll = Math.clamp(this.pickScroll, 0, Math.max(0, (items.size() + columns - 1) / columns - rows));
            int x0 = this.px + 8;
            int y0 = this.py + 44 + 20;
            Look.scrollBar(g, this.px + this.pw - 7, y0, y0 + rows * 18, this.pickScroll * 18, (items.size() + columns - 1) / columns * 18);
            for (int i = 0; i < columns * rows; i++) {
                int at = this.pickScroll * columns + i;
                if (at >= items.size()) {
                    break;
                }
                int x = x0 + i % columns * 18;
                int y = y0 + i / columns * 18;
                Look.slot(g, x, y);
                ItemStack stack = new ItemStack(items.get(at));
                g.fakeItem(stack, x + 1, y + 1);
                if (mouseX >= x && mouseX < x + 18 && mouseY >= y && mouseY < y + 18) {
                    g.setTooltipForNextFrame(this.font, stack, mouseX, mouseY);
                }
            }
        }
        for (Slot slot : this.slots) {
            g.fakeItem(slot.stack(), slot.x() + 2, slot.y() + 2);
        }
        Component said = this.error != null ? this.error : ClientQuests.said(Network.Said.EDITOR);
        if (said != null) {
            Look.fitText(g, this.font, said, this.px + 8, this.py + this.ph - 34, this.pw - 16, 0xFFFF6060);
            if (mouseY >= this.py + this.ph - 36 && mouseY < this.py + this.ph - 24 && this.font.width(said) > this.pw - 16) {
                g.setTooltipForNextFrame(this.font, Look.lines(this.font, said, 300), mouseX, mouseY);
            }
        }
    }

    private void drawChoices(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        int x = this.px + 8;
        int y = this.py + 64;
        int w = this.pw - 16;
        List<Choice> found = this.chosenFrom();
        if (found == null) {
            g.text(this.font, Component.translatable("gui.nookquests.edit.unused.asking"), x, y + 5, Look.DIM, false);
            return;
        }
        int rows = this.pickRows();
        this.pickScroll = Math.clamp(this.pickScroll, 0, Math.max(0, found.size() - rows));
        Look.scrollBar(g, this.px + this.pw - 7, y, y + rows * 18, this.pickScroll * 18, found.size() * 18);
        for (int row = 0; row < rows && this.pickScroll + row < found.size(); row++) {
            Choice one = found.get(this.pickScroll + row);
            int ry = y + row * 18;
            boolean over = mouseX >= x && mouseX < x + w && mouseY >= ry && mouseY < ry + 18;
            if (over) {
                g.fill(x, ry, x + w, ry + 18, 0x30FFFFFF);
            }
            g.fakeItem(one.icon(), x + 1, ry + 1);
            int half = (w - 26) / 2;
            Component id = Component.literal(one.id().toString());
            boolean named = !one.name().getString().equals(id.getString()); // (a structure no one has named goes by its id)
            boolean cut = Look.fitText(g, this.font, one.name(), x + 22, ry + 5, named ? half : w - 26, over ? Look.TEXT_HOVER : Look.TEXT);
            if (named) {
                cut |= Look.fitText(g, this.font, id, x + 26 + half, ry + 5, half, Look.DIM);
            }
            if (over && cut) {
                g.setTooltipForNextFrame(this.font, named ? List.of(one.name().getVisualOrderText(), id.getVisualOrderText()) : List.of(id.getVisualOrderText()), mouseX, mouseY);
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (this.picking != null && !this.pickingItems() && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            List<Choice> found = this.chosenFrom();
            int row = (int) Math.floor((event.y() - this.py - 64) / 18);
            int at = this.pickScroll + row;
            if (found != null && row >= 0 && row < this.pickRows() && at < found.size() && event.x() >= this.px + 8 && event.x() < this.px + this.pw - 8) {
                this.picking.accept(found.get(at).id());
                return true;
            }
        } else if (this.picking != null && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            List<Item> items = this.found();
            int columns = this.pickColumns();
            int x0 = this.px + 8;
            int y0 = this.py + 44 + 20;
            int column = (int) Math.floor((event.x() - x0) / 18);
            int row = (int) Math.floor((event.y() - y0) / 18);
            if (column >= 0 && column < columns && row >= 0 && row < this.pickRows()) {
                int at = (this.pickScroll + row) * columns + column;
                if (at < items.size()) {
                    Item item = items.get(at);
                    this.picking.accept(this.pickFrom == TaskForms.Pick.BLOCK && item instanceof net.minecraft.world.item.BlockItem block
                            ? BuiltInRegistries.BLOCK.getKey(block.getBlock()) : BuiltInRegistries.ITEM.getKey(item));
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (this.picking != null) {
            this.pickScroll -= (int) Math.signum(scrollY);
            return true;
        }
        if (!this.adding && this.tab == Tab.TASKS || this.tab == Tab.REWARDS) {
            this.scroll -= (int) Math.signum(scrollY);
            this.rebuild();
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.key() == InputConstants.KEY_ESCAPE && this.picking != null) {
            this.picking = null; // (from a kind of task: back to the kinds)
            this.rebuild();
            return true;
        }
        if (event.key() == InputConstants.KEY_ESCAPE && this.adding) {
            this.adding = false;
            this.rebuild();
            return true;
        }
        return super.keyPressed(event);
    }
}
