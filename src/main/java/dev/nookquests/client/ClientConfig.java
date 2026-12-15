package dev.nookquests.client;

import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.TranslatableEnum;

/** A player's own settings (config/nookquests-client.toml, and the mod's settings screen). */
public final class ClientConfig {
    private ClientConfig() {}

    /** When a quest done is announced with a toast of the book's own. */
    public enum Toasts implements TranslatableEnum {
        /** Unless the game announces the same deed: an advancement of the quest's own that shows its toast. */
        AUTO,
        ALWAYS,
        NEVER;

        @Override
        public Component getTranslatedName() {
            return Component.translatable("nookquests.configuration.toasts." + this.name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.EnumValue<Toasts> TOASTS = BUILDER
            .comment("When a quest done is announced with a toast: AUTO (not when an advancement's own toast already tells of it), ALWAYS, NEVER.")
            .translation("nookquests.configuration.toasts").defineEnum("toasts", Toasts.AUTO);
    public static final ModConfigSpec.BooleanValue INVENTORY_BUTTON = BUILDER
            .comment("Whether the inventory screen has the button that opens the quest book.")
            .translation("nookquests.configuration.inventoryButton").define("inventoryButton", true);

    // the book's extras, each off until the player turns it on
    public static final ModConfigSpec.BooleanValue SEARCH = BUILDER
            .comment("A search in the book: quests by name, description and what they ask for, in every chapter.")
            .translation("nookquests.configuration.search").define("search", false);
    public static final ModConfigSpec.BooleanValue TRACKER = BUILDER
            .comment("Quests followed on the screen while playing (followed from a quest's page).")
            .translation("nookquests.configuration.tracker").define("tracker", false);
    public static final ModConfigSpec.BooleanValue PHOTOS = BUILDER
            .comment("A picture of the moment each quest is done, kept on this computer and shown on the quest's page.")
            .translation("nookquests.configuration.photos").define("photos", false);
    public static final ModConfigSpec.BooleanValue ITEM_TOOLTIPS = BUILDER
            .comment("An item's tooltip names the quests that want it.")
            .translation("nookquests.configuration.itemTooltips").define("itemTooltips", false);
    public static final ModConfigSpec.BooleanValue TEAMMATES = BUILDER
            .comment("In a team, each teammate's face on the quest they last moved on.")
            .translation("nookquests.configuration.teammates").define("teammates", false);
    public static final ModConfigSpec.BooleanValue NEARLY_DONE = BUILDER
            .comment("Quests nearly done glow on the map, and the chapter list counts them.")
            .translation("nookquests.configuration.nearlyDone").define("nearlyDone", false);
    public static final ModConfigSpec.BooleanValue UNUSED_ADVANCEMENTS = BUILDER
            .comment("In the edit mode: the advancements no quest uses, to make quests of.")
            .translation("nookquests.configuration.unusedAdvancements").define("unusedAdvancements", false);
    public static final ModConfigSpec.BooleanValue REWARD_TOTALS = BUILDER
            .comment("In the edit mode: what a chapter's rewards add up to.")
            .translation("nookquests.configuration.rewardTotals").define("rewardTotals", false);

    public static final ModConfigSpec SPEC = BUILDER.build();

    /** A setting's value, false before the settings are loaded. */
    public static boolean on(ModConfigSpec.BooleanValue value) {
        return SPEC.isLoaded() && value.get();
    }
}
