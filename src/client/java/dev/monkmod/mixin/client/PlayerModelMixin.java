package dev.monkmod.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

import dev.monkmod.client.MeditationClient;

@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {
	/** A meditating player (told by the server) is posed after the game has posed the model: cross-legged, hands on the knees. */
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"), require = 0)
	private void monk$meditate(AvatarRenderState state, CallbackInfo ci) {
		int mode = MeditationClient.mode(state.id);
		if (mode != 0) {
			MeditationClient.pose((PlayerModel) (Object) this, mode, state.ageInTicks);
		}
	}
}
