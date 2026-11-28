package dev.monkmod.logic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import dev.monkmod.config.MonkConfig;
import dev.monkmod.config.MonkConfigManager;

/**
 * Rewind (with time stopped: Shift + the time stop key starts it, again pauses it, again continues). It undoes what happened near
 * the monk, newest first, like an undo log, so EVERYTHING goes back: blocks (and chests' contents), mobs (their place, health, and
 * the dead come back to life), items on the ground (the ones that were picked up are on the ground again, the ones that were
 * dropped are gone from it), projectiles, other players (place, health, food, experience, inventory; the ones that died come back
 * with their items), and, if switched on, the time of day. The monk who rewinds stays where they are with their own things.
 * The idea comes from the Rewind mod by TheEpitex (CC0); this version records only changes, only near monks that can stop time.
 */
public final class TimeRewind {
	/** How an entity was (the state BEFORE a change is what the undo log keeps). */
	private record Snap(double x, double y, double z, float yRot, float xRot, float health, int food, float xp, int level, int count) {
		boolean same(Snap o) {
			return Math.abs(x - o.x) < 0.02 && Math.abs(y - o.y) < 0.02 && Math.abs(z - o.z) < 0.02 && Math.abs(yRot - o.yRot) < 1F
					&& Math.abs(xRot - o.xRot) < 1F && health == o.health && food == o.food && count == o.count;
		}
	}

	private record BlockChange(ServerLevel level, BlockPos pos, BlockState old, CompoundTag entity) {
	}

	/** An entity that stopped existing (a mob that died, an item picked up, an arrow that hit): what it was, to bring it back. */
	private record Gone(ServerLevel level, UUID id, CompoundTag tag) {
	}

	private record Death(ServerLevel level, UUID id, Snap snap) {
	}

	private static final class Frame {
		Map<UUID, Snap> states;
		List<UUID> born;
		List<Gone> gone;
		List<BlockChange> blocks;
		Map<UUID, List<ItemStack>> inventories;
		List<Death> deaths;
		Map<ServerLevel, Long> dayTimes;
		int weight;
	}

	private static final Deque<Frame> HISTORY = new ArrayDeque<>();
	private static Frame current = new Frame();
	private static int totalWeight;
	private static final int MAX_WEIGHT = 400_000;

	/** Last known state of every entity being followed, and what to bring it back with. */
	private static final Map<UUID, Snap> LAST = new HashMap<>();
	private static final Map<UUID, ServerLevel> LAST_LEVEL = new HashMap<>();
	private static final Map<UUID, CompoundTag> NBT = new HashMap<>();
	private static final Map<UUID, Integer> NBT_AT = new HashMap<>();
	private static final Map<UUID, List<ItemStack>> INV_LAST = new HashMap<>();
	private static final Map<UUID, Integer> INV_HASH = new HashMap<>();
	private static final Map<ServerLevel, Long> DAY_LAST = new HashMap<>();

	private static final List<Vec3> RECORDERS = new ArrayList<>();
	private static final List<ServerLevel> RECORDER_LEVELS = new ArrayList<>();
	private static boolean restoring;
	private static int tick;

	private TimeRewind() {
	}

	private static MonkConfig.Gameplay cfg() {
		return MonkConfigManager.config().gameplay;
	}

	private static double radius() {
		return Math.max(16, Math.min(256, cfg().rewindRadius));
	}

	private static boolean near(Level level, double x, double y, double z) {
		double r = radius();
		for (int i = 0; i < RECORDERS.size(); i++) {
			if (RECORDER_LEVELS.get(i) == level && RECORDERS.get(i).distanceToSqr(x, y, z) < r * r) {
				return true;
			}
		}
		return false;
	}

