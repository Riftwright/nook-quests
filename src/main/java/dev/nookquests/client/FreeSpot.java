package dev.nookquests.client;

import java.util.List;

/** Where a new quest goes on a chapter's map: where it is looked at, or beside that where something stands there already. */
public final class FreeSpot {
    private static final int REACH = 12;

    private FreeSpot() {}

    /** What stands on the map: its place and how many cells it is across. */
    public record Taken(float x, float y, float across) {
        boolean meets(float x, float y) {
            float room = Math.max(1.0F, (1.0F + this.across) / 2.0F);
            return Math.abs(this.x - x) < room && Math.abs(this.y - y) < room;
        }
    }

    /** The nearest place to ({@code x}, {@code y}) in half cells that nothing of {@code taken} covers; itself where all near it are covered. */
    public static float[] near(float x, float y, List<Taken> taken) {
        float cx = Math.round(x * 2) / 2.0F;
        float cy = Math.round(y * 2) / 2.0F;
        float[] best = {cx, cy};
        float nearest = Float.MAX_VALUE;
        for (int dy = -REACH; dy <= REACH; dy++) {
            for (int dx = -REACH; dx <= REACH; dx++) {
                float px = cx + dx / 2.0F;
                float py = cy + dy / 2.0F;
                float far = dx * dx + dy * dy;
                if (far < nearest && taken.stream().noneMatch(one -> one.meets(px, py))) {
                    nearest = far;
                    best = new float[] {px, py};
                }
            }
        }
        return best;
    }
}
