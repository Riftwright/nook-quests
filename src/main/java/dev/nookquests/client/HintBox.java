package dev.nookquests.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * The game's text box, with its hint shown for as long as the box is empty. The game's own hides it while the box has
 * the focus, and the book's boxes have it from the moment they open: their hints were never seen.
 */
final class HintBox extends EditBox {
    private final Font font;
    private @Nullable Component hint;
    /** Whether a word is being put together (Japanese, Chinese, Korean): the game draws it where the hint stands. */
    private boolean composing;

    HintBox(Font font, int x, int y, int width, int height, Component narration) {
        super(font, x, y, width, height, narration);
        this.font = font;
    }

    /** In the book's quiet color: the game's own dark gray is hard to read on the box's black. */
    @Override
    public void setHint(Component hint) {
        this.hint = hint.copy().withColor(Look.DIM & 0xFFFFFF);
        super.setHint(this.hint);
    }

    @Override
    public boolean preeditUpdated(@Nullable PreeditEvent event) {
        this.composing = event != null;
        return super.preeditUpdated(event);
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractWidgetRenderState(g, mouseX, mouseY, a);
        if (this.isVisible() && this.isFocused() && this.hint != null && !this.composing && this.getValue().isEmpty()) {
            g.text(this.font, this.hint, this.getX() + 4, this.getY() + (this.getHeight() - 8) / 2, Look.TEXT); // (where the game puts it)
        }
    }
}
