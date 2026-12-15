package dev.nookquests.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The tasks the editor's form can make and change: a kind names one thing (an item, a creature, a place...) and, where
 * it counts, how many. What else a task's JSON holds is kept as it is; a task of no kind here is worked on in the JSON.
 */
public enum TaskForms {
    ITEM("item", null, "item", Pick.ITEM, true, true),
    SUBMIT("submit", null, "item", Pick.ITEM, true, true),
    CRAFT("stat", "crafted", "of", Pick.ITEM, true, true),
    MINE("stat", "mined", "of", Pick.BLOCK, true, true),
    KILL("stat", "killed", "of", Pick.LIVING, true, true),
    ADVANCEMENT("advancement", null, "advancement", Pick.ADVANCEMENT, false, true),
    USE_BLOCK("use", null, "block", Pick.BLOCK, true, true),
    USE_ENTITY("use", null, "entity", Pick.ENTITY, true, true),
    LOOK_BLOCK("look", null, "block", Pick.BLOCK, false, true),
    LOOK_ENTITY("look", null, "entity", Pick.ENTITY, false, true),
    BIOME("location", null, "biome", Pick.BIOME, false, true),
    STRUCTURE("location", null, "structure", Pick.STRUCTURE, false, true),
    DIMENSION("location", null, "dimension", Pick.DIMENSION, false, true),
    CHECK("check", null, null, null, false, true),
    // changed in the form where a file has them, not offered: the menu stays short
    USED("stat", "used", "of", Pick.ITEM, true, false),
    PICKED_UP("stat", "picked_up", "of", Pick.ITEM, true, false),
    DROPPED("stat", "dropped", "of", Pick.ITEM, true, false),
    BROKEN("stat", "broken", "of", Pick.ITEM, true, false),
    KILLED_BY("stat", "killed_by", "of", Pick.LIVING, true, false);

    /** What the thing a task names is chosen from. */
    public enum Pick { ITEM, BLOCK, LIVING, ENTITY, ADVANCEMENT, BIOME, STRUCTURE, DIMENSION }

    private final String type;
    private final @Nullable String stat;
    private final @Nullable String field;
    public final @Nullable Pick pick;
    public final boolean counted;
    /** Whether the menu of tasks to add has it. */
    public final boolean offered;

    TaskForms(String type, @Nullable String stat, @Nullable String field, @Nullable Pick pick, boolean counted, boolean offered) {
        this.type = type;
        this.stat = stat;
        this.field = field;
        this.pick = pick;
        this.counted = counted;
        this.offered = offered;
    }

    /** A new task of this kind, of {@code thing} (null for a kind that names none). */
    public JsonObject make(@Nullable Identifier thing) {
        JsonObject task = new JsonObject();
        task.addProperty("type", this.type);
        if (this.stat != null) {
            task.addProperty("stat", "minecraft:" + this.stat);
        }
        if (this.field != null && thing != null) {
            task.addProperty(this.field, thing.toString());
        }
        if (this.counted) {
            task.addProperty("count", 1);
        }
        return task;
    }

    /** The kind {@code task} is, or null: one the form cannot show whole by one thing. */
    public static @Nullable TaskForms of(JsonObject task) {
        String type = word(task.get("type"));
        if (type == null) {
            return null;
        }
        type = type.startsWith("nookquests:") ? type.substring("nookquests:".length()) : type;
        String stat = word(task.get("stat"));
        stat = stat != null && stat.startsWith("minecraft:") ? stat.substring("minecraft:".length()) : stat;
        TaskForms found = null;
        for (TaskForms one : values()) {
            if (one.type.equals(type) && (one.stat == null || one.stat.equals(stat)) && (one.field == null || one.thing(task) != null)) {
                if (found != null) {
                    return null; // (a biome and a dimension together: one slot would hide the other)
                }
                found = one;
            }
        }
        return found;
    }

    /** The thing {@code task} names, as it is written ({@code #} before a tag), or null. */
    public @Nullable String thing(JsonObject task) {
        JsonElement named = this.field == null ? null : task.get(this.field);
        if (named instanceof JsonArray list) {
            return list.size() == 1 ? word(list.get(0)) : null;
        }
        return word(named);
    }

    /** Names {@code thing} in {@code task}. A state asked of the block that was named is let go: another may not have it. */
    public void name(JsonObject task, Identifier thing) {
        if (this.field != null && !thing.toString().equals(this.thing(task))) {
            task.addProperty(this.field, thing.toString());
            task.remove("state");
            if (this.pick == Pick.ITEM) {
                task.remove("components");
                task.remove("predicates");
            }
        }
    }

    private static @Nullable String word(@Nullable JsonElement json) {
        return json != null && json.isJsonPrimitive() && json.getAsJsonPrimitive().isString() ? json.getAsString() : null;
    }
}
