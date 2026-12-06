package dev.nookquests.gametest;

import static dev.nookquests.gametest.NookQuestsGameTests.check;
import static dev.nookquests.gametest.NookQuestsGameTests.test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import dev.nookquests.NookQuests;

/** The mod's own files, read as the game reads them. */
final class DataTests {
    private DataTests() {}

    /** The languages written by hand, and the regional ones that are copies of them (tools/gen_lang.py). */
    private static final List<String> LANGUAGES = List.of("ja_jp", "zh_cn", "zh_tw", "ko_kr", "es_es", "ru_ru", "pt_br",
            "zh_hk", "es_mx", "es_ar", "es_cl", "es_ec", "es_uy", "es_ve", "pt_pt");
    private static final Pattern PLACE = Pattern.compile("%(?:(\\d+)\\$)?s");

    static void register() {
        test("every_language_has_every_text_and_its_places", helper -> {
            Map<String, String> english = language("en_us");
            check(helper, english.size() > 40, "the English texts are there");
            for (String code : LANGUAGES) {
                Map<String, String> other = language(code);
                check(helper, other.keySet().equals(english.keySet()), code + " has other texts than en_us: "
                        + difference(english, other));
                for (Map.Entry<String, String> text : english.entrySet()) {
                    check(helper, places(text.getValue()).equals(places(other.get(text.getKey()))),
                            code + " fills other places than en_us in " + text.getKey());
                    check(helper, !other.get(text.getKey()).isBlank(), code + " has nothing for " + text.getKey());
                }
            }
        });
    }

    private static String difference(Map<String, String> english, Map<String, String> other) {
        List<String> odd = new ArrayList<>();
        english.keySet().stream().filter(key -> !other.containsKey(key)).forEach(key -> odd.add("-" + key));
        other.keySet().stream().filter(key -> !english.containsKey(key)).forEach(key -> odd.add("+" + key));
        return odd.toString();
    }

    /** Which of its arguments a text shows, in order: {@code %s} the next one, {@code %2$s} the second. */
    private static List<Integer> places(String text) {
        List<Integer> places = new ArrayList<>();
        Matcher matcher = PLACE.matcher(text);
        int next = 1;
        while (matcher.find()) {
            places.add(matcher.group(1) == null ? next++ : Integer.parseInt(matcher.group(1)));
        }
        Collections.sort(places);
        return places;
    }

    private static Map<String, String> language(String code) {
        String path = "/assets/" + NookQuests.MODID + "/lang/" + code + ".json";
        try (InputStream in = NookQuests.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("no " + path);
            }
            JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, String> texts = new TreeMap<>();
            for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
                texts.put(entry.getKey(), entry.getValue().getAsString());
            }
            return texts;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
