package dev.monkmod.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;

import dev.monkmod.client.MeditationClient;

/**
 * The meditation pose is put on the player model at the very moment before it is drawn: right after the game (and every animation mod
 * that hooks setupAnim: Player Animation Library, Not Enough Animations, EMF...) has finished posing it. The earlier hook inside
 * PlayerModel.setupAnim never ran when one of those mods cancelled that method.
 */
@Mixin(value = ModelFeatureRenderer.class, priority = 10000)
public abstract class ModelFeatureRendererMixin {
	@Inject(method = "renderModel", at = @At("HEAD"), require = 0)
	private <S> void monk$seen(SubmitNodeStorage.ModelSubmit<S> submit, RenderType type, VertexConsumer consumer, OutlineBufferSource outline,
			MultiBufferSource.BufferSource buffers, CallbackInfo ci) {
		if (submit.state() instanceof AvatarRenderState) {
			MeditationClient.seen(submit.model(), submit.state(), "renderModel");
		}
	}

	@Inject(method = "renderModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.AFTER),
			require = 0)
	private <S> void monk$meditate(SubmitNodeStorage.ModelSubmit<S> submit, RenderType type, VertexConsumer consumer, OutlineBufferSource outline,
			MultiBufferSource.BufferSource buffers, CallbackInfo ci) {
		if (submit.model() instanceof PlayerModel model && submit.state() instanceof AvatarRenderState state) {
			int mode = MeditationClient.mode(state.id);
			MeditationClient.trace(state.id, mode);
			if (mode != 0 && !MeditationClient.emoteFor(state.id)) {
				MeditationClient.pose(model, mode, state.ageInTicks);
			}
		}
	}
}

