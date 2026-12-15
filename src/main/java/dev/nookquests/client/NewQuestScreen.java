package dev.nookquests.client;

import java.util.function.BiConsumer;
import java.util.function.Predicate;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Asked before the editor makes a quest: its name in the book, and that of its file, by which it goes from then on. */
final class NewQuestScreen extends Screen {
    private static final int W = 300;
    private static final int H = 116;
    private final Screen parent;
    private final String folder;
    private final Predicate<String> taken;
    private final BiConsumer<String, String> make;
    private String title = "";
    private String file;
    /** Whether the file's name was typed: until then it follows the quest's. */
    private boolean named;
    private boolean following;
    private EditBox fileBox;
    private Button create;
    private int px;
    private int py;
    private int pw;

    /** {@code folder}: what stands before the file's name in the quest's id. {@code make} is given the title and the file's name. */
    NewQuestScreen(Screen parent, String folder, Predicate<String> taken, BiConsumer<String, String> make) {
        super(Component.translatable("gui.nookquests.edit.new_quest"));
        this.parent = parent;
        this.folder = folder;
        this.taken = taken;
        this.make = make;
        this.file = QuestNames.from("", taken);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        this.pw = Math.min(this.width - 12, W);
        this.px = (this.width - this.pw) / 2;
        this.py = (this.height - H) / 2;
        int bx = this.px + 86;
        int bw = this.pw - 94;
        EditBox titleBox = new EditBox(this.font, bx, this.py + 24, bw, 16, Component.translatable("gui.nookquests.edit.title"));
        titleBox.setMaxLength(200);
        titleBox.setValue(this.title);
        titleBox.setHint(this.getTitle().copy().withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        titleBox.setResponder(value -> {
            this.title = value;
            if (!this.named) {
                this.following = true;
                this.fileBox.setValue(QuestNames.from(value, this.taken));
                this.following = false;
            }
        });
        this.fileBox = new EditBox(this.font, bx, this.py + 46, bw, 16, Component.translatable("gui.nookquests.edit.file"));
        this.fileBox.setMaxLength(QuestNames.LONGEST);
        this.fileBox.setValue(this.file);
        this.fileBox.setResponder(value -> {
            String fit = QuestNames.fit(value);
            if (!fit.equals(value)) {
                this.fileBox.setValue(fit); // (comes back here with what may stand)
                return;
            }
            this.named |= !this.following;
            this.file = value;
            this.create.active = this.good();
        });
        this.addRenderableWidget(titleBox);
        this.addRenderableWidget(this.fileBox);
        Component label = Component.translatable("gui.nookquests.edit.create");
        int w = this.font.width(label) + 16;
        this.create = BrassButton.of(label, b -> this.create(), this.px + 8, this.py + H - 22, w, 16);
        this.create.active = this.good();
        this.addRenderableWidget(this.create);
        Component close = Component.translatable("gui.nookquests.edit.close");
        int cw = this.font.width(close) + 16;
        this.addRenderableWidget(BrassButton.of(close, b -> this.onClose(), this.px + this.pw - 8 - cw, this.py + H - 22, cw, 16));
        this.setInitialFocus(titleBox);
    }

    private boolean good() {
        return !this.file.isEmpty() && !this.taken.test(this.file);
    }

    private void create() {
        if (this.good()) {
            this.minecraft.gui.setScreen(this.parent);
            this.make.accept(this.title.isBlank() ? this.getTitle().getString() : this.title.strip(), this.file);
        }
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(this.parent);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if ((event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) && this.getFocused() instanceof EditBox) {
            this.create();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractBackground(g, mouseX, mouseY, a);
        Look.panel(g, this.px, this.py, this.pw, H);
        g.text(this.font, this.getTitle(), this.px + 10, this.py + 9, Look.TITLE, false);
        Look.fitText(g, this.font, Component.translatable("gui.nookquests.edit.title"), this.px + 8, this.py + 28, 74, Look.DIM);
        Look.fitText(g, this.font, Component.translatable("gui.nookquests.edit.file"), this.px + 8, this.py + 50, 74, Look.DIM);
        boolean there = !this.file.isEmpty() && this.taken.test(this.file);
        Look.fitText(g, this.font, there ? Component.translatable("nookquests.edit.taken", this.folder + this.file)
                : Component.translatable("gui.nookquests.edit.file.kept"), this.px + 8, this.py + 72, this.pw - 16, there ? 0xFFFF6060 : Look.DIM);
    }
}
