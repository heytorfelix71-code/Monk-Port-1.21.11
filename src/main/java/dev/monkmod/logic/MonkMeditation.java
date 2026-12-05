package dev.monkmod.logic;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Input;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import dev.monkmod.config.MonkConfig;
import dev.monkmod.config.MonkConfigManager;
import dev.monkmod.data.MonkAttachments;
import dev.monkmod.data.MonkData;
import dev.monkmod.network.MeditationPayload;

/**
 * The meditation pose. Sneaking still (empty hands, no armor) for a few seconds sits the character cross-legged with the hands on the
 * knees. From level 20, a player who does not play for a while (seconds, set in the settings) starts meditating on their own, floating in the
 * air. Only the movement keys end it: walk (W A S D), jump, run and sneak (a new press). Looking around, Esc, F5, the right mouse button,
 * the inventory and so on do NOT. The server decides who meditates; every client draws the pose (MeditationClient + PlayerModelMixin).
 */
public final class MonkMeditation {
	/** The scoreboard tag of a floating player: saved with them, so a crash can never leave someone without gravity. */
	private static final String TAG = "monk_floating";
	/** Blocks per tick of the way down after floating (slow falling alone was about half of this). */
	private static final double DESCENT = 0.16;

	private static final class State {
		boolean wasSneak;
		int stillSneak;
		/** Ticks without any movement key (and not sneaking): the wait for the floating meditation. */
		int idle;
		/** 0..1: where between the shortest and the longest wait this time's wait falls (the times themselves are read from the settings every tick). */
		double roll = Math.random();
		int mode;
		int resend;
		boolean sitting;
		boolean floating;
		double baseY;
		boolean warned;
		/** Ticks after a reflex blink in which "not on the ground" does not end the sitting (the monk lands a moment after the teleport). */
		int grace;
		/** Ticks left of the quicker descent after floating. */
		int descend;
		/** Ticks of CONTINUOUS calm: standing still or meditating (it does NOT restart when the meditation begins). A key, a jump or a hit resets it. */
		int calm;
		/** Ticks without any key, attack or item use: the real AFK time. Only the player's own input resets it (not a hit, not a blink). */
		long still;
		boolean stillShift;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();

	private MonkMeditation() {
	}

	/** The wait, in ticks, with the settings as they are NOW (changing them in the menu applies at once). */
	private static int threshold(MonkConfig.Gameplay g, State s) {
		int min = Math.max(1, g.meditationIdleMinSeconds);
		int max = Math.max(min, g.meditationIdleMaxSeconds);
		return (int) ((min + s.roll * (max - min)) * 20.0);
	}

