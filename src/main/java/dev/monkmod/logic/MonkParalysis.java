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
 * Blink and the creatures it lands next to: a mob or a player near the arrival spot that does not see you (behind it, or a block in between;
 * the setting can make it every one) is paralyzed for a couple of seconds (more at the top monk level), so it can't turn on you the instant you appear behind it. A mob stops thinking (it doesn't even see you), a player can't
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
						&& (b.paralyzeBosses || !boss(x)) && (!b.paralyzeOnlyUnseen || !sees(level, x, player, spot)))) {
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

	/**
	 * True when this creature sees the monk standing at the arrival spot: the monk is in front of it (within about 100 degrees each side of where it
	 * looks) and no block is in the way between its eyes and the monk's head or chest.
	 */
	static boolean sees(ServerLevel level, LivingEntity viewer, ServerPlayer player, Vec3 spot) {
		Vec3 head = spot.add(0.0, player.getEyeHeight(), 0.0);
		Vec3 chest = spot.add(0.0, player.getBbHeight() * 0.5, 0.0);
		Vec3 eyes = viewer.getEyePosition();
		Vec3 to = head.subtract(eyes);
		if (to.lengthSqr() > 1.0E-6 && viewer.getLookAngle().dot(to.normalize()) < -0.17) { // behind the creature (cos 100 degrees)
			return false;
		}
		return clear(level, viewer, eyes, head) || clear(level, viewer, eyes, chest);
	}

	private static boolean clear(ServerLevel level, LivingEntity viewer, Vec3 from, Vec3 to) {
		return level.clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
				net.minecraft.world.level.ClipContext.Fluid.NONE, viewer)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
	}

	private static boolean boss(LivingEntity e) {
		return e.getType() == EntityType.WITHER || e.getType() == EntityType.ENDER_DRAGON || e.getType() == EntityType.WARDEN
				|| e.getType().is(net.fabricmc.fabric.api.tag.convention.v2.ConventionalEntityTypeTags.BOSSES);
	}
}
