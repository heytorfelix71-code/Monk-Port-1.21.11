package dev.monkmod.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import dev.monkmod.MonkMod;

/** Server → clients: a player sits in meditation (1) or floats in meditation (2); 0 = back to normal. */
public record MeditationPayload(int entity, int mode) implements CustomPacketPayload {
	public static final Type<MeditationPayload> TYPE = new Type<>(MonkMod.id("meditation"));
	public static final StreamCodec<RegistryFriendlyByteBuf, MeditationPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, MeditationPayload::entity, ByteBufCodecs.VAR_INT, MeditationPayload::mode, MeditationPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