	public static void tick(ServerPlayer p, MonkData data) {
		MonkConfig.Gameplay g = MonkConfigManager.config().gameplay;
		State s = STATES.computeIfAbsent(p.getUUID(), u -> new State());
		Input inp = p.getLastClientInput();
		boolean shiftPress = inp.shift() && !s.stillShift;
		s.stillShift = inp.shift();
		if (inp.forward() || inp.backward() || inp.left() || inp.right() || inp.jump() || inp.sprint() || shiftPress || p.swinging || p.isUsingItem()) {
			s.still = 0;
		} else {
			s.still++;
		}
		if (s.descend > 0) { // coming down from the float: faster than slow falling, until the ground (or water, flying...)
			if (p.onGround() || p.isInWater() || p.isInLava() || p.getAbilities().flying || p.isFallFlying() || p.isPassenger()) {
				s.descend = 0;
			} else {
				s.descend--;
				p.resetFallDistance();
				net.minecraft.world.phys.Vec3 v = p.getDeltaMovement();
				if (v.y > -DESCENT) {
					p.setDeltaMovement(v.x, -DESCENT, v.z);
					p.hurtMarked = true;
				}
			}
		}
		if (!g.meditationPose && !g.meditationFloat) {
			if (s.floating || s.sitting || s.mode != 0) {
				end(p, s);
				announce(p, s, 0);
			}
			return;
		}
		Input in = p.getLastClientInput();
		boolean sneak = in.shift();
		boolean sneakPress = sneak && !s.wasSneak;
		s.wasSneak = sneak;
		// the keys that end it: walk, jump, run (and a new press of sneak)
		boolean keys = in.forward() || in.backward() || in.left() || in.right() || in.jump() || in.sprint();
		// things that make a pose silly or unsafe (in the water, riding, flying, asleep...): it simply stops
		boolean unfit = p.isPassenger() || p.isInWater() || p.isInLava() || p.getAbilities().flying || p.isFallFlying() || p.isSleeping();
		if (unfit) {
			end(p, s);
			s.idle = 0;
			s.stillSneak = 0;
			s.calm = 0;
			announce(p, s, 0);
			return;
		}

		if (s.floating) {
			if (keys || sneakPress) {
				end(p, s); // back to playing: down you come
			} else {
				float up = Math.max(0.0F, g.meditationFloatHeight); // the height of the seat above the ground (0 = no floating)
				p.setNoGravity(true);
				p.resetFallDistance();
				p.setDeltaMovement(0.0, p.getY() < s.baseY + up ? 0.1 : 0.0, 0.0);
				p.hurtMarked = true;
			}
		} else if (s.sitting) {
			boolean grounded = p.onGround() || s.grace > 0;
			if (s.grace > 0) {
				s.grace--;
			}
			if (keys || sneakPress || !grounded) {
				s.sitting = false;
				s.stillSneak = 0;
			}
		}

		if (!s.floating && !s.sitting) {
			if (keys || !p.onGround()) {
				s.idle = 0;
				s.stillSneak = 0;
			} else {
				s.idle = sneak ? 0 : s.idle + 1;
				s.stillSneak = sneak ? s.stillSneak + 1 : 0;
			}
			if (!sneak) {
				s.warned = false;
			}
			if (g.meditationPose && sneak && s.stillSneak >= Math.max(1, g.meditationSitSeconds) * 20) {
				if (p.getMainHandItem().isEmpty() && p.getOffhandItem().isEmpty() && MonkAccess.unarmored(p)) {
					s.sitting = true;
					s.idle = 0;
					dev.monkmod.MonkMod.LOGGER.info("[meditation] {} sits (sneaking still)", p.getName().getString());
					p.displayClientMessage(net.minecraft.network.chat.Component.translatable("monk.meditation.sit"), true);
				} else if (!s.warned) {
					s.warned = true; // once per sneak: why nothing happens
					dev.monkmod.MonkMod.LOGGER.info("[meditation] {} sneaked still but hands are not empty or armor is worn", p.getName().getString());
					p.displayClientMessage(net.minecraft.network.chat.Component.translatable("monk.meditation.need"), true);
				}
			}
		} else if (s.sitting) {
			// sitting on the ground and floating are two different meditations: a seated monk NEVER floats up from the seat (only a standing, idle one does)
			s.idle = 0;
		}

		// idle for the set seconds (standing still, no keys): the monk meditates by itself, according to the level: sitting from level 1, floating from the
		// floating level (if the height setting is above 0). A seated monk never floats up from the seat.
		if (!s.floating && !s.sitting && s.idle >= threshold(g, s) && p.onGround()) {
			boolean canFloat = g.meditationFloat && g.meditationFloatHeight > 0.05F && data.level() >= g.meditationFloatLevel
					&& p.level().noCollision(p, p.getBoundingBox().move(0.0, g.meditationFloatHeight + 0.3, 0.0));
			if (canFloat) {
				s.floating = true;
				s.baseY = p.getY();
				dev.monkmod.MonkMod.LOGGER.info("[meditation] {} floats (idle, level {})", p.getName().getString(), data.level());
				p.displayClientMessage(net.minecraft.network.chat.Component.translatable("monk.meditation.float"), true);
				p.addTag(TAG);
				p.setNoGravity(true);
			} else if (g.meditationPose && data.level() >= 1) {
				s.sitting = true;
				s.idle = 0;
				dev.monkmod.MonkMod.LOGGER.info("[meditation] {} sits (idle, level {})", p.getName().getString(), data.level());
				p.displayClientMessage(net.minecraft.network.chat.Component.translatable("monk.meditation.sit"), true);
			}
		}
		s.calm = s.sitting || s.floating || (!keys && p.onGround()) ? s.calm + 1 : 0;
		announce(p, s, s.floating ? 2 : s.sitting && g.meditationPose ? 1 : 0);
	}

	/** "AFK": calm (still or meditating) for the set time without a break (1 minute by default). Meditating for less than that is not enough. */
	public static boolean afk(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s != null && s.calm >= 20 * Math.max(1, MonkConfigManager.config().gameplay.evasiveRestSeconds);
	}

