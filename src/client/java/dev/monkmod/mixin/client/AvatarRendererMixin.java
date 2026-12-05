package dev.monkmod.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;

import dev.monkmod.client.MeditationClient;

/**
 * Meditation, the way animation packs and mods (Fresh Animations / EMF, Emotecraft, Player Animation Library...) cannot undo: the render state says
 * "sitting" (the game's riding pose, which those packs animate too) and the whole body is moved down, since the rider is normally lifted by a seat.
 * MeditationClient then puts the cross-legged pose over it when nothing replaces the model.
 */
@Mixin(value = AvatarRenderer.class, priority = 10000)
public abstract class AvatarRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V", at = @At("TAIL"),
			require = 0)
	private void monk$sit(Avatar entity, AvatarRenderState state, float partial, CallbackInfo ci) {
		if (MeditationClient.sits(entity.getId())) {
			state.isPassenger = true;
			state.isCrouching = false;
		} else if (MeditationClient.wantsPose(entity.getId())) {
			state.isCrouching = false; // easing into the pose: no sneaking pose under it
		} else if (MeditationClient.suppressCrouch(entity.getId())) {
			state.isCrouching = false; // an emote plays: the sneaking pose must not be added over it
		}
	}

	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("TAIL"),
			require = 0)
	private void monk$lower(AvatarRenderState state, PoseStack poseStack, float bodyRot, float scale, CallbackInfo ci) {
		double drop = MeditationClient.smoothDrop(state.id, state.ageInTicks); // eased: down when the meditation starts, up when it ends
		if (drop != 0.0) {
			poseStack.translate(0.0, -drop, 0.0);
		}
		float dodge = dev.monkmod.client.DodgeClient.amount(state.id, state.ageInTicks);
		if (dodge > 0F) {
			// dodging a projectile in place: the body slides a little to one side (still on the same block) and leans that way
			float side = dev.monkmod.client.DodgeClient.side(state.id);
			poseStack.translate(side * 0.32 * dodge, 0.0, 0.0);
			poseStack.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-side * 9F * dodge));
		}
	}
}
