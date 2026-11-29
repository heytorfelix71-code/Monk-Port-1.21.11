package dev.monkmod.client;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;

import dev.monkmod.network.MeditationPayload;

/** Who is meditating (told by the server) and the pose they take: cross-legged on the ground, hands on the knees. */
public final class MeditationClient {
	/** Entity id to {mode, tick it expires}: the server refreshes the pose every two seconds. */
	private static final Map<Integer, long[]> POSES = new HashMap<>();

	private MeditationClient() {
	}

	static void receive(MeditationPayload payload) {
		Minecraft mc = Minecraft.getInstance();
		dev.monkmod.MonkMod.LOGGER.info("[meditation] received mode {} for entity {}", payload.mode(), payload.entity());
		if (payload.mode() == 0 || mc.level == null) {
			POSES.remove(payload.entity());
			return;
		}
		POSES.put(payload.entity(), new long[] {payload.mode(), mc.level.getGameTime() + 100});
	}

	static void reset() {
		POSES.clear();
	}

	private static boolean diagnosed;
	private static final java.util.Set<String> SEEN = new java.util.HashSet<>();

	/** Once: which of this mod's hooks the game really merged into its classes (a hook that was skipped is never run, and says nothing). */
	private static void diagnose() {
		if (diagnosed) {
			return;
		}
		diagnosed = true;
		for (Class<?> c : new Class<?>[] {net.minecraft.client.renderer.feature.ModelFeatureRenderer.class, PlayerModel.class,
				net.minecraft.client.renderer.entity.LivingEntityRenderer.class}) {
			StringBuilder sb = new StringBuilder();
			for (java.lang.reflect.Method m : c.getDeclaredMethods()) {
				if (m.getName().contains("monk$")) {
					sb.append(m.getName()).append(" ");
				}
			}
			dev.monkmod.MonkMod.LOGGER.info("[meditation] hooks merged into {}: {}", c.getSimpleName(), sb.length() == 0 ? "NONE" : sb.toString().trim());
		}
	}

	/** Called at the start of every model draw: logs (once each) the model and render-state classes that really reach the renderer. */
	public static void seen(Object model, Object state, String where) {
		if (SEEN.size() < 40 && SEEN.add(where + model.getClass().getName() + "/" + state.getClass().getName())) {
			dev.monkmod.MonkMod.LOGGER.info("[meditation] {}: model {} state {}", where, model.getClass().getName(), state.getClass().getName());
		}
	}

	private static boolean loggedApplied;
	private static boolean loggedMismatch;

	/** Log lines in latest.log that show where the pose gets lost: it was applied, or the model asked for another entity id. */
	public static void trace(int stateId, int mode) {
		if (mode != 0 && !loggedApplied) {
			loggedApplied = true;
			dev.monkmod.MonkMod.LOGGER.info("[meditation] pose applied to a model (render state id {}, mode {})", stateId, mode);
		} else if (mode == 0 && !POSES.isEmpty() && !loggedMismatch) {
			loggedMismatch = true;
			dev.monkmod.MonkMod.LOGGER.info("[meditation] a model with render state id {} was drawn while the poses are for {}", stateId, POSES.keySet());
		}
	}

	/** 0 = not meditating, 1 = sitting, 2 = floating. */
	public static int mode(int entityId) {
		long[] pose = POSES.get(entityId);
		if (pose == null) {
			return 0;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.level.getGameTime() > pose[1]) {
			POSES.remove(entityId);
			return 0;
		}
		return (int) pose[0];
	}

	/**
	 * Cross-legged (the thighs flat, the feet crossing in front), back straight, the forearms resting on the knees. The whole body is
	 * lowered about 11 pixels so the legs lie on the ground; floating, it breathes up and down a little.
	 */
	public static void pose(PlayerModel m, int mode, float age) {
		if (broken || dev.monkmod.config.MonkConfigManager.config().gameplay.meditationAnimation != dev.monkmod.config.MonkConfig.AnimationMode.OWN) {
			return;
		}
		try {
			apply(m, mode, age);
		} catch (RuntimeException e) {
			// an animation mod that replaced the model parts in a way this does not expect: leave the pose to it (once, no crash)
			broken = true;
			dev.monkmod.MonkMod.LOGGER.warn("The meditation pose is switched off: the player model is not the usual one ({})", e.toString());
		}
	}

	private static boolean broken;

	private static void flat(net.minecraft.client.model.geom.ModelPart part, float x, float z) {
		part.x = x;
		part.z = z;
		part.xScale = 1.0F;
		part.yScale = 1.0F;
		part.zScale = 1.0F;
	}

	private static void apply(PlayerModel m, int mode, float age) {
		// first undo what other animation mods may have done to these parts (offsets and scales), so the pose is the same with or without them
		flat(m.head, 0.0F, 0.0F);
		flat(m.body, 0.0F, 0.0F);
		flat(m.rightArm, -5.0F, 0.0F);
		flat(m.leftArm, 5.0F, 0.0F);
		flat(m.rightLeg, -1.9F, 0.0F);
		flat(m.leftLeg, 1.9F, 0.0F);
		m.head.xRot = Math.max(-0.4F, Math.min(0.4F, m.head.xRot)); // the head still looks around (a little)
		float lower = 11.0F + (mode == 2 ? (float) Math.sin(age * 0.07F) * 0.6F : 0.0F);
		m.body.y = lower;
		m.body.xRot = 0.0F;
		m.body.yRot = 0.0F;
		m.body.zRot = 0.0F;
		m.head.y = lower;
		m.rightArm.y = 2.0F + lower;
		m.leftArm.y = 2.0F + lower;
		m.rightLeg.y = 12.0F + lower;
		m.leftLeg.y = 12.0F + lower;
		m.rightLeg.xRot = -1.45F;
		m.leftLeg.xRot = -1.45F;
		m.rightLeg.yRot = -0.45F;
		m.leftLeg.yRot = 0.45F;
		m.rightLeg.zRot = 0.0F;
		m.leftLeg.zRot = 0.0F;
		m.rightArm.xRot = -0.95F;
		m.leftArm.xRot = -0.95F;
		m.rightArm.yRot = 0.0F;
		m.leftArm.yRot = 0.0F;
		m.rightArm.zRot = 0.05F;
		m.leftArm.zRot = -0.05F;
	}
}

