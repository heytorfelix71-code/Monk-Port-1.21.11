package dev.monkmod.logic;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import dev.monkmod.config.MonkConfig;
import dev.monkmod.config.MonkConfigManager;
import dev.monkmod.data.MonkData;
import dev.monkmod.network.BlinkDonePayload;

/**
 * The monk's reflex: from the level that gives Blink, hurt while meditating / idle there is a chance the monk blinks away to a random safe spot within 10
 * blocks; at the top levels (18, 19, 20: 80% / 85% / 90%) EVERY hit can make the monk blink 15 to 20 blocks away, to the nearest safe place (on firm
 * ground, on top of a tree if that is what is there, away from lava and fire), away from whatever is hurting. The hit that caused it does no damage.
 */
public final class EvasiveBlink {
	private EvasiveBlink() {
	}

	/** True when the hit is dodged (the caller cancels the damage). */
	public static boolean tryDodge(ServerPlayer player, MonkData data, MonkPlayerState state, DamageSource source) {
		MonkConfig.Gameplay g = MonkConfigManager.config().gameplay;
		if (!g.evasiveBlink || player.isSpectator() || player.isCreative() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		int level = data.level();
		int first = firstBlinkLevel();
		if (first < 0 || level < first) {
			return false;
		}
		long now = player.level().getGameTime();
		if (now < state.evasiveReadyAt) {
			return false;
		}
		// calm for a minute (meditating / idle): the big blink away. Otherwise, in a fight (any damage but drowning): a short hop to 3-5 blocks from the mob that
		// hit, with a chance that is tiny when the monk just got Blink and grows level by level (the setting)
		boolean afk = MonkMeditation.afk(player);
		boolean high = level >= g.evasiveHighLevel;
		net.minecraft.world.entity.Entity attacker = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
		boolean fight = !afk;
		if (fight && (!g.evasiveCombat || source.is(net.minecraft.world.damagesource.DamageTypes.DROWN) || attacker == player)) {
			return false;
		}
		double chance;
		double rMin;
		double rMax;
		if (fight) {
			int top = Math.max(first + 1, MonkConfigManager.table().maxLevel());
			double f = Mth.clamp((level - first) / (double) (top - first), 0.0, 1.0);
			chance = g.evasiveCombatChance + (g.evasiveCombatChanceMax - g.evasiveCombatChance) * f * f; // slow at first, faster near the end
			rMin = Math.min(g.evasiveCombatMinDistance, g.evasiveCombatMaxDistance);
			rMax = Math.max(g.evasiveCombatMinDistance, g.evasiveCombatMaxDistance);
		} else if (high) {
			int top = Math.max(g.evasiveHighLevel + 1, MonkConfigManager.table().maxLevel());
			double f = Mth.clamp((level - g.evasiveHighLevel) / (double) Math.max(1, top - g.evasiveHighLevel), 0.0, 1.0);
			chance = g.evasiveHighChance + (g.evasiveHighChanceMax - g.evasiveHighChance) * f;
			rMin = Math.min(g.evasiveHighMinRadius, g.evasiveHighMaxRadius);
			rMax = Math.max(g.evasiveHighMinRadius, g.evasiveHighMaxRadius);
		} else {
			int top = Math.max(first + 1, g.evasiveHighLevel - 1);
			double f = Mth.clamp((level - first) / (double) Math.max(1, top - first), 0.0, 1.0);
			chance = g.evasiveLowChance + (g.evasiveLowChanceMax - g.evasiveLowChance) * f;
			rMin = 4.0;
			rMax = Math.max(5.0, g.evasiveLowRadius);
		}
		if (player.getRandom().nextDouble() >= chance) {
			return false;
		}
		// a projectile (shulker bullet, fireball, arrow...): only a sidestep, often not even a step (exploring would be a nuisance otherwise)
		if (source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile || source.is(DamageTypeTags.IS_PROJECTILE)) {
			return sidestep(player, state, source, g, now, chance, level);
		}
		ServerLevel level2 = (ServerLevel) player.level();
		Vec3 threat = source.getSourcePosition();
		if (source.getEntity() != null) {
			threat = source.getEntity().position();
		}
		Vec3 spot = null;
		if (attacker instanceof net.minecraft.world.entity.Mob mob && fleeing(player, mob, g)) {
			spot = fleeSpot(level2, player, state, mob, g, now); // a warden (or being AFK): out of its sight and far, never next to it
		}
		if (spot != null) {
			// fled
		} else if (fight) {
			// around the mob that hit (or around the monk when nothing did: explosions, potions, fire...), away from the danger
			spot = findSafeSpot(level2, player, attacker == null ? threat : null, rMin, rMax, attacker != null ? attacker.position() : player.position());
		} else {
			spot = findSafeSpot(level2, player, threat, rMin, rMax, player.position());
		}
		if (spot == null) {
			return false;
		}
		Vec3 from = player.position();
		jump(player, state, spot, true, true);
		state.evasiveReadyAt = now + Math.max(0, Math.round(20.0F * g.evasiveCooldownSeconds));
		dev.monkmod.MonkMod.LOGGER.info("[blink] {} dodged {} ({}, level {}, {}% chance) {} blocks away", player.getName().getString(), source.getMsgId(), fight ? "fight" : "calm",
				level, Math.round(chance * 100), Math.round(from.distanceTo(spot)));
		return true;
	}

	/**
	 * The reflex against a projectile, decided at the very moment it would hit (not after, when the hit already happened): when the monk dodges,
	 * the projectile flies on through where the monk was (it ignores the monk from then on) instead of bouncing off and dropping to the ground.
	 * Rolled once per projectile. True = it must not hit.
	 */
	public static boolean dodgeProjectile(ServerPlayer player, MonkPlayerState state, net.minecraft.world.entity.projectile.Projectile projectile) {
		int id = projectile.getId();
		if (state.dodgedProjectiles.contains(id)) {
			return true;
		}
		if (state.reflexTried.contains(id) || projectile.getOwner() == player || state.blinkInvulnerableUntil > player.level().getGameTime()) {
			return false;
		}
		if (state.reflexTried.size() > 64) {
			state.reflexTried.clear();
		}
		state.reflexTried.add(id);
		net.minecraft.world.entity.Entity owner = projectile.getOwner();
		DamageSource source = projectile instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow arrow
				? player.damageSources().arrow(arrow, owner)
				: player.damageSources().mobProjectile(projectile, owner instanceof net.minecraft.world.entity.LivingEntity le ? le : null);
		if (!tryDodge(player, dev.monkmod.data.MonkAttachments.data(player), state, source)) {
			return false;
		}
		if (state.dodgedProjectiles.size() > 64) {
			state.dodgedProjectiles.clear();
		}
		state.dodgedProjectiles.add(id);
		return true;
	}

	/** Tells everyone who sees the monk (and the monk) to play the dodge in place: a quick lean to one side, legs apart, arms out. */
	private static void dodgeAnimation(ServerPlayer player) {
		dev.monkmod.network.DodgePayload pk = new dev.monkmod.network.DodgePayload(player.getId(), player.getRandom().nextBoolean());
		if (ServerPlayNetworking.canSend(player, dev.monkmod.network.DodgePayload.TYPE)) {
			ServerPlayNetworking.send(player, pk);
		}
		for (ServerPlayer other : net.fabricmc.fabric.api.networking.v1.PlayerLookup.tracking(player)) {
			if (other != player && ServerPlayNetworking.canSend(other, dev.monkmod.network.DodgePayload.TYPE)) {
				ServerPlayNetworking.send(other, pk);
			}
		}
	}

	/** Very strong things (a warden, the dragon, a wither: 100+ health) are fled from, and so is everything once the player is really AFK: the monk never hops next to them. */
	public static boolean fleeing(ServerPlayer player, net.minecraft.world.entity.Entity attacker, MonkConfig.Gameplay g) {
		if (attacker instanceof net.minecraft.world.entity.LivingEntity le && le.getMaxHealth() >= 100.0F) {
			return true;
		}
		return MonkMeditation.stillTicks(player) >= 20L * Math.max(1, g.evasiveRestSeconds);
	}

	/**
	 * Very long AFK (setting, 40 minutes by default): from then on, every few seconds (10 by default) the distance of the flight grows by some blocks (10 by default)
	 * up to a limit, so something that keeps finding the monk (a warden) is left farther and farther behind. 0 = not in that state.
	 */
	static double deepDistance(ServerPlayer player, MonkConfig.Gameplay g) {
		if (!g.evasiveDeep) {
			return 0.0;
		}
		long still = MonkMeditation.stillTicks(player);
		long from = 1200L * Math.max(1, g.evasiveDeepMinutes);
		if (still < from) {
			return 0.0;
		}
		long steps = 1L + (still - from) / (20L * Math.max(1, g.evasiveDeepStepSeconds));
		return Math.min((double) g.evasiveDeepMaxDistance, steps * (double) g.evasiveDeepStepBlocks);
	}

	/** How far this flight goes: at least 10 blocks, plus the very-long-AFK distance, plus the step for every flight in the last minute (the same thing keeps finding the monk). */
	private static double fleeDistance(ServerPlayer player, MonkPlayerState state, MonkConfig.Gameplay g, long now) {
		int streak = now - state.fleeAt <= 1200L ? state.fleeStreak + 1 : 0;
		double d = Math.max(10.0, deepDistance(player, g) + streak * (double) g.evasiveDeepStepBlocks);
		return Math.min(d, (double) Math.max(10, g.evasiveDeepMaxDistance));
	}

	private static void noteFlee(MonkPlayerState state, long now) {
		state.fleeStreak = now - state.fleeAt <= 1200L ? state.fleeStreak + 1 : 0;
		state.fleeAt = now;
	}

	private static java.util.List<net.minecraft.world.entity.Mob> threatsAround(ServerLevel level, ServerPlayer player, net.minecraft.world.entity.Mob attacker) {
		java.util.List<net.minecraft.world.entity.Mob> threats = new java.util.ArrayList<>(level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
				player.getBoundingBox().inflate(40.0), m -> m.isAlive() && (m == attacker || m instanceof net.minecraft.world.entity.monster.Enemy || m.getTarget() == player)));
		if (!threats.contains(attacker)) {
			threats.add(attacker);
		}
		threats.sort(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(player)));
		return threats.size() > 8 ? new java.util.ArrayList<>(threats.subList(0, 8)) : threats;
	}

	/** The nearest standable spot between "near" and "max" blocks that none of the mobs can see (head or chest) nor reach (3.5 blocks); null if there is none. */
	private static Vec3 hiddenSpot(ServerLevel level, ServerPlayer player, java.util.List<net.minecraft.world.entity.Mob> threats, double near, double max) {
		boolean fireSafe = fireImmune(player);
		RandomSource r = player.getRandom();
		java.util.List<BlockPos> spots = new java.util.ArrayList<>();
		for (int i = 0; i < 300; i++) {
			double angle = r.nextDouble() * Math.PI * 2;
			double dist = near + Math.sqrt(r.nextDouble()) * Math.max(0.0, max - near);
			BlockPos feet = standable(level, Mth.floor(player.getX() + Math.cos(angle) * dist), Mth.floor(player.getZ() + Math.sin(angle) * dist), Mth.floor(player.getY()), fireSafe);
			if (feet != null) {
				spots.add(feet);
			}
		}
		spots.sort(java.util.Comparator.comparingDouble(p -> p.distToCenterSqr(player.getX(), player.getY(), player.getZ())));
		for (BlockPos feet : spots) {
			Vec3 head = new Vec3(feet.getX() + 0.5, feet.getY() + 1.6, feet.getZ() + 0.5);
			Vec3 chest = new Vec3(feet.getX() + 0.5, feet.getY() + 0.9, feet.getZ() + 0.5);
			boolean hidden = true;
			for (net.minecraft.world.entity.Mob m : threats) {
				if (m.distanceToSqr(head.x, feet.getY(), head.z) <= 3.5 * 3.5 || seen(level, m, head) || seen(level, m, chest)) {
					hidden = false;
					break;
				}
			}
			if (hidden) {
				return new Vec3(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
			}
		}
		return null;
	}

	/** The flight from something strong / while AFK: hidden and far (null: none found, the caller falls back). Registers the flight so the next one goes farther. */
	private static Vec3 fleeSpot(ServerLevel level, ServerPlayer player, MonkPlayerState state, net.minecraft.world.entity.Mob attacker, MonkConfig.Gameplay g, long now) {
		double d = fleeDistance(player, state, g, now);
		Vec3 spot = hiddenSpot(level, player, threatsAround(level, player, attacker), d, d + 16.0);
		if (spot == null) {
			spot = findSafeSpot(level, player, attacker.position(), d, d + 8.0, player.position()); // no hiding place: at least far, on the side away from it
		}
		if (spot != null) {
			noteFlee(state, now);
		}
		return spot;
	}

	/**
	 * The hit of a mob is about to land and the monk neither countered nor blinked: it moves to the nearest standable spot (up to the setting's distance) that
	 * none of the mobs around can see (no clear line to the head or the chest) nor reach (farther than 3.5 blocks from each). The hit itself still lands. Against
	 * something strong, or while AFK, it goes at least as far as a flight (and farther each time).
	 */
	public static void tryHide(ServerPlayer player, MonkData data, MonkPlayerState state, DamageSource source) {
		MonkConfig.Gameplay g = MonkConfigManager.config().gameplay;
		if (!g.evasiveHide || !g.evasiveBlink || player.isSpectator() || player.isCreative() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
				|| !(source.getEntity() instanceof net.minecraft.world.entity.Mob attacker) || !attacker.isAlive()) {
			return;
		}
		int first = firstBlinkLevel();
		long now = player.level().getGameTime();
		if (first < 0 || data.level() < first || now < state.evasiveReadyAt) {
			return;
		}
		ServerLevel level = (ServerLevel) player.level();
		boolean flee = fleeing(player, attacker, g);
		double near = flee ? fleeDistance(player, state, g, now) : 2.0;
		double max = Math.max(g.evasiveHideMaxDistance, near + 16.0);
		Vec3 spot = hiddenSpot(level, player, threatsAround(level, player, attacker), near, max);
		if (spot == null) {
			return;
		}
		Vec3 from = player.position();
		jump(player, state, spot, false, true);
		state.evasiveReadyAt = now + Math.max(0, Math.round(20.0F * g.evasiveCooldownSeconds));
		if (flee) {
			noteFlee(state, now);
		}
		dev.monkmod.MonkMod.LOGGER.info("[blink] {} hid after {} ({} blocks away{})", player.getName().getString(), source.getMsgId(), Math.round(from.distanceTo(spot)), flee ? ", fleeing" : "");
	}

	/** True when the mob has a clear line (no block in between) to that point. */
	private static boolean seen(ServerLevel level, net.minecraft.world.entity.Mob mob, Vec3 to) {
		return level.clip(new net.minecraft.world.level.ClipContext(mob.getEyePosition(), to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
				net.minecraft.world.level.ClipContext.Fluid.NONE, mob)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
	}

	/** Against a projectile: the hit does not land, and the monk either stays where it is (the setting's chance) or steps 1 to 2 blocks away from it. */
	private static boolean sidestep(ServerPlayer player, MonkPlayerState state, DamageSource source, MonkConfig.Gameplay g, long now, double chance, int level) {
		ServerLevel world = (ServerLevel) player.level();
		Vec3 from = player.position();
		Vec3 spot = null;
		if (player.getRandom().nextDouble() >= g.evasiveProjectileStayChance) {
			Vec3 threat = source.getDirectEntity() != null ? source.getDirectEntity().position() : source.getSourcePosition();
			spot = findSafeSpot(world, player, threat, Math.min(g.evasiveProjectileMinDistance, g.evasiveProjectileMaxDistance),
					Math.max(g.evasiveProjectileMinDistance, g.evasiveProjectileMaxDistance), from);
		}
		if (spot != null) {
			jump(player, state, spot, false, false);
		} else {
			state.blinkInvulnerableUntil = Math.max(state.blinkInvulnerableUntil, now + 5);
			dodgeAnimation(player); // dodged in place: the body leans out of the way
		}
		state.evasiveReadyAt = now + 2; // a volley (blaze, ghast) is dodged shot by shot
		world.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, from.x, from.y + 1.0, from.z, 6, 0.25, 0.4, 0.25, 0.02);
		world.playSound(null, from.x, from.y, from.z, net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP, net.minecraft.sounds.SoundSource.PLAYERS, 0.4F, 1.7F);
		dev.monkmod.MonkMod.LOGGER.info("[blink] {} sidestepped {} (level {}, {}% chance) {} blocks", player.getName().getString(), source.getMsgId(), level,
				Math.round(chance * 100), spot == null ? 0 : Math.round(from.distanceTo(spot)));
		return true;
	}

	/** Teleports the monk like a blink: a meditation goes on where it lands, no fall damage, a moment of invulnerability. */
	static void jump(ServerPlayer player, MonkPlayerState state, Vec3 spot, boolean stun, boolean fx) {
		long now = player.level().getGameTime();
		Vec3 from = player.position();
		if (player.isPassenger()) {
			player.stopRiding();
		}
		player.teleportTo(spot.x, spot.y, spot.z);
		MonkMeditation.relocated(player, spot);
		player.resetFallDistance();
		player.clearFire();
		state.blinkInvulnerableUntil = Math.max(state.blinkInvulnerableUntil, now + 10);
		if (stun) {
			MonkParalysis.around(player, spot);
		}
		if (fx && ServerPlayNetworking.canSend(player, BlinkDonePayload.TYPE)) {
			ServerPlayNetworking.send(player, new BlinkDonePayload(from.x, from.y, from.z, spot.x, spot.y, spot.z));
		}
	}

	private static int firstBlinkLevel() {
		var table = MonkConfigManager.table();
		for (int l = 0; l <= table.maxLevel(); l++) {
			if (table.abilitiesAt(l).has("blink")) {
				return l;
			}
		}
		return -1;
	}

	/**
	 * A safe place to land between rMin and rMax blocks away: firm ground (or the top of a tree), room to stand, no water or lava on it, no lava or fire within 2
	 * blocks, no hurting block under the feet. The spots that are on the side away from what hurts are preferred, then the nearest.
	 */
	static Vec3 findSafeSpot(ServerLevel level, ServerPlayer player, Vec3 threat, double rMin, double rMax, Vec3 origin) {
		RandomSource r = player.getRandom();
		boolean fireSafe = fireImmune(player);
		double away = threat == null ? Double.NaN : Math.atan2(origin.z - threat.z, origin.x - threat.x);
		Vec3 best = null;
		double bestScore = -1.0E9;
		for (int i = 0; i < 96; i++) {
			double angle = r.nextDouble() * Math.PI * 2;
			if (!Double.isNaN(away) && i % 3 != 0) {
				angle = away + (r.nextDouble() - 0.5) * 2.2; // mostly on the side away from the danger
			}
			double dist = rMin + r.nextDouble() * (rMax - rMin);
			int x = Mth.floor(origin.x + Math.cos(angle) * dist);
			int z = Mth.floor(origin.z + Math.sin(angle) * dist);
			BlockPos feet = standable(level, x, z, Mth.floor(origin.y), fireSafe);
			if (feet == null) {
				continue;
			}
			double d = Math.sqrt(feet.distToCenterSqr(origin.x, origin.y, origin.z));
			double score = -Math.abs(d - (rMin + rMax) / 2.0) - Math.abs(feet.getY() - origin.y) * 0.25
					- Math.sqrt(feet.distToCenterSqr(player.getX(), player.getY(), player.getZ())) * 0.05; // not a longer hop than needed
			if (threat != null) {
				score += Math.min(8.0, Math.sqrt(feet.distToCenterSqr(threat.x, threat.y, threat.z))) * 0.5;
			}
			if (score > bestScore) {
				bestScore = score;
				best = new Vec3(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
			}
		}
		return best;
	}

	/** A safe spot just behind the mob (about 2 blocks, on the side opposite to where it looks), or null if there is none. */
	static Vec3 behind(ServerLevel level, ServerPlayer player, net.minecraft.world.entity.LivingEntity mob) {
		boolean fireSafe = fireImmune(player);
		Vec3 look = mob.getLookAngle();
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		flat = flat.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : flat.normalize();
		for (double reach : new double[] {2.0, 1.6, 2.6}) {
			Vec3 at = mob.position().subtract(flat.scale(reach));
			BlockPos feet = standable(level, Mth.floor(at.x), Mth.floor(at.z), Mth.floor(mob.getY()), fireSafe);
			if (feet != null && Math.abs(feet.getY() - mob.getY()) <= 2.5) {
				return new Vec3(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
			}
		}
		return null;
	}

	/** The feet position of a safe standing spot in this column near the monk's height (null if there is none). */
	private static BlockPos standable(ServerLevel level, int x, int z, int aroundY, boolean fireSafe) {
		if (!level.hasChunk(x >> 4, z >> 4)) {
			return null;
		}
		int top = Math.min(level.getMaxY() - 3, aroundY + 14);
		int bottom = Math.max(level.getMinY() + 1, aroundY - 18);
		for (int y = top; y >= bottom; y--) {
			BlockPos ground = new BlockPos(x, y, z);
			BlockState below = level.getBlockState(ground);
			if (below.isAir() || !below.getFluidState().isEmpty()) {
				if (!below.getFluidState().isEmpty()) {
					return null; // water or lava first: not here
				}
				continue;
			}
			if (below.getCollisionShape(level, ground).isEmpty()) {
				continue; // plants, snow layers... the ground is further down
			}
			if (!below.isFaceSturdy(level, ground, net.minecraft.core.Direction.UP) || hurts(below, fireSafe)) {
				return null;
			}
			BlockPos feet = ground.above();
			if (!level.noCollision(new net.minecraft.world.phys.AABB(feet.getX() + 0.2, feet.getY(), feet.getZ() + 0.2, feet.getX() + 0.8, feet.getY() + 1.8, feet.getZ() + 0.8))
					|| !level.getFluidState(feet).isEmpty() || !level.getFluidState(feet.above()).isEmpty()) {
				return null;
			}
			return !fireSafe && dangerNear(level, feet) ? null : feet;
		}
		return null;
	}

	private static boolean hurts(BlockState s, boolean fireSafe) {
		Block b = s.getBlock();
		return (!fireSafe && (s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || b == Blocks.MAGMA_BLOCK)) || b == Blocks.CACTUS || b == Blocks.POWDER_SNOW
				|| b == Blocks.SWEET_BERRY_BUSH || b == Blocks.WITHER_ROSE || b == Blocks.POINTED_DRIPSTONE;
	}

	/** Immune to fire and lava right now (the Fire Resistance effect, or the monk's lava protection): lava and fire are not a danger when picking where to land. */
	static boolean fireImmune(ServerPlayer player) {
		if (player.hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE) || player.fireImmune()) {
			return true;
		}
		var table = MonkConfigManager.table();
		int lvl = dev.monkmod.data.MonkAttachments.data(player).level();
		dev.monkmod.ability.MovementAbilities.LavaProtection lava = table.abilitiesAt(lvl).get("lava_protection", dev.monkmod.ability.MovementAbilities.LavaProtection.class);
		return lava != null && lava.immuneNow(player, MonkPlayers.get(player));
	}

	/** Lava or fire within 2 blocks (also under the feet), so the monk is not dropped at the edge of a lava pool. */
	private static boolean dangerNear(ServerLevel level, BlockPos feet) {
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				for (int dy = -2; dy <= 1; dy++) {
					BlockPos p = feet.offset(dx, dy, dz);
					BlockState s = level.getBlockState(p);
					if (s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.is(Blocks.MAGMA_BLOCK)) {
						return true;
					}
				}
			}
		}
		return false;
	}
}