	private static CompoundTag save(Entity e) {
		try {
			TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, e.level().registryAccess());
			return e.save(out) ? out.buildResult() : null;
		} catch (RuntimeException ex) {
			return null; // some modded entity that can't be saved: it just stays gone
		}
	}

	/** A block is about to change (from the Level.setBlock mixin): remember what it was, and what was inside it. */
	public static void blockChanging(Level level, BlockPos pos) {
		if (restoring || RECORDERS.isEmpty() || !(level instanceof ServerLevel server) || !cfg().rewindBlocks
				|| server.getServer().tickRateManager().isFrozen() || !near(level, pos.getX(), pos.getY(), pos.getZ())) {
			return;
		}
		if (current.blocks == null) {
			current.blocks = new ArrayList<>();
		}
		if (current.blocks.size() < 8192) {
			BlockEntity be = level.getBlockEntity(pos);
			current.blocks.add(new BlockChange(server, pos.immutable(), level.getBlockState(pos), be == null ? null : be.saveWithFullMetadata(server.registryAccess())));
			current.weight += 2;
		}
	}

	/** Something died near a monk: its last form is kept right now (a dying mob is not "alive" for a second, it must not be lost). */
	public static void died(LivingEntity entity) {
		if (restoring || RECORDERS.isEmpty() || !(entity.level() instanceof ServerLevel level) || !near(level, entity.getX(), entity.getY(), entity.getZ())) {
			return;
		}
		if (entity instanceof ServerPlayer p) {
			Snap s = LAST.get(p.getUUID());
			if (s != null) {
				if (current.deaths == null) {
					current.deaths = new ArrayList<>();
				}
				current.deaths.add(new Death(level, p.getUUID(), s));
				current.weight += 4;
			}
			return;
		}
		CompoundTag tag = save(entity);
		if (tag != null) {
			NBT.put(entity.getUUID(), tag);
			NBT_AT.put(entity.getUUID(), tick);
		}
	}

	private static boolean followed(Entity e) {
		return e instanceof Mob || e instanceof ItemEntity || e instanceof Projectile || e instanceof Player;
	}

	private static Snap snapOf(Entity e) {
		float health = e instanceof LivingEntity l ? l.getHealth() : -1F;
		int food = e instanceof Player p ? p.getFoodData().getFoodLevel() : -1;
		float xp = e instanceof Player p ? p.experienceProgress : 0F;
		int lvl = e instanceof Player p ? p.experienceLevel : 0;
		int count = e instanceof ItemEntity ie ? ie.getItem().getCount() : -1;
		return new Snap(e.getX(), e.getY(), e.getZ(), e.getYRot(), e.getXRot(), health, food, xp, lvl, count);
	}

	private static List<ItemStack> inventoryOf(Player p) {
		List<ItemStack> list = new ArrayList<>(p.getInventory().getContainerSize());
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			list.add(p.getInventory().getItem(i).copy());
		}
		return list;
	}

	private static int hashOf(Player p) {
		int h = 1;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			ItemStack s = p.getInventory().getItem(i);
			h = h * 31 + (s.isEmpty() ? 0 : System.identityHashCode(s.getItem()) * 7 + s.getCount());
		}
		return h;
	}

	/** Every server tick (also while time is stopped, but then nothing is recorded: the world does not change). */
	public static void tick(MinecraftServer server) {
		tick++;
		RECORDERS.clear();
		RECORDER_LEVELS.clear();
		if (!cfg().rewindEnabled) {
			clear();
			return;
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (MonkPlayers.get(p).abilities().has("time_stop")) {
				RECORDERS.add(p.position());
				RECORDER_LEVELS.add(p.level());
			}
		}
		if (RECORDERS.isEmpty()) {
			clear();
			return;
		}
		if (server.tickRateManager().isFrozen()) {
			return;
		}
		Frame f = current;
		Set<UUID> seen = new HashSet<>();
				boolean positionsTick = tick % 2 == 0;
		for (int i = 0; i < RECORDERS.size(); i++) {
			ServerLevel level = RECORDER_LEVELS.get(i);
			Vec3 c = RECORDERS.get(i);
			double r = radius();
			for (Entity e : level.getEntities((Entity) null, new AABB(c, c).inflate(r), x -> x.isAlive() && followed(x))) {
				UUID id = e.getUUID();
				if (!seen.add(id)) {
					continue;
				}
				Snap now = snapOf(e);
				Snap before = LAST.get(id);
				if (before == null) {
										if (!(e instanceof Player) && e.tickCount < 40) {
						if (f.born == null) {
							f.born = new ArrayList<>();
						}
						f.born.add(id);
						f.weight++;
					}
					LAST.put(id, now);
					LAST_LEVEL.put(id, level);
				} else if (positionsTick && !before.same(now)) {
					if (f.states == null) {
						f.states = new HashMap<>();
					}
					f.states.put(id, before);
					f.weight++;
					LAST.put(id, now);
				}
				if (!(e instanceof Player) && (!NBT.containsKey(id) || tick - NBT_AT.getOrDefault(id, 0) > 40)) {
					CompoundTag tag = save(e);
					if (tag != null) {
						NBT.put(id, tag);
						NBT_AT.put(id, tick);
					}
				}
				if (e instanceof ServerPlayer p) {
					int h = hashOf(p);
					Integer old = INV_HASH.get(id);
					if (old == null || old != h) {
						List<ItemStack> prev = INV_LAST.get(id);
						if (prev != null) {
							if (f.inventories == null) {
								f.inventories = new HashMap<>();
							}
							f.inventories.put(id, prev);
							f.weight += 8;
						}
						INV_LAST.put(id, inventoryOf(p));
						INV_HASH.put(id, h);
					}
				}
			}
		}
		// what was followed and is not seen any more: gone for good (died, picked up, hit...) or just out of range
		for (java.util.Iterator<Map.Entry<UUID, Snap>> it = LAST.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Snap> en = it.next();
			UUID id = en.getKey();
			if (seen.contains(id)) {
				continue;
			}
			ServerLevel level = LAST_LEVEL.get(id);
			Entity e = level == null ? null : level.getEntity(id);
			boolean gone = level != null && (e == null || !e.isAlive()) && !(e instanceof ServerPlayer);
			if (gone && NBT.get(id) != null) {
				if (f.gone == null) {
					f.gone = new ArrayList<>();
				}
				f.gone.add(new Gone(level, id, NBT.get(id)));
				f.weight += 6;
			}
			if (!(e instanceof ServerPlayer) || e == null) {
				it.remove();
				LAST_LEVEL.remove(id);
				NBT.remove(id);
				NBT_AT.remove(id);
			}
		}
		if (cfg().rewindDayTime) {
			for (int i = 0; i < RECORDER_LEVELS.size(); i++) {
				ServerLevel level = RECORDER_LEVELS.get(i);
				Long old = DAY_LAST.get(level);
				if (old != null) {
					if (f.dayTimes == null) {
						f.dayTimes = new HashMap<>();
					}
					f.dayTimes.putIfAbsent(level, old);
				}
				DAY_LAST.put(level, level.getDayTime());
			}
		}
		HISTORY.addFirst(f);
		totalWeight += f.weight;
		current = new Frame();
		int max = Math.max(20, Math.min(6000, cfg().rewindSeconds * 20));
		while (!HISTORY.isEmpty() && (HISTORY.size() > max || totalWeight > MAX_WEIGHT)) {
			totalWeight -= HISTORY.removeLast().weight;
		}
	}

	public static int secondsLeft() {
		return (HISTORY.size() + 19) / 20;
	}

	public static boolean hasHistory() {
		return !HISTORY.isEmpty();
	}

	/** Goes back this many ticks (a few per server tick makes it fast and smooth). False when there is nothing left to undo. */
	public static boolean step(ServerPlayer monk, int frames) {
		boolean any = false;
		restoring = true;
		try {
			for (int n = 0; n < frames; n++) {
				Frame f = HISTORY.pollFirst();
				if (f == null) {
					break;
				}
				totalWeight -= f.weight;
				any = true;
				undo(monk, f);
			}
		} finally {
			restoring = false;
		}
		if (!any) {
			return false;
		}
		ServerLevel level = monk.level();
		if (level.getServer().getTickCount() % 4 == 0) {
			level.sendParticles(ParticleTypes.REVERSE_PORTAL, monk.getX(), monk.getY() + 1, monk.getZ(), 10, 0.6, 0.8, 0.6, 0.05);
		}
		if (level.getServer().getTickCount() % 20 == 0) {
			level.playSound(null, monk.getX(), monk.getY(), monk.getZ(), SoundEvents.BEACON_AMBIENT, SoundSource.PLAYERS, 0.6F, 0.5F);
			monk.displayClientMessage(Component.translatable("monk.rewind.going", secondsLeft()), true);
		}
		return true;
	}

	private static void undo(ServerPlayer monk, Frame f) {
		// blocks first, newest change first, with what was inside them
		if (f.blocks != null) {
			for (int i = f.blocks.size() - 1; i >= 0; i--) {
				BlockChange b = f.blocks.get(i);
				b.level().setBlock(b.pos(), b.old(), 3);
				if (b.entity() != null) {
					BlockEntity be = b.level().getBlockEntity(b.pos());
					if (be != null) {
						be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, b.level().registryAccess(), b.entity()));
						be.setChanged();
					}
				}
			}
		}
		// what appeared during this tick disappears (dropped items, spawned mobs, shot arrows, the items a dead player dropped)
		if (f.born != null) {
			for (UUID id : f.born) {
								ServerLevel seenIn = LAST_LEVEL.get(id);
				Entity born = seenIn == null ? null : seenIn.getEntity(id);
				if (born != null && !(born instanceof Player)) {
					born.discard();
				}
				LAST.remove(id);
				LAST_LEVEL.remove(id);
				NBT.remove(id);
			}
		}
		// what vanished comes back (mobs that died, items picked up from the ground, arrows that hit)
		if (f.gone != null) {
			for (Gone g : f.gone) {
								Entity existing = g.level().getEntity(g.id());
				if (existing instanceof LivingEntity dying) {
					dying.deathTime = 0; // still there while dying: it is brought back to life in place
					dying.setHealth(Math.max(1F, dying.getMaxHealth() * 0.5F));
					LAST.put(g.id(), snapOf(dying));
					LAST_LEVEL.put(g.id(), g.level());
					continue;
				}
				if (existing != null) {
					existing.discard();
				}
				EntityType.create(TagValueInput.create(ProblemReporter.DISCARDING, g.level().registryAccess(), g.tag()), g.level(),
						EntitySpawnReason.LOAD).ifPresent(e -> {
							if (e instanceof LivingEntity l) {
								l.deathTime = 0;
								if (l.getHealth() <= 0F) {
									l.setHealth(Math.max(1F, l.getMaxHealth() * 0.5F));
								}
							}
							g.level().addFreshEntity(e);
							LAST.put(e.getUUID(), snapOf(e));
							LAST_LEVEL.put(e.getUUID(), g.level());
						});
			}
		}
		// players that died come back, with their things
		if (f.deaths != null) {
			for (Death d : f.deaths) {
				ServerPlayer p = monk.level().getServer().getPlayerList().getPlayer(d.id());
				if (p != null && !d.id().equals(monk.getUUID())) {
					bringBack(p, d.level(), d.snap());
				}
			}
		}
		if (f.inventories != null) {
			for (Map.Entry<UUID, List<ItemStack>> en : f.inventories.entrySet()) {
				ServerPlayer p = monk.level().getServer().getPlayerList().getPlayer(en.getKey());
				if (p != null && !p.getUUID().equals(monk.getUUID())) {
					List<ItemStack> list = en.getValue();
					for (int i = 0; i < list.size() && i < p.getInventory().getContainerSize(); i++) {
						p.getInventory().setItem(i, list.get(i).copy());
					}
					INV_LAST.put(p.getUUID(), inventoryOf(p));
					INV_HASH.put(p.getUUID(), hashOf(p));
					p.containerMenu.broadcastChanges();
				}
			}
		}
		// places, health and food as they were
		if (f.states != null) {
			for (Map.Entry<UUID, Snap> en : f.states.entrySet()) {
				UUID id = en.getKey();
				if (id.equals(monk.getUUID())) {
					continue; // the one who rewinds keeps their place
				}
				Snap s = en.getValue();
				ServerLevel level = LAST_LEVEL.get(id);
				Entity e = level == null ? null : level.getEntity(id);
				if (e == null) {
					continue;
				}
				place(e, s);
				LAST.put(id, s);
			}
		}
		if (f.dayTimes != null) {
			for (Map.Entry<ServerLevel, Long> en : f.dayTimes.entrySet()) {
				en.getKey().setDayTime(en.getValue());
				DAY_LAST.put(en.getKey(), en.getValue());
			}
		}
	}

	private static void place(Entity e, Snap s) {
		if (e instanceof ServerPlayer p) {
			p.teleportTo(s.x(), s.y(), s.z());
			if (s.food() >= 0) {
				p.getFoodData().setFoodLevel(s.food());
			}
			p.experienceProgress = s.xp();
			p.experienceLevel = s.level();
		} else {
			e.snapTo(s.x(), s.y(), s.z(), s.yRot(), s.xRot());
			e.setYHeadRot(s.yRot());
		}
				if (e instanceof ItemEntity item && s.count() > 0 && item.getItem().getCount() != s.count()) {
			ItemStack stack = item.getItem().copy(); // a merged or half-picked stack gets its old count back (no duplicated items)
			stack.setCount(s.count());
			item.setItem(stack);
		}
		e.setDeltaMovement(Vec3.ZERO);
		if (s.health() > 0 && e instanceof LivingEntity l && l.isAlive()) {
			l.setHealth(Math.min(l.getMaxHealth(), s.health()));
		}
	}

	private static void bringBack(ServerPlayer p, ServerLevel level, Snap s) {
		if (p.level() != level) {
			p.teleportTo(level, s.x(), s.y(), s.z(), Set.of(), s.yRot(), s.xRot(), true);
		}
		place(p, s);
		p.fallDistance = 0F;
	}

	public static void clear() {
		HISTORY.clear();
		current = new Frame();
		totalWeight = 0;
		LAST.clear();
		LAST_LEVEL.clear();
		NBT.clear();
		NBT_AT.clear();
		INV_LAST.clear();
		INV_HASH.clear();
		DAY_LAST.clear();
		RECORDERS.clear();
		RECORDER_LEVELS.clear();
	}
}
