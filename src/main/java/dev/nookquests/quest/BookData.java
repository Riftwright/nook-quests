package dev.nookquests.quest;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * The book as a server has it after its data packs are read, and as it tells its players: the chapters in their
 * order, and every quest with its place on the map worked out, its texts chosen and the quests it requires that are
 * really there. What a server's settings or parts leave out is not in it.
 */
public record BookData(List<GroupEntry> groups, List<ChapterEntry> chapters, List<QuestEntry> quests, List<LinkEntry> links,
        Map<String, Map<String, String>> texts) {
    public static final BookData EMPTY = new BookData(List.of(), List.of(), List.of(), List.of(), Map.of());

    /** A quest shown on another chapter's map as well: {@code quest} at {@code x, y} of {@code chapter}, in its own frame there. */
    public record LinkEntry(Identifier id, Identifier chapter, Identifier quest, float x, float y, Mark mark) {
        public static final Codec<LinkEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("id").forGetter(LinkEntry::id),
                Identifier.CODEC.fieldOf("chapter").forGetter(LinkEntry::chapter),
                Identifier.CODEC.fieldOf("quest").forGetter(LinkEntry::quest),
                Codec.FLOAT.fieldOf("x").forGetter(LinkEntry::x),
                Codec.FLOAT.fieldOf("y").forGetter(LinkEntry::y),
                Mark.MAP_CODEC.fieldOf("mark").forGetter(LinkEntry::mark)
        ).apply(i, LinkEntry::new));
    }

    /** A group of chapters shown, in the groups' order. */
    public record GroupEntry(Identifier id, Component title) {
        public static final Codec<GroupEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("id").forGetter(GroupEntry::id),
                ComponentSerialization.CODEC.fieldOf("title").forGetter(GroupEntry::title)
        ).apply(i, GroupEntry::new));
    }

    /** A chapter shown; {@code group}: the group it is listed under, one of {@link #groups}, or none. */
    public record ChapterEntry(Identifier id, ItemStack icon, Component title, Component description, Optional<Identifier> group) {
        public static final Codec<ChapterEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("id").forGetter(ChapterEntry::id),
                ItemStack.CODEC.fieldOf("icon").forGetter(ChapterEntry::icon),
                ComponentSerialization.CODEC.fieldOf("title").forGetter(ChapterEntry::title),
                ComponentSerialization.CODEC.fieldOf("description").forGetter(ChapterEntry::description),
                Identifier.CODEC.optionalFieldOf("group").forGetter(ChapterEntry::group)
        ).apply(i, ChapterEntry::new));
    }

    /**
     * A quest as the book has it. {@code requires}: every quest it waits on, for its lines and order; {@code needs}:
     * the requirements its file named, each as the quests standing for it here (one left out stands for what it
     * required; one no data pack has, for nothing: done), and {@code need}: how many of those must be met to open.
     */
    public record QuestEntry(Identifier id, Identifier chapter, ItemStack icon, float x, float y, List<Identifier> requires,
            List<List<Identifier>> needs, int need, List<Task> tasks, List<Reward> rewards, Component title, Component description,
            Mark mark, Optional<Repeat> repeat, List<Reward> chooseOne, Rules rules) {
        public static final Codec<QuestEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.fieldOf("id").forGetter(QuestEntry::id),
                Identifier.CODEC.fieldOf("chapter").forGetter(QuestEntry::chapter),
                ItemStack.CODEC.fieldOf("icon").forGetter(QuestEntry::icon),
                Codec.FLOAT.fieldOf("x").forGetter(QuestEntry::x),
                Codec.FLOAT.fieldOf("y").forGetter(QuestEntry::y),
                Identifier.CODEC.listOf().fieldOf("requires").forGetter(QuestEntry::requires),
                Identifier.CODEC.listOf().listOf().fieldOf("needs").forGetter(QuestEntry::needs),
                Codec.INT.fieldOf("need").forGetter(QuestEntry::need),
                Tasks.CODEC.listOf().fieldOf("tasks").forGetter(QuestEntry::tasks),
                Rewards.CODEC.listOf().fieldOf("rewards").forGetter(QuestEntry::rewards),
                ComponentSerialization.CODEC.fieldOf("title").forGetter(QuestEntry::title),
                ComponentSerialization.CODEC.fieldOf("description").forGetter(QuestEntry::description),
                Mark.MAP_CODEC.fieldOf("mark").forGetter(QuestEntry::mark),
                Repeat.CODEC.optionalFieldOf("repeat").forGetter(QuestEntry::repeat),
                Rewards.CODEC.listOf().fieldOf("choose_one").forGetter(QuestEntry::chooseOne),
                Rules.MAP_CODEC.forGetter(QuestEntry::rules)
        ).apply(i, QuestEntry::new));

        /** The same quest with other texts (the player's language's, of texts typed in the editor). */
        public QuestEntry withTexts(Component title, Component description) {
            return new QuestEntry(this.id, this.chapter, this.icon, this.x, this.y, this.requires, this.needs, this.need, this.tasks, this.rewards,
                    title, description, this.mark, this.repeat, this.chooseOne, this.rules);
        }

        /** Whether claiming it gives anything: rewards, or rewards to choose from. */
        public boolean hasRewards() {
            return !this.rewards.isEmpty() || !this.chooseOne.isEmpty();
        }

        /** Whether it opens, given which quests are done: {@code need} of its requirements met, each by all that stands for it. */
        public boolean opens(Predicate<Identifier> done) {
            int met = 0;
            for (List<Identifier> one : this.needs) {
                if (one.stream().allMatch(done)) {
                    met++;
                }
            }
            return met >= this.need;
        }

        /**
         * Whether a search for {@code query} (lower case) finds it: in its name, its description, its tasks' lines or its
         * rewards' names, as the player's language words them.
         */
        public boolean holds(String query) {
            List<Component> texts = new java.util.ArrayList<>(List.of(this.title, this.description));
            this.tasks.forEach(task -> texts.add(task.shownLine()));
            this.rewards.forEach(reward -> texts.add(reward.label()));
            this.chooseOne.forEach(reward -> texts.add(reward.label()));
            for (Component text : texts) {
                if (text.getString().toLowerCase(java.util.Locale.ROOT).contains(query)) {
                    return true;
                }
            }
            return false;
        }

        /** Whether it can still open, given which quests are closed for good: {@code need} of its requirements with none closed. */
        public boolean mayOpen(Predicate<Identifier> closed) {
            int possible = 0;
            for (List<Identifier> one : this.needs) {
                if (one.stream().noneMatch(closed)) {
                    possible++;
                }
            }
            return possible >= this.need;
        }

        /** Whether the requirement {@code before} still matters: false once enough of the others are met without it. */
        public boolean waitsOn(Identifier before, Predicate<Identifier> done) {
            if (done.test(before)) {
                return true;
            }
            int met = 0;
            for (List<Identifier> one : this.needs) {
                if (!one.contains(before) && one.stream().allMatch(done)) {
                    met++;
                }
            }
            return met < this.need;
        }
    }

    public static final Codec<BookData> CODEC = RecordCodecBuilder.create(i -> i.group(
            GroupEntry.CODEC.listOf().fieldOf("groups").forGetter(BookData::groups),
            ChapterEntry.CODEC.listOf().fieldOf("chapters").forGetter(BookData::chapters),
            QuestEntry.CODEC.listOf().fieldOf("quests").forGetter(BookData::quests),
            LinkEntry.CODEC.listOf().fieldOf("links").forGetter(BookData::links),
            Codec.unboundedMap(Codec.STRING, Codec.unboundedMap(Codec.STRING, Codec.STRING)).fieldOf("texts").forGetter(BookData::texts)
    ).apply(i, BookData::new));

    /**
     * The texts typed in the editor, by key ({@link ServerBook#editedKey}) and language: a name or a description whose
     * component is that key falls back to the text the server chose, and the player's book shows their own language's.
     */
    public Map<String, Map<String, String>> texts() {
        return this.texts;
    }

    public boolean isEmpty() {
        return this.quests.isEmpty();
    }
}
