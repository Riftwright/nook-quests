package dev.nookquests;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import dev.nookquests.net.Network;
import dev.nookquests.progress.PlayerProgress;
import dev.nookquests.progress.TeamTalk;
import dev.nookquests.progress.Tracker;
import dev.nookquests.quest.QuestData;
import dev.nookquests.quest.Rewards;
import dev.nookquests.quest.Tasks;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Nook Quests: a quest book written in data packs. The mod carries no quests of its own; a modpack or another mod
 * brings chapters and quests as data files ({@link QuestData}), and the server follows each player through them
 * ({@link Tracker}). Whether a quest is done is, wherever an advancement can say it, an advancement's doing: the mod
 * keeps a record of its own only for what advancements cannot count ({@link PlayerProgress}).
 */
@Mod(NookQuests.MODID)
public final class NookQuests {
    public static final String MODID = "nookquests";
    public static final Logger LOGGER = LogUtils.getLogger();

    public NookQuests(IEventBus modEventBus, ModContainer modContainer) {
        // the kinds of task and reward are there before any quest file is read
        LOGGER.debug("Task types from {}, reward types from {}", Tasks.ADVANCEMENT.id(), Rewards.ITEM.id());
        PlayerProgress.ATTACHMENT_TYPES.register(modEventBus);
        modContainer.registerConfig(ModConfig.Type.LOCAL, ServerConfig.SPEC);
        // a rule switched on or off (the settings screen, in a world played alone): the book worked out again for all
        modEventBus.addListener((ModConfigEvent.Reloading event) -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (event.getConfig().getSpec() == ServerConfig.SPEC && server != null) {
                server.execute(() -> {
                    QuestData.edited();
                    Tracker.resendBook(server);
                });
            }
        });
        modEventBus.addListener(Network::register);
        NeoForge.EVENT_BUS.addListener(QuestData::listen);
        NeoForge.EVENT_BUS.addListener(Tracker::onSync);
        NeoForge.EVENT_BUS.addListener(Tracker::onAdvancement);
        NeoForge.EVENT_BUS.addListener(Tracker::onTick);
        NeoForge.EVENT_BUS.addListener(Tracker::onPickup);
        NeoForge.EVENT_BUS.addListener(Tracker::onCrafted);
        NeoForge.EVENT_BUS.addListener(Tracker::onUseBlock);
        NeoForge.EVENT_BUS.addListener(Tracker::onUseEntity);
        NeoForge.EVENT_BUS.addListener(Tracker::onDimension);
        NeoForge.EVENT_BUS.addListener(Tracker::onLogout);
        NeoForge.EVENT_BUS.addListener(Tracker::onPermissionsChanged);
        NeoForge.EVENT_BUS.addListener(TeamTalk::onLogIn);
        NeoForge.EVENT_BUS.addListener(TeamTalk::onLogOut);
        NeoForge.EVENT_BUS.addListener(QuestCommands::register);
        NeoForge.EVENT_BUS.addListener((ServerStartingEvent event) -> QuestData.changed());
        // the book worked out as soon as the server has its advancements, so its log lines come at the start, not when
        // the first player joins (a pack maker reading a dedicated server's console)
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent event) -> QuestData.book(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            QuestData.forget();
            Tracker.clear();
        });
        registerGameTests(modEventBus);
    }

    /**
     * The GameTests are part of the dev build only: the published jar leaves their package out (build.gradle), so they
     * are looked up by name instead of linked, and a jar without them simply has none.
     */
    private static void registerGameTests(IEventBus modEventBus) {
        try {
            Class.forName("dev.nookquests.gametest.NookQuestsGameTests").getMethod("register", IEventBus.class).invoke(null, modEventBus);
        } catch (ClassNotFoundException notShipped) {
            // the published jar
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("could not register the GameTests", e);
        }
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }
}
