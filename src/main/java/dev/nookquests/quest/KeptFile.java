package dev.nookquests.quest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.locks.LockSupport;

import dev.nookquests.NookQuests;

/** How the book's edits and notes are written: files people work on by hand too, and the only copy of what they hold. */
public final class KeptFile {
    private KeptFile() {}

    private static final int TRIES = 10;

    /**
     * Writes {@code text} to {@code file} whole or not at all: beside it first, then in its place. What was there stands
     * until then. Windows refuses to replace a file another program has open, as one that scans what was just written
     * does for a moment: it is tried again for a fifth of a second, then written over as it lies.
     */
    public static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Path beside = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.writeString(beside, text, StandardCharsets.UTF_8);
            for (int tried = 1; !replace(beside, file); tried++) {
                if (tried == TRIES) {
                    Files.writeString(file, text, StandardCharsets.UTF_8);
                    break;
                }
                LockSupport.parkNanos(20_000_000L);
            }
        } finally {
            try {
                Files.deleteIfExists(beside);
            } catch (IOException e) {
                NookQuests.LOGGER.warn("{} is left over: {}", beside, e.toString()); // (held open too; what was asked is written)
            }
        }
    }

    /** Puts {@code beside} in the place of {@code file}; false where that is refused for now. */
    private static boolean replace(Path beside, Path file) throws IOException {
        try {
            Files.move(beside, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(beside, file, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (FileSystemException e) {
            return false;
        }
    }

    /** Sets a file that could not be read (a comma left out by hand) aside as {@code <name>.broken}, before another is written in its place. */
    public static void setAside(Path file) throws IOException {
        if (!Files.exists(file)) {
            return;
        }
        Path aside = file.resolveSibling(file.getFileName() + ".broken");
        for (int n = 2; Files.exists(aside); n++) {
            aside = file.resolveSibling(file.getFileName() + ".broken" + n);
        }
        Files.copy(file, aside);
        NookQuests.LOGGER.warn("{} could not be read whole: what it held is kept as {}", file, aside.getFileName());
    }
}
