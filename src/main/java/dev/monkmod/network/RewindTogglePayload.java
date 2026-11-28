package dev.monkmod.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import dev.monkmod.MonkMod;

/** Client to server: Shift + the time stop key, with time stopped: start, pause or continue the rewind. */
public record RewindTogglePayload() implements CustomPacketPayload {
	public static final RewindTogglePayload INSTANCE = new RewindTogglePayload();
	public static final Type<RewindTogglePayload> TYPE = new Type<>(MonkMod.id("rewind_toggle"));
	public static final StreamCodec<RegistryFriendlyByteBuf, RewindTogglePayload> CODEC = StreamCodec.unit(INSTANCE);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
