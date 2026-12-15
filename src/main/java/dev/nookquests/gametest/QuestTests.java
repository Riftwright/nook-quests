package dev.nookquests.gametest;

import static dev.nookquests.gametest.NookQuestsGameTests.check;
import static dev.nookquests.gametest.NookQuestsGameTests.same;
import static dev.nookquests.gametest.NookQuestsGameTests.test;
import static dev.nookquests.gametest.NookQuestsGameTests.withPlayer;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;

import dev.nookquests.client.CjkLines;
import dev.nookquests.net.Network;
import dev.nookquests.progress.PlayerProgress;
import dev.nookquests.progress.QuestState;
import dev.nookquests.progress.QuestState.Status;
import dev.nookquests.progress.TeamTalk;
import dev.nookquests.progress.Teams;
import dev.nookquests.progress.Tracker;
import dev.nookquests.quest.BookData;
import dev.nookquests.quest.EditLayer;
import dev.nookquests.quest.Rewards;
import dev.nookquests.quest.Mark;
import dev.nookquests.quest.PlayTasks;
import dev.nookquests.quest.QuestData;
import dev.nookquests.quest.QuestNotes;
import dev.nookquests.quest.TimeLimit;
import dev.nookquests.ServerConfig;
import dev.nookquests.quest.ServerBook;
import io.netty.buffer.Unpooled;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.connection.ConnectionType;

/** The book, the tasks, the rewards and what is kept, tried on the quests of {@code data/nookquests_test}. */
final class QuestTests {
    private QuestTests() {}

    private static final String NS = "nookquests_test";

    private static Identifier q(String path) {
        return Identifier.fromNamespaceAndPath(NS, path);
    }

    private static ServerBook book(GameTestHelper helper) {
        return QuestData.book(helper.getLevel().getServer());
    }

    private static QuestState state(ServerPlayer player, String quest) {
        return Tracker.states(player).get(q(quest));
    }

    private static Status status(ServerPlayer player, String quest) {
        return state(player, quest).status();
    }

    /** Puts items in the player's inventory as picking them up does: the inventory menu tells of the change. */
    private static void hold(ServerPlayer player, Item item, int count) {
        player.getInventory().add(new ItemStack(item, count));
        player.inventoryMenu.broadcastChanges();
    }

