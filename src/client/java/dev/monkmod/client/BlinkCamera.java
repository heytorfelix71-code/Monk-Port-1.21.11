package dev.monkmod.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;

import dev.monkmod.config.MonkConfigManager;

/**
 * A camera effect when you blink, only for show, in about a second (set in the settings): the view is pulled (a short zoom IN, then the field of
 * view stretches and eases back, dragging the edges of the picture outwards), a light violet veil washes over the screen and dark violet
 * corners flash and fade (the thin streaks along the edges are gone).
 */
public final class BlinkCamera {
	/** How long the whole effect lasts (the settings: 1 second by default; it was half a second). */
	private static long durationMs() {
		return Math.max(100L, (long) (MonkConfigManager.config().blink.cameraEffectSeconds * 1000.0F));
	}
	private static long startedAt;
	private static int intensity;

	private BlinkCamera() {
	}

	private static final int STEPS = 12;
	private static int currentStep = -1;
	private static boolean broken;

	/** The distortion: the game's post-processing effect for this frame (one of 12 strengths of our own effect), cleared when it is over. */
	private static void distortion(float strength) {
		net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
		if (broken || mc.gameRenderer == null) {
			return;
		}
		net.minecraft.resources.Identifier now = mc.gameRenderer.currentPostEffect();
		boolean ours = now != null && "monk".equals(now.getNamespace()) && now.getPath().startsWith("blink_warp_");
		if (now != null && !ours) {
			return; // another effect (spectating a creeper...) is on: leave it alone
		}
		boolean on = MonkConfigManager.config().blink.cameraDistortion && strength > 0.02F;
		try {
			if (!on) {
				if (ours) {
					mc.gameRenderer.clearPostEffect();
				}
				currentStep = -1;
				return;
			}
			int step = Math.max(0, Math.min(STEPS - 1, Math.round(strength * (STEPS - 1))));
			if (step != currentStep || !ours) {
				currentStep = step;
				((dev.monkmod.mixin.client.GameRendererInvoker) mc.gameRenderer).monk$setPostEffect(dev.monkmod.MonkMod.id("blink_warp_" + step));
			}
		} catch (RuntimeException e) {
			broken = true; // anything odd (a shader pack that does not allow it...): no distortion, no crash
			dev.monkmod.MonkMod.LOGGER.warn("The blink distortion is switched off: {}", e.toString());
		}
	}

	/** Called every frame: keeps the distortion in step with the effect (also while the HUD is hidden it ends properly). */
	public static void frame() {
		float p = progress();
		distortion(p < 0.0F || !MonkConfigManager.config().blink.cameraEffect ? 0.0F
				: Math.min(1.0F, intensity / 10.0F * 1.2F) * (float) Math.pow(1.0F - p, 1.5)); // it hits at once and eases out
	}

	public static void start(int amount) {
		intensity = Math.max(1, Math.min(10, amount));
		startedAt = System.nanoTime() / 1_000_000L;
	}

	/** 0 right after the blink to 1 when it is over; -1 when there is no effect. */
	private static float progress() {
		if (intensity <= 0) {
			return -1.0F;
		}
		float p = (System.nanoTime() / 1_000_000L - startedAt) / (float) durationMs();
		return p < 0.0F || p >= 1.0F ? -1.0F : p;
	}

	private static float clamp01(float x) {
		return Math.max(0.0F, Math.min(1.0F, x));
	}

	/** 1 right after the blink, 0 when it is over (it eases out fast). */
	private static float fade(float p) {
		float f = 1.0F - p;
		return f * f;
	}

	/** Multiplier of the field of view (1 = unchanged): a short zoom in, then a stretch that settles. */
	public static float fovFactor() {
		if (!MonkConfigManager.config().blink.cameraEffect) {
			return 1.0F;
		}
		float p = progress();
		if (p < 0.0F) {
			return 1.0F;
		}
		float in = (float) Math.sin(clamp01(p / 0.22F) * Math.PI / 2.0) * clamp01(1.0F - (p - 0.22F) / 0.18F); // the zoom in: 0 -> 1 -> 0
		float rest = p < 0.2F ? 0.0F : (float) Math.pow(1.0F - (p - 0.2F) / 0.8F, 2.0) * Math.min(1.0F, (p - 0.2F) / 0.1F); // then the stretch
		return 1.0F - 0.035F * intensity * in + 0.05F * intensity * rest;
	}

	/** The veil, the streaks and the dark corners, drawn over the picture. */
	public static void render(GuiGraphics g, DeltaTracker delta) {
		frame();
		if (!MonkConfigManager.config().blink.cameraEffect) {
			return;
		}
		float p = progress();
		if (p < 0.0F) {
			return;
		}
		float s = fade(p);
		int w = g.guiWidth();
		int h = g.guiHeight();

		// a light violet veil, strongest in the first moments (it softens the picture a little)
		int veil = (int) (255.0F * Math.min(0.28F, 0.025F * intensity) * fade(Math.min(1.0F, p * 1.6F)));
		if (veil > 0) {
			g.fill(0, 0, w, h, (veil << 24) | 0xC8B4FF);
		}

		// the dark corners: frames of growing size drawn on top of the picture, fading out with the effect
		int steps = 18;
		float reach = 0.16F + 0.015F * intensity; // how deep the corners go, as a fraction of the screen
		for (int i = 0; i < steps; i++) {
			float t = i / (float) steps;
			int alpha = (int) (Math.min(1.0F, s) * (0.07F + 0.012F * intensity) * 255.0F * (1.0F - t) * (1.0F - t));
			if (alpha <= 0) {
				continue;
			}
			int color = (alpha << 24) | 0x2A0A55;
			int dx = (int) (w * reach * t);
			int dy = (int) (h * reach * t);
			int dx2 = (int) (w * reach / steps) + 1;
			int dy2 = (int) (h * reach / steps) + 1;
			g.fill(dx, dy, w - dx, dy + dy2, color); // top
			g.fill(dx, h - dy - dy2, w - dx, h - dy, color); // bottom
			g.fill(dx, dy + dy2, dx + dx2, h - dy - dy2, color); // left
			g.fill(w - dx - dx2, dy + dy2, w - dx, h - dy - dy2, color); // right
		}
	}
}
