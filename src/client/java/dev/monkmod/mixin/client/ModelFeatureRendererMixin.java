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
	@Inject(method = "renderModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.AFTER),
			require = 0)
	private <S> void monk$meditate(SubmitNodeStorage.ModelSubmit<S> submit, RenderType type, VertexConsumer consumer, OutlineBufferSource outline,
			MultiBufferSource.BufferSource buffers, CallbackInfo ci) {
		if (submit.model() instanceof PlayerModel model && submit.state() instanceof AvatarRenderState state) {
			int mode = MeditationClient.mode(state.id);
			if (mode != 0 && !MeditationClient.emoteFor(state.id)) {
				MeditationClient.pose(model, mode, state.ageInTicks);
			}
		}
	}

	/** The eyelids of a meditating player: drawn right after the model, with the very same vertex consumer (so nothing else has to be fetched). */
	@Inject(method = "renderModel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V",
			shift = At.Shift.AFTER, ordinal = 0), require = 0)
	private <S> void monk$eyes(SubmitNodeStorage.ModelSubmit<S> submit, RenderType type, VertexConsumer consumer, OutlineBufferSource outline,
			MultiBufferSource.BufferSource buffers, CallbackInfo ci) {
		if (submit.state() instanceof AvatarRenderState s0) {
			dev.monkmod.client.MeditationEyes.entered(submit.model(), submit.sprite() != null, type.isOutline(), s0.id);
		}
		if (submit.model() instanceof PlayerModel model && submit.state() instanceof AvatarRenderState state && submit.sprite() == null && !type.isOutline()) {
			try {
				dev.monkmod.client.MeditationEyes.draw(model, state, submit.pose(), consumer, submit.lightCoords(), submit.overlayCoords(), submit.tintedColor());
			} catch (RuntimeException e) {
				// something in the model is not what this expects (a replaced model): no eyelids, no crash
				dev.monkmod.client.MeditationEyes.note("failed: " + e);
			}
		}
	}
}
