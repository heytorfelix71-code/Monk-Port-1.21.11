package dev.monkmod.logic;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import dev.monkmod.config.MonkConfig;
import dev.monkmod.config.MonkConfigManager;
import dev.monkmod.data.MonkAttachments;

/**
 * Blink and the creatures it lands next to: a mob or a player near the arrival spot is paralyzed for a couple of seconds (more at the top
 * monk level), so it can't turn on you the instant you appear behind it. A mob stops thinking (it doesn't even see you), a player can't
 * move or hit for the time.
 */
public final class MonkParalysis {
	private MonkParalysis() {
	}

	/** The paralysis time in ticks for this monk now (0 = off). */
	public static int ticks(ServerPlayer player) {
		MonkConfig.Blink b = MonkConfigManager.config().blink;
		if (!b.paralyze) {
			return 0;
		}
		boolean top = MonkAttachments.data(player).level() >= MonkConfigManager.table().maxLevel();
		return (int) Math.max(0.0, 20.0 * (top ? b.paralyzeMaxSeconds : b.paralyzeSeconds));
	}

	/** Paralyzes what stands near the arrival spot. */
	public static void around(ServerPlayer player, Vec3 spot) {
		int ticks = ticks(player);
		if (ticks <= 0 || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		MonkConfig.Blink b = MonkConfigManager.config().blink;
		double r = Math.max(1.0, b.paralyzeRadius);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(spot, spot).inflate(r),
				x -> x != player && x.isAlive() && !x.isSpectator() && x.distanceToSqr(spot) <= r * r
						&& !(x instanceof Player p && p.isCreative()) && !(x instanceof OwnableEntity o && o.getOwner() == player)
						&& (b.paralyzeBosses || !boss(x)))) {
			if (e instanceof Mob mob) {
				((Paralyzable) mob).monk$paralyze(level.getGameTime() + ticks);
				mob.setTarget(null);
				mob.setLastHurtByMob(null);
			}
			if (e instanceof Player || !(e instanceof Mob)) {
				e.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 10, false, true, true));
				e.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 10, false, false, true));
			}
			level.sendParticles(ParticleTypes.END_ROD, e.getX(), e.getY(0.6), e.getZ(), 10, 0.3, 0.4, 0.3, 0.03);
		}
	}

	private static boolean boss(LivingEntity e) {
		return e.getType() == EntityType.WITHER || e.getType() == EntityType.ENDER_DRAGON || e.getType() == EntityType.WARDEN
				|| e.getType().is(net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags.BOSSES);
	}
}
