package dev.nookquests.gametest;

import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import dev.nookquests.NookQuests;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Headless in-game tests: {@code .\tools\gradle.ps1 runGameTestServer} runs them all and fails if one fails
 * ({@code -PonlyTests=prefix_,other_} runs only those whose names start so). The quests they try are
 * {@code data/nookquests_test}, written by {@code tools/gen_test_quests.py}; neither they nor this package are in the
 * published jar. Arena: data/nookquests/structure/arena.nbt, a stone floor, open above.
 */
public final class NookQuestsGameTests {
    private NookQuestsGameTests() {}

    private static final DeferredRegister<Consumer<GameTestHelper>> FUNCTIONS =
            DeferredRegister.create(Registries.TEST_FUNCTION, NookQuests.MODID);

    static {
        QuestTests.register();
        DataTests.register();
    }

    public static void register(IEventBus modEventBus) {
        if (!GameTestHooks.isGametestEnabled()) {
            return;
        }
        // every rule a pack turns on is on for the tests: the test quests use them all
        dev.nookquests.ServerConfig.override(dev.nookquests.ServerConfig.Features.ALL);
        FUNCTIONS.register(modEventBus);
        modEventBus.addListener(NookQuestsGameTests::onRegisterTests);
    }

    /** A test that is over within the tick it starts in. */
    static void test(String name, Consumer<GameTestHelper> body) {
        FUNCTIONS.register(name, () -> helper -> {
            body.accept(helper);
            helper.succeed();
        });
    }

    /**
     * A test with a player of its own: a survival player in the level as a joining player is, with no client behind it
     * (nothing can be sent to it), taken out again when the test is over, passed or failed.
     */
    static void withPlayer(String name, BiConsumer<GameTestHelper, ServerPlayer> body) {
        test(name, helper -> {
            ServerPlayer player = join(helper);
            try {
                body.accept(helper, player);
            } finally {
                leave(player);
            }
        });
    }

    static ServerPlayer join(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        UUID id = UUID.randomUUID();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "q" + id.toString().substring(0, 8)), false);
        ServerPlayer player = new ServerPlayer(server, helper.getLevel(), cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        server.getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        Vec3 arena = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)); // into the test's own arena, whose chunks are loaded
        player.snapTo(arena.x, arena.y, arena.z);
        return player;
    }

    static void leave(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server.getPlayerList().getPlayer(player.getUUID()) == player) {
            server.getPlayerList().remove(player);
        }
    }

    private static void onRegisterTests(RegisterGameTestsEvent event) {
        Holder<TestEnvironmentDefinition<?>> environment = event.registerEnvironment(NookQuests.id("default"));
        String only = System.getProperty("nookquests.onlyTests", "");
        List<String> prefixes = only.isBlank() ? List.of() : List.of(only.split(","));
        FUNCTIONS.getEntries().forEach(function -> {
            ResourceKey<Consumer<GameTestHelper>> key = function.key();
            String name = key.identifier().getPath();
            if (prefixes.isEmpty() || prefixes.stream().anyMatch(name::startsWith)) {
                event.registerTest(key.identifier(), new FunctionGameTestInstance(key,
                        new TestData<>(environment, NookQuests.id("arena"), 100, 0, true)));
            }
        });
    }

    static void check(GameTestHelper helper, boolean condition, String message) {
        if (!condition) {
            throw helper.assertionException(Component.literal(message));
        }
    }

    static void same(GameTestHelper helper, Object expected, Object actual, String what) {
        check(helper, java.util.Objects.equals(expected, actual), what + ": expected " + expected + ", was " + actual);
    }
}