    /** A right-click of the player's on the block at {@code at}, as the game asks each hand in turn. */
    private static void click(ServerPlayer player, BlockPos at) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false);
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, at, hit));
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.OFF_HAND, at, hit));
    }

    private static int held(ServerPlayer player, Item item) {
        int count = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(item)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    static void register() {
        test("book_holds_the_quests_that_can_be_done_here", helper -> {
            Set<Identifier> ids = book(helper).questIds();
            for (String in : List.of("first/log", "first/planks", "first/stone_age", "first/hidden", "first/zombies", "first/read_me",
                    "first/after_gone", "first/after_conditioned", "first/bad_reward", "first/unknown_field", "first/no_tasks", "first/read_page",
                    "first/two_tasks", "first/misspelled", "first/after_ring", "first/self", "first/flag", "first/many_tasks",
                    "odd_icon/inside", "second/far", "second/placed", "second/laid_out", "aaa_last/only", "first/pearls", "first/odd_reward",
                    "odd_count/inside", "odd_count/parts")) {
                check(helper, ids.contains(q(in)), in + " should be in the book");
            }
            // its advancement not loaded; a condition not met; a ring; an item, a mob and a kind of task nobody has;
            // a chapter that was not loaded
            // ...two tasks kept under one name; a place out of all reason
            for (String out : List.of("first/gone", "first/conditioned", "first/ring_a", "first/ring_b", "first/unknown_item", "first/empty_tag",
                    "first/unknown_stat", "first/unknown_type", "gated/inside", "first/same_names", "first/name_and_place",
                    "first/far_pos")) {
                check(helper, !ids.contains(q(out)), out + " should be left out of the book");
            }
        });

        test("a_ring_takes_only_its_own_quests_out", helper -> {
            ServerBook book = book(helper);
            same(helper, List.of(q("first/hidden"), q("first/log")), book.quest(q("first/after_ring")).requires(),
                    "behind the ring: what the ring's quests required outside the ring, and its own");
            same(helper, List.of(), book.quest(q("first/self")).requires(), "a quest that requires itself requires nothing");
            List<String> remarks = book.remarks();
            check(helper, remarks.stream().anyMatch(line -> line.contains("first/ring_a") && line.contains("requires itself, through")),
                    "the ring's quests are named: " + remarks);
            check(helper, remarks.stream().noneMatch(line -> line.contains("first/after_ring")), "what stood behind the ring is not: " + remarks);
            check(helper, remarks.stream().anyMatch(line -> line.contains("first/self requires itself")), "a quest requiring itself is said: " + remarks);
            check(helper, remarks.stream().anyMatch(line -> line.contains("first/same_names") && line.contains("same name")),
                    "tasks kept under one name are said: " + remarks);
            check(helper, remarks.stream().anyMatch(line -> line.contains("first/name_and_place") && line.contains("same name")),
                    "and a name that is another task's place: " + remarks);
        });

        test("a_quest_left_out_passes_on_what_it_required", helper -> {
            same(helper, List.of(q("first/log")), book(helper).quest(q("first/after_gone")).requires(), "after a quest left out");
            // a file its condition kept out passes on what it required, as a quest left out does
            same(helper, List.of(q("first/read_me"), q("first/log")), book(helper).quest(q("first/after_conditioned")).requires(),
                    "after a file not read");
        });

        test("chapters_come_in_their_order_and_empty_ones_are_not_shown", helper -> {
            List<Identifier> chapters = book(helper).data().chapters().stream().map(BookData.ChapterEntry::id).toList();
            same(helper, List.of(q("first"), q("second"), q("tree"), q("shape"), q("odd_icon"), q("odd_count"), q("aaa_last"), q("play"), q("grouped_none"),
                    q("grouped_a"), q("grouped_b")), chapters, "the chapters: those of no group first, then the groups by their order");
            same(helper, List.of(q("sooner"), q("later")), book(helper).data().groups().stream().map(BookData.GroupEntry::id).toList(),
                    "the groups that have chapters, in their order");
            same(helper, "Sooner", book(helper).data().groups().get(0).title().getString(), "a group's own title");
            same(helper, Optional.of(q("later")), book(helper).data().chapters().get(10).group(), "a chapter knows its group");
            same(helper, Optional.empty(), book(helper).data().chapters().get(8).group(), "a group no data pack has: none");
            check(helper, book(helper).remarks().stream().anyMatch(line -> line.contains("grouped_none") && line.contains("no_such_group")),
                    "and the log says so: " + book(helper).remarks());
            BookData.ChapterEntry first = book(helper).data().chapters().get(0);
            same(helper, "First steps", first.title().getString(), "a chapter's own title");
            check(helper, first.icon().is(Items.OAK_LOG), "a chapter's icon is the item its file names");
            check(helper, book(helper).data().chapters().get(6).icon().is(Items.BOOK), "a chapter with no icon has a book");
            check(helper, book(helper).data().chapters().get(4).icon().is(Items.BOOK), "and so has one whose icon is an item of no mod");
            check(helper, book(helper).quest(q("odd_icon/inside")).icon().is(Items.BOOK), "a quest whose icon is of no mod is kept, with a book");
        });

        test("quests_are_laid_out_behind_what_they_require", helper -> {
            ServerBook book = book(helper);
            Map<Identifier, Set<String>> taken = new HashMap<>();
            for (BookData.QuestEntry quest : book.inOrder()) {
                check(helper, taken.computeIfAbsent(quest.chapter(), c -> new HashSet<>()).add(quest.x() + "," + quest.y()),
                        quest.id() + " stands where another quest of its chapter stands");
                for (Identifier before : quest.requires()) {
                    BookData.QuestEntry required = book.quest(before);
                    if (required.chapter().equals(quest.chapter()) && !quest.id().getPath().startsWith("second/")) {
                        check(helper, quest.x() > required.x(), quest.id() + " should stand to the right of " + before);
                    }
                }
            }
            BookData.QuestEntry far = book.quest(q("second/far"));
            check(helper, far.x() == 2.0F && far.y() == 1.0F, "a quest with a pos stands there");
            BookData.QuestEntry placed = book.quest(q("second/placed"));
            check(helper, placed.x() == 0.0F && placed.y() == 0.5F, "a pos may be between places");
            BookData.QuestEntry laidOut = book.quest(q("second/laid_out"));
            check(helper, laidOut.x() == 0.0F && laidOut.y() == 3.0F, "a laid-out quest stands two rows under the placed ones, was "
                    + laidOut.x() + "," + laidOut.y());
        });

        test("a_laid_out_chapter_keeps_each_quest_beside_what_it_requires", helper -> {
            ServerBook book = book(helper);
            Map<String, String> expected = Map.of("tree/root", "0.0,0.0", "tree/alone", "0.0,2.0", "tree/p1", "1.0,0.0", "tree/p2", "1.0,1.0",
                    "tree/zz", "2.0,0.0", "tree/aa", "2.0,1.0");
            expected.forEach((name, place) -> {
                BookData.QuestEntry quest = book.quest(q(name));
                same(helper, place, quest.x() + "," + quest.y(), "where " + name + " stands");
            });
        });

        test("quests_take_their_icon_and_texts_from_file_task_or_default", helper -> {
            ServerBook book = book(helper);
            check(helper, book.quest(q("second/far")).icon().is(Items.DIAMOND_PICKAXE), "the icon its file names");
            check(helper, book.quest(q("first/planks")).icon().is(Items.OAK_PLANKS), "else the item its first task asks for");
            check(helper, book.quest(q("first/stone_age")).icon().is(Items.WOODEN_PICKAXE), "else its advancement's own icon");
            check(helper, book.quest(q("first/read_me")).icon().is(Items.BOOK), "else a book");
            same(helper, "Planks", book.quest(q("first/planks")).title().getString(), "the title its file gives");
            same(helper, "Hold some dirt", book.quest(q("first/hidden")).tasks().get(0).shownLine().getString(), "a task's own text");
        });

        test("icons_the_game_makes_no_stack_of_are_shown_all_the_same", helper -> {
            ServerBook book = book(helper);
            ItemStack chapter = book.data().chapters().get(5).icon();
            check(helper, chapter.is(Items.ENDER_PEARL) && chapter.getCount() == 1, "a chapter's icon of 64 pearls is a pearl, was " + chapter);
            ItemStack swords = book.quest(q("odd_count/inside")).icon();
            check(helper, swords.is(Items.DIAMOND_SWORD) && swords.getCount() == 1, "a quest's icon of two swords is a sword, was " + swords);
            check(helper, book.quest(q("odd_count/parts")).icon().is(Items.BOOK), "an icon whose parts do not go together is a book");
            check(helper, book.remarks().stream().anyMatch(line -> line.contains("odd_count/parts") && line.contains("icon")),
                    "and is said: " + book.remarks());
            for (BookData.ChapterEntry entry : book.data().chapters()) {
                check(helper, !entry.icon().isEmpty(), entry.id() + " has an icon (an empty one cannot be sent)");
            }
            for (BookData.QuestEntry entry : book.inOrder()) {
                check(helper, !entry.icon().isEmpty(), entry.id() + " has an icon (an empty one cannot be sent)");
            }
        });

        test("rewards_nobody_can_give_are_left_out", helper -> {
            ServerBook book = book(helper);
            same(helper, 1, book.quest(q("first/odd_reward")).rewards().size(), "only the experience is left");
            check(helper, book.remarks().stream().anyMatch(line -> line.contains("first/odd_reward") && line.contains("no_such_table")),
                    "the loot table of no data pack is said: " + book.remarks());
            check(helper, book.remarks().stream().anyMatch(line -> line.contains("first/odd_reward") && line.contains("cannot be made")),
                    "and the item that cannot be made: " + book.remarks());
            same(helper, 2, book.quest(q("first/pearls")).rewards().size(), "more than a stack is no reason to leave a reward out");
            same(helper, 1, book.quest(q("first/read_me")).rewards().size(), "nor is a loot table that is there");
        });

        withPlayer("a_reward_of_more_than_a_stack_is_given_in_stacks", (helper, player) -> {
            check(helper, Tracker.press(player, q("first/pearls"), 0), "the box");
            same(helper, 1, Tracker.claim(player, Optional.of(q("first/pearls"))), "claimed");
            same(helper, 40, held(player, Items.ENDER_PEARL), "forty pearls, sixteen a stack");
            same(helper, 2, held(player, Items.WOODEN_SWORD), "two swords, one a stack");
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                ItemStack stack = player.getInventory().getItem(slot);
                check(helper, stack.getCount() <= stack.getMaxStackSize(), "no stack over its size: " + stack);
            }
            for (dev.nookquests.quest.Reward reward : book(helper).quest(q("first/pearls")).rewards()) {
                check(helper, !reward.icon().isEmpty() && !reward.label().getString().isEmpty(), "the reward is drawn with its item: " + reward);
            }
        });

        test("files_of_a_later_version_are_read_past", helper -> {
            ServerBook book = book(helper);
            check(helper, book.quest(q("first/unknown_field")) != null, "a field this version does not know is read past");
            same(helper, 1, book.quest(q("first/bad_reward")).rewards().size(), "rewards that cannot be read are left out, the rest kept");
        });

        test("fields_nothing_reads_are_named_as_the_files_are_read", helper -> {
            List<String> notes = QuestData.notes();
            check(helper, notes.stream().anyMatch(note -> note.contains("first/unknown_field") && note.contains("\"a_field_of_a_later_version\"")),
                    "a field of the quest itself: " + notes);
            check(helper, notes.stream().anyMatch(note -> note.contains("first/misspelled") && note.contains("\"cout\" in task 1")
                    && note.contains("count")), "a field of a task, with the fields it does read: " + notes);
            check(helper, notes.stream().anyMatch(note -> note.contains("first/misspelled") && note.contains("\"pionts\" in reward 1")),
                    "a field of a reward: " + notes);
            check(helper, notes.stream().noneMatch(note -> note.contains("first/log:") || note.contains("first/planks:")
                    || note.contains("first/hidden:") || note.contains("nookquests_test:first:")), "nothing said of files with no such field: " + notes);
            same(helper, 3, notes.size(), "and nothing else: " + notes);
            same(helper, 1, book(helper).quest(q("first/misspelled")).tasks().get(0).goal(), "the misspelled count is read as none given");
        });

        withPlayer("an_advancement_made_for_a_quest_shows_nowhere_and_does_its_quest", (helper, player) -> {
            MinecraftServer server = helper.getLevel().getServer();
            AdvancementHolder holder = server.getAdvancements().get(q("quest/has_dirt"));
            check(helper, holder != null && holder.value().display().isEmpty(), "the quest's advancement has no display");
            same(helper, Status.OPEN, status(player, "first/hidden"), "before");
            hold(player, Items.DIRT, 1);
            check(helper, player.getAdvancements().getOrStartProgress(holder).isDone(), "holding dirt earns the advancement");
            same(helper, Status.COMPLETE, status(player, "first/hidden"), "after");
        });

        withPlayer("an_item_task_counts_the_whole_inventory_and_stays_done", (helper, player) -> {
            player.getInventory().setItem(3, new ItemStack(Items.OAK_PLANKS, 5));
            same(helper, List.of(5), state(player, "first/planks").values(), "five planks");
            player.getInventory().setItem(20, new ItemStack(Items.OAK_PLANKS, 3));
            same(helper, List.of(8), state(player, "first/planks").values(), "eight planks in two stacks");
            same(helper, Status.LOCKED, status(player, "first/planks"), "what it requires is not done yet");
            hold(player, Items.BIRCH_LOG, 1); // any log: the task names the tag
            same(helper, Status.COMPLETE, status(player, "first/log"), "a log held");
            same(helper, Status.COMPLETE, status(player, "first/planks"), "done early, done when it opens");
            player.getInventory().clearContent();
            same(helper, Status.COMPLETE, status(player, "first/planks"), "the planks gone, the quest stays done");
            same(helper, List.of(8), state(player, "first/planks").values(), "and its count stays at its goal");
        });

        withPlayer("a_statistic_task_counts_kills", (helper, player) -> {
            player.awardStat(Stats.ENTITY_KILLED.get(EntityTypes.ZOMBIE), 2);
            same(helper, List.of(2), state(player, "first/zombies").values(), "two zombies");
            same(helper, Status.OPEN, status(player, "first/zombies"), "two of three");
            player.awardStat(Stats.ENTITY_KILLED.get(EntityTypes.HUSK), 1);
            same(helper, Status.CLAIMED, status(player, "first/zombies"), "three of either kind: done, and with nothing to claim");
            player.awardStat(Stats.ENTITY_KILLED.get(EntityTypes.CREEPER), 5);
            same(helper, List.of(3), state(player, "first/zombies").values(), "a count stops at its goal");
        });

        withPlayer("a_box_is_ticked_only_in_an_open_quest", (helper, player) -> {
            check(helper, !Tracker.press(player, q("first/read_me"), 0), "not while what the quest requires is not done");
            same(helper, Status.LOCKED, status(player, "first/read_me"), "still locked");
            hold(player, Items.OAK_LOG, 1);
            check(helper, !Tracker.press(player, q("first/read_me"), 1), "not a task the quest does not have");
            check(helper, !Tracker.press(player, q("first/log"), 0), "not a task that is no box");
            check(helper, !Tracker.press(player, q("first/nowhere"), 0), "not a quest that is not there");
            check(helper, Tracker.press(player, q("first/read_me"), 0), "the box of an open quest");
            same(helper, Status.COMPLETE, status(player, "first/read_me"), "ticked");
            check(helper, !Tracker.press(player, q("first/read_me"), 0), "not twice");
        });

        withPlayer("two_tasks_are_both_needed", (helper, player) -> {
            hold(player, Items.APPLE, 3);
            same(helper, List.of(3, 0), state(player, "first/two_tasks").values(), "the apples held, the box not ticked");
            same(helper, Status.OPEN, status(player, "first/two_tasks"), "one of two");
            check(helper, Tracker.press(player, q("first/two_tasks"), 1), "the box");
            same(helper, Status.COMPLETE, status(player, "first/two_tasks"), "both");
        });

        withPlayer("a_quest_with_nothing_to_do_is_done_as_it_opens", (helper, player) -> {
            same(helper, Status.LOCKED, status(player, "first/no_tasks"), "before");
            hold(player, Items.OAK_LOG, 1);
            same(helper, Status.CLAIMED, status(player, "first/no_tasks"), "after");
        });

        withPlayer("a_page_of_nothing_to_do_and_a_reward_is_done_once_read", (helper, player) -> {
            check(helper, !Tracker.press(player, q("first/read_page"), Network.Press.READ), "not read while it is locked");
            hold(player, Items.OAK_LOG, 1);
            same(helper, Status.OPEN, status(player, "first/read_page"), "open, its page not opened yet");
            same(helper, 0, Tracker.claim(player, Optional.of(q("first/read_page"))), "nothing to claim before it is read");
            check(helper, !Tracker.press(player, q("first/log"), Network.Press.READ), "a quest with tasks is not read done");
            check(helper, !Tracker.press(player, q("first/no_tasks"), Network.Press.READ), "nor one already done");
            check(helper, Tracker.press(player, q("first/read_page"), Network.Press.READ), "its page opened");
            same(helper, Status.COMPLETE, status(player, "first/read_page"), "read, its reward waiting");
            check(helper, !Tracker.press(player, q("first/read_page"), Network.Press.READ), "not twice");
            same(helper, 1, Tracker.claim(player, Optional.of(q("first/read_page"))), "claimed");
            same(helper, 2, held(player, Items.BREAD), "two breads");
            same(helper, Status.CLAIMED, status(player, "first/read_page"), "claimed");
        });

        withPlayer("a_page_to_read_again_is_read_each_round", (helper, player) -> {
            same(helper, Status.OPEN, status(player, "play/read_again"), "open, not read");
            check(helper, Tracker.press(player, q("play/read_again"), Network.Press.READ), "read");
            same(helper, 1, Tracker.claim(player, Optional.of(q("play/read_again"))), "claimed");
            same(helper, Status.OPEN, status(player, "play/read_again"), "open again, to be read again");
            check(helper, Tracker.press(player, q("play/read_again"), Network.Press.READ), "read again");
            same(helper, Status.COMPLETE, status(player, "play/read_again"), "done again");
            check(helper, !Tracker.press(player, q("play/read_again"), Network.Press.READ, QuestData.generation() + 1),
                    "not from a book older or newer than the server's");
        });

        withPlayer("a_page_read_by_a_teammate_is_read_for_the_team", (helper, player) -> {
            ServerPlayer other = NookQuestsGameTests.join(helper);
            try {
                check(helper, TeamTalk.ask(player, TeamTalk.CREATE, "", Optional.empty()), "a team made");
                java.util.UUID team = Teams.of(helper.getLevel().getServer()).teamOf(player.getUUID()).id();
                check(helper, TeamTalk.ask(player, TeamTalk.INVITE, other.getGameProfile().name(), Optional.empty()), "invited");
                check(helper, TeamTalk.ask(other, TeamTalk.ACCEPT, "", Optional.of(team)), "and joins");
                hold(player, Items.OAK_LOG, 1);
                check(helper, Tracker.press(player, q("first/read_page"), Network.Press.READ), "read by one");
                same(helper, Status.COMPLETE, status(other, "first/read_page"), "done for the other, their reward waiting");
            } finally {
                NookQuestsGameTests.leave(other);
            }
        });

        withPlayer("a_page_claimed_before_reading_was_asked_stays_claimed", (helper, player) -> {
            // a save of 1.2.0, where the quest was done as it opened and its reward taken
            hold(player, Items.OAK_LOG, 1);
            Tracker.progress(player).claim(q("first/read_page"), 0);
            same(helper, Status.CLAIMED, status(player, "first/read_page"), "still claimed, not open again");
        });

        withPlayer("a_reward_is_claimed_once", (helper, player) -> {
            same(helper, 0, Tracker.claim(player, Optional.of(q("first/log"))), "nothing to claim of a quest not done");
            hold(player, Items.OAK_LOG, 1);
            same(helper, 0, Tracker.claim(player, Optional.of(q("first/nowhere"))), "nor of a quest that is not there");
            same(helper, 1, Tracker.claim(player, Optional.of(q("first/log"))), "the reward of a quest done");
            same(helper, 4, held(player, Items.OAK_PLANKS), "four planks");
            same(helper, 5, player.totalExperience, "five experience");
            same(helper, Status.CLAIMED, status(player, "first/log"), "claimed");
            same(helper, 0, Tracker.claim(player, Optional.of(q("first/log"))), "not twice");
            same(helper, 4, held(player, Items.OAK_PLANKS), "still four planks");
        });

        withPlayer("claiming_everything_takes_every_waiting_reward", (helper, player) -> {
            hold(player, Items.OAK_LOG, 1);
            hold(player, Items.DIRT, 1);
            check(helper, Tracker.press(player, q("first/read_me"), 0), "the box");
            same(helper, 3, Tracker.claim(player, Optional.empty()), "the log's, the dirt's and the box's");
            same(helper, 3, held(player, Items.TORCH), "the dirt quest's torches");
            same(helper, 1, held(player, Items.APPLE), "the apple the loot table gives");
            same(helper, 0, Tracker.claim(player, Optional.empty()), "nothing left");
        });

        withPlayer("a_reward_that_finds_no_room_lies_at_the_feet", (helper, player) -> {
            hold(player, Items.OAK_LOG, 1);
            same(helper, Status.COMPLETE, status(player, "first/log"), "done");
            for (int slot = 0; slot < 36; slot++) {
                player.getInventory().setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
            }
            same(helper, 1, Tracker.claim(player, Optional.of(q("first/log"))), "claimed");
            same(helper, 0, held(player, Items.OAK_PLANKS), "no room for the planks");
            List<ItemEntity> lying = helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3.0),
                    drop -> drop.getItem().is(Items.OAK_PLANKS));
            same(helper, 4, lying.stream().mapToInt(drop -> drop.getItem().getCount()).sum(), "the planks lying by the player");
            lying.forEach(Entity::discard);
        });

        withPlayer("an_advancement_taken_back_reopens_its_quest_but_pays_once", (helper, player) -> {
            MinecraftServer server = helper.getLevel().getServer();
            AdvancementHolder holder = server.getAdvancements().get(q("quest/has_dirt"));
            hold(player, Items.DIRT, 1);
            same(helper, 1, Tracker.claim(player, Optional.of(q("first/hidden"))), "claimed");
            player.getAdvancements().revoke(holder, "dirt");
            same(helper, Status.OPEN, status(player, "first/hidden"), "the advancement taken back, the quest open again");
            player.getAdvancements().award(holder, "dirt");
            same(helper, Status.CLAIMED, status(player, "first/hidden"), "earned again: done, the reward already had");
            same(helper, 0, Tracker.claim(player, Optional.of(q("first/hidden"))), "nothing to claim twice");
        });

        withPlayer("reset_forgets_a_quest_and_takes_back_its_own_advancement", (helper, player) -> {
            MinecraftServer server = helper.getLevel().getServer();
            AdvancementHolder hidden = server.getAdvancements().get(q("quest/has_dirt"));
            hold(player, Items.DIRT, 1);
            hold(player, Items.OAK_LOG, 1);
            Tracker.claim(player, Optional.empty());
            player.getInventory().clearContent();
            player.inventoryMenu.broadcastChanges(); // as every tick does: the dirt is seen to be gone
            Tracker.reset(player, Optional.of(q("first/hidden")));
            check(helper, !player.getAdvancements().getOrStartProgress(hidden).isDone(), "the quest's own advancement is taken back");
            same(helper, Status.OPEN, status(player, "first/hidden"), "the quest reset");
            same(helper, Status.CLAIMED, status(player, "first/log"), "another quest untouched");
            hold(player, Items.DIRT, 1);
            same(helper, 1, Tracker.claim(player, Optional.of(q("first/hidden"))), "and can be claimed again");
            Tracker.reset(player, Optional.empty());
            same(helper, Status.OPEN, status(player, "first/log"), "everything reset: the log quest open (no log held now)");
        });

        withPlayer("reset_leaves_an_advancement_that_was_not_made_for_a_quest", (helper, player) -> {
            MinecraftServer server = helper.getLevel().getServer();
            AdvancementHolder flag = server.getAdvancements().get(q("flag/other"));
            check(helper, flag != null && flag.value().display().isEmpty() && !Tracker.madeForAQuest(flag), "no display, and not under quest/");
            check(helper, Tracker.madeForAQuest(server.getAdvancements().get(q("quest/has_dirt"))), "the one under quest/ is made for a quest");
            hold(player, Items.SAND, 1);
            same(helper, Status.CLAIMED, status(player, "first/flag"), "done (it has nothing to claim)");
            Tracker.reset(player, Optional.empty());
            check(helper, player.getAdvancements().getOrStartProgress(flag).isDone(), "a reset of everything leaves it earned");
            same(helper, Status.CLAIMED, status(player, "first/flag"), "so its quest is still done");
        });

        withPlayer("the_dead_claim_nothing_and_tick_nothing", (helper, player) -> {
            hold(player, Items.OAK_LOG, 1);
            same(helper, Status.COMPLETE, status(player, "first/log"), "a reward waiting");
            player.setHealth(0.0F);
            check(helper, !player.isAlive(), "dead");
            same(helper, 0, Tracker.claim(player, Optional.of(q("first/log"))), "nothing given to the dead");
            same(helper, 0, Tracker.claim(player, Optional.empty()), "nor everything");
            check(helper, !Tracker.press(player, q("first/read_me"), 0), "nor a box ticked");
            check(helper, !Tracker.progress(player).claimed(q("first/log"), 0), "the claim is not written down: it waits");
            player.setHealth(20.0F);
            same(helper, 1, Tracker.claim(player, Optional.of(q("first/log"))), "alive again, it is theirs");
        });

        withPlayer("only_so_many_asks_are_heard_in_a_tick", (helper, player) -> {
            int heard = 0;
            for (int i = 0; i < Tracker.ASKS_A_TICK + 30; i++) {
                if (Tracker.mayAsk(player)) {
                    heard++;
                }
            }
            check(helper, heard <= Tracker.ASKS_A_TICK && heard > 0, "heard " + heard + " of " + (Tracker.ASKS_A_TICK + 30));
        });

        withPlayer("the_games_own_announcement_is_noted_until_the_player_is_looked_at", (helper, player) -> {
            MinecraftServer server = helper.getLevel().getServer();
            AdvancementHolder stone = server.getAdvancements().get(Identifier.withDefaultNamespace("story/mine_stone"));
            check(helper, Tracker.announced(player).isEmpty(), "nothing announced yet");
            hold(player, Items.DIRT, 1); // the quest's own advancement: no display, announces nothing
            check(helper, Tracker.announced(player).isEmpty(), "an advancement with no display announces nothing");
            hold(player, Items.COBBLESTONE, 1); // Stone Age: watched by a quest, and shows the game's toast
            same(helper, Set.of(stone.id()), Tracker.announced(player), "a watched advancement that shows its toast");
            Tracker.look(player);
            check(helper, Tracker.announced(player).isEmpty(), "forgotten once the player has been looked at");
        });

        // The server's own commands: 26.4 builds its tree from RegisterCommandsEvent and refuses an argument or a
        // suggestion not of its kinds (the server would not start), so this also shows the command is on the server.
        withPlayer("an_operator_sets_a_quest_done_and_resets_it_by_command", (helper, player) -> {
            MinecraftServer server = helper.getLevel().getServer();
            net.minecraft.commands.Commands commands = server.getCommands();
            String line = "nookquests reset " + player.getGameProfile().name() + " " + q("second/far");
            try {
                commands.parseBox().parse(line, net.minecraft.commands.ParseContext.of(server.createCommandSourceStack())).unpack();
            } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
                check(helper, false, "the server takes \"" + line + "\": " + e.getMessage());
            }
            // what a player typing the command is offered, as the server answers a client's request (26.4: by the
            // command tree's suggestion box; a raw lambda there would stop the server at start)
            server.getPlayerList().op(player.nameAndId(), Optional.of(net.minecraft.server.permissions.LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
            try {
                String typed = "nookquests reset " + player.getGameProfile().name() + " " + q("second/f");
                List<String> offered = commands.suggestionBox()
                        .parse(new com.mojang.brigadier.StringReader(typed), new net.minecraft.commands.ServerPlayerSuggestionContext(player))
                        .computeSuggestions().join().getList().stream().map(com.mojang.brigadier.suggestion.Suggestion::getText).toList();
                check(helper, offered.contains(q("second/far").toString()), "the quest is offered as it is typed: " + offered);
            } finally {
                server.getPlayerList().deop(player.nameAndId());
            }
            same(helper, Status.LOCKED, status(player, "second/far"), "before");
            commands.performPrefixedCommand(server.createCommandSourceStack(),
                    "nookquests complete " + player.getGameProfile().name() + " " + q("second/far"));
            same(helper, Status.CLAIMED, status(player, "second/far"), "set done (it has nothing to claim)");
            commands.performPrefixedCommand(server.createCommandSourceStack(),
                    "nookquests reset " + player.getGameProfile().name() + " " + q("second/far"));
            same(helper, Status.LOCKED, status(player, "second/far"), "reset");
            commands.performPrefixedCommand(server.createCommandSourceStack(), "nookquests complete " + player.getGameProfile().name() + " " + q("no/such"));
            check(helper, !Tracker.progress(player).forced(q("no/such")), "a quest that is not there is not set done");
        });

        withPlayer("news_names_what_was_done_and_whether_the_game_already_said_so", (helper, player) -> {
            MinecraftServer server = helper.getLevel().getServer();
            ServerBook book = book(helper);
            hold(player, Items.OAK_LOG, 1);
            player.getInventory().setItem(5, new ItemStack(Items.OAK_PLANKS, 8));
            Map<Identifier, QuestState> before = Tracker.states(player);
            same(helper, Status.OPEN, before.get(q("first/stone_age")).status(), "open, its advancement not earned");
            hold(player, Items.COBBLESTONE, 1); // earns Stone Age, which shows its own toast
            hold(player, Items.DIRT, 1); // earns the quest's own advancement, which shows nothing
            AdvancementHolder stone = server.getAdvancements().get(Identifier.withDefaultNamespace("story/mine_stone"));
            check(helper, player.getAdvancements().getOrStartProgress(stone).isDone(), "cobblestone earns Stone Age");
            Map<Identifier, QuestState> now = Tracker.states(player);
            Network.State news = Tracker.news(book, before, now, Set.of(stone.id()));
            check(helper, news.done().contains(new Network.Done(q("first/stone_age"), List.of(stone.id()))),
                    "done beside the game's toast, which is named: " + news.done());
            check(helper, news.done().contains(new Network.Done(q("first/hidden"), List.of())), "done with nothing else announcing it, " + news.done());
            same(helper, 2, news.done().size(), "nothing else done");
            check(helper, news.states().containsKey(q("first/stone_age")) && !news.states().containsKey(q("first/log")),
                    "only what changed is told");
            check(helper, Tracker.news(book, now, now, Set.of()).states().isEmpty(), "nothing changed, nothing told");
        });

        test("two_players_each_have_their_own_progress_and_rewards", helper -> {
            ServerPlayer first = NookQuestsGameTests.join(helper);
            ServerPlayer second = NookQuestsGameTests.join(helper);
            try {
                hold(first, Items.OAK_LOG, 1);
                same(helper, Status.COMPLETE, status(first, "first/log"), "the one who holds the log");
                same(helper, Status.OPEN, status(second, "first/log"), "the other, who does not");
                same(helper, 1, Tracker.claim(first, Optional.of(q("first/log"))), "the first claims");
                same(helper, 0, Tracker.claim(second, Optional.of(q("first/log"))), "the second has nothing to claim");
                same(helper, 4, held(first, Items.OAK_PLANKS), "the first's planks");
                same(helper, 0, held(second, Items.OAK_PLANKS), "none for the second");
                check(helper, Tracker.press(second, q("first/bad_reward"), 0), "the second ticks a box");
                same(helper, Status.OPEN, status(first, "first/bad_reward"), "which is not ticked for the first");
                hold(second, Items.OAK_LOG, 1);
                same(helper, 1, Tracker.claim(second, Optional.of(q("first/log"))), "the second's own log, the second's own reward");
                same(helper, 4, held(second, Items.OAK_PLANKS), "the second's planks");
                same(helper, 4, held(first, Items.OAK_PLANKS), "and no more for the first");
                same(helper, 0, Tracker.claim(first, Optional.of(q("first/log"))), "nor a second claim");
            } finally {
                NookQuestsGameTests.leave(first);
                NookQuestsGameTests.leave(second);
            }
        });

        test("what_is_kept_goes_through_death_and_a_save", helper -> {
            MinecraftServer server = helper.getLevel().getServer();
            ServerPlayer player = NookQuestsGameTests.join(helper);
            try {
                hold(player, Items.OAK_LOG, 1);
                Tracker.claim(player, Optional.of(q("first/log")));
                check(helper, Tracker.press(player, q("first/read_me"), 0), "a box ticked");
                // as the player's file is written and read
                PlayerProgress kept = Tracker.progress(player);
                Tag saved = PlayerProgress.CODEC.codec().encodeStart(NbtOps.INSTANCE, kept).getOrThrow();
                PlayerProgress read = PlayerProgress.CODEC.codec().parse(NbtOps.INSTANCE, saved).getOrThrow();
                check(helper, read.claimed(q("first/log"), 0), "a claim is saved");
                same(helper, 1, read.value(Tracker.key(q("first/read_me"), book(helper).quest(q("first/read_me")).tasks().get(0), 0)), "a tick is saved");
                // a save of an older or newer version: fields missing or unknown
                PlayerProgress empty = PlayerProgress.CODEC.codec().parse(JsonOps.INSTANCE,
                        com.google.gson.JsonParser.parseString("{\"a_field_of_a_later_version\": 3}")).getOrThrow();
                check(helper, !empty.claimed(q("first/log"), 0), "a save with none of the fields reads as nothing kept");
                // death
                player.getInventory().clearContent();
                player = server.getPlayerList().respawn(player, false, Entity.RemovalReason.KILLED);
                same(helper, Status.CLAIMED, status(player, "first/log"), "after death: the log quest stays done and claimed");
                same(helper, Status.COMPLETE, status(player, "first/read_me"), "after death: the box stays ticked");
            } finally {
                NookQuestsGameTests.leave(player);
            }
        });

        test("payloads_go_through_the_wire_whole", helper -> {
            MinecraftServer server = helper.getLevel().getServer();
            BookData data = book(helper).data();
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), server.registryAccess(), ConnectionType.NEOFORGE);
            Network.Book.STREAM_CODEC.encode(buffer, new Network.Book(data, 5, true, true));
            Network.Book decoded = Network.Book.STREAM_CODEC.decode(buffer);
            BookData back = decoded.data();
            same(helper, 5, decoded.generation(), "the book's generation");
            var ops = server.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            JsonElement sent = BookData.CODEC.encodeStart(ops, data).getOrThrow();
            JsonElement received = BookData.CODEC.encodeStart(ops, back).getOrThrow();
            check(helper, sent.equals(received), "the book comes out as it went in");
            check(helper, back.quests().size() == data.quests().size() && !back.quests().isEmpty(), "with its quests");

            List<Integer> three = new java.util.ArrayList<>();
            for (int i = 0; i < 300; i++) {
                three.add(i % 2);
            }
            QuestState many = new QuestState(Status.OPEN, three);
            QuestState.STREAM_CODEC.encode(buffer, many);
            same(helper, many, QuestState.STREAM_CODEC.decode(buffer), "a quest of three hundred tasks");
            same(helper, 300, book(helper).quest(q("first/many_tasks")).tasks().size(), "which the book holds");

            Network.State state = new Network.State(true, true,
                    Map.of(q("first/log"), new QuestState(Status.COMPLETE, List.of(1)), q("first/planks"), new QuestState(Status.LOCKED, List.of(5))),
                    List.of(new Network.Done(q("first/log"), List.of(Identifier.withDefaultNamespace("story/mine_stone"))), new Network.Done(q("first/planks"), List.of())),
                    List.of(new Network.Notice(q("first/log"), Network.Notice.FOUND), new Network.Notice(q("first/planks"), Network.Notice.TIMED_OUT)));
            Network.State.STREAM_CODEC.encode(buffer, state);
            same(helper, state, Network.State.STREAM_CODEC.decode(buffer), "a state");
            Network.Claim.STREAM_CODEC.encode(buffer, new Network.Claim(Optional.empty()));
            same(helper, new Network.Claim(Optional.empty()), Network.Claim.STREAM_CODEC.decode(buffer), "a claim of everything");
            Network.Claim.STREAM_CODEC.encode(buffer, new Network.Claim(Optional.of(q("first/log"))));
            same(helper, new Network.Claim(Optional.of(q("first/log"))), Network.Claim.STREAM_CODEC.decode(buffer), "a claim of one");
            Network.Press.STREAM_CODEC.encode(buffer, new Network.Press(q("first/read_me"), 2, 7));
            same(helper, new Network.Press(q("first/read_me"), 2, 7), Network.Press.STREAM_CODEC.decode(buffer), "a tick");
        });

        withPlayer("a_player_with_no_client_is_followed_and_told_nothing", (helper, player) -> {
            check(helper, !Network.reaches(player), "a test's player has no channel");
            hold(player, Items.OAK_LOG, 1);
            same(helper, Status.COMPLETE, Tracker.look(player).get(q("first/log")).status(), "looked at all the same");
            Network.send(player, new Network.Book(book(helper).data(), QuestData.generation(), false, false)); // sends nothing, and does not fail
        });

        withPlayer("an_item_picked_up_is_looked_at_on_the_next_tick", (helper, player) -> {
            // not only once a second: an item picked up and thrown again at once would be missed
            Tracker.forget(player.getUUID()); // (joining has made it due already)
            check(helper, !Tracker.due(player.getUUID()), "not due before");
            ItemEntity entity = new ItemEntity(helper.getLevel(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.OAK_LOG));
            Tracker.onPickup(new ItemEntityPickupEvent.Post(player, entity, new ItemStack(Items.OAK_LOG)));
            check(helper, Tracker.due(player.getUUID()), "the player is looked at on the next tick");
        });

        withPlayer("a_press_from_a_book_before_a_reload_is_not_taken", (helper, player) -> {
            // a box pressed in a book the server has since replaced may be another task now: it is let go
            check(helper, !Tracker.press(player, q("first/pearls"), 0, QuestData.generation() - 1), "a press from the book before");
            check(helper, Tracker.press(player, q("first/pearls"), 0, QuestData.generation()), "a press from the book as it is");
        });

        test("the_book_keeps_quiet_only_beside_a_toast_of_the_same_title", helper -> {
            Component stoneAge = Component.literal("Stone Age");
            check(helper, Network.Done.quietBeside(stoneAge, List.of(Component.literal("Stone Age"))), "the same title: one toast is enough");
            check(helper, Network.Done.quietBeside(Component.translatable("no.such.key.stone"), List.of(Component.translatable("no.such.key.stone"))),
                    "the same text, however it is written");
            check(helper, !Network.Done.quietBeside(Component.literal("Till Morning"), List.of(Component.literal("Sleep in the Ruins"))),
                    "another title: the book's toast too");
            check(helper, !Network.Done.quietBeside(stoneAge, List.of()), "nothing else announced it: the book's toast");
        });

        withPlayer("a_quest_may_need_only_some_of_what_it_requires", (helper, player) -> {
            same(helper, Status.LOCKED, status(player, "shape/two_of"), "none of the three");
            check(helper, Tracker.press(player, q("shape/hub"), 0), "the hub done");
            check(helper, Tracker.press(player, q("shape/a"), 0), "a done");
            same(helper, Status.LOCKED, status(player, "shape/two_of"), "one of the three");
            check(helper, Tracker.press(player, q("shape/c"), 0), "c done: an optional quest may be required");
            same(helper, Status.OPEN, status(player, "shape/two_of"), "two of the three");
            BookData.QuestEntry two = book(helper).quest(q("shape/two_of"));
            check(helper, !two.waitsOn(q("shape/b"), id -> List.of(q("shape/a"), q("shape/c"), q("shape/hub")).contains(id)),
                    "b is not wanted any more: its line is drawn quieter");
            check(helper, two.waitsOn(q("shape/b"), id -> id.equals(q("shape/a"))), "with one done, b is still wanted");
        });

        withPlayer("a_requirement_no_data_pack_has_counts_as_met", (helper, player) -> {
            BookData.QuestEntry any = book(helper).quest(q("shape/any_of"));
            same(helper, List.of(List.of(q("shape/a")), List.of()), any.needs(), "the second requirement stands for nothing");
            same(helper, 1, any.need(), "one of them");
            same(helper, Status.OPEN, status(player, "shape/any_of"), "open at once: what no data pack has is taken as done");
        });

        test("a_count_beyond_the_requirements_waits_on_all_of_them", helper -> {
            same(helper, 1, book(helper).quest(q("shape/too_many")).need(), "all of the one");
            check(helper, book(helper).remarks().stream().anyMatch(line -> line.contains("shape/too_many") && line.contains("requires_count of 3")),
                    "said in the log: " + book(helper).remarks());
            same(helper, 3, book(helper).quest(q("shape/two_of")).needs().size(), "three requirements");
            same(helper, 2, book(helper).quest(q("shape/two_of")).need(), "two of them");
            same(helper, 1, book(helper).quest(q("first/planks")).need(), "a quest with no count needs all it requires");
        });

        test("a_quest_carries_how_it_stands_on_the_map", helper -> {
            ServerBook book = book(helper);
            same(helper, new Mark(false, false, Mark.Shape.HEXAGON, 2.0F), book.quest(q("shape/hub")).mark(), "the hub");
            same(helper, new Mark(true, false, Mark.Shape.SQUARE, 1.0F), book.quest(q("shape/c")).mark(), "an optional one");
            same(helper, new Mark(false, true, Mark.Shape.DIAMOND, 1.0F), book.quest(q("shape/secret")).mark(), "a hidden one");
            same(helper, Mark.PLAIN, book.quest(q("first/log")).mark(), "a quest of 1.0 as it was");
            check(helper, book.remarks().stream().anyMatch(line -> line.contains("shape/after_secret") && line.contains("hidden quest")),
                    "a quest shown that requires a hidden one is said: " + book.remarks());
            // laid out: the column after the big hub stands a place and a half on, not one
            same(helper, 1.5F, book.quest(q("shape/a")).x(), "beside the hub, room for its size");
            same(helper, 0.0F, book.quest(q("shape/hub")).x(), "the hub");
        });

        test("the_new_kinds_of_task_read_and_leave_out_what_cannot_be", helper -> {
            Set<Identifier> ids = book(helper).questIds();
            for (String in : List.of("play/jumps", "play/apples", "play/use_furnace", "play/use_lit", "play/use_with", "play/look", "play/overworld",
                    "play/nether", "play/wheat")) {
                check(helper, ids.contains(q(in)), in + " should be in the book");
            }
            for (String out : List.of("play/early_advancement", "play/no_such_place", "play/bad_state", "play/both")) {
                check(helper, !ids.contains(q(out)), out + " should be left out");
            }
            check(helper, book(helper).remarks().stream().anyMatch(line -> line.contains("play/early_advancement") && line.contains("since_open")),
                    "why an advancement cannot count from the opening: " + book(helper).remarks());
            check(helper, book(helper).remarks().stream().anyMatch(line -> line.contains("play/bad_state") && line.contains("wet")),
                    "a property the block has not: " + book(helper).remarks());
        });

        withPlayer("a_dimension_not_there_yet_keeps_its_quest_waiting", (helper, player) -> {
            Set<Identifier> ids = book(helper).questIds();
            for (String kept : List.of("play/later_place", "play/use_later")) {
                check(helper, ids.contains(q(kept)), kept + " is kept: a mod may make its dimension later");
                check(helper, book(helper).remarks().stream().anyMatch(line -> line.contains(kept) && line.contains("is kept") && line.contains("later")),
                        kept + " with a word in the log: " + book(helper).remarks());
            }
            same(helper, Status.OPEN, status(player, "play/later_place"), "not done where the player stands");
            same(helper, Status.OPEN, status(player, "play/use_later"), "nor the furnace");
        });

        withPlayer("a_statistic_since_open_counts_from_the_opening", (helper, player) -> {
            player.awardStat(Stats.JUMP, 5);
            same(helper, List.of(0), state(player, "play/jumps").values(), "jumps before it opens do not count");
            check(helper, Tracker.press(player, q("play/gate"), 0), "the gate opened");
            same(helper, List.of(0), state(player, "play/jumps").values(), "the five before are not counted");
            player.awardStat(Stats.JUMP, 2);
            same(helper, List.of(2), state(player, "play/jumps").values(), "two since");
            player.awardStat(Stats.JUMP, 1);
            same(helper, Status.CLAIMED, status(player, "play/jumps"), "three since");
            PlayerProgress read = PlayerProgress.CODEC.codec().parse(NbtOps.INSTANCE,
                    PlayerProgress.CODEC.codec().encodeStart(NbtOps.INSTANCE, Tracker.progress(player)).getOrThrow()).getOrThrow();
            same(helper, 5L, read.base(Tracker.key(q("play/jumps"), book(helper).quest(q("play/jumps")).tasks().get(0), 0), -1),
                    "the figure it counts from is saved");
        });

        withPlayer("items_since_open_are_looked_at_only_while_open", (helper, player) -> {
            hold(player, Items.APPLE, 2);
            same(helper, List.of(0), state(player, "play/apples").values(), "held before it opens");
            Tracker.press(player, q("play/gate"), 0);
            same(helper, Status.CLAIMED, status(player, "play/apples"), "held once it is open");
        });

        withPlayer("a_click_counts_only_while_its_quest_is_open", (helper, player) -> {
            BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
            helper.getLevel().setBlock(at, Blocks.FURNACE.defaultBlockState(), 3);
            Tracker.look(player);
            click(player, at);
            same(helper, List.of(0), state(player, "play/use_furnace").values(), "a click before it opens");
            Tracker.press(player, q("play/gate"), 0);
            click(player, at);
            same(helper, List.of(1), state(player, "play/use_furnace").values(), "one click");
            same(helper, List.of(0), state(player, "play/use_lit").values(), "a furnace not lit is not one lit");
            same(helper, List.of(0), state(player, "play/use_with").values(), "nor a click with nothing in hand one with coal");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COAL));
            click(player, at);
            same(helper, Status.CLAIMED, status(player, "play/use_furnace"), "two clicks");
            same(helper, Status.CLAIMED, status(player, "play/use_with"), "with coal in hand: any block of the tag");
            same(helper, Status.CLAIMED, status(player, "play/use_in_overworld"), "a click in the overworld");
            same(helper, List.of(0), state(player, "play/use_in_nether").values(), "is not one in the nether");
            helper.getLevel().setBlock(at, Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.LIT, true), 3);
            click(player, at);
            same(helper, Status.CLAIMED, status(player, "play/use_lit"), "lit");
        });

        withPlayer("a_look_is_counted_after_its_ticks_in_a_row", (helper, player) -> {
            BlockPos at = helper.absolutePos(new BlockPos(3, 1, 6));
            helper.getLevel().setBlock(at, Blocks.FURNACE.defaultBlockState(), 3);
            Vec3 eye = player.getEyePosition();
            Vec3 aim = Vec3.atCenterOf(at).subtract(eye);
            player.setYRot((float) (Math.toDegrees(Math.atan2(-aim.x, aim.z))));
            player.setXRot((float) (Math.toDegrees(-Math.atan2(aim.y, Math.sqrt(aim.x * aim.x + aim.z * aim.z)))));
            player.setYHeadRot(player.getYRot()); // 26.4: the view follows the head, which a new player has any way round
            player.yHeadRotO = player.getYRot();
            PlayTasks.Look look = (PlayTasks.Look) book(helper).quest(q("play/look")).tasks().get(0);
            check(helper, Tracker.sees(player, look), "the player looks at the furnace");
            MinecraftServer server = helper.getLevel().getServer();
            Tracker.followEyes(server);
            same(helper, List.of(0), state(player, "play/look").values(), "not open: not followed");
            Tracker.press(player, q("play/gate"), 0);
            Tracker.followEyes(server);
            Tracker.followEyes(server);
            same(helper, List.of(0), state(player, "play/look").values(), "two ticks of three");
            Tracker.followEyes(server);
            same(helper, Status.CLAIMED, status(player, "play/look"), "three ticks");
        });

        withPlayer("a_place_is_where_the_player_stands", (helper, player) -> {
            same(helper, Status.CLAIMED, status(player, "play/overworld"), "in the overworld");
            same(helper, Status.OPEN, status(player, "play/nether"), "not in the nether");
        });

        withPlayer("items_handed_in_add_up_and_are_taken", (helper, player) -> {
            hold(player, Items.WHEAT, 5);
            check(helper, !Tracker.press(player, q("play/wheat"), 0), "not open: nothing taken");
            same(helper, 5, held(player, Items.WHEAT), "still held");
            Tracker.press(player, q("play/gate"), 0);
            check(helper, Tracker.press(player, q("play/wheat"), 0), "five handed in");
            same(helper, List.of(5), state(player, "play/wheat").values(), "five of eight");
            same(helper, 0, held(player, Items.WHEAT), "taken");
            check(helper, !Tracker.press(player, q("play/wheat"), 0), "nothing held: nothing to hand in");
            hold(player, Items.WHEAT, 4);
            check(helper, Tracker.press(player, q("play/wheat"), 0), "three more");
            same(helper, Status.CLAIMED, status(player, "play/wheat"), "eight");
            same(helper, 1, held(player, Items.WHEAT), "the fourth is left");
        });

        test("a_link_shows_a_quest_on_another_map_with_its_lines", helper -> {
            ServerBook book = book(helper);
            List<BookData.LinkEntry> links = book.data().links();
            same(helper, List.of(q("shape_log")), links.stream().map(BookData.LinkEntry::id).toList(), "the one link that can be");
            BookData.LinkEntry link = links.get(0);
            same(helper, q("first/log"), link.quest(), "it shows the quest itself");
            same(helper, Mark.Shape.GEAR, link.mark().shape(), "in a frame of its own");
            BookData.QuestEntry after = book.quest(q("shape/after_log"));
            // (a column further on; this one is as wide as the hub of size 2 in it)
            same(helper, link.x() + 1.5F, after.x(), "laid out beside the link, as beside the quest");
            same(helper, link.y(), after.y(), "on its row");
            for (String out : List.of("no_chapter", "no_quest", "own_chapter")) {
                check(helper, book.remarks().stream().anyMatch(line -> line.contains("Link " + q(out)) && line.contains("left out")),
                        out + " is left out with a word: " + book.remarks());
            }
        });

        withPlayer("a_link_is_the_quest_not_a_copy", (helper, player) -> {
            hold(player, Items.OAK_LOG, 1);
            same(helper, Status.COMPLETE, status(player, "first/log"), "done once, wherever it is shown");
            same(helper, Status.OPEN, status(player, "shape/after_log"), "and what requires it opens");
        });

        withPlayer("things_carried_at_once_are_counted_together", (helper, player) -> {
            hold(player, Items.APPLE, 2);
            same(helper, List.of(1), state(player, "play/kit").values(), "the apples, not the bread");
            player.getInventory().clearContent();
            hold(player, Items.BREAD, 1);
            same(helper, List.of(1), state(player, "play/kit").values(), "the bread alone: not the apples of before");
            hold(player, Items.APPLE, 2);
            same(helper, Status.CLAIMED, status(player, "play/kit"), "all at once");
            player.getInventory().clearContent();
            same(helper, Status.CLAIMED, status(player, "play/kit"), "and it stays done");
        });

        withPlayer("an_item_task_can_ask_for_components", (helper, player) -> {
            player.getInventory().add(PotionContents.createItemStack(Items.POTION, Potions.WATER));
            same(helper, Status.OPEN, status(player, "play/swift"), "water is not swiftness");
            player.getInventory().add(PotionContents.createItemStack(Items.POTION, Potions.SWIFTNESS));
            same(helper, Status.CLAIMED, status(player, "play/swift"), "swiftness");
            check(helper, !book(helper).questIds().contains(q("play/odd_components")), "components no one can read leave the quest out");
            check(helper, book(helper).remarks().stream().anyMatch(line -> line.contains("play/odd_components") && line.contains("components")),
                    "with a word: " + book(helper).remarks());
        });

        test("a_resource_pack_sets_the_books_colors_by_name", helper -> {
            List<String> said = new java.util.ArrayList<>();
            Map<String, Integer> colors = dev.nookquests.ThemeFile.read(com.google.gson.JsonParser.parseString(
                    "{\"Brass_Dark\": \"#102030\", \"shade\": \"#80102030\", \"text\": \"red\", \"rust\": \"#102030\"}").getAsJsonObject(),
                    List.of("brass_dark", "shade", "text"), said::add);
            same(helper, Map.of("brass_dark", 0xFF102030, "shade", 0x80102030), colors, "a color without alpha is opaque");
            same(helper, 2, said.size(), "a word for the color that is not one and the name the book has not: " + said);
        });

        withPlayer("a_command_reward_runs_as_the_player", (helper, player) -> {
            check(helper, Tracker.press(player, q("play/command"), 0), "the box ticked");
            same(helper, 1, Tracker.claim(player, Optional.of(q("play/command"))), "claimed");
            check(helper, player.entityTags().contains("nookquests_rewarded"), "the command ran with the player as @s: " + player.entityTags());
            same(helper, 1, book(helper).quest(q("play/bad_command")).rewards().size(), "a command that cannot be read is left out, the rest kept");
            check(helper, book(helper).remarks().stream().anyMatch(line -> line.contains("play/bad_command") && line.contains("command")),
                    "with a word: " + book(helper).remarks());
        });

        withPlayer("a_quest_opens_again_after_its_time", (helper, player) -> {
            check(helper, Tracker.press(player, q("play/daily"), 0), "the box ticked");
            same(helper, 1, Tracker.claim(player, Optional.of(q("play/daily"))), "claimed");
            QuestState waiting = state(player, "play/daily");
            same(helper, Status.CLAIMED, waiting.status(), "claimed, and waiting");
            check(helper, waiting.againIn() > 3590 && waiting.againIn() <= 3600, "an hour to wait: " + waiting.againIn());
            same(helper, 1, waiting.times(), "done once");
            Tracker.progress(player).setAgainAt(q("play/daily"), 0L, false); // the hour gone by
            QuestState again = state(player, "play/daily");
            same(helper, Status.OPEN, again.status(), "open again");
            same(helper, List.of(0), again.values(), "its box not ticked");
            check(helper, Tracker.press(player, q("play/daily"), 0), "ticked again");
            same(helper, 1, Tracker.claim(player, Optional.of(q("play/daily"))), "and claimed again");
            same(helper, 2, state(player, "play/daily").times(), "done twice");
            check(helper, !book(helper).questIds().contains(q("play/repeat_advancement")), "an advancement cannot be earned again");
            check(helper, book(helper).remarks().stream().anyMatch(line -> line.contains("play/repeat_advancement") && line.contains("repeats")),
                    "with a word: " + book(helper).remarks());
        });

        withPlayer("one_reward_of_several_is_chosen", (helper, player) -> {
            check(helper, Tracker.press(player, q("play/pick"), 0), "the box ticked");
            same(helper, 0, Tracker.claim(player, Optional.empty()), "a claim of everything leaves a quest with a choice");
            same(helper, 0, Tracker.claim(player, Optional.of(q("play/pick")), -1), "nor is it claimed with nothing chosen");
            same(helper, 0, Tracker.claim(player, Optional.of(q("play/pick")), 2), "nor with a choice that is not there");
            same(helper, Status.COMPLETE, status(player, "play/pick"), "still waiting");
            same(helper, 1, Tracker.claim(player, Optional.of(q("play/pick")), 1), "the bread chosen");
            check(helper, player.getInventory().countItem(Items.BREAD) == 1 && player.getInventory().countItem(Items.APPLE) == 0,
                    "the bread given, not the apple");
            same(helper, 1, Tracker.progress(player).chosen(q("play/pick")), "the choice kept");
        });

        withPlayer("a_team_shares_what_its_members_do", (helper, player) -> {
            ServerPlayer other = NookQuestsGameTests.join(helper);
            try {
                String name = other.getGameProfile().name();
                check(helper, !TeamTalk.ask(player, TeamTalk.INVITE, name, Optional.empty()), "no team to invite to yet");
                check(helper, TeamTalk.ask(player, TeamTalk.CREATE, "", Optional.empty()), "a team made");
                check(helper, !TeamTalk.ask(player, TeamTalk.INVITE, "no_one_by_that_name", Optional.empty()), "no such player");
                java.util.UUID team = Teams.of(helper.getLevel().getServer()).teamOf(player.getUUID()).id();
                check(helper, !TeamTalk.ask(other, TeamTalk.ACCEPT, "", Optional.of(team)), "not invited yet");
                check(helper, TeamTalk.ask(player, TeamTalk.INVITE, name, Optional.empty()), "invited");
                same(helper, 1, TeamTalk.view(other).invites().size(), "the other sees the invite");
                same(helper, List.of(name), TeamTalk.view(player).invited(), "and the team sees whom it invited");
                check(helper, TeamTalk.ask(other, TeamTalk.ACCEPT, "", Optional.of(team)), "and joins");
                same(helper, List.of(), TeamTalk.view(player).invited(), "an invite answered is no longer waiting");
                Teams teams = Teams.of(helper.getLevel().getServer());
                check(helper, teams.work(other.getUUID(), q("first/log")) && !teams.work(other.getUUID(), q("first/log")),
                        "what a member works on is news once");
                same(helper, Optional.of(q("first/log")), TeamTalk.view(player).members().get(1).working(), "and their teammates see it");
                Map<Identifier, QuestState> was = Map.of(q("first/log"), new QuestState(Status.LOCKED, List.of(0)),
                        q("first/planks"), new QuestState(Status.OPEN, List.of(0)));
                Map<Identifier, QuestState> now = new java.util.LinkedHashMap<>();
                now.put(q("first/log"), new QuestState(Status.LOCKED, List.of(1)));
                now.put(q("first/planks"), new QuestState(Status.OPEN, List.of(2)));
                same(helper, q("first/planks"), Tracker.movedOn(was, now), "of two quests moved on, the open one");
                now.put(q("first/planks"), new QuestState(Status.OPEN, List.of(0)));
                same(helper, q("first/log"), Tracker.movedOn(was, now), "else the one that moved");
                same(helper, 2, TeamTalk.view(player).members().size(), "two members");
                Teams saved = Teams.CODEC.parse(NbtOps.INSTANCE, Teams.CODEC.encodeStart(NbtOps.INSTANCE,
                        Teams.of(helper.getLevel().getServer())).getOrThrow()).getOrThrow();
                same(helper, List.of(player.getUUID(), other.getUUID()), saved.team(team).members(), "a team is saved with its members");

                hold(player, Items.OAK_LOG, 1);
                same(helper, Status.COMPLETE, status(player, "first/log"), "a log got by one");
                same(helper, Status.COMPLETE, status(other, "first/log"), "is got by the team");
                same(helper, 1, Tracker.claim(other, Optional.of(q("first/log"))), "the other claims their own reward");
                same(helper, Status.COMPLETE, status(player, "first/log"), "the first's still waits for them");
                same(helper, 1, Tracker.claim(player, Optional.of(q("first/log"))), "and is theirs to claim");

                check(helper, TeamTalk.ask(other, TeamTalk.LEAVE, "", Optional.empty()), "the other leaves");
                same(helper, Status.CLAIMED, status(other, "first/log"), "keeping where the team stood");
                same(helper, 1, TeamTalk.view(player).members().size(), "one member left");
                check(helper, TeamTalk.ask(player, TeamTalk.LEAVE, "", Optional.empty()), "the last leaves");
                check(helper, Teams.of(helper.getLevel().getServer()).team(team) == null, "and the team is no more");
            } finally {
                NookQuestsGameTests.leave(other);
            }
        });

        withPlayer("an_edit_is_laid_over_the_books_files", (helper, player) -> {
            MinecraftServer server = helper.getLevel().getServer();
            check(helper, !dev.nookquests.Editing.mayEdit(player), "a player who is not an operator may not edit");
            java.nio.file.Path folder = server.getServerDirectory().resolve("nookquests_test_edits");
            try {
                EditLayer edits = EditLayer.at(folder);
                edits.beginGroup();
                edits.change("quest", q("play/to_edit"), com.google.gson.JsonParser.parseString(
                        "{\"rewards\": [{\"type\": \"xp\", \"points\": 99}], \"texts\": {\"title\": {\"ja_jp\": \"枝\", \"en_us\": \"Sticks\"}}}")
                        .getAsJsonObject());
                edits.beginGroup();
                edits.change("quest", q("play/to_remove"), com.google.gson.JsonParser.parseString("{\"removed\": true}").getAsJsonObject());
                edits.beginGroup();
                edits.change("quest", q("play/made_in_the_book"), com.google.gson.JsonParser.parseString(
                        "{\"chapter\": \"nookquests_test:play\", \"tasks\": [{\"type\": \"check\"}]}").getAsJsonObject());
                ServerBook edited = QuestData.bookWith(server, edits);
                BookData.QuestEntry changed = edited.quest(q("play/to_edit"));
                same(helper, 99, ((Rewards.Experience) changed.rewards().get(0)).points(), "the reward the edit set");
                same(helper, 3, changed.tasks().get(0).goal(), "the task the file has");
                same(helper, "Sticks", changed.title().getString(), "the typed name, in English where there is one");
                same(helper, "枝", edited.data().texts().get(ServerBook.editedKey("quest", q("play/to_edit"), "title")).get("ja_jp"),
                        "every language typed goes to the books");
                check(helper, edited.quest(q("play/to_remove")) == null, "a quest taken out");
                check(helper, edited.quest(q("play/made_in_the_book")) != null, "a quest made in the book");
                check(helper, java.nio.file.Files.isRegularFile(folder.resolve("quest/nookquests_test/play/to_edit.json")), "the edit is a file");

                same(helper, 99, ((Rewards.Experience) QuestData.bookWith(server, EditLayer.at(folder)).quest(q("play/to_edit")).rewards().get(0)).points(),
                        "and read again from it");
                edits.beginGroup();
                edits.change("quest", q("play/to_edit"), com.google.gson.JsonParser.parseString("{\"rewards\": null}").getAsJsonObject());
                same(helper, 1, ((Rewards.Experience) QuestData.bookWith(server, edits).quest(q("play/to_edit")).rewards().get(0)).points(),
                        "a field taken out of the edit is the file's again");
                check(helper, edits.undo(), "undone");
                same(helper, 99, ((Rewards.Experience) QuestData.bookWith(server, edits).quest(q("play/to_edit")).rewards().get(0)).points(),
                        "the change before is back");
                edits.restore("quest", q("play/to_remove"));
                check(helper, QuestData.bookWith(server, edits).quest(q("play/to_remove")) != null, "a quest restored is the file's");
                same(helper, 1, ((Rewards.Experience) book(helper).quest(q("play/to_edit")).rewards().get(0)).points(),
                        "the server's own book is untouched by a layer of a test's");
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            } finally {
                try (var files = java.nio.file.Files.walk(folder)) {
                    files.sorted(java.util.Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
                } catch (java.io.IOException e) {
                    // nothing to clean
                }
            }
        });

        withPlayer("a_quest_on_a_clock_waits_to_be_started_and_runs_out", (helper, player) -> {
            MinecraftServer server = helper.getLevel().getServer();
            same(helper, Status.WAITING, status(player, "play/timed"), "it waits to be started");
            check(helper, !Tracker.press(player, q("play/timed"), 0), "its box cannot be ticked before");
            check(helper, Tracker.start(player, q("play/timed"), QuestData.generation()), "started");
            check(helper, !Tracker.start(player, q("play/timed"), QuestData.generation()), "not started twice");
            QuestState running = state(player, "play/timed");
            same(helper, Status.OPEN, running.status(), "open, on the clock");
            check(helper, running.limitIn() > 55 && running.limitIn() <= 60, "a minute left: " + running.limitIn());
            check(helper, Tracker.press(player, q("play/timed"), 0), "one box ticked");
            Tracker.shared(player).start(q("play/timed"), TimeLimit.now(server) - 20 * 61); // the minute gone by
            QuestState failed = state(player, "play/timed");
            same(helper, Status.WAITING, failed.status(), "out of time: it waits to be started again");
            same(helper, List.of(0, 0), failed.values(), "its box no longer ticked");
            same(helper, 1, failed.failures(), "out of time once");
            check(helper, Tracker.start(player, q("play/timed"), QuestData.generation()), "started again");
            check(helper, Tracker.press(player, q("play/timed"), 0) && Tracker.press(player, q("play/timed"), 1), "both boxes ticked");
            Tracker.shared(player).start(q("play/timed"), TimeLimit.now(server) - 20 * 61);
            same(helper, Status.COMPLETE, status(player, "play/timed"), "done in time: the clock no longer matters");
            same(helper, 24000L, book(helper).quest(q("play/timed_days")).rules().timeLimit().get().ticks(), "a day of the game");
            check(helper, book(helper).quest(q("play/timed_advancement")) == null && book(helper).remarks().stream()
                    .anyMatch(line -> line.contains("play/timed_advancement") && line.contains("time limit")), "an advancement cannot be timed");
        });

        withPlayer("taking_one_road_closes_the_other", (helper, player) -> {
            same(helper, Status.WAITING, status(player, "play/fork_left"), "the left road waits to be taken");
            same(helper, Status.WAITING, status(player, "play/fork_right"), "and so does the right");
            check(helper, !Tracker.press(player, q("play/fork_left"), 0), "nothing counts before a road is taken");
            check(helper, Tracker.start(player, q("play/fork_left"), QuestData.generation()), "the left road taken");
            same(helper, Status.OPEN, status(player, "play/fork_left"), "the left road open");
            same(helper, Status.CLOSED, status(player, "play/fork_right"), "the right road closed");
            same(helper, Status.CLOSED, status(player, "play/after_right"), "and what needs it closes too");
            same(helper, Status.LOCKED, status(player, "play/after_either"), "what needs either still waits");
            check(helper, !Tracker.start(player, q("play/fork_right"), QuestData.generation()), "the right road cannot be taken now");
            check(helper, Tracker.press(player, q("play/fork_left"), 0), "the left road walked");
            same(helper, Status.OPEN, status(player, "play/after_either"), "what needs either opens");
            check(helper, book(helper).remarks().stream().anyMatch(line -> line.contains("alone") && line.contains("one quest")),
                    "a branch of one quest is named in the log: " + book(helper).remarks());
            Tracker.reset(player, Optional.of(q("play/fork_left")));
            same(helper, Status.WAITING, status(player, "play/fork_right"), "a reset of the road taken opens the fork again");
        });

        withPlayer("a_quest_done_before_its_rule_came_stays_done", (helper, player) -> {
            // done and claimed while the rules were off (or before the pack gave the quests these fields)
            for (String done : List.of("play/timed#0", "play/timed#second", "play/fork_right#0", "play/found_there#0")) {
                Tracker.shared(player).setValue(Identifier.parse("nookquests_test:" + done.substring(0, done.indexOf('#'))) + done.substring(done.indexOf('#')), 1);
            }
            Tracker.progress(player).claim(q("play/timed"), 0);
            Tracker.progress(player).claim(q("play/fork_right"), 0);
            Tracker.progress(player).claim(q("play/found_there"), 0);
            same(helper, Status.CLAIMED, status(player, "play/timed"), "a quest on a clock does not wait to be started again");
            same(helper, Status.CLAIMED, status(player, "play/fork_right"), "a road walked is not closed nor waiting");
            same(helper, Status.CLOSED, status(player, "play/fork_left"), "it is the road taken: the other closes");
            same(helper, Status.CLAIMED, Tracker.states(player).get(q("play/found_there")).status(), "a quest done is not hidden till found");
            Tracker.shared(player).markDone(q("play/fork_left")); // (a team's record, say: done by another member)
            Tracker.shared(player).setValue(q("play/fork_left") + "#0", 1);
            same(helper, Status.CLAIMED, status(player, "play/fork_left"), "a road done is done, the road taken or not");
        });

        // ---- the review of 2026-12-03 (each seen in the game first)

        withPlayer("a_quest_done_stays_open_when_what_it_needs_goes_round_again", (helper, player) -> {
            check(helper, Tracker.press(player, q("play/before_again"), 0), "the repeating quest done");
            same(helper, 1, Tracker.claim(player, Optional.of(q("play/before_again"))), "and claimed");
            check(helper, Tracker.press(player, q("play/after_again"), 0), "what needs it done");
            same(helper, Status.COMPLETE, status(player, "play/after_again"), "its reward waiting");
            Tracker.progress(player).setAgainAt(q("play/before_again"), 0L, false); // the hour gone by: its next round
            same(helper, Status.OPEN, status(player, "play/before_again"), "the repeating quest open again");
            same(helper, Status.COMPLETE, status(player, "play/after_again"), "what needs it stays done, its reward still there");
            same(helper, Status.OPEN, status(player, "play/beyond_again"), "and what comes after stays open");
            same(helper, 1, Tracker.claim(player, Optional.of(q("play/after_again"))), "the reward claimed");
        });

        withPlayer("a_clock_left_after_its_time_limit_went_is_let_go", (helper, player) -> {
            // a time limit switched off (or taken out of the file) after the quest was started: its clock is let go, so
            // that the limit switched on again later does not find it run out at once
            Tracker.shared(player).start(q("play/daily"), 0L);
            Tracker.states(player);
            same(helper, null, Tracker.shared(player).startedAt(q("play/daily")), "no clock kept for a quest with no time limit");
        });

        withPlayer("a_repeat_put_on_the_other_clock_waits_its_own_time", (helper, player) -> {
            check(helper, Tracker.press(player, q("play/daily"), 0), "ticked");
            same(helper, 1, Tracker.claim(player, Optional.of(q("play/daily"))), "claimed");
            long at = Tracker.shared(player).againAt(q("play/daily"));
            Tracker.shared(player).setAgainAt(q("play/daily"), at / 1000, true); // as written when the repeat was on the game's days
            int wait = state(player, "play/daily").againIn();
            check(helper, wait > 3590 && wait <= 3600, "an hour from now, not years: " + wait);
        });

        withPlayer("nothing_done_after_the_time_counts", (helper, player) -> {
            MinecraftServer server = helper.getLevel().getServer();
            check(helper, Tracker.start(player, q("play/timed"), QuestData.generation()), "started");
            check(helper, Tracker.press(player, q("play/timed"), 0), "one box ticked in time");
            Tracker.shared(player).start(q("play/timed"), TimeLimit.now(server) - 20 * 61); // the minute gone by, not yet looked at
            check(helper, !Tracker.press(player, q("play/timed"), 1), "the second box, after the time: not ticked");
            QuestState after = state(player, "play/timed");
            same(helper, Status.WAITING, after.status(), "out of time");
            same(helper, 1, after.failures(), "a failure, not a success");
        });

        withPlayer("a_joiner_brings_nothing_of_a_road_the_team_closed", (helper, player) -> {
            ServerPlayer other = NookQuestsGameTests.join(helper);
            try {
                check(helper, TeamTalk.ask(player, TeamTalk.CREATE, "", Optional.empty()), "a team made");
                check(helper, Tracker.start(player, q("play/team_right"), QuestData.generation()) && Tracker.press(player, q("play/team_right"), 0),
                        "the team took and walked the right road");
                check(helper, Tracker.start(other, q("play/team_left"), QuestData.generation()) && Tracker.press(other, q("play/team_left"), 0),
                        "the other, alone, the left one");
                java.util.UUID team = Teams.of(helper.getLevel().getServer()).teamOf(player.getUUID()).id();
                check(helper, TeamTalk.ask(player, TeamTalk.INVITE, other.getGameProfile().name(), Optional.empty()), "invited");
                check(helper, TeamTalk.ask(other, TeamTalk.ACCEPT, "", Optional.of(team)), "and joins");
                same(helper, Status.CLOSED, status(player, "play/team_left"), "the left road stays closed for the team");
                same(helper, Status.CLOSED, status(other, "play/team_left"), "for the joiner too: their road was not the team's");
                same(helper, Status.COMPLETE, status(other, "play/team_right"), "the team's road is theirs to claim");
                check(helper, !status(player, "play/after_team_left").done() && status(player, "play/after_team_left") != Status.OPEN,
                        "nothing beyond the closed road opens");
            } finally {
                NookQuestsGameTests.leave(other);
            }
        });

        withPlayer("a_joiner_brings_only_what_belongs_to_the_teams_round", (helper, player) -> {
            ServerPlayer other = NookQuestsGameTests.join(helper);
            try {
                check(helper, TeamTalk.ask(player, TeamTalk.CREATE, "", Optional.empty()), "a team made");
                check(helper, Tracker.press(player, q("play/daily"), 0), "the team's first round done");
                same(helper, 1, Tracker.claim(player, Optional.of(q("play/daily"))), "and claimed");
                Tracker.shared(player).setAgainAt(q("play/daily"), 0L, false);
                same(helper, Status.OPEN, status(player, "play/daily"), "the team in its second round");
                check(helper, Tracker.press(other, q("play/daily"), 0), "the other, alone, in their first");
                java.util.UUID team = Teams.of(helper.getLevel().getServer()).teamOf(player.getUUID()).id();
                check(helper, TeamTalk.ask(player, TeamTalk.INVITE, other.getGameProfile().name(), Optional.empty()), "invited");
                check(helper, TeamTalk.ask(other, TeamTalk.ACCEPT, "", Optional.of(team)), "and joins");
                same(helper, Status.OPEN, status(player, "play/daily"), "the team's second round is not done by a first round's box");
                same(helper, List.of(0), state(player, "play/daily").values(), "its box not ticked");
            } finally {
                NookQuestsGameTests.leave(other);
            }
        });

        withPlayer("a_statistic_counted_halfway_keeps_counting_in_a_team", (helper, player) -> {
            same(helper, Status.OPEN, status(player, "play/team_jumps"), "open: jumps count from now");
            player.awardStat(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.JUMP), 2);
            same(helper, List.of(2), state(player, "play/team_jumps").values(), "two jumps");
            check(helper, TeamTalk.ask(player, TeamTalk.CREATE, "", Optional.empty()), "a team made");
            same(helper, List.of(2), state(player, "play/team_jumps").values(), "still two in the team");
            check(helper, TeamTalk.ask(player, TeamTalk.LEAVE, "", Optional.empty()), "the team left");
            same(helper, List.of(2), state(player, "play/team_jumps").values(), "and still two alone again");
        });

        withPlayer("a_team_claims_a_quest_that_repeats_at_once_each", (helper, player) -> {
            ServerPlayer other = NookQuestsGameTests.join(helper);
            try {
                check(helper, TeamTalk.ask(player, TeamTalk.CREATE, "", Optional.empty()), "a team made");
                java.util.UUID team = Teams.of(helper.getLevel().getServer()).teamOf(player.getUUID()).id();
                check(helper, TeamTalk.ask(player, TeamTalk.INVITE, other.getGameProfile().name(), Optional.empty()), "invited");
                check(helper, TeamTalk.ask(other, TeamTalk.ACCEPT, "", Optional.of(team)), "and joins");
                check(helper, Tracker.press(player, q("play/at_once"), 0), "done by one");
                same(helper, 1, Tracker.claim(player, Optional.of(q("play/at_once"))), "claimed by them");
                QuestState first = state(player, "play/at_once");
                same(helper, Status.CLAIMED, first.status(), "it waits for the teammate");
                same(helper, QuestState.AFTER_TEAMMATES, first.againIn(), "and says so");
                same(helper, Status.COMPLETE, status(other, "play/at_once"), "the teammate may claim it too");
                same(helper, 1, Tracker.claim(other, Optional.of(q("play/at_once"))), "and does");
                same(helper, Status.OPEN, status(player, "play/at_once"), "then it opens again for both");
                same(helper, Status.OPEN, status(other, "play/at_once"), "both");
            } finally {
                NookQuestsGameTests.leave(other);
            }
        });

        withPlayer("a_reset_in_a_team_lets_every_member_claim_again", (helper, player) -> {
            ServerPlayer other = NookQuestsGameTests.join(helper);
            try {
                check(helper, TeamTalk.ask(player, TeamTalk.CREATE, "", Optional.empty()), "a team made");
                java.util.UUID team = Teams.of(helper.getLevel().getServer()).teamOf(player.getUUID()).id();
                check(helper, TeamTalk.ask(player, TeamTalk.INVITE, other.getGameProfile().name(), Optional.empty()), "invited");
                check(helper, TeamTalk.ask(other, TeamTalk.ACCEPT, "", Optional.of(team)), "and joins");
                check(helper, Tracker.press(player, q("play/daily"), 0), "done");
                same(helper, 1, Tracker.claim(player, Optional.of(q("play/daily"))), "claimed by one");
                same(helper, 1, Tracker.claim(other, Optional.of(q("play/daily"))), "and by the other");
                Tracker.reset(other, Optional.of(q("play/daily")));
                same(helper, Status.OPEN, status(player, "play/daily"), "reset for the team");
                check(helper, Tracker.press(player, q("play/daily"), 0), "done again");
                same(helper, Status.COMPLETE, status(player, "play/daily"), "the one not reset may claim it again");
                same(helper, Status.COMPLETE, status(other, "play/daily"), "and the one reset");
            } finally {
                NookQuestsGameTests.leave(other);
            }
        });

        withPlayer("an_invite_that_stands_is_not_sent_again", (helper, player) -> {
            ServerPlayer other = NookQuestsGameTests.join(helper);
            try {
                check(helper, TeamTalk.ask(player, TeamTalk.CREATE, "", Optional.empty()), "a team made");
                check(helper, TeamTalk.ask(player, TeamTalk.INVITE, other.getGameProfile().name(), Optional.empty()), "invited");
                check(helper, !TeamTalk.ask(player, TeamTalk.INVITE, other.getGameProfile().name(), Optional.empty()),
                        "a second press tells no one again");
            } finally {
                NookQuestsGameTests.leave(other);
            }
        });

        test("an_edit_is_read_as_it_will_be_saved", helper -> {
            MinecraftServer server = helper.getLevel().getServer();
            java.nio.file.Path folder = server.getServerDirectory().resolve("nookquests_test_edits_read");
            try {
                EditLayer edits = EditLayer.at(folder);
                com.google.gson.JsonObject back = com.google.gson.JsonParser.parseString("{\"chapter\": null}").getAsJsonObject();
                same(helper, Optional.empty(), dev.nookquests.Editing.unreadable(helper.getLevel().getServer(), edits, "quest", q("play/to_edit"), back),
                        "a field set back to the file's own is the file's, not gone");
                com.google.gson.JsonObject bad = com.google.gson.JsonParser.parseString("{\"tasks\": [{\"type\": \"nope\"}]}").getAsJsonObject();
                check(helper, dev.nookquests.Editing.unreadable(helper.getLevel().getServer(), edits, "quest", q("play/to_edit"), bad).isPresent(), "a task of no kind is not");
                // one ask that writes more than the history holds (a move that sets a big chapter's quests) undoes whole
                edits.beginGroup();
                for (int i = 0; i < 130; i++) {
                    edits.change("quest", q("play/many_" + i), com.google.gson.JsonParser.parseString("{\"pos\": [1, 1]}").getAsJsonObject());
                }
                check(helper, edits.undo(), "undone");
                for (int i = 0; i < 130; i++) {
                    check(helper, edits.edit("quest", q("play/many_" + i)) == null, "every one of the ask's changes undone: " + i);
                }
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            } finally {
                try (var files = java.nio.file.Files.walk(folder)) {
                    files.sorted(java.util.Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
                } catch (java.io.IOException e) {
                    // nothing to clean
                }
            }
        });

        withPlayer("only_those_who_may_use_commands_edit_and_only_with_the_editor_on", (helper, player) -> {
            MinecraftServer server = helper.getLevel().getServer();
            check(helper, !dev.nookquests.Editing.mayEdit(player), "a player who may not use commands may not edit");
            // (a GameTest server makes operators of level 0: the level a server's operators have, given)
            server.getPlayerList().op(player.nameAndId(), Optional.of(net.minecraft.server.permissions.LevelBasedPermissionSet.GAMEMASTER), Optional.empty());
            try {
                check(helper, dev.nookquests.Editing.mayEdit(player), "an operator may, the editor on");
                ServerConfig.override(new ServerConfig.Features(true, true, true, true, true, true, false));
                check(helper, !dev.nookquests.Editing.mayEdit(player), "with the editor off, not even an operator");
                check(helper, !QuestNotes.shownTo(player), "nor sees the notes");
            } finally {
                ServerConfig.override(ServerConfig.Features.ALL);
                server.getPlayerList().deop(player.nameAndId());
            }
        });

        test("a_thing_no_language_names_is_called_by_its_id", helper -> {
            same(helper, "Forest road", ServerBook.plainName(Identifier.parse("demo:trail/forest_road")), "the last part of the id, as words");
        });

        withPlayer("a_quest_appears_where_it_is_found", (helper, player) -> {
            same(helper, Status.UNFOUND, Tracker.states(player).get(q("play/found_there")).status(), "not found in the nether from here");
            check(helper, !Tracker.press(player, q("play/found_there"), 0), "and not to be done before it is");
            same(helper, Status.OPEN, status(player, "play/found_here"), "found at once where the player stands");
            check(helper, Tracker.shared(player).found(q("play/found_here")), "and kept as found");
        });

        withPlayer("a_nearby_task_counts_the_blocks_around", (helper, player) -> {
            check(helper, !Tracker.press(player, q("play/base"), 0), "nothing at hand yet");
            helper.setBlock(new BlockPos(5, 1, 3), Blocks.FURNACE);
            check(helper, !Tracker.press(player, q("play/base"), 0), "a furnace, and no chest");
            PlayTasks.Nearby base = (PlayTasks.Nearby) book(helper).quest(q("play/base")).tasks().get(0);
            String said = base.report(base.count(player)).getString();
            check(helper, said.contains("1/1") && said.contains("0/1"), "what was found is told, each block's count: " + said);
            check(helper, !said.contains("#c:chests"), "a tag no language names is named by a block of it: " + said);
            helper.setBlock(new BlockPos(1, 1, 3), Blocks.CHEST);
            check(helper, !Tracker.press(player, q("play/base"), 0), "pressed again at once: let go (a look around is a moment's work)");
            Tracker.forget(player.getUUID()); // (the moment gone by)
            check(helper, Tracker.press(player, q("play/base"), 0), "a furnace and a chest at hand");
            check(helper, status(player, "play/base").done(), "done");
            helper.setBlock(new BlockPos(1, 1, 3), Blocks.AIR);
            check(helper, status(player, "play/base").done(), "and it stays done");
        });

        test("a_look_through_a_spyglass_reaches_further", helper -> {
            PlayTasks.Look far = (PlayTasks.Look) book(helper).quest(q("play/far_look")).tasks().get(0);
            check(helper, far.spyglass() && far.distance() == 64, "through a spyglass, 64 blocks");
            same(helper, 32, far.withoutSpyglass().distance(), "without one, as far as an eye reaches");
            check(helper, book(helper).quest(q("play/far_look_bare")) == null, "64 blocks without a spyglass is not read");
        });

        test("a_rule_switched_off_lets_its_field_go", helper -> {
            MinecraftServer server = helper.getLevel().getServer();
            ServerBook off;
            try {
                ServerConfig.override(ServerConfig.Features.NONE);
                off = QuestData.bookWith(server, EditLayer.at(server.getServerDirectory().resolve("nookquests_test_no_edits")));
            } finally {
                ServerConfig.override(ServerConfig.Features.ALL);
            }
            check(helper, off.quest(q("play/timed")).rules().timeLimit().isEmpty(), "no time limit");
            check(helper, off.quest(q("play/fork_left")).rules().branch().isEmpty(), "no branch");
            check(helper, off.quest(q("play/found_there")).rules().appearsAt().isEmpty(), "no place to appear at");
            check(helper, !((PlayTasks.Look) off.quest(q("play/far_look")).tasks().get(0)).spyglass(), "no spyglass");
            check(helper, off.quest(q("play/base")) == null, "a nearby task's quest left out");
            check(helper, off.quest(q("play/timed_advancement")) != null, "an advancement with its time limit let go is kept");
            check(helper, off.remarks().stream().anyMatch(line -> line.contains("play/timed") && line.contains("switched off")),
                    "each named in the log: " + off.remarks());
            check(helper, book(helper).quest(q("play/timed")).rules().timeLimit().isPresent(), "the server's own book keeps them");
        });

        test("notes_are_kept_in_files_of_their_own", helper -> {
            java.nio.file.Path folder = helper.getLevel().getServer().getServerDirectory().resolve("nookquests_test_notes");
            Identifier quest = q("play/timed");
            try {
                check(helper, QuestNotes.change(folder, "Tester", Network.Act.NOTE_ADD, quest, "  the reward is small  "), "a note stuck");
                check(helper, java.nio.file.Files.isRegularFile(folder.resolve("nookquests_test/play/timed.json")), "in a file of its quest");
                same(helper, "the reward is small", QuestNotes.all(folder).get(quest).get(0).text(), "its words, trimmed");
                check(helper, !QuestNotes.change(folder, "Tester", Network.Act.NOTE_ADD, quest, "   "), "an empty note is not stuck");
                check(helper, QuestNotes.change(folder, "Tester", Network.Act.NOTE_DONE, quest,
                        QuestNotes.Note.named(0, QuestNotes.all(folder).get(quest).get(0))), "marked done");
                QuestNotes.forget();
                check(helper, QuestNotes.all(folder).get(quest).get(0).done(), "and read so again from its file");
                check(helper, !QuestNotes.change(folder, "Tester", Network.Act.NOTE_REMOVE, quest, "5:0"), "no fifth note to take off");
                check(helper, !QuestNotes.change(folder, "Tester", Network.Act.NOTE_REMOVE, quest, "0:0"), "nor the first, by other words");
                QuestNotes.Note first = QuestNotes.all(folder).get(quest).get(0);
                check(helper, QuestNotes.change(folder, "Tester", Network.Act.NOTE_REMOVE, quest, QuestNotes.Note.named(0, first)), "taken off");
                check(helper, !QuestNotes.change(folder, "Tester", Network.Act.NOTE_ADD, Identifier.fromNamespaceAndPath("x", "../../escape"), "out"),
                        "a quest's name never leads out of the notes' folder");
                check(helper, !java.nio.file.Files.exists(folder.toAbsolutePath().getParent().resolve("escape.json")), "nothing written outside");
                check(helper, !java.nio.file.Files.exists(folder.resolve("nookquests_test/play/timed.json")), "its file gone with the last");
            } finally {
                QuestNotes.forget();
                try (var files = java.nio.file.Files.walk(folder)) {
                    files.sorted(java.util.Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
                } catch (java.io.IOException e) {
                    // nothing to clean
                }
            }
        });

        withPlayer("the_books_extras_read_the_book_as_it_is", (helper, player) -> {
            BookData.QuestEntry wheat = book(helper).quest(q("play/wheat"));
            same(helper, 8, dev.nookquests.quest.Tasks.wants(wheat.tasks().get(0), new ItemStack(Items.WHEAT)), "wheat wanted, eight of it");
            same(helper, 0, dev.nookquests.quest.Tasks.wants(wheat.tasks().get(0), new ItemStack(Items.APPLE)), "no apples");
            check(helper, wheat.holds("wheat") && !wheat.holds("diamond"), "a search finds a quest by its name");
            check(helper, book(helper).quest(q("play/command")).holds("name tag") || book(helper).quest(q("play/command")).holds("command"),
                    "and by its reward's");
            QuestState third = new QuestState(Status.OPEN, List.of(6));
            check(helper, third.near(wheat.tasks()) && !new QuestState(Status.OPEN, List.of(5)).near(wheat.tasks()),
                    "six of eight is nearly done, five is not");
            BookData.QuestEntry kit = book(helper).quest(q("play/timed"));
            check(helper, new QuestState(Status.OPEN, List.of(1, 0)).near(kit.tasks()), "one of two boxes: all but one");
            dev.nookquests.quest.Totals totals = dev.nookquests.quest.Totals.of(List.of(book(helper).quest(q("play/pick")),
                    book(helper).quest(q("play/daily")), book(helper).quest(q("play/command"))));
            check(helper, totals.lines().size() == 4, "experience, a command, a choice, a repeat: " + totals.lines());
        });

        test("the_new_messages_go_over_the_wire_and_back", helper -> {
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(),
                    ConnectionType.NEOFORGE);
            Network.Act act = new Network.Act(Network.Act.NOTE_ADD, q("play/timed"), "a note", 3);
            Network.Act.STREAM_CODEC.encode(buffer, act);
            same(helper, act, Network.Act.STREAM_CODEC.decode(buffer), "an act");
            Network.Notes notes = new Network.Notes(new HashMap<>(Map.of(q("play/timed"),
                    List.of(new QuestNotes.Note("small", "Tester", "2026-12-03", true, "made bigger")))));
            Network.Notes.STREAM_CODEC.encode(buffer, notes);
            same(helper, notes, Network.Notes.STREAM_CODEC.decode(buffer), "the notes");
            Network.TeamView view = new Network.TeamView(Optional.of(java.util.UUID.randomUUID()),
                    List.of(new Network.Member(java.util.UUID.randomUUID(), "Alex", true, Optional.of(q("first/log")))), List.of(), List.of("Steve"));
            Network.TeamView.STREAM_CODEC.encode(buffer, view);
            same(helper, view, Network.TeamView.STREAM_CODEC.decode(buffer), "a team with whom it invited");
            Network.UnusedList unused = new Network.UnusedList(List.of(new Network.Unused(Identifier.withDefaultNamespace("story/mine_stone"),
                    Component.literal("Stone Age"), new ItemStack(Items.WOODEN_PICKAXE))));
            Network.UnusedList.STREAM_CODEC.encode(buffer, unused);
            Network.UnusedList back = Network.UnusedList.STREAM_CODEC.decode(buffer);
            same(helper, unused.advancements().get(0).id(), back.advancements().get(0).id(), "an unused advancement");
            Network.Checked checked = new Network.Checked(q("play/base"), 0, Component.literal("a furnace 1/1"));
            Network.Checked.STREAM_CODEC.encode(buffer, checked);
            same(helper, checked, Network.Checked.STREAM_CODEC.decode(buffer), "what a press found");
            QuestState state = new QuestState(Status.WAITING, List.of(0, 1), -1, 0, 42, 2);
            QuestState.STREAM_CODEC.encode(buffer, state);
            QuestState read = QuestState.STREAM_CODEC.decode(buffer);
            same(helper, state, read, "a state on a clock");
            same(helper, 42, read.limitIn(), "with its seconds left");
            Network.Said said = new Network.Said(Network.Said.TEAM, Component.literal("no one by that name"));
            Network.Said.STREAM_CODEC.encode(buffer, said);
            same(helper, said, Network.Said.STREAM_CODEC.decode(buffer), "a word for the screen asked from");
            QuestState waiting = new QuestState(Status.CLAIMED, List.of(1), QuestState.AFTER_TEAMMATES, 1, -1, 0);
            QuestState.STREAM_CODEC.encode(buffer, waiting);
            same(helper, QuestState.AFTER_TEAMMATES, QuestState.STREAM_CODEC.decode(buffer).againIn(), "a round waiting for teammates");
            Network.Notice started = new Network.Notice(q("play/timed"), Network.Notice.STARTED);
            Network.Notice.STREAM_CODEC.encode(buffer, started);
            same(helper, started, Network.Notice.STREAM_CODEC.decode(buffer), "a teammate started a clock");
        });

        test("a_tag_named_only_in_english_goes_by_its_first_member", helper -> {
            java.util.function.Predicate<String> before = dev.nookquests.quest.Things.worded;
            try {
                // the player's language names nothing of its own (as the c: tags, English alone)
                dev.nookquests.quest.Things.worded = key -> false;
                Component chests = new dev.nookquests.quest.Things(Identifier.parse("c:chests"), true).blockName();
                check(helper, chests.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words
                        && words.getKey().equals("nookquests.tag.like"), "a block tag by a member, and the like: " + chests);
                Component ingots = new dev.nookquests.quest.ItemMatch(Identifier.parse("c:ingots/iron"), true).name();
                check(helper, ingots.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words
                        && words.getKey().equals("nookquests.tag.like"), "an item tag too: " + ingots);
                // it names the block tag: its own line
                dev.nookquests.quest.Things.worded = key -> key.equals("tag.block.c.chests");
                chests = new dev.nookquests.quest.Things(Identifier.parse("c:chests"), true).blockName();
                check(helper, chests.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words
                        && words.getKey().equals("tag.block.c.chests"), "the tag's own name where the language has it: " + chests);
            } finally {
                dev.nookquests.quest.Things.worded = before;
            }
        });

        test("the_strip_over_the_map_shows_two_lines_and_says_when_there_is_more", helper -> {
            java.util.function.Function<String, List<String>> wrap = text -> List.of(CjkLines.wrap(text, 6, String::length).split("\n"));
            List<dev.nookquests.client.StripLines.Line> lines = dev.nookquests.client.StripLines.fold(List.of("先に達成：鉄", "強化機械シャーシで作る機械を使いこなします。"),
                    2, wrap, String::length, 6);
            check(helper, lines.size() == 2, "two rows: " + lines);
            check(helper, lines.get(0).text() == 0 && lines.get(0).words().equals("先に達成：鉄"), "the first text first: " + lines);
            check(helper, lines.get(1).text() == 1 && lines.get(1).words().endsWith(dev.nookquests.client.StripLines.ELLIPSIS)
                    && lines.get(1).words().length() <= 6, "the second cut short, an ellipsis at its end, within the width: " + lines);
            List<dev.nookquests.client.StripLines.Line> few = dev.nookquests.client.StripLines.fold(List.of("短い"), 2, wrap, String::length, 6);
            check(helper, few.size() == 1 && few.getFirst().words().equals("短い"), "what fits is shown as it is, no ellipsis: " + few);
            check(helper, dev.nookquests.client.StripLines.fold(List.of(), 2, wrap, String::length, 6).isEmpty(), "nothing: no lines");
        });

        test("the_editor_saves_only_what_was_changed", helper -> {
            java.util.function.Function<String, com.google.gson.JsonObject> json = text -> com.google.gson.JsonParser.parseString(text).getAsJsonObject();
            java.util.function.BiFunction<String, String, String> changes = (opened, now) ->
                    dev.nookquests.client.EditChanges.of(json.apply(opened), json.apply(now), "ja_jp").toString();
            String file = "{'chapter': 'a:b', 'tasks': [{'type': 'check'}]}";
            same(helper, "{}", changes.apply(file, "{'chapter': 'a:b', 'tasks': [{'type': 'check'}], 'rewards': [], 'optional': false, 'hidden': false, 'shape': 'square', 'size': 1.0}"),
                    "a tab looked at and a button pressed all the way round change nothing");
            same(helper, "{\"optional\":true}", changes.apply(file, "{'chapter': 'a:b', 'tasks': [{'type': 'check'}], 'optional': true}"), "a field set");
            same(helper, "{\"rewards\":[]}", changes.apply("{'rewards': [{'type': 'xp', 'points': 1}]}", "{'rewards': []}"), "the last reward taken out is a change");
            same(helper, "{\"shape\":null}", changes.apply("{'shape': 'gear'}", "{}"), "a field taken out: the file's own again");
            same(helper, "{\"texts\":{\"title\":{\"ja_jp\":\"x\"}}}", changes.apply("{}", "{'texts': {'title': {'ja_jp': 'x', 'en_us': 'y'}}}"),
                    "of the texts, the language played in");
        });

        test("two_quests_joined_in_a_ring_are_told_apart", helper -> {
            dev.nookquests.quest.ServerBook book = QuestData.book(helper.getLevel().getServer());
            check(helper, book.leadsTo(q("first/read_page"), q("first/log")), "read_page comes after log");
            check(helper, !book.leadsTo(q("first/log"), q("first/read_page")), "log does not come after read_page");
            check(helper, book.leadsTo(q("first/log"), q("first/log")), "a quest is its own ring");
            check(helper, !book.leadsTo(q("no/such_quest"), q("first/log")), "a quest not there leads nowhere");
        });

        // the editor's names and kinds of task (2026-12-14)
        test("every_kind_of_task_the_form_makes_is_read", helper -> {
            var ops = helper.getLevel().registryAccess().createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
            net.minecraft.locale.Language words = net.minecraft.locale.Language.getInstance();
            for (var kind : dev.nookquests.client.TaskForms.values()) {
                Identifier thing = kind.pick == null ? null : Identifier.parse(switch (kind.pick) {
                    case ITEM, BLOCK -> "minecraft:stone";
                    case LIVING, ENTITY -> "minecraft:zombie";
                    case ADVANCEMENT -> "minecraft:story/mine_stone";
                    case BIOME -> "minecraft:plains";
                    case STRUCTURE -> "minecraft:mineshaft";
                    case DIMENSION -> "minecraft:the_nether";
                });
                com.google.gson.JsonObject made = kind.make(thing);
                var read = dev.nookquests.quest.Tasks.CODEC.parse(ops, made);
                check(helper, read.isSuccess(), kind + " is read: " + made + " " + read.error());
                same(helper, null, read.getOrThrow().missing(helper.getLevel().getServer()), kind + " can be done");
                same(helper, kind, dev.nookquests.client.TaskForms.of(made), "and known again");
                check(helper, !kind.offered || words.has("gui.nookquests.edit.add_task." + kind.name().toLowerCase(java.util.Locale.ROOT)), kind + " has its words");
            }
        });

        test("the_form_changes_what_a_task_names_and_keeps_the_rest", helper -> {
            java.util.function.Function<String, com.google.gson.JsonObject> json = text -> com.google.gson.JsonParser.parseString(text).getAsJsonObject();
            var task = json.apply("{'type': 'nookquests:use', 'block': '#minecraft:beds', 'state': {'lit': 'true'}, 'count': 3, 'id': 'a', 'biome': 'minecraft:plains'}");
            var kind = dev.nookquests.client.TaskForms.of(task);
            same(helper, dev.nookquests.client.TaskForms.USE_BLOCK, kind, "its kind, whatever else it holds");
            kind.name(task, Identifier.parse("minecraft:furnace"));
            same(helper, json.apply("{'type': 'nookquests:use', 'block': 'minecraft:furnace', 'count': 3, 'id': 'a', 'biome': 'minecraft:plains'}"), task, "another block, the rest kept");
            same(helper, null, dev.nookquests.client.TaskForms.of(json.apply("{'type': 'location', 'biome': 'a:b', 'dimension': 'a:b'}")), "two places at once: the JSON's");
            same(helper, null, dev.nookquests.client.TaskForms.of(json.apply("{'type': 'stat', 'stat': 'killed', 'of': ['a:b', 'a:c']}")), "two creatures: the JSON's");
            same(helper, dev.nookquests.client.TaskForms.KILL, dev.nookquests.client.TaskForms.of(json.apply("{'type': 'stat', 'stat': 'killed', 'of': ['a:b']}")), "a list of one");
        });

        test("a_new_quest_is_given_a_name_no_other_has", helper -> {
            java.util.Set<String> there = java.util.Set.of("quest_1", "a_few_logs");
            same(helper, "quest_2", dev.nookquests.client.QuestNames.from("", there::contains), "no title yet");
            same(helper, "quest_2", dev.nookquests.client.QuestNames.from("原木を集める", there::contains), "a title no file can be named by");
            same(helper, "stone_age", dev.nookquests.client.QuestNames.from(" Stone Age! ", there::contains), "the title's own words");
            same(helper, "a_few_logs_2", dev.nookquests.client.QuestNames.from("A few logs", there::contains), "taken: the next");
            same(helper, "my-quest_1", dev.nookquests.client.QuestNames.fit("My-Quest 1/../"), "what is typed, as a file may be named");
            var server = helper.getLevel().getServer();
            check(helper, dev.nookquests.Editing.taken(server, "quest", q("play/to_edit")), "a quest in a file");
            check(helper, !dev.nookquests.Editing.taken(server, "quest", q("play/no_such_quest")), "none there");
        });

        // the night of 2026-12-14
        test("a_kept_file_another_program_has_open_is_written_all_the_same", helper -> {
            try {
                java.nio.file.Path file = java.nio.file.Files.createTempDirectory("nookquests_test").resolve("kept.json");
                dev.nookquests.quest.KeptFile.write(file, "one");
                try (var held = new java.io.FileInputStream(file.toFile())) { // (on Windows: no one may replace it meanwhile)
                    dev.nookquests.quest.KeptFile.write(file, "two");
                }
                same(helper, "two", java.nio.file.Files.readString(file), "what was written last");
                try (var left = java.nio.file.Files.list(file.getParent())) {
                    same(helper, 1L, left.count(), "nothing left beside it");
                }
                java.nio.file.Files.delete(file);
                java.nio.file.Files.delete(file.getParent());
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });

        test("a_new_quest_is_put_on_no_other", helper -> {
            var taken = List.of(new dev.nookquests.client.FreeSpot.Taken(1, 0, 1), new dev.nookquests.client.FreeSpot.Taken(3, 0, 2));
            float[] free = dev.nookquests.client.FreeSpot.near(-2.1F, 0.1F, taken);
            check(helper, free[0] == -2 && free[1] == 0, "a free place is taken as it is, on the half cells");
            float[] beside = dev.nookquests.client.FreeSpot.near(1, 0, taken);
            check(helper, Math.max(Math.abs(beside[0] - 1), Math.abs(beside[1])) == 1, "beside the quest there: " + beside[0] + ", " + beside[1]);
            float[] big = dev.nookquests.client.FreeSpot.near(3, 0, taken);
            check(helper, Math.max(Math.abs(big[0] - 3), Math.abs(big[1])) == 1.5F, "further from a big one: " + big[0] + ", " + big[1]);
        });

        test("the_settings_screen_shows_every_setting_once", helper -> {
            java.util.Map<Object, Integer> shown = new java.util.IdentityHashMap<>();
            net.minecraft.locale.Language words = net.minecraft.locale.Language.getInstance();
            for (var group : dev.nookquests.client.settings.SettingsGroups.groups()) {
                check(helper, words.has("nookquests.settings.group." + group.id()) && words.has("nookquests.settings.group." + group.id() + ".desc"), group.id() + " has its words");
                for (var opt : group.opts()) {
                    shown.merge(opt.value(), 1, Integer::sum);
                    check(helper, words.has(opt.key()) && words.has(opt.key() + ".tooltip"), opt.key() + " has a name and an explanation");
                }
            }
            List<Object> all = new java.util.ArrayList<>(dev.nookquests.client.ClientConfig.SPEC.getValues().valueMap().values());
            all.addAll(dev.nookquests.ServerConfig.SPEC.getValues().valueMap().values());
            same(helper, 17, all.size(), "the settings there are");
            for (String wanted : List.of("editor book", "editor\u3000book", " editor \u3000 book")) {
                check(helper, dev.nookquests.client.settings.SettingsGroups.finds("the book's editor", wanted), "found by \"" + wanted + "\"");
            }
            check(helper, !dev.nookquests.client.settings.SettingsGroups.finds("the book's editor", "editor\u3000team"), "every word is wanted");
            all.forEach(value -> same(helper, 1, shown.getOrDefault(value, 0), "shown once"));
        });

        test("an_edit_keeps_an_enchanted_reward", helper -> {
            MinecraftServer server = helper.getLevel().getServer();
            java.nio.file.Path folder = server.getServerDirectory().resolve("nookquests_test_enchanted");
            com.google.gson.JsonObject reward = com.google.gson.JsonParser.parseString("{\"rewards\": [{\"type\": \"item\", \"id\": \"minecraft:enchanted_book\","
                    + " \"components\": {\"minecraft:stored_enchantments\": {\"minecraft:mending\": 1}}}]}").getAsJsonObject();
            try {
                EditLayer edits = EditLayer.at(folder);
                edits.change("quest", q("play/to_edit"), reward);
                List<dev.nookquests.quest.Reward> rewards = QuestData.bookWith(server, edits).quest(q("play/to_edit")).rewards();
                same(helper, 1, rewards.size(), "the enchanted book is still a reward");
                check(helper, rewards.get(0).icon().has(net.minecraft.core.component.DataComponents.STORED_ENCHANTMENTS), "with its enchantment");
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            } finally {
                clean(folder);
            }
        });

        test("a_file_broken_by_hand_is_set_aside_not_written_over", helper -> {
            java.nio.file.Path root = helper.getLevel().getServer().getServerDirectory();
            java.nio.file.Path edits = root.resolve("nookquests_test_broken_edits");
            java.nio.file.Path notes = root.resolve("nookquests_test_broken_notes");
            java.nio.file.Path edit = edits.resolve("quest/nookquests_test/play/to_edit.json");
            java.nio.file.Path note = notes.resolve("nookquests_test/play/timed.json");
            try {
                java.nio.file.Files.createDirectories(edit.getParent());
                java.nio.file.Files.createDirectories(note.getParent());
                java.nio.file.Files.writeString(edit, "{\"shape\": \"gear\" \"size\": 2}");
                java.nio.file.Files.writeString(note, "{\"notes\": [{\"text\": \"first\" \"by\": \"x\"}]}");
                EditLayer.at(edits).change("quest", q("play/to_edit"), com.google.gson.JsonParser.parseString("{\"pos\": [1, 2]}").getAsJsonObject());
                check(helper, java.nio.file.Files.readString(edit.resolveSibling("to_edit.json.broken")).contains("gear"), "the edit's words are kept");
                check(helper, java.nio.file.Files.readString(edit).contains("pos"), "and the new edit is written");
                check(helper, QuestNotes.change(notes, "Tester", Network.Act.NOTE_ADD, q("play/timed"), "second"), "a note stuck");
                check(helper, java.nio.file.Files.readString(note.resolveSibling("timed.json.broken")).contains("first"), "the notes' words are kept");
                String longest = "a".repeat(QuestNotes.LONGEST + 50);
                java.nio.file.Files.writeString(note, "{\"notes\": [{\"text\": \"first\", \"by\": \"x\", \"at\": \"y\", \"answer\": \"" + longest + "\"}]}");
                QuestNotes.forget();
                check(helper, QuestNotes.change(notes, "Tester", Network.Act.NOTE_DONE, q("play/timed"),
                        QuestNotes.Note.named(0, QuestNotes.all(notes).get(q("play/timed")).get(0))), "a note with a long answer marked done");
                check(helper, java.nio.file.Files.readString(note).contains(longest), "its answer still whole in the file");
                check(helper, !java.nio.file.Files.exists(note.resolveSibling("timed.json.tmp")), "nothing left beside it");
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            } finally {
                QuestNotes.forget();
                clean(edits);
                clean(notes);
            }
        });

        withPlayer("who_leaves_a_team_keeps_what_anothers_advancement_did", (helper, player) -> {
            ServerPlayer other = NookQuestsGameTests.join(helper);
            try {
                joinTeam(helper, player, other);
                hold(player, Items.DIRT, 1);
                same(helper, Status.COMPLETE, status(player, "first/hidden"), "one earns the advancement");
                same(helper, Status.COMPLETE, status(other, "first/hidden"), "one's advancement is the team's");
                check(helper, TeamTalk.ask(other, TeamTalk.LEAVE, "", Optional.empty()), "the other leaves");
                same(helper, Status.COMPLETE, status(other, "first/hidden"), "and the quest stays done for them");
                same(helper, 1, Tracker.claim(other, Optional.of(q("first/hidden"))), "its reward theirs to claim");
            } finally {
                NookQuestsGameTests.leave(other);
            }
        });

        withPlayer("a_road_gone_from_the_book_does_not_close_the_others", (helper, player) -> {
            Identifier fork = book(helper).quest(q("play/fork_left")).rules().branch().get();
            Tracker.shared(player).pick(fork, q("play/a_road_no_more"));
            same(helper, Status.WAITING, status(player, "play/fork_left"), "the fork is open again");
            check(helper, Tracker.start(player, q("play/fork_left"), QuestData.generation()), "a road can be taken");
            same(helper, Status.OPEN, status(player, "play/fork_left"), "and is walked");
            same(helper, Status.CLOSED, status(player, "play/fork_right"), "the other closes");
        });

        withPlayer("a_round_made_by_a_reset_pays_no_one_twice", (helper, player) -> {
            ServerPlayer other = NookQuestsGameTests.join(helper);
            try {
                for (ServerPlayer one : List.of(player, other)) {
                    hold(one, Items.OAK_LOG, 1);
                    same(helper, 1, Tracker.claim(one, Optional.of(q("first/log"))), "each has claimed it alone");
                }
                Tracker.shared(other).setRound(q("first/log"), 1); // as a reset in a team they were in leaves it
                Tracker.progress(other).claim(q("first/log"), 1);
                joinTeam(helper, player, other);
                same(helper, Status.CLAIMED, status(player, "first/log"), "nothing for the team to claim again");
                same(helper, Status.CLAIMED, status(other, "first/log"), "nor for the joiner");
            } finally {
                NookQuestsGameTests.leave(other);
            }
        });

        withPlayer("a_repeating_quest_for_nothing_set_done_opens_again", (helper, player) -> {
            check(helper, Tracker.complete(player, q("play/again_for_nothing")), "set done");
            same(helper, Status.CLAIMED, status(player, "play/again_for_nothing"), "done, nothing to claim");
            check(helper, state(player, "play/again_for_nothing").againIn() > 0, "and it opens again in a while");
        });

        test("japanese_dashes_stay_on_one_line", helper -> {
            String wrapped = CjkLines.wrap("ああ――いい", 3, String::length);
            for (String line : wrapped.split("\n")) {
                check(helper, !line.startsWith("―"), "no line starts with a dash: " + wrapped.replace("\n", " | "));
            }
            String em = CjkLines.wrap("我们——你们", 3, String::length);
            for (String line : em.split("\n")) {
                check(helper, !line.startsWith("—"), "nor with a Chinese dash: " + em.replace("\n", " | "));
            }
        });
    }

    /** {@code player} makes a team, and {@code other} joins it. */
    private static void joinTeam(GameTestHelper helper, ServerPlayer player, ServerPlayer other) {
        check(helper, TeamTalk.ask(player, TeamTalk.CREATE, "", Optional.empty()), "a team made");
        java.util.UUID team = Teams.of(helper.getLevel().getServer()).teamOf(player.getUUID()).id();
        check(helper, TeamTalk.ask(player, TeamTalk.INVITE, other.getGameProfile().name(), Optional.empty()), "the other invited");
        check(helper, TeamTalk.ask(other, TeamTalk.ACCEPT, "", Optional.of(team)), "and joins");
    }

    private static void clean(java.nio.file.Path folder) {
        try (var files = java.nio.file.Files.walk(folder)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
        } catch (java.io.IOException e) {
            // nothing to clean
        }
    }
}
