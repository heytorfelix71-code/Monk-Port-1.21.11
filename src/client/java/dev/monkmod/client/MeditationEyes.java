package dev.monkmod.client;

import java.util.HashMap;
import java.util.Map;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/**
 * The eyes close when a player goes into meditation and open again when it ends. Two eyelids (a patch of the player's own skin, taken from a cheek
 * pixel) slide down over each eye, with a dark lash line on their edge (a pixel of the hair), drawn on the head a little in front of the face, so it
 * works over the vanilla face and over animated faces of resource packs (Just Expressions...) alike.
 */
public final class MeditationEyes {
	/** Entity id to {age at which the eyes started to close, age at which they started to open (-1 = still closed)}. */
	private static final Map<Integer, float[]> STATE = new HashMap<>();
	private static final float TICKS = 7.0F;
	private static boolean loggedHook;
	private static boolean loggedDraw;
	private static boolean loggedEntered;

	/** The injection point itself was reached for a meditating player (what the render looked like). */
	public static void entered(Object model, boolean sprite, boolean outline, int id) {
		if (!loggedEntered && MeditationClient.mode(id) != 0) {
			loggedEntered = true;
			note("injection reached: model " + model.getClass().getName() + ", sprite " + sprite + ", outline " + outline);
		}
	}

	/** One line in latest.log the first time each stage is reached (to find where the eyelids get lost). */
	public static void note(String what) {
		dev.monkmod.MonkMod.LOGGER.info("[meditation] eyelids: {}", what);
	}

	private MeditationEyes() {
	}

	static void reset() {
		STATE.clear();
	}

	/** 0 = open, 1 = closed, for this player at this moment. */
	private static float progress(int id, boolean meditating, float age) {
		float[] s = STATE.get(id);
		if (meditating) {
			if (s == null || s[1] >= 0.0F) {
				float start = s != null ? Math.max(0.0F, age - (1.0F - Math.min(1.0F, (age - s[1]) / TICKS)) * TICKS) : age;
				s = new float[] {start, -1.0F};
				STATE.put(id, s);
			}
			return Math.min(1.0F, Math.max(0.0F, (age - s[0]) / TICKS));
		}
		if (s == null) {
			return 0.0F;
		}
		if (s[1] < 0.0F) {
			s[1] = age;
		}
		float open = (age - s[1]) / TICKS;
		if (open >= 1.0F || age < s[1]) {
			STATE.remove(id);
			return 0.0F;
		}
		return 1.0F - open;
	}

	/** Draws the eyelids of this player, if they are (still) closing or closed. Called right after the model was drawn, with the same vertex consumer. */
	public static void draw(PlayerModel model, AvatarRenderState state, PoseStack.Pose base, VertexConsumer vc, int light, int overlay, int color) {
		boolean on = MeditationClient.mode(state.id) != 0 && dev.monkmod.config.MonkConfigManager.config().gameplay.meditationCloseEyes;
		if (!loggedHook && MeditationClient.mode(state.id) != 0) {
			loggedHook = true;
			note("hook reached for a meditating player (setting on: " + on + ", invisible: " + state.isInvisible + ")");
		}
		float p = progress(state.id, on, state.ageInTicks);
		if (p <= 0.02F || state.isInvisible) {
			return;
		}
		if (!loggedDraw) {
			loggedDraw = true;
			note("drawing (progress " + p + ")");
		}
		PoseStack ps = new PoseStack();
		ps.last().set(base);
		model.root().translateAndRotate(ps);
		model.head.translateAndRotate(ps);
		PoseStack.Pose pose = ps.last();
		float eased = p * p * (3.0F - 2.0F * p);
		float top = -4.9F; // the head spans y -8 (top) to 0 (chin); the eyes of a skin are in rows 4 and 5
		float bottom = top + 3.0F * eased;
		float z = -5.3F; // a little in front of the face (and of the 3D eyes of face packs)
		for (int side = -1; side <= 1; side += 2) {
			float x0 = side * 0.2F;
			float x1 = side * 3.9F;
			quad(vc, pose, x0, x1, top, bottom, z, 10.5F, 14.5F, light, overlay, color); // the skin
			if (p > 0.3F) { // the lash line on the lower edge
				quad(vc, pose, x0, x1, bottom - 0.4F, bottom, z - 0.02F, 12.5F, 3.5F, light, overlay, color);
			}
		}
	}

	/** A flat rectangle on the front of the face showing one pixel of the skin (px, py in the 64x64 skin); both sides, so culling does not matter. */
	private static void quad(VertexConsumer vc, PoseStack.Pose pose, float x0, float x1, float y0, float y1, float z, float px, float py, int light, int overlay, int color) {
		float u = px / 64.0F;
		float v = py / 64.0F;
		for (int back = 0; back < 2; back++) {
			float nz = back == 0 ? -1.0F : 1.0F;
			float[][] c = back == 0 ? new float[][] {{x0, y1}, {x1, y1}, {x1, y0}, {x0, y0}} : new float[][] {{x0, y0}, {x1, y0}, {x1, y1}, {x0, y1}};
			for (float[] p : c) {
				vc.addVertex(pose.pose(), p[0] / 16.0F, p[1] / 16.0F, z / 16.0F).setColor(color).setUv(u, v).setOverlay(overlay).setLight(light)
						.setNormal(pose, 0.0F, 0.0F, nz);
			}
		}
	}
}
