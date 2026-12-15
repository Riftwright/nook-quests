package dev.nookquests.client;

import java.util.ArrayList;
import java.util.List;

import dev.nookquests.progress.QuestState;
import dev.nookquests.quest.BookData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.ToastAddEvent;

/**
 * Toasts that come while the book is open wait until it is closed: they come in over the top right corner, where the
 * book's own buttons are, and would lie on them for seconds (the quest's toast and the game's recipe toast after a
 * claim, seen in a pack's first minutes). The book shows what they would say.
 */
final class HeldToasts {
    private HeldToasts() {}

    private static final List<Toast> HELD = new ArrayList<>();
    /** While the held toasts are handed back, they go through. */
    private static boolean releasing;

    static boolean bookOpen(Screen screen) {
        return screen instanceof QuestScreen || screen instanceof NoteScreen || screen instanceof QuestEditScreen;
    }

    static void onAdd(ToastAddEvent event) {
        if (releasing || !bookOpen(Minecraft.getInstance().gui.screen())) {
            return;
        }
        Toast toast = event.getToast();
        event.setCanceled(true);
        for (int i = 0; i < HELD.size(); i++) {
            Toast held = HELD.get(i);
            if (held.getClass() != toast.getClass()) {
                continue;
            }
            if (toast instanceof QuestToast done && held instanceof QuestToast before && !done.quests().isEmpty() && !before.quests().isEmpty()) {
                before.add(done.quests()); // quests done one after another while the book is open: one toast
                return;
            }
            if (toast instanceof RecipeToast) {
                // the game adds each recipe to the one toast shown; held, each comes as a toast of its own, and the
                // first stands for the rest (its words are the same: new recipes, see the recipe book)
                return;
            }
            if (toast.getToken() != Toast.NO_TOKEN && toast.getToken().equals(held.getToken())) {
                HELD.set(i, toast); // a system toast of an id: the game would have put the newest words in the one shown
                return;
            }
        }
        HELD.add(toast);
    }

    /**
     * Each tick: once the book is closed and the world is in view again (not the settings opened from the book), and the
     * pictures of quests done in it are taken, the toasts held while it was open are shown.
     */
    static void tick(Minecraft minecraft) {
        if (HELD.isEmpty() || minecraft.gui.screen() != null || Photos.waiting()) {
            return;
        }
        releasing = true;
        try {
            for (Toast toast : HELD) {
                if (toast instanceof QuestToast done && !done.quests().isEmpty()) {
                    // what was claimed in the book since is no news
                    List<BookData.QuestEntry> news = done.quests().stream()
                            .filter(quest -> !(quest.hasRewards() && ClientQuests.status(quest) == QuestState.Status.CLAIMED)).toList();
                    if (!news.isEmpty()) {
                        minecraft.gui.toastManager().addToast(QuestToast.done(news));
                    }
                } else {
                    minecraft.gui.toastManager().addToast(toast);
                }
            }
        } finally {
            releasing = false;
            HELD.clear();
        }
    }

    static void clear() {
        HELD.clear();
    }
}
