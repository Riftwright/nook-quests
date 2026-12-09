package dev.nookquests.client;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/**
 * The button on the player's own inventory that opens the book: a button of the game's own make beside the recipe
 * book's, a book on it, and the book's mark in its corner while a reward waits. It keeps beside the recipe button as
 * the inventory moves aside for the recipe book.
 */
final class InventoryButton extends AbstractButton {
    static final int WIDTH = 20;
    static final int HEIGHT = 18;
    /** Right of the recipe book's button (104 to 124 from the panel's left edge), a gap between. */
    private static final int FROM_LEFT = 127;

    private final InventoryScreen screen;

    InventoryButton(InventoryScreen screen) {
        super(screen.getLeftPos() + FROM_LEFT, screen.height / 2 - 22, WIDTH, HEIGHT, Component.translatable("gui.nookquests.title"));
        this.screen = screen;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        Minecraft.getInstance().gui.setScreen(new QuestScreen());
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX(), mouseY = graphics.mouseY();
        float a = graphics.partialTicks();
        this.setX(this.screen.getLeftPos() + FROM_LEFT);
        this.extractDefaultSprite(graphics);
        Look.sign(graphics, Look.Sign.BOOK, this.getX() + 2, this.getY() + 1);
        int waiting = ClientQuests.waiting(null);
        if (waiting > 0) {
            Look.sign(graphics, Look.Sign.WAITING, this.getX() + WIDTH - 8, this.getY() - 3);
        }
        if (this.isHovered()) {
            Minecraft minecraft = Minecraft.getInstance();
            Component key = NookQuestsClient.OPEN.getTranslatedKeyMessage();
            Component title = Component.translatable("gui.nookquests.title_with_key", this.getMessage(), key);
            graphics.setComponentTooltipForNextFrame(minecraft.font, waiting > 0
                    ? List.of(title, Component.translatable("gui.nookquests.waiting", waiting).withStyle(ChatFormatting.GOLD))
                    : List.of(title), mouseX, mouseY);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        this.defaultButtonNarrationText(output);
    }
}
