package dev.monkmod.client;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.model.geom.ModelPart;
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

	static void reset() {
		LOOKS.clear();
		STATE.clear();
		BLINKERS.clear();
		SEARCHED.clear();
	}

	public static void note(String what) {
		dev.monkmod.MonkMod.LOGGER.info("[meditation] eyes: {}", what);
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

	/** The parts of a face pack that blink ("l_blink1", "r_blink3"...): found once in a while by walking down from the head. */
	private static final java.util.Map<PlayerModel, java.util.List<ModelPart>> BLINKERS = new java.util.WeakHashMap<>();
	private static final java.util.Map<PlayerModel, Long> SEARCHED = new java.util.WeakHashMap<>();
	private static final java.util.Map<PlayerModel, java.util.List<ModelPart>> BALLS = new java.util.WeakHashMap<>();
	private static boolean noted;
	private static final java.util.List<ModelPart> BALL_SINK = new java.util.ArrayList<>();
	/** Part to {value kept before the eyes closed, value written}: a part the pack does not animate is put back exactly when the eyes open. */
	private static final java.util.Map<ModelPart, float[]> BALL_STATE = new java.util.WeakHashMap<>();

	private static void restoreBalls() {
		for (java.util.Map.Entry<ModelPart, float[]> e : BALL_STATE.entrySet()) {
			if (e.getKey().yScale == e.getValue()[1]) {
				e.getKey().yScale = e.getValue()[0];
			}
		}
		BALL_STATE.clear();
	}

	/** Entity id to {absolute head yaw, pitch, age when the head last moved, how much the head follows the camera (0..1), age of the last call}. */
	private static final java.util.Map<Integer, float[]> LOOKS = new HashMap<>();

	/**
	 * True when the player has not turned the head for a while (about a second): then the eyes close and the head goes back to looking down,
	 * concentrating; moving the head (the mouse) opens the eyes and the head follows the camera again. Also keeps the head blend up to date.
	 */
	static boolean calm(AvatarRenderState s) {
		float abs = s.bodyRot + s.yRot;
		float pitch = s.xRot;
		float age = s.ageInTicks;
		float[] l = LOOKS.get(s.id);
		if (l == null) {
			LOOKS.put(s.id, new float[] {abs, pitch, age - 100.0F, 0.0F, age}); // the meditation starts calm: eyes closed, head down
			return true;
		}
		if (age < l[4]) {
			l[2] = age - 100.0F; // the clock went back (a reload): calm again
		}
		if (Math.abs(net.minecraft.util.Mth.wrapDegrees(abs - l[0])) + Math.abs(pitch - l[1]) > 0.35F) {
			l[2] = age;
		}
		boolean calm = age - l[2] > 25.0F;
		l[3] += ((calm ? 0.0F : 1.0F) - l[3]) * Math.min(1.0F, Math.max(0.0F, age - l[4]) * 0.15F);
		l[0] = abs;
		l[1] = pitch;
		l[4] = age;
		return calm;
	}

	/** 0 = the head looks down in concentration, 1 = it follows the camera. */
	static float headBlend(int id) {
		float[] l = LOOKS.get(id);
		return l == null ? 0.0F : l[3];
	}
	private static boolean dumped;
	private static int debugLines;
	private static boolean lastCalm;
	private static float lastSet = -1.0F;

	/** A few lines in latest.log about the eyes (to see whether the game / the animation mod undoes what is written to the blink parts). */
	private static void debug(String what) {
		if (debugLines++ < 60) {
			note(what);
		}
	}

	/** The names and classes of the part tree (a few dozen lines, once, when no blink parts were found): to see where a face pack keeps its eyes. */
	private static void describe(ModelPart part, String name, int depth, int[] budget) {
		if (depth > 7 || budget[0]-- <= 0) {
			return;
		}
		note("tree " + "  ".repeat(depth) + name + " [" + part.getClass().getSimpleName() + "]");
		for (java.util.Map.Entry<String, ModelPart> child : ((dev.monkmod.mixin.client.ModelPartAccessor) (Object) part).monk$children().entrySet()) {
			describe(child.getValue(), child.getKey(), depth + 1, budget);
		}
	}

	private static void collect(ModelPart part, String name, int depth, java.util.List<ModelPart> out) {
		if (depth > 12) {
			return;
		}
		if (name != null && name.matches("^(EMF_)?[lr]_blink\\d*$")) {
			out.add(part);
		} else if (name != null && name.matches("^(EMF_)?[lr]_(eye_white|pupil|pupil_in|pupil_do|pupil_ou)\\d*$")) {
			BALL_SINK.add(part);
		}
		for (java.util.Map.Entry<String, ModelPart> child : ((dev.monkmod.mixin.client.ModelPartAccessor) (Object) part).monk$children().entrySet()) {
			collect(child.getValue(), child.getKey(), depth + 1, out);
		}
	}

	/**
	 * Closes the eyes: the blink parts of the face pack (Just Expressions, Fresh Animations eyes...) are scaled down (that is how the pack itself blinks:
	 * its blink value is their height) after the pack has animated them, and open again when the meditation ends. A face without those parts is left alone.
	 */
	public static void close(PlayerModel model, AvatarRenderState state) {
		boolean meditating = MeditationClient.mode(state.id) != 0;
		if (!meditating) {
			LOOKS.remove(state.id);
		}
		boolean enabled = meditating && dev.monkmod.config.MonkConfigManager.config().gameplay.meditationCloseEyes;
		boolean on = enabled && calm(state);
		if (enabled && on != lastCalm) {
			lastCalm = on;
			debug(on ? "still: the eyes should close" : "the camera moves: the eyes should open");
		}
		float p = progress(state.id, on, state.ageInTicks);
		if (state.isInvisible || (!enabled && p <= 0.01F)) {
			restoreBalls();
			return; // not meditating (and the eyes have finished opening): the pack blinks by itself
		}
		long now = System.currentTimeMillis();
		java.util.List<ModelPart> parts = BLINKERS.get(model);
		Long last = SEARCHED.get(model);
		if (parts == null || (parts.isEmpty() && (last == null || now - last > 2000L))) {
			parts = new java.util.ArrayList<>();
			BALL_SINK.clear();
			collect(model.root(), "root", 0, parts); // EMF replaces the model's root: its face parts hang from there, not from the vanilla head field
			if (parts.isEmpty()) {
				collect(model.head, "head", 0, parts);
			}
			if (parts.isEmpty() && !dumped) {
				dumped = true;
				int[] budget = {70};
				describe(model.root(), "root", 0, budget);
			}
			BLINKERS.put(model, parts);
			BALLS.put(model, new java.util.ArrayList<>(BALL_SINK));
			SEARCHED.put(model, now);
			if (!noted) {
				noted = true;
				note("blink parts of the face pack found: " + parts.size() + ", eyeball parts: " + BALL_SINK.size());
			}
		}
		float eased = p * p * (3.0F - 2.0F * p);
		lastSet = eased;
		java.util.List<ModelPart> balls = BALLS.get(model);
		if (balls != null) {
			if (eased > 0.01F) {
				for (ModelPart ball : balls) { // shut: the white and the pupil flatten to a line, whatever eye style the skin uses
					float[] st = BALL_STATE.get(ball);
					float base = st != null && ball.yScale == st[1] ? st[0] : ball.yScale; // the pack's own value of this frame (or the one kept for a part it does not animate)
					float value = base * (1.0F - 0.96F * eased);
					ball.yScale = value;
					BALL_STATE.put(ball, new float[] {base, value});
				}
			} else {
				restoreBalls();
			}
		}
		for (ModelPart part : parts) {
			// the height of the pack's blink parts IS its blink value (0 = open, 1 = shut). While meditating it is forced: still = shut (1), moving = open (0),
			// whatever the pack would have done (with the head down it keeps the eyes nearly shut by itself, so it cannot be left alone while moving)
			part.yScale = eased;
		}
	}
}
