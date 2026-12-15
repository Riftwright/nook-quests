package dev.nookquests.net;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import dev.nookquests.Editing;
import dev.nookquests.NookQuests;
import dev.nookquests.progress.QuestState;
import dev.nookquests.progress.TeamTalk;
import dev.nookquests.quest.QuestData;
import dev.nookquests.progress.Tracker;
import dev.nookquests.quest.BookData;
import dev.nookquests.quest.QuestNotes;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * What server and player tell each other about the book. The server sends the book itself ({@link Book}: on joining
 * and after every reload of its data) and where the player stands in it ({@link State}: the whole of it after the
 * book, then only what changed); the player asks to claim a reward ({@link Claim}) or presses a task's line ({@link Press}: a box ticked), and
 * the server decides.
 *
 * <p>The channel is optional: a player without the mod can join a server that has it (and has no book), and the other
 * way round. Its version is {@link #VERSION}: a change to what a payload holds, or to what the server reads in it, raises
 * it (6: a {@link Press} of {@link Press#READ}, without which a quest of nothing to do would never be done;
 * 7: the editor's {@link Act#ADVANCEMENTS}, {@link Act#STRUCTURES} and {@link dev.nookquests.Editing#CREATE}, which an older server leaves unanswered).
 */
public final class Network {
    private Network() {}

    public static final String VERSION = "7";

    /**
     * The book, sent as the data it is written in (so a new kind of task or reward needs no wire format of its own), and
     * which of the server's books it is ({@code generation}: a reload makes a new one), for the presses made in it.
     */
    /**
     * The book, as the server has worked it out; {@code editor}: the editor is switched on (who may use it, the client
     * tells by its own rights, which change as cheats or an operator's rank do); {@code notes}: notes are on, with it.
     */
    public record Book(BookData data, int generation, boolean editor, boolean notes) implements CustomPacketPayload {
        public static final Type<Book> TYPE = new Type<>(NookQuests.id("book"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Book> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.fromCodecWithRegistriesTrusted(BookData.CODEC), Book::data, ByteBufCodecs.VAR_INT, Book::generation,
                ByteBufCodecs.BOOL, Book::editor, ByteBufCodecs.BOOL, Book::notes, Book::new);

        @Override
        public Type<Book> type() {
            return TYPE;
        }
    }

    /**
     * A quest just done; {@code announcedBy}: the advancements of its own that showed the game's toast at the same
     * moment. The client keeps the book's toast back only beside one of the same title ({@link #quietBeside}): titles
     * are compared in the player's own language, which the server does not have.
     */
    public record Done(Identifier quest, List<Identifier> announcedBy) {
        public static final StreamCodec<ByteBuf, Done> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, Done::quest, Identifier.STREAM_CODEC.apply(ByteBufCodecs.list()), Done::announcedBy, Done::new);

        /** Whether the game's toasts of these titles already say what the book's toast would: one of them reads as the quest's title. */
        public static boolean quietBeside(Component questTitle, List<Component> announcedTitles) {
            String title = questTitle.getString();
            return announcedTitles.stream().anyMatch(other -> other.getString().equals(title));
        }
    }

    /** Something to tell the player of a quest beside its state: found ({@link #FOUND}), or its time ran out ({@link #TIMED_OUT}). */
    public record Notice(Identifier quest, int kind) {
        public static final int FOUND = 0;
        public static final int TIMED_OUT = 1;
        /** A teammate started the quest's clock: it runs for the whole team. */
        public static final int STARTED = 2;
        public static final StreamCodec<ByteBuf, Notice> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, Notice::quest, ByteBufCodecs.VAR_INT, Notice::kind, Notice::new);
    }

    /**
     * Where the player stands: every quest's state when {@code full} (what the client had is dropped), else only those
     * that changed, with the quests done since last time and what else to tell of ({@code notices}). {@code intro}: the
     * player has never been told of the book.
     */
    public record State(boolean full, boolean intro, Map<Identifier, QuestState> states, List<Done> done, List<Notice> notices)
            implements CustomPacketPayload {
        public static final Type<State> TYPE = new Type<>(NookQuests.id("state"));
        public static final StreamCodec<ByteBuf, State> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, State::full,
                ByteBufCodecs.BOOL, State::intro,
                ByteBufCodecs.map(HashMap::new, Identifier.STREAM_CODEC, QuestState.STREAM_CODEC), State::states,
                Done.STREAM_CODEC.apply(ByteBufCodecs.list()), State::done,
                Notice.STREAM_CODEC.apply(ByteBufCodecs.list()), State::notices,
                State::new);

        @Override
        public Type<State> type() {
            return TYPE;
        }
    }

    /**
     * Claim a quest's reward; with no quest named, every reward waiting. {@code choice}: of a quest with rewards to choose
     * from, the place of the one chosen (-1: none), in the book of that {@code generation}.
     */
    public record Claim(Optional<Identifier> quest, int choice, int generation) implements CustomPacketPayload {
        public static final Type<Claim> TYPE = new Type<>(NookQuests.id("claim"));
        public static final StreamCodec<ByteBuf, Claim> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(Identifier.STREAM_CODEC), Claim::quest,
                ByteBufCodecs.VAR_INT.map(n -> n - 1, n -> n + 1), Claim::choice,
                ByteBufCodecs.VAR_INT, Claim::generation,
                Claim::new);

        public Claim(Optional<Identifier> quest) {
            this(quest, -1, 0);
        }

        @Override
        public Type<Claim> type() {
            return TYPE;
        }
    }

    /** The player pressed the line of task number {@code task} of {@code quest}: a box to tick. */
    /** A task's line pressed: {@code task} its place in the quest, in the book of that {@code generation}. */
    public record Press(Identifier quest, int task, int generation) implements CustomPacketPayload {
        /** The task a book names when the page of a quest with no tasks is opened: read, so it is done. */
        public static final int READ = -1;

        public static final Type<Press> TYPE = new Type<>(NookQuests.id("press"));
        public static final StreamCodec<ByteBuf, Press> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, Press::quest, ByteBufCodecs.VAR_INT, Press::task, ByteBufCodecs.VAR_INT, Press::generation, Press::new);

        @Override
        public Type<Press> type() {
            return TYPE;
        }
    }

    /** A member of a team as the book shows them; {@code working}: the quest they last moved on, while the server runs. */
    public record Member(UUID id, String name, boolean online, Optional<Identifier> working) {
        public static final StreamCodec<ByteBuf, Member> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Member::id, ByteBufCodecs.stringUtf8(64), Member::name, ByteBufCodecs.BOOL, Member::online,
                ByteBufCodecs.optional(Identifier.STREAM_CODEC), Member::working, Member::new);
    }

    /** A team that invited the player, by its leader's name. */
    public record Invite(UUID team, String leader) {
        public static final StreamCodec<ByteBuf, Invite> STREAM_CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Invite::team, ByteBufCodecs.stringUtf8(64), Invite::leader, Invite::new);
    }

    /** The player's team (none: they are in none) and members, the teams that invited them, and whom their team has invited. */
    public record TeamView(Optional<UUID> team, List<Member> members, List<Invite> invites, List<String> invited) implements CustomPacketPayload {
        public static final Type<TeamView> TYPE = new Type<>(NookQuests.id("team"));
        public static final StreamCodec<ByteBuf, TeamView> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), TeamView::team,
                Member.STREAM_CODEC.apply(ByteBufCodecs.list()), TeamView::members,
                Invite.STREAM_CODEC.apply(ByteBufCodecs.list()), TeamView::invites,
                ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list()), TeamView::invited,
                TeamView::new);
        public static final TeamView NONE = new TeamView(Optional.empty(), List.of(), List.of(), List.of());

        @Override
        public Type<TeamView> type() {
            return TYPE;
        }
    }

    /** Asked of teams from the book: one of {@link TeamTalk}'s actions, with a player's name or a team's id where it needs one. */
    public record TeamAsk(int action, String name, Optional<UUID> team) implements CustomPacketPayload {
        public static final Type<TeamAsk> TYPE = new Type<>(NookQuests.id("team_ask"));
        public static final StreamCodec<ByteBuf, TeamAsk> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, TeamAsk::action, ByteBufCodecs.stringUtf8(64), TeamAsk::name,
                ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), TeamAsk::team, TeamAsk::new);

        @Override
        public Type<TeamAsk> type() {
            return TYPE;
        }
    }

    /** A thing of the book to edit (kind, id), as its file has it with its edit over it; {@code exists}: false for a new one. */
    public record EditJson(String kind, Identifier id, String json, boolean exists) implements CustomPacketPayload {
        public static final Type<EditJson> TYPE = new Type<>(NookQuests.id("edit_json"));
        public static final StreamCodec<ByteBuf, EditJson> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(16), EditJson::kind, Identifier.STREAM_CODEC, EditJson::id, ByteBufCodecs.stringUtf8(262144), EditJson::json,
                ByteBufCodecs.BOOL, EditJson::exists, EditJson::new);

        @Override
        public Type<EditJson> type() {
            return TYPE;
        }
    }

    /** Asked of the editor: open a thing to edit ({@code action} -1), or one of {@link Editing}'s actions on it. */
    public record EditAsk(int action, String kind, Identifier id, String json) implements CustomPacketPayload {
        public static final Type<EditAsk> TYPE = new Type<>(NookQuests.id("edit_ask"));
        public static final int OPEN = -1;
        public static final StreamCodec<ByteBuf, EditAsk> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT.map(n -> n - 1, n -> n + 1), EditAsk::action, ByteBufCodecs.stringUtf8(16), EditAsk::kind,
                Identifier.STREAM_CODEC, EditAsk::id, ByteBufCodecs.stringUtf8(262144), EditAsk::json, EditAsk::new);

        @Override
        public Type<EditAsk> type() {
            return TYPE;
        }
    }

    /**
     * Asked from the book of a quest: {@link #START} (pick its branch, start its clock), {@link #NOTE_ADD} a note with
     * {@code text}, {@link #NOTE_REMOVE} or {@link #NOTE_DONE} the note at the place {@code text} says, {@link #UNUSED}
     * the advancements no quest uses (no quest named: the book's own id stands in). In the book of {@code generation}.
     */
    public record Act(int action, Identifier quest, String text, int generation) implements CustomPacketPayload {
        public static final Type<Act> TYPE = new Type<>(NookQuests.id("act"));
        public static final int START = 0;
        public static final int NOTE_ADD = 1;
        public static final int NOTE_REMOVE = 2;
        public static final int NOTE_DONE = 3;
        public static final int UNUSED = 4;
        /** Every advancement with a display, every structure: what the editor's form chooses from. Answered as {@link #UNUSED} is. */
        public static final int ADVANCEMENTS = 5;
        public static final int STRUCTURES = 6;
        public static final StreamCodec<ByteBuf, Act> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Act::action, Identifier.STREAM_CODEC, Act::quest, ByteBufCodecs.stringUtf8(QuestNotes.LONGEST), Act::text,
                ByteBufCodecs.VAR_INT, Act::generation, Act::new);

        @Override
        public Type<Act> type() {
            return TYPE;
        }
    }

    /** The notes stuck on quests, by quest: sent to those who may edit, with the book and when they change. */
    public record Notes(Map<Identifier, List<QuestNotes.Note>> notes) implements CustomPacketPayload {
        public static final Type<Notes> TYPE = new Type<>(NookQuests.id("notes"));
        public static final StreamCodec<ByteBuf, Notes> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.map(HashMap::new, Identifier.STREAM_CODEC, QuestNotes.Note.STREAM_CODEC.apply(ByteBufCodecs.list())), Notes::notes,
                Notes::new);

        @Override
        public Type<Notes> type() {
            return TYPE;
        }
    }

    /** An advancement no quest of the book uses: its id, title and icon. */
    public record Unused(Identifier id, Component title, ItemStack icon) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Unused> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, Unused::id, ComponentSerialization.TRUSTED_STREAM_CODEC, Unused::title,
                ItemStack.OPTIONAL_STREAM_CODEC, Unused::icon, Unused::new);
    }

    /** The advancements with a display that no quest uses, sorted by id: the editor's list to make quests from. */
    public record UnusedList(List<Unused> advancements) implements CustomPacketPayload {
        public static final Type<UnusedList> TYPE = new Type<>(NookQuests.id("unused"));
        public static final StreamCodec<RegistryFriendlyByteBuf, UnusedList> STREAM_CODEC = StreamCodec.composite(
                Unused.STREAM_CODEC.apply(ByteBufCodecs.list()), UnusedList::advancements, UnusedList::new);

        @Override
        public Type<UnusedList> type() {
            return TYPE;
        }
    }

    /** What a press on a task found, when it did not do it (a nearby task's blocks): shown under the task's line. */
    public record Checked(Identifier quest, int task, Component said) implements CustomPacketPayload {
        public static final Type<Checked> TYPE = new Type<>(NookQuests.id("checked"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Checked> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, Checked::quest, ByteBufCodecs.VAR_INT, Checked::task, ComponentSerialization.TRUSTED_STREAM_CODEC, Checked::said,
                Checked::new);

        @Override
        public Type<Checked> type() {
            return TYPE;
        }
    }

    /** What the client does with a book and a state: set by the client's side of the mod, nothing on a server. */
    /**
     * A word for the screen the player asked from ({@link #EDITOR}, {@link #TEAM}): why an edit was not saved, why an
     * invite went nowhere. Also said in the chat, which lies under the book.
     */
    public record Said(int where, Component said) implements CustomPacketPayload {
        public static final int EDITOR = 0;
        public static final int TEAM = 1;
        public static final Type<Said> TYPE = new Type<>(NookQuests.id("said"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Said> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Said::where, ComponentSerialization.TRUSTED_STREAM_CODEC, Said::said, Said::new);

        @Override
        public Type<Said> type() {
            return TYPE;
        }
    }

    /** Tells {@code player} {@code said} in the chat, and on the screen they asked from ({@link Said}). */
    public static void tell(ServerPlayer player, int where, Component said) {
        player.sendSystemMessage(said);
        send(player, new Said(where, said));
    }

    public static Consumer<Said> saidShown = said -> {};
    public static Consumer<Checked> checkedShown = checked -> {};
    public static Consumer<Book> bookShown = book -> {};
    public static Consumer<Notes> notesShown = notes -> {};
    public static Consumer<UnusedList> unusedShown = unused -> {};
    public static Consumer<State> stateShown = state -> {};
    public static Consumer<TeamView> teamShown = team -> {};
    public static Consumer<EditJson> editShown = edit -> {};

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(VERSION).optional();
        registrar.playToClient(Book.TYPE, Book.STREAM_CODEC, (payload, context) -> bookShown.accept(payload));
        registrar.playToClient(State.TYPE, State.STREAM_CODEC, (payload, context) -> stateShown.accept(payload));
        registrar.playToServer(Claim.TYPE, Claim.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && Tracker.mayAsk(player)) {
                // a choice made in a book the server has since made anew may point at another reward: let go
                Tracker.claim(player, payload.quest(), payload.generation() == QuestData.generation() ? payload.choice() : -1);
            }
        });
        registrar.playToClient(TeamView.TYPE, TeamView.STREAM_CODEC, (payload, context) -> teamShown.accept(payload));
        registrar.playToClient(EditJson.TYPE, EditJson.STREAM_CODEC, (payload, context) -> editShown.accept(payload));
        registrar.playToServer(EditAsk.TYPE, EditAsk.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && Tracker.mayAsk(player)) {
                if (payload.action() == EditAsk.OPEN) {
                    Editing.open(player, payload.kind(), payload.id());
                } else {
                    Editing.ask(player, payload.action(), payload.kind(), payload.id(), payload.json());
                }
            }
        });
        registrar.playToServer(TeamAsk.TYPE, TeamAsk.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && Tracker.mayAsk(player)) {
                TeamTalk.ask(player, payload.action(), payload.name(), payload.team());
            }
        });
        registrar.playToClient(Notes.TYPE, Notes.STREAM_CODEC, (payload, context) -> notesShown.accept(payload));
        registrar.playToClient(Checked.TYPE, Checked.STREAM_CODEC, (payload, context) -> checkedShown.accept(payload));
        registrar.playToClient(Said.TYPE, Said.STREAM_CODEC, (payload, context) -> saidShown.accept(payload));
        registrar.playToClient(UnusedList.TYPE, UnusedList.STREAM_CODEC, (payload, context) -> unusedShown.accept(payload));
        registrar.playToServer(Act.TYPE, Act.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && Tracker.mayAsk(player)) {
                switch (payload.action()) {
                    case Act.START -> Tracker.start(player, payload.quest(), payload.generation());
                    case Act.NOTE_ADD, Act.NOTE_REMOVE, Act.NOTE_DONE -> QuestNotes.ask(player, payload.action(), payload.quest(), payload.text());
                    case Act.UNUSED -> Editing.unused(player);
                    case Act.ADVANCEMENTS, Act.STRUCTURES -> Editing.names(player, payload.action() == Act.STRUCTURES);
                    default -> {}
                }
            }
        });
        registrar.playToServer(Press.TYPE, Press.STREAM_CODEC, (payload, context) -> {
            if (context.player() instanceof ServerPlayer player && Tracker.mayAsk(player)) {
                Tracker.press(player, payload.quest(), payload.task(), payload.generation());
            }
        });
    }

    /** Whether {@code player} can be told anything: a player without the mod cannot, nor a test's stand-in player. */
    public static boolean reaches(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(Book.TYPE);
    }

    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (reaches(player)) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }
}
