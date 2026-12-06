package dev.nookquests.client.jei;

import java.util.Optional;

import dev.nookquests.NookQuests;
import dev.nookquests.client.QuestScreen;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.handlers.IGuiProperties;
import org.jspecify.annotations.Nullable;
import mezz.jei.api.gui.handlers.IScreenHandler;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IClickableIngredient;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.Identifier;

/**
 * JEI, when it is installed: over an item on a quest's page (a task's, a reward), JEI's keys show its recipes (R) and
 * uses (U). JEI finds this class by its annotation; nothing else of the mod names JEI, so the mod runs without it.
 */
@JeiPlugin
public final class NookQuestsJeiPlugin implements IModPlugin {
    @Override
    public Identifier getPluginUid() {
        return NookQuests.id("jei");
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        // The book is known to JEI as a screen as a whole (no room is left beside it for JEI's list of items), and asked
        // what is under the pointer.
        registration.addGuiScreenHandler(QuestScreen.class, new IScreenHandler<QuestScreen>() {
            @Override
            public @Nullable IGuiProperties apply(QuestScreen book) {
                if (book.width <= 1 || book.height <= 1) {
                    return null; // asked before the book is laid out (its size still 0): JEI logs an error for a size of 0
                }
                return new IGuiProperties() {
                    @Override
                    public Class<? extends Screen> screenClass() {
                        return QuestScreen.class;
                    }

                    @Override
                    public int guiLeft() {
                        return 0;
                    }

                    @Override
                    public int guiTop() {
                        return 0;
                    }

                    @Override
                    public int guiXSize() {
                        return book.width;
                    }

                    @Override
                    public int guiYSize() {
                        return book.height;
                    }

                    @Override
                    public int screenWidth() {
                        return book.width;
                    }

                    @Override
                    public int screenHeight() {
                        return book.height;
                    }
                };
            }

            @Override
            public Optional<? extends IClickableIngredient<?>> getClickableIngredientUnderMouse(IClickableIngredientFactory factory, QuestScreen book,
                    double mouseX, double mouseY) {
                return book.itemAt(mouseX, mouseY)
                        .flatMap(item -> factory.createBuilder(item.stack()).buildWithArea(item.x(), item.y(), item.w(), item.h()));
            }
        });
    }
}
