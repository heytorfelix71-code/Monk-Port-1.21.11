package dev.monkmod.logic;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Input;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import dev.monkmod.config.MonkConfig;
import dev.monkmod.config.MonkConfigManager;
import dev.monkmod.data.MonkData;
import dev.monkmod.network.MeditationPayload;

/**
 * The meditation pose. Sneaking perfectly still for a few seconds (empty hands, no armor) sits the character cross-legged with the
 * hands on the knees. From level 20, a player who does not play for a few minutes (3 to 5 by default) starts meditating on their own,
 * floating in the air; any key, mouse movement, hit or item use wakes them and they come down softly. The server only decides who
 * meditates; every client draws the pose (MeditationClient + PlayerModelMixin).
 */
public final class MonkMeditation {
	/** The scoreboard tag of a floating player: saved with them, so a crash can never leave someone without gravity. */
	private static final String TAG = "monk_floating";

	private static final class State {
		boolean init;
		double lastX;
		double lastZ;
		float lastYaw;
		float lastPitch;
		int quiet;
		int idle;
		int threshold;
		int mode;
		int resend;
		boolean floating;
		double baseY;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();

	private MonkMeditation() {
	}

	private static int pickThreshold(MonkConfig.Gameplay g) {
		int min = Math.max(1, g.meditationIdleMinMinutes);
		int max = Math.max(min, g.meditationIdleMaxMinutes);
		return (int) ((min + Math.random() * (max - min)) * 1200.0);
	}

	public static void tick(ServerPlayer p, MonkData data) {
		MonkConfig.Gameplay g = MonkConfigManager.config().gameplay;
		State s = STATES.computeIfAbsent(p.getUUID(), u -> new State());
		if (!g.meditationPose && !g.meditationFloat) {
			if (s.floating || s.mode != 0) {
				wake(p, s);
				announce(p, s, 0);
			}
			return;
		}
		if (!s.init) {
			s.init = true;
			s.lastX = p.getX();
			s.lastZ = p.getZ();
			s.lastYaw = p.getYRot();
			s.lastPitch = p.getXRot();
			s.threshold = pickThreshold(g);
		}
		Input in = p.getLastClientInput();
		boolean sneak = in.shift();
		boolean keys = in.forward() || in.backward() || in.left() || in.right() || in.jump() || in.sprint();
		boolean look = Math.abs(Mth.wrapDegrees(p.getYRot() - s.lastYaw)) > 0.05F || Math.abs(p.getXRot() - s.lastPitch) > 0.05F;
		double dx = p.getX() - s.lastX;
		double dz = p.getZ() - s.lastZ;
		boolean moved = dx * dx + dz * dz > 0.0004;
		boolean busy = p.swinging || p.isUsingItem() || p.hurtTime > 0 || p.isPassenger() || p.isInWater() || p.isInLava()
				|| p.getAbilities().flying || p.isFallFlying() || p.isSleeping();
		boolean quiet = !(keys || look || moved || busy) && (s.floating || p.onGround());
		s.lastX = p.getX();
		s.lastZ = p.getZ();
		s.lastYaw = p.getYRot();
		s.lastPitch = p.getXRot();
		if (!quiet) {
			s.quiet = 0;
			s.idle = 0;
		} else {
			s.quiet++;
			s.idle = sneak ? 0 : s.idle + 1;
		}

		if (s.floating) {
			if (!quiet || sneak) {
				wake(p, s); // back to playing: down you come
			} else {
				float up = Math.max(0.3F, g.meditationFloatHeight);
				p.setNoGravity(true);
				p.resetFallDistance();
				boolean rising = p.getY() < s.baseY + up;
				p.setDeltaMovement(0.0, rising ? 0.1 : 0.0, 0.0);
				p.hurtMarked = true;
			}
		} else if (g.meditationFloat && data.level() >= g.meditationFloatLevel && s.idle >= s.threshold && quiet && p.onGround()
				&& p.level().noCollision(p, p.getBoundingBox().move(0.0, Math.max(0.3F, g.meditationFloatHeight) + 0.3, 0.0))) {
			s.floating = true;
			s.baseY = p.getY();
			p.addTag(TAG);
			p.setNoGravity(true);
		}

		int mode = s.floating ? 2 : 0;
		if (mode == 0 && g.meditationPose && sneak && quiet && s.quiet >= Math.max(1, g.meditationSitSeconds) * 20
				&& p.getMainHandItem().isEmpty() && p.getOffhandItem().isEmpty() && MonkAccess.unarmored(p)) {
			mode = 1;
		}
		announce(p, s, mode);
	}

	/** Tells everyone who sees this player when the pose changes, and refreshes it every two seconds (new viewers, lost packets). */
	private static void announce(ServerPlayer p, State s, int mode) {
		boolean changed = mode != s.mode;
		s.mode = mode;
		if (!changed && (mode == 0 || ++s.resend < 40)) {
			return;
		}
		s.resend = 0;
		MeditationPayload payload = new MeditationPayload(p.getId(), mode);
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
	private static void wake(ServerPlayer p, State s) {
		if (s.floating) {
			s.floating = false;
			p.setNoGravity(false);
			p.resetFallDistance();
			p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 140, 0, false, false, false));
		}
		p.removeTag(TAG);
		s.quiet = 0;
		s.idle = 0;
		s.threshold = pickThreshold(MonkConfigManager.config().gameplay);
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
