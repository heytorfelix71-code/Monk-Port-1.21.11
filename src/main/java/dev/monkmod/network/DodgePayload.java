package dev.monkmod.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import dev.monkmod.MonkMod;

/** Server -> client: that player dodged a projectile in place (the lean to one side is played). */
public record DodgePayload(int entityId, boolean right) implements CustomPacketPayload {
	public static final Type<DodgePayload> TYPE = new Type<>(MonkMod.id("dodge"));
	public static final StreamCodec<RegistryFriendlyByteBuf, DodgePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, DodgePayload::entityId, ByteBufCodecs.BOOL, DodgePayload::right, DodgePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
