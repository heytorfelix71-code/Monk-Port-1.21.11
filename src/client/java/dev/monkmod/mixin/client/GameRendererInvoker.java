package dev.monkmod.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.Identifier;

/** Lets the blink camera effect switch the game's post-processing effect (the distortion) on and off. */
@Mixin(GameRenderer.class)
public interface GameRendererInvoker {
	@Invoker("setPostEffect")
	void monk$setPostEffect(Identifier id);
}
