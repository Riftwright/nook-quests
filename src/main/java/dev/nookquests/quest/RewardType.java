package dev.nookquests.quest;

import com.mojang.serialization.MapCodec;

import net.minecraft.resources.Identifier;

/** A kind of reward: its name in a quest's JSON ({@code "type"}) and how it is read. */
public record RewardType<T extends Reward>(Identifier id, MapCodec<T> codec) {
}
