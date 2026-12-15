package dev.nookquests.client;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/** What the quest editor changed: the fields to save, between the quest as it was opened and as it is now. */
public final class EditChanges {
    private EditChanges() {}

    /** What a field left out of a quest's file stands for: written out where the file has none, it is no change. */
    private static final Map<String, JsonElement> UNWRITTEN = Map.of("tasks", new JsonArray(), "rewards", new JsonArray(), "optional",
            new JsonPrimitive(false), "hidden", new JsonPrimitive(false), "shape", new JsonPrimitive("square"), "size", new JsonPrimitive(1.0F));

    /**
     * The fields of {@code now} that differ from {@code opened} (a field gone: null, the file's own again); of the texts
     * only those in {@code language}, the others' staying as the server has them.
     */
    public static JsonObject of(JsonObject opened, JsonObject now, String language) {
        JsonObject changes = new JsonObject();
        for (Map.Entry<String, JsonElement> field : now.entrySet()) {
            JsonElement before = opened.has(field.getKey()) ? opened.get(field.getKey()) : UNWRITTEN.get(field.getKey());
            if (!Objects.equals(field.getValue(), before)) {
                changes.add(field.getKey(), field.getValue().deepCopy());
            }
        }
        for (String field : opened.keySet()) {
            if (!now.has(field)) {
                changes.add(field, JsonNull.INSTANCE);
            }
        }
        if (changes.get("texts") instanceof JsonObject texts) {
            JsonObject mine = new JsonObject();
            for (String field : List.of("title", "description")) {
                if (texts.get(field) instanceof JsonObject byLanguage && byLanguage.has(language)) {
                    JsonObject one = new JsonObject();
                    one.add(language, byLanguage.get(language));
                    mine.add(field, one);
                }
            }
            changes.add("texts", mine);
        }
        return changes;
    }
}
