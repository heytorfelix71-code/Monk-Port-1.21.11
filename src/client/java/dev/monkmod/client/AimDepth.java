package dev.monkmod.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;

import dev.monkmod.MonkMod;

/**
 * What the crosshair points at, as the SCREEN shows it: the depth of the pixel in the middle of the screen is read back from the
 * GPU (one pixel, asynchronously, never waiting for it) and turned into a point in the world. That includes everything drawn, such as
 * the far terrain of Voxy / Distant Horizons, a tree on top of a mountain or an island in the sky, none of which this client has as
 * real blocks (and the server has not generated yet). The formula that turns depth into distance is chosen by itself: it is checked
 * against real raycasts on blocks the client does have, and the feature switches itself off if nothing matches (a shader pack that
 * hides the depth, for example), so the blink then works as before.
 */
final class AimDepth {
	private static final float NEAR = 0.05F;
	/** Formulas for depth to distance: 0 GL, 1 GL reversed, 2 zero-to-one, 3 zero-to-one reversed, 4 reversed with infinite far. */
	private static final int MODES = 5;

	private static GpuBuffer buffer;
	private static boolean inFlight;
		private static volatile boolean ready;
	private static int issuedAt;
	private static boolean wanted;
	private static boolean broken;
	private static boolean loggedBroken;
	private static int fails;

	private static float lastDepth = Float.NaN;
	private static Vec3 point;
	private static int pointTick = -1000;
	private static int clock;

	private static int mode = -1;
	private static final double[] ERROR = new double[MODES];
	private static int samples;

	private AimDepth() {
	}

	/** While the blink key is held. */
	static void want(boolean on) {
		wanted = on && !broken;
	}

	/** The screen-depth aim switched itself off (shader pack or mod that hides the depth). */
	static boolean broken() {
		return broken;
	}

	static boolean usable() {
		return !broken && mode >= 0;
	}

	/** The point the screen shows under the crosshair (fresh), or null. */
	static Vec3 point() {
		return point != null && clock - pointTick <= 8 ? point : null;
	}

	/** After the world is drawn: copy the depth of the middle pixel into a small buffer (the GPU does it when it can). */
	static void onRender(WorldRenderContext context) {
		if (!wanted || inFlight || broken) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		try {
			RenderTarget target = mc.getMainRenderTarget();
			GpuTexture depth = target.getDepthTexture();
			if (depth == null || target.width <= 0) {
				return;
			}
			if (buffer == null) {
				buffer = RenderSystem.getDevice().createBuffer(() -> "monk aim depth", GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_MAP_READ, 4L);
			}
			CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
			ready = false;
						inFlight = true;
			issuedAt = clock;

			encoder.copyTextureToBuffer(depth, buffer, 0L, () -> ready = true, 0, target.width / 2, target.height / 2, 1, 1);
		} catch (Throwable t) {
			fail(t);
		}
	}

	/** Every client tick: read what arrived, work out the point and keep the formula honest. */
	static void tick(Minecraft mc) {
				clock++;
		if (inFlight && !ready && clock - issuedAt > 40) {
			fail(new IllegalStateException("the GPU never finished copying the depth"));
			return;
		}
		if (!inFlight || !ready) {
			return;
		}
		inFlight = false;
		ready = false;
		LocalPlayer player = mc.player;
		if (player == null || mc.level == null || buffer == null) {
			return;
		}
		try {
			CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
			try (GpuBuffer.MappedView view = encoder.mapBuffer(buffer, true, false)) {
				lastDepth = view.data().getFloat(0);
			}
		} catch (Throwable t) {
			fail(t);
			return;
		}
		if (!(lastDepth > 0F && lastDepth < 1F)) {
			point = null; // the sky (nothing drawn), or a depth that makes no sense
			return;
		}
		float far = mc.gameRenderer.getDepthFar();
		Vec3 eye = player.getEyePosition();
		Vec3 look = mc.gameRenderer.getMainCamera().isDetached() ? null : player.getViewVector(1.0F);
		if (look == null) {
			point = null;
			return;
		}
		// calibration: where the real blocks the client has give the true distance
				BlockHitResult hit = mode >= 0 ? null : mc.level.clip(new net.minecraft.world.level.ClipContext(eye, eye.add(look.scale(Math.min(64.0, far))),
				net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (hit != null && hit.getType() == HitResult.Type.BLOCK) {
			double truth = eye.distanceTo(hit.getLocation());
			if (truth > 3.0 && truth < 60.0) {
				for (int m = 0; m < MODES; m++) {
					double d = distance(m, lastDepth, far);
					double rel = Double.isFinite(d) ? Math.abs(d - truth) / truth : 10.0;
					ERROR[m] += Math.min(rel, 10.0);
				}
				samples++;
				if (samples >= 4) {
					int best = 0;
					for (int m = 1; m < MODES; m++) {
						if (ERROR[m] < ERROR[best]) {
							best = m;
						}
					}
					if (ERROR[best] / samples < 0.12) {
						mode = best;
						MonkMod.LOGGER.info("Blink aim by screen depth: formula {} fits (error {}%)", best, Math.round(ERROR[best] / samples * 100));
					} else {
						samples = 0;
						java.util.Arrays.fill(ERROR, 0);
						if (++fails > 6) {
							fail(new IllegalStateException("no depth formula matches the real blocks"));
						}
					}
				}
			}
		}
		if (mode < 0) {
			point = null;
			return;
		}
		double dist = distance(mode, lastDepth, far);
		if (!Double.isFinite(dist) || dist < 2.0 || dist > far * 0.98) {
			point = null; // at the very edge of what is drawn: not trusted
			return;
		}
		point = eye.add(look.scale(dist));
		pointTick = clock;
	}

	private static double distance(int m, float d, float far) {
		double n = NEAR;
		double f = far;
		switch (m) {
			case 0: { // OpenGL: depth 0 near, 1 far, clip z = 2d - 1
				double z = 2.0 * d - 1.0;
				return 2.0 * n * f / ((f + n) - z * (f - n));
			}
			case 1: { // reversed: depth 1 at near
				double z = 2.0 * (1.0 - d) - 1.0;
				return 2.0 * n * f / ((f + n) - z * (f - n));
			}
			case 2: // zero to one
				return n * f / (f - d * (f - n));
			case 3: { // zero to one, reversed
				double r = 1.0 - d;
				return n * f / (f - r * (f - n));
			}
			default: // reversed, infinite far
				return n / d;
		}
	}

	private static void fail(Throwable t) {
		broken = true;
		inFlight = false;
		wanted = false;
		if (!loggedBroken) {
			loggedBroken = true;
			MonkMod.LOGGER.warn("Blink aim by screen depth is off: {}", t.toString());
		}
	}

		static void reset() {
		if (buffer != null) {
			buffer.close();
			buffer = null;
		}
		point = null;
		inFlight = false;
		ready = false;
	}
}
