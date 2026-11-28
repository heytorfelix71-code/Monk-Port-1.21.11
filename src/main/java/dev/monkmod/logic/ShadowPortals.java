package dev.monkmod.logic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import dev.monkmod.network.ShadowPortalPayloads;

/**
 * Shadow portals (Monk level 20): a pair of doors shaped like your own shadow (or a rift), the entrance in front of you and the exit
 * at the coordinates you typed, in any dimension. Players, mobs, items and projectiles go through, both ways, keeping their speed.
 * Light on the game: a portal nobody is near does nothing (standby), and only the one chunk of the far end is kept loaded, only
 * while someone is close to one of its ends.
 */
public final class ShadowPortals {
	private static final class End {
		final ServerLevel level;
		Vec3 pos;
		final float yaw;
		/** Doors that are not open do not draw and do nothing. */
		boolean open = true;
		/** The door closes by itself at this tick (idle time), and never later than hard. */
		int expire;
		int hard;

		End(ServerLevel level, Vec3 pos, float yaw) {
			this.level = level;
			this.pos = pos;
			this.yaw = yaw;
		}
	}

	private static final class Pair {
		final UUID owner;
		final End a;
		final End b;
		boolean ready;
		boolean vanish = true;
		boolean back = true;
		int idle;
		int backTicks;
		boolean platforms = true;
		int platformTicks = 600;
		double maxHeight = 10.0;
		double dropHeight = 5.0;
		boolean protect = true;

		Pair(UUID owner, End a, End b) {
			this.owner = owner;
			this.a = a;
			this.b = b;
		}
	}

	private static final List<Pair> PAIRS = new ArrayList<>();
	/** Entities that just went through (no ping-pong): uuid -> until which tick. */
	private static final Map<UUID, Integer> RECENT = new HashMap<>();
	/** Players whose client is currently drawing doors. */
	private static final java.util.Set<UUID> SHOWING = new java.util.HashSet<>();

	private ShadowPortals() {
	}

	private static void say(ServerPlayer p, String key, Object... args) {
		p.displayClientMessage(Component.translatable(key, args), true);
	}

	/** Opens a pair for this player (an older pair of theirs closes). */
	public static void create(ServerPlayer p, ServerLevel dest, Vec3 target, dev.monkmod.ability.SimpleAbility ability) {
		MinecraftServer server = p.level().getServer();
		int now = server.getTickCount();
		int seconds = Math.max(5, ability.params().getInt("seconds"));
		int idle = ability.params().getInt("idle_seconds");
		PAIRS.removeIf(x -> x.owner.equals(p.getUUID()));
		Vec3 front = Vec3.directionFromRotation(0, p.getYRot());
		End a = new End((ServerLevel) p.level(), p.position().add(front.x * 2.0, 0, front.z * 2.0), p.getYRot());
		End b = new End(dest, target, p.getYRot());
		Pair pair = new Pair(p.getUUID(), a, b);
		pair.vanish = ability.params().getBool("vanish_on_enter");
		pair.back = pair.vanish && ability.params().getBool("return_portal");
		pair.idle = idle > 0 ? 20 * idle : 0;
		pair.backTicks = 20 * ability.params().getInt("return_seconds");
		pair.platforms = ability.params().getBool("build_platforms");
		pair.platformTicks = 20 * ability.params().getInt("platform_seconds");
		pair.maxHeight = ability.params().getFloat("max_height");
		pair.dropHeight = ability.params().getFloat("drop_height");
		pair.protect = ability.params().getBool("safe_arrival");
		a.hard = now + 20 * seconds;
		a.expire = pair.idle > 0 ? Math.min(a.hard, now + pair.idle) : a.hard;
		b.hard = a.hard;
		b.expire = a.expire;
		// without "vanish on enter" both doors are open from the start (the old way); otherwise the one back opens when you go in
		b.open = !pair.vanish;
		dest.getChunkSource().addTicketAndLoadWithRadius(TicketType.PORTAL, new ChunkPos(BlockPos.containing(target)), 0);
		PAIRS.add(pair);
		p.level().playSound(null, a.pos.x, a.pos.y, a.pos.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 0.7F);
		say(p, "monk.portal.opened", (long) Math.floor(target.x), (long) Math.floor(target.y), (long) Math.floor(target.z), seconds);
	}

