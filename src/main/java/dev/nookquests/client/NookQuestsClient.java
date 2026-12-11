package dev.nookquests.client;

import com.mojang.blaze3d.platform.InputConstants;

import dev.nookquests.NookQuests;
import dev.nookquests.net.Network;
import dev.nookquests.quest.Things;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.CustomizeHudOverlayEvent;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/**
 * The player's side of the mod: the key that opens the book (J unless changed), the button on the inventory, what the
 * server says of the book kept for the screen ({@link ClientQuests}), the player's own settings.
 */
@Mod(value = NookQuests.MODID, dist = Dist.CLIENT)
public final class NookQuestsClient {
    public static final KeyMapping OPEN = new KeyMapping("key.nookquests.open", InputConstants.KEY_J, KeyMapping.Category.MISC);

    public NookQuestsClient(ModContainer container, IEventBus modEventBus) {
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        Network.bookShown = ClientQuests::bookArrived;
        Network.stateShown = ClientQuests::stateArrived;
        Network.teamShown = ClientQuests::teamArrived;
        Network.editShown = QuestEditScreen::arrived;
        Network.notesShown = ClientQuests::notesArrived;
        Network.checkedShown = ClientQuests::checkedArrived;
        Network.saidShown = ClientQuests::saidArrived;
        Network.unusedShown = ClientQuests::unusedArrived;
        Things.worded = OwnLanguage::has;
        modEventBus.addListener((RegisterHudLayersEvent event) -> event.registerAbove(VanillaHudLayers.BOSS_OVERLAY, Tracking.LAYER, g -> Tracking.render(g)));
        NeoForge.EVENT_BUS.addListener(ItemUses::onTooltip);
        NeoForge.EVENT_BUS.addListener((CustomizeHudOverlayEvent.BossEventProgress event) -> Tracking.bossShown = true);
        modEventBus.addListener((RegisterKeyMappingsEvent event) -> event.register(OPEN));
        modEventBus.addListener((AddClientReloadListenersEvent event) -> event.addListener(Theme.ID, new Theme()));
        NeoForge.EVENT_BUS.addListener(NookQuestsClient::onTick);
        NeoForge.EVENT_BUS.addListener(NookQuestsClient::onScreenInit);
        NeoForge.EVENT_BUS.addListener(HeldToasts::onAdd);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            ClientQuests.clear();
            HeldToasts.clear();
        });
    }

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        Photos.tick();
        HeldToasts.tick(minecraft);
        while (OPEN.consumeClick()) {
            if (minecraft.player != null && minecraft.gui.screen() == null) {
                minecraft.gui.setScreen(new QuestScreen());
            }
        }
    }

    /** The button on the player's own inventory: only where there is a book to open. */
    private static void onScreenInit(ScreenEvent.Init.Post event) {
        if (event.getScreen() instanceof InventoryScreen inventory && ClientConfig.INVENTORY_BUTTON.get() && !ClientQuests.book().isEmpty()) {
            event.addListener(new InventoryButton(inventory));
        }
    }
}
