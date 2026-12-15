package dev.nookquests.client;

import java.util.function.BooleanSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;

/**
 * A button in the book's own steel and brass, for the screens that use the game's widgets (the editor, the notes), so
 * that they look as the book does and not as the game's grey buttons. {@code chosen}: drawn lit (the tab shown), even
 * where it cannot be pressed. Words too long for it are cut short, whole in its tooltip.
 */
final class BrassButton extends Button {
    private final BooleanSupplier chosen;
    private boolean shifted;

    private BrassButton(Builder builder, BooleanSupplier chosen) {
        super(builder);
        this.chosen = chosen;
    }

    /** Whether the press this button is telling of came with Shift held. */
    static boolean shifted(Button button) {
        return button instanceof BrassButton brass && brass.shifted;
    }

    @Override
    public void onPress(InputWithModifiers input) {
        this.shifted = input.hasShiftDown();
        super.onPress(input);
    }

    /** A plain one. */
    static Button of(Component label, OnPress press, int x, int y, int w, int h) {
        return of(label, press, x, y, w, h, false);
    }

    static Button of(Component label, OnPress press, int x, int y, int w, int h, boolean chosen) {
        return of(label, press, x, y, w, h, () -> chosen);
    }

    static Button of(Component label, OnPress press, int x, int y, int w, int h, BooleanSupplier chosen) {
        return Button.builder(label, press).bounds(x, y, w, h).build(builder -> new BrassButton(builder, chosen));
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float a = g.partialTicks();
        boolean lit = this.active && (this.isHovered() || this.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard());
        boolean chosen = this.chosen.getAsBoolean();
        Look.button(g, this.getX(), this.getY(), this.getWidth(), this.getHeight(), lit || chosen, this.active || chosen);
        Font font = Minecraft.getInstance().font;
        Component label = this.getMessage();
        int color = lit ? Look.TEXT_HOVER : chosen ? Look.TITLE : this.active ? Look.TEXT : Look.DIM;
        int x = this.getX() + Math.max(4, (this.getWidth() - font.width(label)) / 2);
        if (Look.fitText(g, font, label, x, this.getY() + (this.getHeight() - 8) / 2, this.getWidth() - 8, color) && this.isHovered()) {
            g.setTooltipForNextFrame(font, label, mouseX, mouseY);
        }
    }
}