	private enum Under { SOLID, WATER, LAVA, NONE }

	/** What a column holds going down: the first thing that is not air (plants and the like are passed). hazard = magma, cactus, fire. */
	private record Floor(Under kind, int y, double top, boolean hazard) {
	}

	private static Floor scanDown(ServerLevel level, int x, int z, int fromY, int maxSteps) {
		int minY = level.getMinY();
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		for (int i = 0, y = fromY; y >= minY && i < maxSteps; i++, y--) {
			m.set(x, y, z);
			net.minecraft.world.level.block.state.BlockState st = level.getBlockState(m);
			if (st.isAir()) {
				continue;
			}
			net.minecraft.world.phys.shapes.VoxelShape shape = st.getCollisionShape(level, m);
			if (!shape.isEmpty()) {
				boolean hazard = st.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) || st.is(net.minecraft.world.level.block.Blocks.CACTUS)
						|| st.is(net.minecraft.tags.BlockTags.FIRE);
				return new Floor(Under.SOLID, y, y + shape.max(net.minecraft.core.Direction.Axis.Y), hazard);
			}
			if (!st.getFluidState().isEmpty()) {
				return new Floor(st.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) ? Under.LAVA : Under.WATER, y, y + 1.0, false);
			}
		}
		return new Floor(Under.NONE, minY, minY, false);
	}

	/**
	 * A safe place to stand for a door, wherever it was asked for. On the ground when there is ground below (lowered to it, so a door
	 * opened high in the air never drops anyone); on a platform when below is water, lava or the void: dirt on water, obsidian on lava,
	 * cobblestone over the void (also around the door, so the steps out of it are safe too). Inside blocks: onto the surface.
	 */
	private static Vec3 safeSpot(ServerLevel level, Vec3 at, boolean platforms, int keep) {
		int cx = (int) Math.floor(at.x) & ~15;
		int cz = (int) Math.floor(at.z) & ~15;
		// a little away from the chunk edge: the platform stays inside the one chunk that is loaded
		int bx = Math.max(cx + 3, Math.min(cx + 12, (int) Math.floor(at.x)));
		int bz = Math.max(cz + 3, Math.min(cz + 12, (int) Math.floor(at.z)));
		int ty = (int) Math.max(level.getMinY() + 2, Math.min(level.getMaxY() - 4, Math.floor(at.y)));
		BlockPos feet = new BlockPos(bx, ty, bz);
		if (!level.getBlockState(feet).getCollisionShape(level, feet).isEmpty() || !level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) {
			return snapInside(level, at);
		}
		Floor f = scanDown(level, bx, bz, ty - 1, level.getMaxY() - level.getMinY() + 2);
		if (f.kind() == Under.SOLID && !f.hazard()) {
			double feetY = f.top();
			if (platforms) {
				pad(level, bx, bz, f.y(), false, Under.SOLID, keep);
			}
			return new Vec3(bx + 0.5, feetY, bz + 0.5);
		}
		if (!platforms) {
			return f.kind() == Under.NONE ? new Vec3(bx + 0.5, ty, bz + 0.5) : new Vec3(bx + 0.5, f.top(), bz + 0.5);
		}
		int padY = f.kind() == Under.NONE ? ty - 1 : f.y();
		pad(level, bx, bz, padY, true, f.kind() == Under.SOLID ? Under.NONE : f.kind(), keep); // hazard ground (magma...) is covered with cobblestone
		return new Vec3(bx + 0.5, padY + 1.0, bz + 0.5);
	}

	/** A platform that was built: what was there before, what is there now, and since when nobody is on it. */
	private static final class Platform {
		final ServerLevel level;
		final Map<BlockPos, net.minecraft.world.level.block.state.BlockState> original = new HashMap<>();
		final Map<BlockPos, net.minecraft.world.level.block.Block> placed = new HashMap<>();
		int lastBusy;
		int keep;

		Platform(ServerLevel level, int keep, int now) {
			this.level = level;
			this.keep = keep;
			this.lastBusy = now;
		}
	}

	private static final List<Platform> PLATFORMS = new ArrayList<>();

	private static Platform platformAt(ServerLevel level, BlockPos pos) {
		for (Platform p : PLATFORMS) {
			if (p.level == level && p.placed.containsKey(pos)) {
				return p;
			}
		}
		return null;
	}

	/**
	 * Platform blocks at the level of the block under the door, around it (radius 3): where the cell is over water, lava or the void it gets
	 * a block (dirt, obsidian, cobblestone); where there is ground it is left alone. coverCenter: the block right under the door is
	 * built too (water, lava, void or a hazard there), as the kind says. The platform is taken away again "keep" ticks after the last
	 * one left it (see tickPlatforms); keep 0 = it stays.
	 */
	private static void pad(ServerLevel level, int x, int z, int padY, boolean coverCenter, Under centerKind, int keep) {
		int now = level.getServer().getTickCount();
		Platform platform = new Platform(level, keep, now);
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				if (dx * dx + dz * dz > 10) {
					continue;
				}
				boolean center = dx == 0 && dz == 0;
				if (center && !coverCenter) {
					continue; // good ground under the door
				}
				BlockPos pos = new BlockPos(x + dx, padY, z + dz);
				if (!level.hasChunkAt(pos)) {
					continue;
				}
				Platform owner = platformAt(level, pos);
				if (owner != null) {
					owner.lastBusy = now; // the same platform is still there: it is used again
					continue;
				}
				net.minecraft.world.level.block.state.BlockState here = level.getBlockState(pos);
				if (!center && !here.getCollisionShape(level, pos).isEmpty()) {
					continue; // ground at this level
				}
				Under kind;
				if (!here.getFluidState().isEmpty()) {
					kind = here.getFluidState().is(net.minecraft.tags.FluidTags.LAVA) ? Under.LAVA : Under.WATER;
				} else if (center) {
					kind = centerKind;
				} else {
					Floor under = scanDown(level, x + dx, z + dz, padY - 1, 24);
					if (under.kind() == Under.SOLID && !under.hazard()) {
						continue; // ground a step down: nothing to build
					}
					kind = under.kind();
				}
				net.minecraft.world.level.block.Block block = kind == Under.LAVA ? net.minecraft.world.level.block.Blocks.OBSIDIAN
						: kind == Under.WATER ? net.minecraft.world.level.block.Blocks.DIRT : net.minecraft.world.level.block.Blocks.COBBLESTONE;
				if (center || here.isAir() || !here.getFluidState().isEmpty()) {
					platform.original.put(pos, here);
					platform.placed.put(pos, block);
					level.setBlock(pos, block.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
				}
			}
		}
		if (!platform.placed.isEmpty()) {
			if (keep > 0) {
				PLATFORMS.add(platform);
			}
			level.playSound(null, x + 0.5, padY, z + 0.5, SoundEvents.STONE_PLACE, SoundSource.BLOCKS, 0.8F, 0.8F);
		}
	}

	/**
	 * A platform goes away "keep" ticks after the last creature left it (30 seconds by default); while anything is on it, it stays. The
	 * blocks it replaced come back (water, lava, air). Only checked twice a second.
	 */
	private static void tickPlatforms(MinecraftServer server) {
		if (PLATFORMS.isEmpty() || server.getTickCount() % 10 != 0) {
			return;
		}
		int now = server.getTickCount();
		for (Iterator<Platform> it = PLATFORMS.iterator(); it.hasNext();) {
			Platform p = it.next();
			int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
			for (BlockPos pos : p.placed.keySet()) {
				minX = Math.min(minX, pos.getX());
				minY = Math.min(minY, pos.getY());
				minZ = Math.min(minZ, pos.getZ());
				maxX = Math.max(maxX, pos.getX());
				maxY = Math.max(maxY, pos.getY());
				maxZ = Math.max(maxZ, pos.getZ());
			}
			AABB over = new AABB(minX - 1.0, minY - 0.5, minZ - 1.0, maxX + 2.0, maxY + 4.0, maxZ + 2.0);
			boolean busy = !p.level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, over, e -> e.isAlive() && !e.isSpectator()).isEmpty();
			if (busy) {
				p.lastBusy = now;
				continue;
			}
			if (now - p.lastBusy >= p.keep && dissolve(p)) {
				it.remove();
			}
		}
	}

	/** Puts back what was there (only where the platform block is still in place). False when some chunk is not loaded yet. */
	private static boolean dissolve(Platform p) {
		boolean all = true;
		for (Iterator<Map.Entry<BlockPos, net.minecraft.world.level.block.Block>> it = p.placed.entrySet().iterator(); it.hasNext();) {
			Map.Entry<BlockPos, net.minecraft.world.level.block.Block> e = it.next();
			BlockPos pos = e.getKey();
			if (!p.level.hasChunkAt(pos)) {
				all = false;
				continue;
			}
			if (p.level.getBlockState(pos).is(e.getValue())) {
				p.level.setBlock(pos, p.original.get(pos), net.minecraft.world.level.block.Block.UPDATE_ALL);
			}
			it.remove();
		}
		return all;
	}

	/** Inside blocks (a cave, a mountain): out of them and onto the ground of the column (only reads the loaded chunk). */
	private static Vec3 snapInside(ServerLevel level, Vec3 at) {
		AABB body = new AABB(at.x - 0.3, at.y, at.z - 0.3, at.x + 0.3, at.y + 1.8, at.z + 0.3);
		if (level.noCollision(body)) {
			for (int i = 0; i < 6; i++) { // a little above the ground: drop onto it
				if (!level.noCollision(body.move(0, -0.25, 0))) {
					return new Vec3(at.x, body.minY, at.z);
				}
				body = body.move(0, -0.5, 0);
			}
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(at.x), (int) Math.floor(at.z));
		return new Vec3(Math.floor(at.x) + 0.5, top, Math.floor(at.z) + 0.5);
	}

	/** Where something arrives, and whether it needs slow falling (it is in the air). */
	private record Arrival(Vec3 pos, boolean slow) {
	}

	/**
	 * Reads how far above the ground the arrival is, every time something goes through. Within the highest arrival allowed (10 blocks by
	 * default) it arrives where the door puts it, with slow falling when it is really in the air. Higher than that it is put "drop height"
	 * above the ground (5 blocks by default) with slow falling: close to the ground, with little or no damage. A platform is built first when
	 * below is water, lava or the void. Flying players and gliders keep their height.
	 */
	private static Arrival nearGround(ServerLevel level, Entity e, Vec3 out, boolean platforms, double maxHeight, double dropHeight, int keep) {
		if (!level.hasChunkAt(BlockPos.containing(out)) || (e instanceof Player p && (p.getAbilities().flying || p.isFallFlying()))) {
			return new Arrival(out, false);
		}
		int x = (int) Math.floor(out.x);
		int z = (int) Math.floor(out.z);
		Floor f = scanDown(level, x, z, (int) Math.floor(out.y) - 1, level.getMaxY() - level.getMinY() + 2);
		double gap = out.y - f.top();
		if (f.kind() == Under.SOLID) {
			if (gap <= maxHeight || f.hazard()) {
				return new Arrival(out, gap > 1.0);
			}
			for (double h = dropHeight; h >= 0.0; h -= 1.0) { // too high: down to drop height above the ground (or lower if there is no room)
				Vec3 low = new Vec3(out.x, f.top() + h, out.z);
				if (level.noCollision(e, e.getBoundingBox().move(low.subtract(e.position())))) {
					return new Arrival(low, h > 1.0);
				}
			}
			return new Arrival(out, true);
		}
		if (!platforms) {
			return new Arrival(out, true);
		}
		if (f.kind() == Under.NONE) { // the void: a platform right under the arrival
			pad(level, x, z, (int) Math.floor(out.y) - 1, true, Under.NONE, keep);
			return new Arrival(out, false);
		}
		if (f.kind() == Under.LAVA || gap > maxHeight) { // lava at any height, deep water from high up: a platform on the surface
			pad(level, x, z, f.y(), true, f.kind(), keep);
			return new Arrival(new Vec3(out.x, f.y() + 1.0, out.z), false);
		}
		return new Arrival(out, gap > 1.0); // water not far below: it is a soft landing
	}

	/**
	 * Where the shadow back opens: two blocks from where you landed (in front, else behind or to a side), on the ground under that spot, so
	 * you can walk into it even when you arrived in the air and floated down.
	 */
	private static Vec3 returnDoor(ServerLevel level, Entity e, Vec3 landed, float yaw) {
		Vec3 front = Vec3.directionFromRotation(0, yaw);
		double[] turns = {0, 180, 90, -90};
		for (double turn : turns) {
			Vec3 d = front.yRot((float) Math.toRadians(turn));
			Vec3 spot = landed.add(d.x * 2.0, 0, d.z * 2.0);
			AABB box = new AABB(spot.x - 0.3, spot.y, spot.z - 0.3, spot.x + 0.3, spot.y + 1.8, spot.z + 0.3);
			if (!level.hasChunkAt(BlockPos.containing(spot)) || !level.noCollision(box)) {
				continue;
			}
			Floor f = scanDown(level, (int) Math.floor(spot.x), (int) Math.floor(spot.z), (int) Math.floor(spot.y), 64);
			return f.kind() == Under.SOLID && !f.hazard() ? new Vec3(spot.x, f.top(), spot.z) : spot;
		}
		return landed.add(front.x * 2.0, 0, front.z * 2.0);
	}

	/** Arriving a step in front of the other door (never inside it, so nobody bounces back). */
	private static Vec3 stepOut(ServerLevel level, Entity e, End o) {
		Vec3 front = Vec3.directionFromRotation(0, o.yaw);
		double[] turns = {0, 90, -90, 180};
		for (double turn : turns) {
			Vec3 d = front.yRot((float) Math.toRadians(turn));
			for (double dist : new double[] {1.5, 2.2}) {
				Vec3 spot = o.pos.add(d.x * dist, 0, d.z * dist);
				AABB box = e.getBoundingBox().move(spot.subtract(e.position()));
				if (level.noCollision(e, box)) {
					return spot;
				}
			}
		}
		return o.pos;
	}

	private static boolean someoneNear(End e, double r) {
		return e.level.getNearestPlayer(e.pos.x, e.pos.y, e.pos.z, r, false) != null;
	}

	public static void tick(MinecraftServer server) {
		tickPlatforms(server);
		if (PAIRS.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		RECENT.values().removeIf(t -> t <= now);
		for (Iterator<Pair> it = PAIRS.iterator(); it.hasNext();) {
			Pair pair = it.next();
			for (End e : new End[] {pair.a, pair.b}) {
				if (e.open && now >= e.expire) {
					e.open = false; // nobody went through in time
					ServerPlayer owner = server.getPlayerList().getPlayer(pair.owner);
					if (owner != null && owner.level() == e.level && owner.distanceToSqr(e.pos.x, e.pos.y, e.pos.z) < 128 * 128) {
						say(owner, "monk.portal.expired");
					}
				}
			}
			if (!pair.a.open && !pair.b.open) {
				it.remove();
				continue;
			}
			if (!pair.ready) {
				BlockPos bp = BlockPos.containing(pair.b.pos);
				if (pair.b.level.getChunkSource().getChunkNow(bp.getX() >> 4, bp.getZ() >> 4) == null) {
					continue; // the far end is still loading
				}
				// the far door goes exactly where it was asked for (X, Y and Z: up in the air too); only out of blocks when it would be inside them.
				// Whoever goes through is put down safely when arriving (highest arrival, slow falling, platforms over water, lava or the void).
				net.minecraft.world.phys.AABB far = new net.minecraft.world.phys.AABB(pair.b.pos.x - 0.3, pair.b.pos.y, pair.b.pos.z - 0.3, pair.b.pos.x + 0.3, pair.b.pos.y + 1.8, pair.b.pos.z + 0.3);
				if (!pair.b.level.noCollision(far)) {
					pair.b.pos = snapInside(pair.b.level, pair.b.pos);
				}
				// the entrance stays exactly where it was made, in front of the player and at their height (even in the air, on the edge of a
				// mountain); only when it would be inside blocks it is taken out of them. Whoever comes back through it is put down safely on arrival.
				net.minecraft.world.phys.AABB entrance = new net.minecraft.world.phys.AABB(pair.a.pos.x - 0.3, pair.a.pos.y, pair.a.pos.z - 0.3, pair.a.pos.x + 0.3, pair.a.pos.y + 1.8, pair.a.pos.z + 0.3);
				if (!pair.a.level.noCollision(entrance)) {
					pair.a.pos = snapInside(pair.a.level, pair.a.pos);
				}
				pair.ready = true;
			}
			boolean nearA = someoneNear(pair.a, 48);
			boolean nearB = someoneNear(pair.b, 48);
			if (!nearA && !nearB) {
				continue; // standby
			}
			if (now % 100 == 0) { // keep the other end's chunk loaded while someone is close
				End far = nearA ? pair.b : pair.a;
				far.level.getChunkSource().addTicketAndLoadWithRadius(TicketType.PORTAL, new ChunkPos(BlockPos.containing(far.pos)), 0);
			}
			if (nearA && pair.a.open) {
				cross(pair, pair.a, pair.b, now);
			}
			if (nearB && pair.b.open) {
				cross(pair, pair.b, pair.a, now);
			}
		}
	}

	private static void cross(Pair pair, End from, End to, int now) {
		AABB door = new AABB(from.pos.x - 0.45, from.pos.y, from.pos.z - 0.45, from.pos.x + 0.45, from.pos.y + 1.9, from.pos.z + 0.45);
		List<Entity> going = from.level.getEntities((Entity) null, door,
				e -> e.isAlive() && !e.isSpectator() && !e.isPassenger() && !RECENT.containsKey(e.getUUID()));
		for (Entity e : going) {
			Arrival arrival = nearGround(to.level, e, stepOut(to.level, e, to), pair.platforms, pair.maxHeight, pair.dropHeight, pair.platformTicks);
			Vec3 out = arrival.pos();
			RECENT.put(e.getUUID(), now + 20);
			Entity moved = e.teleport(new TeleportTransition(to.level, out, e.getDeltaMovement(), e.getYRot(), e.getXRot(), TeleportTransition.DO_NOTHING));
			if (moved != null) {
				RECENT.put(moved.getUUID(), now + 20);
				moved.resetFallDistance();
				if (pair.protect && moved instanceof net.minecraft.world.entity.LivingEntity living) {
					// the little chance that something goes wrong (a fall, lava): a few seconds that nothing of it can kill
					if (arrival.slow()) { // slow falling only when really in the air
						living.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.SLOW_FALLING, 200, 0, false, false));
					}
					living.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE, 200, 0, false, false));
				}
			}
			if (e instanceof Player) {
				to.level.playSound(null, out.x, out.y, out.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5F, 1.2F);
			}
			if (pair.idle > 0 && !pair.vanish) {
				from.expire = Math.min(from.hard, now + pair.idle); // used: the idle time starts again
			}
			if (pair.vanish && e.getUUID().equals(pair.owner)) {
				// the owner went through: this shadow is gone, and (first one only) the one back opens where they arrived
				from.open = false;
				if (from == pair.a && pair.back) {
					to.pos = returnDoor(to.level, e, out, to.yaw); // the way back stands where you can reach it: on the ground near where you landed
					to.open = true;
					to.expire = now + pair.backTicks;
					to.hard = to.expire;
				}
				break;
			}
		}
	}

	/** Every half second: the doors near each player, for their client to draw. */
	public static void sync(MinecraftServer server) {
		if (server.getTickCount() % 10 != 0) {
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!ServerPlayNetworking.canSend(p, ShadowPortalPayloads.Ends.TYPE)) {
				continue;
			}
			List<double[]> ends = new ArrayList<>();
			for (Pair pair : PAIRS) {
				if (!pair.ready) {
					continue;
				}
				Entity owner = server.getPlayerList().getPlayer(pair.owner);
				for (End e : new End[] {pair.a, pair.b}) {
					if (e.level == p.level() && e.pos.distanceToSqr(p.position()) < 96 * 96) {
						ends.add(new double[] {e.pos.x, e.pos.y, e.pos.z, e.yaw, owner != null && owner.level() == p.level() ? owner.getId() : -1});
					}
				}
			}
			boolean had = SHOWING.contains(p.getUUID());
			if (!ends.isEmpty() || had || p.tickCount % 40 == 0) {
				ServerPlayNetworking.send(p, new ShadowPortalPayloads.Ends(ends)); // an empty list right after a closed door removes it at once
				if (ends.isEmpty()) {
					SHOWING.remove(p.getUUID());
				} else {
					SHOWING.add(p.getUUID());
				}
			}
		}
	}

	public static void clear() {
		for (Platform p : PLATFORMS) {
			dissolve(p);
		}
		PLATFORMS.clear();
		PAIRS.clear();
		RECENT.clear();
		SHOWING.clear();
	}
}
