package dev.monkmod.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.player.LocalPlayer;

import dev.monkmod.client.MeditationClient;

/**
 * Sitting in meditation needs Shift held, which makes the game (and EMF / Fresh Animations, which read isCrouching) think the player sneaks, so
 * their sneaking animation played over the meditation emote. While meditating the local player is "not crouching" for them.
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
	@Inject(method = "isCrouching", at = @At("HEAD"), cancellable = true, require = 0)
	private void monk$notCrouching(CallbackInfoReturnable<Boolean> cir) {
		if (MeditationClient.suppressCrouch(((LocalPlayer) (Object) this).getId())) {
			cir.setReturnValue(false);
		}
	}
}
