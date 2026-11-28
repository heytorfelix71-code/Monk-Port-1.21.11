package dev.monkmod.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import dev.monkmod.MonkMod;

/** Client to server: the blink goes to this exact point (what the screen shows under the crosshair, far terrain included). */
public record BlinkAimPayload(double x, double y, double z) implements CustomPacketPayload {
	public static final Type<BlinkAimPayload> TYPE = new Type<>(MonkMod.id("blink_aim"));
	public static final StreamCodec<RegistryFriendlyByteBuf, BlinkAimPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.DOUBLE, BlinkAimPayload::x, ByteBufCodecs.DOUBLE, BlinkAimPayload::y, ByteBufCodecs.DOUBLE, BlinkAimPayload::z,
			BlinkAimPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
