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
			emote(payload.entity(), 0);
			return;
		}
		POSES.put(payload.entity(), new long[] {payload.mode(), mc.level.getGameTime() + 100, Float.floatToIntBits(payload.lift())});
		emote(payload.entity(), payload.mode());
	}

	/** Every client tick: ends the "getting up" emote once it has played (and gives Emotecraft's pose check back). */
	static void tick() {
		if (emoteMode != RISING) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level != null && mc.level.getGameTime() < riseEnd) {
			return;
		}
		try {
			Class.forName("io.github.kosmx.emotes.api.events.client.ClientEmoteAPI").getMethod("stopEmote").invoke(null);
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			// nothing was playing any more
		}
		emoteMode = 0;
		checkPose(true);
	}

	/** The player was teleported while meditating: Emotecraft may have stopped the emote (it sees a jump), so the next announcement plays it again. */
	static void restartEmote() {
		if (emoteMode != 0) {
			emoteMode = 0;
		}
	}

	static void reset() {
		POSES.clear();
		DROP.clear();
		MeditationEyes.reset();
		emoteMode = 0;
		restoreCheckPose();
	}

	/** Emotecraft's own "check pose" setting as it was before this mod switched it off for the meditation (null = not switched). */
	private static Boolean savedCheckPose;

	/**
	 * Emotecraft stops an emote the moment the player enters an "invalid pose" (crouching) when its "check pose" setting is on: that is why the
	 * meditation emote vanished while Shift was held to sit. While this mod's meditation emote plays, that check is switched off, and the
	 * setting is put back when the meditation ends (or the game ends).
	 */
	private static void checkPose(boolean wanted) {
		try {
			Object config = Class.forName("io.github.kosmx.emotes.PlatformTools").getMethod("getConfig").invoke(null);
			Object entry = config.getClass().getField("checkPose").get(config);
			java.lang.reflect.Field value = entry.getClass().getDeclaredField("value");
			value.setAccessible(true);
			if (!wanted && savedCheckPose == null) {
				savedCheckPose = (Boolean) value.get(entry);
				value.set(entry, Boolean.FALSE);
				Runtime.getRuntime().addShutdownHook(new Thread(() -> restoreCheckPose()));
			} else if (wanted && savedCheckPose != null) {
				value.set(entry, savedCheckPose);
				savedCheckPose = null;
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			dev.monkmod.MonkMod.LOGGER.warn("[meditation] could not change Emotecraft's check-pose setting: {}", e.toString());
		}
	}

	private static void restoreCheckPose() {
		if (savedCheckPose != null) {
			checkPose(true);
		}
	}

	/** 0 = no Emotecraft emote started by this mod for the local player, else the meditation mode it was started for. */
	private static int emoteMode;
	private static boolean emoteBroken;
	/** emoteMode while the "getting up" emote plays (the meditation was cancelled), and the game tick where it ends. */
	private static final int RISING = 3;
	private static long riseEnd;
	/** The emote playing is one of the Monk's own (it already sits on the ground / floats by itself): only a small adjustment is made. */
	private static boolean emoteOwn;

	/** The local player's meditation is shown by an Emotecraft emote (so this mod's own pose and lowering stay out of the way). */
	public static boolean emoteFor(int entityId) {
		Minecraft mc = Minecraft.getInstance();
		return emoteMode != 0 && mc.player != null && mc.player.getId() == entityId;
	}

	/**
	 * Plays (and stops) the Emotecraft emote named in the settings for the local player's meditation. Emotecraft is reached by reflection so it
	 * stays optional; whatever goes wrong (no Emotecraft, no emote with that name) leaves this mod's own pose in charge.
	 */
	private static void emote(int entityId, int mode) {
		Minecraft mc = Minecraft.getInstance();
		if (emoteBroken || mc.player == null || mc.player.getId() != entityId) {
			return;
		}
		if (mode == emoteMode || (mode == 0 && emoteMode == RISING)) {
			return;
		}
		try {
			Class<?> api = Class.forName("io.github.kosmx.emotes.api.events.client.ClientEmoteAPI");
			if (mode == 0 && emoteOwn && (emoteMode == 1 || emoteMode == 2) && mc.level != null) {
				// cancelled: the monk gets up (a short animation; the body comes back up with it) instead of snapping to standing
				Object rise = MonkEmotes.animation(RISING);
				if (rise != null && Boolean.TRUE.equals(api.getMethod("playEmote", rise.getClass()).invoke(null, rise))) {
					emoteMode = RISING;
					riseEnd = mc.level.getGameTime() + 18;
					return;
				}
			}
			if (emoteMode != 0) {
				api.getMethod("stopEmote").invoke(null);
				emoteMode = 0;
				checkPose(true);
			}
			if (mode == 0) {
				return;
			}
			dev.monkmod.config.MonkConfig.Gameplay g = dev.monkmod.config.MonkConfigManager.config().gameplay;
			String wanted = (mode == 2 ? g.meditationEmoteFloat : g.meditationEmoteSit);
			if (wanted == null || wanted.isBlank()
					|| g.meditationAnimation != dev.monkmod.config.MonkConfig.AnimationMode.OWN) {
				return;
			}
			wanted = wanted.trim().toLowerCase(java.util.Locale.ROOT);
			// the Monk's own emotes first; the older choices of the settings ("Meditation"...) only if the own ones are not loaded yet (the game has to
			// start once after they are written)
			String[] tries = wanted.startsWith("monk meditation") ? new String[] {wanted, mode == 2 ? "meditation" : "meditation (sit)", "meditation"}
					: new String[] {wanted};
			Object best = wanted.startsWith("monk meditation") ? MonkEmotes.animation(mode) : null; // the Monk's own animation, read straight into Emotecraft
			String used = wanted;
			java.util.Collection<?> all = (java.util.Collection<?>) api.getMethod("clientEmoteList").invoke(null);
			for (String candidate : best != null ? new String[0] : tries) {
				for (Object anim : all) {
					String name = String.valueOf(anim.getClass().getMethod("getNameOrId").invoke(anim)).toLowerCase(java.util.Locale.ROOT);
					if (name.equals(candidate)) {
						best = anim;
						used = candidate;
						break;
					}
				}
				if (best != null) {
					break;
				}
			}
			if (best == null) {
				dev.monkmod.MonkMod.LOGGER.info("[meditation] no Emotecraft emote called \"{}\" (the pose of this mod is used)", wanted);
				return;
			}
			wanted = used;
			emoteOwn = used.startsWith("monk meditation");
			checkPose(false);
			Object played = api.getMethod("playEmote", best.getClass()).invoke(null, best);
			if (Boolean.TRUE.equals(played)) {
				emoteMode = mode;
				dev.monkmod.MonkMod.LOGGER.info("[meditation] playing the Emotecraft emote \"{}\"", wanted);
			} else {
				checkPose(true);
			}
		} catch (ClassNotFoundException e) {
			emoteBroken = true; // no Emotecraft
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			emoteBroken = true;
			dev.monkmod.MonkMod.LOGGER.warn("[meditation] the Emotecraft emote could not be played: {}", e.toString());
		}
	}

	/** The sitting posture (the vanilla riding pose + the body lowered) is on for this player: meditating and not switched off in the settings. */
	public static boolean sits(int entityId) {
		return wantsPose(entityId) && blend(entityId) >= 0.98F;
	}

	/** The own pose is wanted for this player (meditating, no Emotecraft emote, not switched off in the settings). */
	public static boolean wantsPose(int entityId) {
		return dev.monkmod.config.MonkConfigManager.config().gameplay.meditationAnimation == dev.monkmod.config.MonkConfig.AnimationMode.OWN && mode(entityId) != 0
				&& !emoteFor(entityId);
	}

	/** 0..1: how far into the meditation pose this player is (the way down and up are eased; the body drop is the clock). */
	public static float blend(int entityId) {
		float[] s = DROP.get(entityId);
		return s == null || s[3] < 0.05F ? 0.0F : net.minecraft.util.Mth.clamp(s[0] / s[3], 0.0F, 1.0F);
	}

	/** The meditation mode (1 sit, 2 float) whose pose is on the model now: while meditating, and while getting up after it (without Emotecraft). */
	public static int poseMode(int entityId) {
		if (emoteFor(entityId) || dev.monkmod.config.MonkConfigManager.config().gameplay.meditationAnimation != dev.monkmod.config.MonkConfig.AnimationMode.OWN) {
			return 0;
		}
		int m = mode(entityId);
		if (m != 0) {
			return m;
		}
		float[] s = DROP.get(entityId);
		return s != null && blend(entityId) > 0.02F ? (int) s[4] : 0;
	}

	/**
	 * A meditating player does not look "crouching" to the animation mods: Shift is held to sit, and EMF (Fresh Animations) plays its sneaking
	 * animation over the emote while the game says the player crouches (it reads Entity.isCrouching). Only what the animations ask: movement
	 * and the real pose are not touched.
	 */
	public static boolean suppressCrouch(int entityId) {
		if (emoteMode == RISING && emoteFor(entityId)) {
			return true; // getting up (Shift may be what cancelled it): the sneaking pose must not be added over the animation
		}
		return dev.monkmod.config.MonkConfigManager.config().gameplay.meditationAnimation == dev.monkmod.config.MonkConfig.AnimationMode.OWN && mode(entityId) != 0;
	}

	/**
	 * The meditation emote holds the head still; looking around should still turn it: the player's own look (yaw against the body, pitch) is
	 * added to what the emote (and the animation mods) did to the head, after they have all finished.
	 */
	public static void look(PlayerModel model, net.minecraft.client.renderer.entity.state.AvatarRenderState state) {
		float follow = MeditationEyes.headBlend(state.id); // moving the mouse: the head follows; still for a while: it looks down, concentrating
		model.head.yRot += lookYaw(state) * follow;
		model.head.xRot += lookPitch(state) * follow + 0.3F * (1.0F - follow);
	}

	private static float lookYaw(net.minecraft.client.renderer.entity.state.AvatarRenderState state) {
		return net.minecraft.util.Mth.clamp(state.yRot, -75.0F, 75.0F) * ((float) Math.PI / 180.0F);
	}

	private static float lookPitch(net.minecraft.client.renderer.entity.state.AvatarRenderState state) {
		return net.minecraft.util.Mth.clamp(state.xRot, -55.0F, 55.0F) * ((float) Math.PI / 180.0F);
	}

	/** The whole body goes down: sitting with the vanilla pose, or sitting while an emote plays (the emote itself hovers, as it does floating). */
	public static boolean lowers(int entityId) {
		if (emoteFor(entityId)) {
			return emoteMode == 1 || (emoteMode == 2 && emoteOwn); // the Monk's own emote sits at the entity's feet when sitting AND when floating, so the height setting is the real height
		}
		return wantsPose(entityId);
	}

	private static final Map<Integer, float[]> DROP = new HashMap<>();

	/**
	 * The drop of the body, eased: it goes down smoothly when the meditation starts (the emote's legs cross over the same second) and comes back up smoothly when it
	 * ends, instead of jumping. Called every frame by the renderer; returns what to translate down by (blocks, may be 0).
	 */
	public static double smoothDrop(int entityId, float age) {
		boolean on = lowers(entityId);
		double target = on ? drop(entityId, age) : 0.0;
		float[] s = DROP.get(entityId); // {value, last age, speed}
		if (s == null) {
			if (!on) {
				return 0.0;
			}
			s = new float[] {0.0F, age, 0.0F, 0.0F, 1.0F};
			DROP.put(entityId, s);
		}
		if (on) {
			s[3] = (float) target;
			s[4] = Math.max(1, mode(entityId));
		}
		float dt = Math.max(0.0F, Math.min(6.0F, age - s[1])) / 20.0F;
		s[1] = age;
		if (dt > 0.0F) {
			// a critically damped spring: starts slowly, speeds up, settles softly (no overshoot). Going down takes about 1.2 s, getting up about 0.75 s (a little quicker)
			float omega = 2.0F / (on ? 0.42F : 0.26F);
			float x = omega * dt;
			float k = 1.0F / (1.0F + x + 0.48F * x * x + 0.235F * x * x * x);
			float change = s[0] - (float) target;
			float temp = (s[2] + omega * change) * dt;
			s[2] = (s[2] - omega * temp) * k;
			s[0] = (float) target + (change + temp) * k;
		}
		if (!on && Math.abs(s[0]) < 0.004F && Math.abs(s[2]) < 0.02F) {
			DROP.remove(entityId);
			return 0.0;
		}
		return s[0];
	}

	/** How far the body goes down (blocks) so the thighs lie on the ground; floating it also breathes up and down a little. */
	public static double drop(int entityId, float age) {
		long[] pose = POSES.get(entityId);
		double lift = pose != null && pose.length > 2 && pose[0] == 1 ? Float.intBitsToFloat((int) pose[2]) : 0.0; // sitting monks hover more with the level
		if (emoteFor(entityId)) {
				if (emoteOwn) {
					return (pose != null && pose[0] == 2 ? 0.62 : 0.62 - lift); // the Monk's sitting emote keeps every bone at its normal height (legs straight out at hip height 12 px): 0.62 block down puts the thighs on the ground, and the level lifts it
				}
				return Math.max(0.0, 0.72 - lift); // the legs of an older emote ("Meditation") lie about 0.72 blocks above the feet: this puts them on the ground
		}
		return Math.max(0.0, 0.69 - lift) + (mode(entityId) == 2 ? Math.sin(age * 0.07) * 0.04 : 0.0);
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
	public static void pose(PlayerModel m, int mode, net.minecraft.client.renderer.entity.state.AvatarRenderState state) {
		if (broken || dev.monkmod.config.MonkConfigManager.config().gameplay.meditationAnimation != dev.monkmod.config.MonkConfig.AnimationMode.OWN) {
			return;
		}
		try {
			apply(m, state, blend(state.id));
		} catch (RuntimeException e) {
			// an animation mod that replaced the model parts in a way this does not expect: leave the pose to it (once, no crash)
			broken = true;
			dev.monkmod.MonkMod.LOGGER.warn("The meditation pose is switched off: the player model is not the usual one ({})", e.toString());
		}
	}

	private static boolean broken;

	private static float mix(float from, float to, float t) {
		return from + (to - from) * t;
	}

	/** One part: from what the game drew (standing, walking) to the pose, t = 0..1. Offsets are the pivots the Monk's own emote uses. */
	private static void part(net.minecraft.client.model.geom.ModelPart p, float t, float x, float y, float z, float rx, float ry, float rz) {
		p.x = mix(p.x, x, t);
		p.y = mix(p.y, y, t);
		p.z = mix(p.z, z, t);
		p.xRot = mix(p.xRot, rx, t);
		p.yRot = mix(p.yRot, ry, t);
		p.zRot = mix(p.zRot, rz, t);
		p.xScale = mix(p.xScale, 1.0F, t);
		p.yScale = mix(p.yScale, 1.0F, t);
		p.zScale = mix(p.zScale, 1.0F, t);
	}

	/**
	 * The same pose as the Monk's Emotecraft emote (so it looks the same with or without Emotecraft): the legs crossed in front, the forearms on the knees, the
	 * back straight with a slow breath. It is eased in when the meditation starts and out when it ends (t is the body drop's progress), with no Emotecraft.
	 */
	private static void apply(PlayerModel m, net.minecraft.client.renderer.entity.state.AvatarRenderState state, float t) {
		float breath = 0.5F - 0.5F * (float) Math.cos(state.ageInTicks * (Math.PI * 2.0 / 90.0));
		float lean = -0.03F * breath;
		float follow = MeditationEyes.headBlend(state.id);
		part(m.head, t, 0.0F, 0.0F, 0.0F, 0.18F + lean + lookPitch(state) * follow + 0.3F * (1.0F - follow), lookYaw(state) * follow, 0.0F);
		part(m.body, t, 0.0F, 0.0F, 0.0F, lean, 0.0F, 0.0F);
		part(m.rightArm, t, -5.0F, 2.0F, 0.0F, -0.95F, 0.0F, 0.05F);
		part(m.leftArm, t, 5.0F, 2.0F, 0.0F, -0.95F, 0.0F, -0.05F);
		part(m.rightLeg, t, -7.084F, 11.55F, -2.3457F, -1.6042F, -1.0303F, 0.1551F);
		part(m.leftLeg, t, 7.7469F, 11.43F, -2.4257F, -1.6778F, 1.0060F, -0.1462F);
	}
}
