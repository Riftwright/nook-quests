package dev.nookquests.quest;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.util.StringRepresentable;

/**
 * How a quest stands on its map, as its file says, every field optional: {@code optional} (a side quest, drawn quieter
 * and left out of the count), {@code hidden} (not shown until it opens), {@code shape} and {@code size} (how many
 * places across its frame is). No meaning is tied to a shape: a pack says what its own mean.
 */
public record Mark(boolean optional, boolean hidden, Shape shape, float size) {
    public static final float LARGEST = 3.0F;
    public static final Mark PLAIN = new Mark(false, false, Shape.SQUARE, 1.0F);

    /** Read into the quest's own file, beside its other fields. */
    public static final MapCodec<Mark> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.BOOL.optionalFieldOf("optional", false).forGetter(Mark::optional),
            Codec.BOOL.optionalFieldOf("hidden", false).forGetter(Mark::hidden),
            Shape.CODEC.optionalFieldOf("shape", Shape.SQUARE).forGetter(Mark::shape),
            Codec.floatRange(1.0F, LARGEST).optionalFieldOf("size", 1.0F).forGetter(Mark::size)
    ).apply(i, Mark::new));

    public enum Shape implements StringRepresentable {
        SQUARE("square"),
        ROUND("round"),
        DIAMOND("diamond"),
        HEXAGON("hexagon"),
        GEAR("gear");

        public static final Codec<Shape> CODEC = StringRepresentable.fromEnum(Shape::values);

        private final String name;

        Shape(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }
    }
}
