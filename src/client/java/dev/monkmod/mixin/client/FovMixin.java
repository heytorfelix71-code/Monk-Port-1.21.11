package dev.monkmod.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.player.AbstractClientPlayer;

import dev.monkmod.client.BlinkCamera;

@Mixin(AbstractClientPlayer.class)
public abstract class FovMixin {
	/** The blink camera effect: the field of view stretches for an instant. */
	@Inject(method = "getFieldOfViewModifier", at = @At("RETURN"), cancellable = true, require = 0)
	private void monk$blinkFov(boolean firstPerson, float effectScale, CallbackInfoReturnable<Float> cir) {
		float factor = BlinkCamera.fovFactor();
		if (factor != 1.0F) {
			cir.setReturnValue(cir.getReturnValue() * factor);
		}
	}
}