	/** Ticks the player has been really AFK (no key, no attack, no item use); a hit or a blink does not reset it. */
	public static long stillTicks(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		return s == null ? 0L : s.still;
	}

	/** The monk was teleported (the reflex blink): the meditation CONTINUES where it landed (a floating monk floats from the new ground). */
	public static void relocated(ServerPlayer p, net.minecraft.world.phys.Vec3 spot) {
		State s = STATES.get(p.getUUID());
		if (s == null || !(s.sitting || s.floating)) {
			return;
		}
		s.baseY = spot.y;
		s.grace = 20;
		s.resend = 40; // the pose is announced again at once (the clients restart the animation where the monk is now)
		p.setDeltaMovement(0.0, 0.0, 0.0);
	}

	/** The meditation ends right now (a hit, a blink away...). */
	public static void interrupt(ServerPlayer p) {
		State s = STATES.get(p.getUUID());
		if (s != null && (s.sitting || s.floating)) {
			end(p, s);
			announce(p, s, 0);
		}
		if (s != null) {
			s.idle = 0;
			s.calm = 0;
		}
	}

	/** Tells everyone who sees this player when the pose changes, and refreshes it every two seconds (new viewers, lost packets). */
	private static void announce(ServerPlayer p, State s, int mode) {
		boolean changed = mode != s.mode;
		s.mode = mode;
		if (!changed && (mode == 0 || ++s.resend < 40)) {
			return;
		}
		s.resend = 0;
		dev.monkmod.MonkMod.LOGGER.info("[meditation] announcing mode {} for entity {}", mode, p.getId());
		// sitting: the higher the level, the higher the monk hovers over the ground, up to the limit in the settings
		float lift = 0.0F;
		if (mode == 1) {
			int top = Math.max(1, MonkConfigManager.table().maxLevel());
			lift = (float) (Math.max(0.0F, MonkConfigManager.config().gameplay.meditationFloatHeight) * Math.min(1.0, MonkAttachments.data(p).level() / (double) top));
		}
		if (changed && mode == 1) {
			dev.monkmod.MonkMod.LOGGER.info("[meditation] sitting: hover {} blocks (level {})", lift, MonkAttachments.data(p).level());
		}
		MeditationPayload payload = new MeditationPayload(p.getId(), mode, lift);
		for (ServerPlayer other : PlayerLookup.tracking(p)) {
			if (ServerPlayNetworking.canSend(other, MeditationPayload.TYPE)) {
				ServerPlayNetworking.send(other, payload);
			}
		}
		if (ServerPlayNetworking.canSend(p, MeditationPayload.TYPE)) {
			ServerPlayNetworking.send(p, payload);
		}
	}

	/** The meditation ends: gravity comes back and a soft landing (slow falling) keeps the fall harmless. */
	private static void end(ServerPlayer p, State s) {
		if (s.floating) {
			s.floating = false;
			p.setNoGravity(false);
			p.resetFallDistance();
			p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 140, 0, false, false, false)); // the landing stays harmless
			s.descend = 100;
		}
		p.removeTag(TAG);
		s.sitting = false;
		s.stillSneak = 0;
		s.idle = 0;
		s.roll = Math.random();
	}

	/** /monk meditate: sits (or gets up) at once, to try the pose without waiting; the keys end it as usual. */
	public static void toggle(ServerPlayer p) {
		State s = STATES.computeIfAbsent(p.getUUID(), u -> new State());
		if (s.sitting || s.floating) {
			end(p, s);
			announce(p, s, 0);
		} else if (p.onGround()) {
			s.sitting = true;
			s.idle = 0;
			dev.monkmod.MonkMod.LOGGER.info("[meditation] {} sits (/monk meditate)", p.getName().getString());
			announce(p, s, 1);
			p.displayClientMessage(net.minecraft.network.chat.Component.translatable("monk.meditation.sit"), true);
		}
	}

	/** The player left the game: never leave them without gravity. */
	public static void forget(ServerPlayer p) {
		State s = STATES.remove(p.getUUID());
		if (s != null && s.floating) {
			p.setNoGravity(false);
		}
		p.removeTag(TAG);
	}

	/** A player who joins with the floating tag (the game stopped while they floated) gets their gravity back. */
	public static void onJoin(ServerPlayer p) {
		if (p.getTags().contains(TAG)) {
			p.removeTag(TAG);
			p.setNoGravity(false);
		}
	}
}
