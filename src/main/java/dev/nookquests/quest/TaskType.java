package dev.nookquests.quest;

import com.mojang.serialization.MapCodec;

import net.minecraft.resources.Identifier;

/** A kind of task: its name in a quest's JSON ({@code "type"}) and how it is read. */
public record TaskType<T extends Task>(Identifier id, MapCodec<T> codec) {
}
