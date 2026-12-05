package dev.monkmod.logic;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

import dev.monkmod.config.MonkConfig;
import dev.monkmod.config.MonkConfigManager;
import dev.monkmod.data.MonkAttachments;

/**
 * What happens when the monk's counter attack triggers: the monk may blink next to / behind the mob (it counters even when there is no room to
 * blink), hits it with a chance of a critical, and - rarely - strikes every hostile mob around in a chain, blinking from one to the next.
 */
public final class CounterStrike {
	/** The most mobs one chain can hit (keeps a crowd from lagging the server). */
	private static final int CHAIN_MAX = 12;

	private CounterStrike() {
	}

	/** The counter itself (the base damage already includes the level multiplier). True when the monk blinked (the hit it countered is cancelled). */
	public static boolean counter(ServerPlayer player, MonkPlayerState state, LivingEntity attacker, float base) {
		MonkConfig.Gameplay g = MonkConfigManager.config().gameplay;
		int top = Math.max(1, MonkConfigManager.table().maxLevel());
		double f = Mth.clamp(MonkAttachments.data(player).level() / (double) top, 0.0, 1.0);
		if (EvasiveBlink.fleeing(player, attacker, g)) {
			return strike(player, state, attacker, base, false, true, false); // a warden (or being AFK): hit it if it is in reach, but never hop next to it
		}
		double chain = g.counterAoeChance + (g.counterAoeChanceMax - g.counterAoeChance) * f;
		if (player.getRandom().nextDouble() < chain) {
			return chainStrike(player, state, attacker, base, g);
		}
		return strike(player, state, attacker, base, true, true, false);
	}

	/** Blinks next to the mob (behind it or close to it) when the setting allows it, then hits it. Returns true when the monk blinked. */
	private static boolean strike(ServerPlayer player, MonkPlayerState state, LivingEntity target, float base, boolean hop, boolean fx, boolean ignoreFrames) {
		MonkConfig.Gameplay g = MonkConfigManager.config().gameplay;
		ServerLevel level = player.level();
		boolean moved = false;
		if (hop && g.counterTeleport && !player.isSpectator()) {
			Vec3 spot = null;
			if (player.getRandom().nextDouble() < g.counterBehindChance) {
				spot = EvasiveBlink.behind(level, player, target);
			}
			if (spot == null) {
				spot = EvasiveBlink.findSafeSpot(level, player, null, 1.5, 2.5, target.position());
			}
			// already right there (or no safe place): no blink, the counter still happens
			if (spot != null && spot.distanceToSqr(player.position()) > 1.0) {
				Vec3 from = player.position();
				EvasiveBlink.jump(player, state, spot, false, fx);
				level.sendParticles(ParticleTypes.PORTAL, from.x, from.y + 1.0, from.z, 14, 0.3, 0.5, 0.3, 0.3);
				level.sendParticles(ParticleTypes.PORTAL, spot.x, spot.y + 1.0, spot.z, 14, 0.3, 0.5, 0.3, 0.3);
				level.playSound(null, spot.x, spot.y, spot.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5F, 1.5F);
				moved = true;
			}
		}
		boolean crit = player.getRandom().nextDouble() < g.counterCritChance;
		if (base > 0) {
			float amount = crit ? base * g.counterCritMultiplier : base;
			if (ignoreFrames) {
				target.invulnerableTime = 0;
			}
			target.hurtServer(level, player.damageSources().playerAttack(player), amount);
			target.knockback(0.6, player.getX() - target.getX(), player.getZ() - target.getZ());
		}
		level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.5), target.getZ(), crit ? 26 : 10, 0.3, 0.3, 0.3, crit ? 0.4 : 0.2);
		if (crit) {
			level.sendParticles(ParticleTypes.ENCHANTED_HIT, target.getX(), target.getY(0.6), target.getZ(), 12, 0.3, 0.3, 0.3, 0.3);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), crit ? SoundEvents.PLAYER_ATTACK_CRIT : SoundEvents.PLAYER_ATTACK_STRONG,
				SoundSource.PLAYERS, 1.0F, crit ? 1.0F : 1.2F);
		return moved;
	}

	/** The rare chain: every hostile mob around (the one that hit first) is struck in turn, then the monk is back where it was. */
	private static boolean chainStrike(ServerPlayer player, MonkPlayerState state, LivingEntity first, float base, MonkConfig.Gameplay g) {
		ServerLevel level = player.level();
		Vec3 home = player.position();
		double r = g.counterAoeRadius;
		List<LivingEntity> targets = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(r),
				e -> e != player && e != first && e.isAlive() && e instanceof Enemy && e.distanceToSqr(player) <= r * r));
		targets.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
		targets.add(0, first);
		if (targets.size() > CHAIN_MAX) {
			targets = new ArrayList<>(targets.subList(0, CHAIN_MAX));
		}
		boolean moved = false;
		for (LivingEntity target : targets) {
			if (target.isAlive()) {
				moved |= strike(player, state, target, base, true, false, true);
			}
		}
		if (moved) {
			EvasiveBlink.jump(player, state, home, false, true);
		}
		player.displayClientMessage(Component.translatable("monk.counter.chain", targets.size()).withStyle(ChatFormatting.GOLD), true);
		return true;
	}

	/** The damage of one counter before any critical: the bare-hand damage times the ability's multiplier. */
	public static float baseDamage(ServerPlayer player, float multiplier) {
		return (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE) * multiplier;
	}
}
