package dev.monkmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import dev.monkmod.config.MonkConfigManager;
import dev.monkmod.network.BlinkPayload;

/** Hold the Blink key to aim (particles show where you will land), release to teleport. */
final class BlinkClient {
	private static final DustParticleOptions BLOCKED = new DustParticleOptions(0x800000, 1.0F);

	private static boolean wasDown;
	/** Sneak was pressed while aiming: this blink is cancelled until the key is released. */
	private static boolean cancelled;
	private static int cooldown;
	/** Shift is held while aiming (and the setting is on): the blink goes down to the free space below. */
	private static boolean belowMode;
	private static boolean shiftWas;
	private static long lastShiftTap = -1000;

	private BlinkClient() {
	}

	/** The server teleported us: only now the blink sound plays (out of range / refused blinks stay silent). */
	static void onDone(dev.monkmod.network.BlinkDonePayload p) {
		MeditationClient.restartEmote();
		Minecraft client = Minecraft.getInstance();
		ClientLevel level = client.level;
		dev.monkmod.config.MonkConfig.Blink cfg = MonkConfigManager.config().blink;
		float volume = cfg.sound ? Math.max(0, Math.min(100, cfg.soundVolume)) / 100.0F : 0.0F;
		if (level == null) {
			return;
		}
		if (cfg.cameraEffect) {
			BlinkCamera.start(cfg.cameraEffectIntensity);
		}
		if (cfg.teleportParticles) {
			teleportParticles(level, p, Math.max(1, Math.min(10, cfg.teleportParticleIntensity)));
		}
		if (volume <= 0) {
			return;
		}
		level.playLocalSound(p.fx(), p.fy(), p.fz(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, volume, 1.0F, false);
		level.playLocalSound(p.tx(), p.ty(), p.tz(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, volume, 1.0F, false);
	}

	/**
	 * The purple particles of an enderman teleporting, where you leave (swirling out) and where you arrive (swirling in), plus a few along
	 * the way. Spawned on this client only: nobody else sees them. intensity 1 to 10.
	 */
	private static void teleportParticles(ClientLevel level, dev.monkmod.network.BlinkDonePayload p, int intensity) {
		net.minecraft.util.RandomSource rnd = level.getRandom();
		burst(level, rnd, p.fx(), p.fy(), p.fz(), intensity * 8);
		burst(level, rnd, p.tx(), p.ty(), p.tz(), intensity * 8);
		Vec3 from = new Vec3(p.fx(), p.fy() + 1.0, p.fz());
		Vec3 to = new Vec3(p.tx(), p.ty() + 1.0, p.tz());
		double length = from.distanceTo(to);
		int points = (int) Math.min(24, length / 2.0);
		for (int i = 1; i < points; i++) {
			Vec3 at = from.lerp(to, i / (double) points);
			for (int k = 0; k < 1 + intensity / 3; k++) {
				level.addParticle(net.minecraft.core.particles.ParticleTypes.PORTAL, at.x + (rnd.nextDouble() - 0.5) * 0.6, at.y + (rnd.nextDouble() - 0.5) * 0.8,
						at.z + (rnd.nextDouble() - 0.5) * 0.6, (rnd.nextDouble() - 0.5) * 0.4, rnd.nextDouble() * 0.3, (rnd.nextDouble() - 0.5) * 0.4);
			}
		}
	}

	private static void burst(ClientLevel level, net.minecraft.util.RandomSource rnd, double x, double y, double z, int count) {
		for (int i = 0; i < count; i++) {
			level.addParticle(net.minecraft.core.particles.ParticleTypes.PORTAL, x + (rnd.nextDouble() - 0.5) * 0.7, y + rnd.nextDouble() * 1.9 - 0.2,
					z + (rnd.nextDouble() - 0.5) * 0.7, (rnd.nextDouble() - 0.5) * 2.0, -rnd.nextDouble(), (rnd.nextDouble() - 0.5) * 2.0);
		}
		for (int i = 0; i < count / 4; i++) {
			level.addParticle(net.minecraft.core.particles.ParticleTypes.REVERSE_PORTAL, x + (rnd.nextDouble() - 0.5) * 0.6, y + rnd.nextDouble() * 1.8,
					z + (rnd.nextDouble() - 0.5) * 0.6, (rnd.nextDouble() - 0.5) * 0.2, rnd.nextDouble() * 0.1, (rnd.nextDouble() - 0.5) * 0.2);
		}
	}

		/** The point the screen shows under the crosshair when it is farther than what this client has as blocks (or nothing was found). */
	private static Vec3 aimTarget(LocalPlayer player, ClientLevel level, Vec3 near) {
		if (!MonkConfigManager.config().blink.screenDepthAim || !AimDepth.usable()) {
			return null;
		}
		Vec3 p = AimDepth.point();
		if (p == null) {
			return null;
		}
		double d = player.getEyePosition().distanceTo(p);
		if (d > MonkControls.blinkDistance() + 0.5 || d > ClientMonkState.blinkRange() + 0.5) {
			return null;
		}
		return near == null || d > seen() ? p : null;
	}

	private static boolean depthHinted;
	private static long lastPortalTap = -1000;

	/** Shift + G opens the shadow portal menu: on the second press within about half a second (the setting "double press"), or at once when that is off. */
	private static boolean portalAsked(ClientLevel level) {
		if (!MonkConfigManager.config().portal.doubleTap) {
			return true;
		}
		long now = level.getGameTime();
		if (now - lastPortalTap <= 10) {
			lastPortalTap = -1000;
			return true;
		}
		lastPortalTap = now; // the first press: it only cancels the blink, as Shift + G always did
		return false;
	}

	static void tick(Minecraft client) {
		AimDepth.tick(client);
		if (client.isPaused()) {
			return;
		}
		if (cooldown > 0) {
			cooldown--;
		}
		LocalPlayer player = client.player;
		ClientLevel level = client.level;
		if (player == null || level == null || client.screen != null || !ClientMonkState.abilities().has("blink")) {
			wasDown = false;
			shiftWas = false;
			BlinkShadow.clear();
			return;
		}
		boolean down = MonkModClient.blinkKey.isDown();
		boolean shift = client.options.keyShift.isDown();
		boolean shiftPress = shift && !shiftWas;
		shiftWas = shift;
		boolean shiftDownMode = MonkConfigManager.config().blink.shiftDown;
		AimDepth.want(down && !shift);
		if (!down) {
			BlinkShadow.clear();
			if (cancelled) {
				cancelled = false;
				wasDown = false;
				return;
			}
		} else if (!wasDown && client.options.keyShift.isDown() && ClientMonkState.abilities().has("shadow_portal") && portalAsked(level)) {
			// Shift + Blink: the shadow portal menu
			cancelled = true;
			wasDown = true;
			BlinkShadow.clear();
			client.setScreen(new MonkPortalScreen());
			return;
		} else if (cancelled || (!wasDown && shift) || (shift && !shiftDownMode)) {
			cancelled = true; // shift held when the key went down (or, with the setting off, any tap of it) cancels the blink until the key is released
			wasDown = true;
			belowMode = false;
			BlinkShadow.clear();
			return;
		} else if (shift) {
			// shift pressed AFTER the blink key: two quick taps cancel; held, the blink goes down to the free space below (the roof of a house, back inside)
			long now = level.getGameTime();
			if (shiftPress) {
				if (now - lastShiftTap <= 7) {
					lastShiftTap = -1000;
					cancelled = true;
					wasDown = true;
					belowMode = false;
					BlinkShadow.clear();
					return;
				}
				lastShiftTap = now;
			}
			belowMode = true;
		} else {
			belowMode = false;
		}
		if (down) {
			dev.monkmod.config.MonkConfig.Blink cfg = MonkConfigManager.config().blink;
			boolean particles = cfg.previewMode != dev.monkmod.config.MonkConfig.PreviewMode.OFF;
			boolean shadow = cfg.shadowMode != dev.monkmod.config.MonkConfig.ShadowMode.OFF;
			Vec3 near = particles || shadow ? (belowMode ? belowTarget(player, level) : findTarget(player, level)) : null;
			Vec3 aimed = belowMode ? null : aimTarget(player, level, near);
			Vec3 target = aimed != null ? aimed : near;
			BlinkShadow.farOk = aimed != null;
			if (particles) {
				preview(player, level, target);
			}
			BlinkShadow.update(player, shadow ? target : null, 1.0F - cooldown / 20.0F);
		} else if (wasDown && cooldown == 0) {
			boolean below = belowMode;
			belowMode = false;
			Vec3 nearT = below ? belowTarget(player, level) : findTarget(player, level);
			Vec3 aimedT = below ? null : aimTarget(player, level, nearT);
			if (aimedT != null && ClientPlayNetworking.canSend(dev.monkmod.network.BlinkAimPayload.TYPE)) {
				ClientPlayNetworking.send(new dev.monkmod.network.BlinkAimPayload(aimedT.x, aimedT.y, aimedT.z));
				cooldown = ClientMonkState.blinkCooldown();
				wasDown = down;
				return;
			}
			Vec3 target = nearT;
			if (target != null && ClientPlayNetworking.canSend(BlinkPayload.TYPE)) {
				Vec3 from = player.position();
				ClientPlayNetworking.send(new BlinkPayload(target.x, target.y, target.z));
				cooldown = ClientMonkState.blinkCooldown();
				// the sound plays when the server confirms the blink (onDone), never for a refused one
			} else if (target == null && !below && ClientPlayNetworking.canSend(dev.monkmod.network.BlinkFarPayload.TYPE)) {
				// nothing found on this client (far, or ground the client does not have): the server looks for the spot
				// aiming at land beyond the loaded chunks (far horizon, Voxy): the server looks for the spot
				Vec3 aim = CrosshairAim.look(player, 1.0F).scale(MonkControls.blinkDistance());
				ClientPlayNetworking.send(new dev.monkmod.network.BlinkFarPayload(aim.x, aim.y, aim.z));
				cooldown = ClientMonkState.blinkCooldown();
			}
		}
		wasDown = down;
	}

	/**
	 * Shift held while aiming: the nearest spot BELOW where there is room to stand (and ground to stand on), through the roof or floor you are on - from the top of a
	 * house back into it. Looks straight down from here (also from the middle of a block, if the exact spot does not fit), as far as the blink goes. Null if there is none.
	 */
	private static Vec3 belowTarget(LocalPlayer player, ClientLevel level) {
		double range = Math.min(48.0, Math.min(MonkControls.blinkDistance(), ClientMonkState.blinkRange()) - 0.5);
		double x = player.getX();
		double z = player.getZ();
		double[][] columns = {{x, z}, {Math.floor(x) + 0.5, Math.floor(z) + 0.5}};
		int top = net.minecraft.util.Mth.floor(player.getY()) - 1;
		int bottom = Math.max(net.minecraft.util.Mth.floor(player.getY() - range), level.getMinY());
		for (int y = top; y >= bottom; y--) {
			for (double[] c : columns) {
				net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(c[0] - 0.3, y, c[1] - 0.3, c[0] + 0.3, y + 1.8, c[1] + 0.3);
				if (!level.noCollision(player, box)) {
					continue;
				}
				BlockPos under = new BlockPos(net.minecraft.util.Mth.floor(c[0]), y - 1, net.minecraft.util.Mth.floor(c[1]));
				BlockPos feet = under.above();
				if (level.getBlockState(under).isFaceSturdy(level, under, Direction.UP) && level.getFluidState(feet).isEmpty() && level.getFluidState(feet.above()).isEmpty()) {
					return new Vec3(c[0], y, c[1]);
				}
			}
		}
		return null;
	}

	/** All preview particles are spawned on this client only: nobody else sees them. */
	private static void preview(LocalPlayer player, ClientLevel level, Vec3 target) {
		dev.monkmod.config.MonkConfig.Blink cfg = MonkConfigManager.config().blink;
		RandomSource random = level.getRandom();
		if (target == null) {
			Vec3 point = aimPoint(player, level);
			level.addParticle(BLOCKED, point.x, point.y, point.z, 0, 0, 0);
			return;
		}
		int color = cfg.previewColor & 0xFFFFFF;
		int density = Math.max(1, cfg.previewDensity);
		float chance = 1.0F - cooldown / 20.0F;
		DustParticleOptions main = new DustParticleOptions(color, 1.0F);
		switch (cfg.previewMode) {
			case DOT -> {
				if (random.nextFloat() < chance) {
					level.addParticle(new DustParticleOptions(color, 0.6F), target.x, target.y + 0.1, target.z, 0, 0, 0);
				}
			}
			case LINE -> {
				// A thrown-arc line from beside your right hand to the landing spot. It starts off to the side and
				// bends upward, so it never crosses the crosshair, and skips the part right in front of your eyes.
				Vec3 eye = player.getEyePosition();
				Vec3 look = CrosshairAim.look(player, 1.0F);
				Vec3 right = new Vec3(-look.z, 0, look.x);
				right = right.lengthSqr() < 1.0E-4 ? new Vec3(1, 0, 0) : right.normalize();
				Vec3 from = eye.add(0, -0.55, 0).add(right.scale(0.45)).add(look.scale(0.5));
				Vec3 to = target.add(0, 0.1, 0);
				double length = from.distanceTo(to);
				double lift = Math.min(12.0, length * Math.max(0, Math.min(100, cfg.previewCurve)) / 100.0 * 0.3);
				int steps = Math.min(400, Math.max(2, (int) (length * density / 2.0)));
				DustParticleOptions small = new DustParticleOptions(color, 0.5F);
				for (int i = 1; i <= steps; i++) {
					double t = i / (double) steps;
					Vec3 p = from.lerp(to, t).add(0, lift * 4.0 * t * (1.0 - t), 0);
					if (p.distanceToSqr(eye) < 4.0) {
						continue; // too close: it would cover the view
					}
					if (random.nextFloat() < chance) {
						level.addParticle(small, p.x, p.y, p.z, 0, 0, 0);
					}
				}
			}
			default -> {
				DustParticleOptions dim = new DustParticleOptions(darker(color), 0.8F);
				for (int j = 0; j < density; j++) {
					for (int i = 0; i <= 2; i++) {
						if (random.nextFloat() < chance) {
							level.addParticle(main, target.x + random.nextGaussian() * 0.2, target.y + i + random.nextGaussian() * 0.2,
									target.z + random.nextGaussian() * 0.2, 0, 0, 0);
						}
					}
				}
				for (int i = 0; i < density + 2; i++) {
					if (random.nextFloat() < chance) {
						level.addParticle(dim, target.x, target.y + random.nextFloat() * 2.0, target.z, 0, 0, 0);
					}
				}
			}
		}
	}

	private static int darker(int rgb) {
		return ((rgb >> 17 & 0x7F) << 16) | ((rgb >> 9 & 0x7F) << 8) | (rgb >> 1 & 0x7F);
	}

	/**
	 * Aiming at a wall or hill from below: land on its top when that spot is inside the blink range
	 * (Blink > "climb walls"). Only without mid-air targets.
	 */
	private static Vec3 climb(LocalPlayer player, ClientLevel level) {
		dev.monkmod.config.MonkConfig.Blink cfg = MonkConfigManager.config().blink;
		if (!cfg.climbWalls || cfg.climbHeight <= 0) {
			return null;
		}
		Vec3 eye = player.getEyePosition();
		// walls (side faces) and ceilings / tree canopies above you (bottom face): land on top of that block
		BlockHitResult hit = clipSeen(player, level, MonkControls.blinkDistance(), ClipContext.Fluid.NONE);
		if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() == Direction.UP) {
			return null;
		}
		BlockPos column = hit.getBlockPos();
		for (int dy = 1; dy <= cfg.climbHeight; dy++) {
			BlockPos above = column.above(dy);
			if (!level.getBlockState(above).getCollisionShape(level, above).isEmpty()) {
				continue;
			}
			BlockPos below = above.below();
			VoxelShape floor = level.getBlockState(below).getCollisionShape(level, below);
			double y = below.getY() + (floor.isEmpty() ? 0.0 : floor.max(Direction.Axis.Y));
			Vec3 spot = fits(player, level, new Vec3(column.getX() + 0.5, y, column.getZ() + 0.5));
			if (spot == null) {
				continue; // a gap too small to stand in (overhang): keep looking higher
			}
			if (eye.distanceTo(spot) > ClientMonkState.blinkRange() + 0.5) {
				return null; // the top is too far: no free ride
			}
			return spot;
		}
		return null;
	}

	/**
	 * Aiming just over the top of something tall (a tree, a pillar, a wall top): the aim line passes a little above
	 * its top and goes on; land on that top. Only for tops at least 2 blocks above your feet, so flat ground is not affected.
	 */
	private static Vec3 overTop(LocalPlayer player, ClientLevel level) {
		dev.monkmod.config.MonkConfig.Blink cfg = MonkConfigManager.config().blink;
		if (!cfg.landOnTops) {
			return null;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 dir = CrosshairAim.look(player, 1.0F);
		double max = MonkControls.blinkDistance();
		BlockHitResult hit = clipSeen(player, level, max, ClipContext.Fluid.NONE);
		double limit = hit.getType() == HitResult.Type.MISS ? max : eye.distanceTo(hit.getLocation());
		// a top farther than the blink range is never used, and past the loaded chunks there are no blocks:
		// without this, a 1,000,000-block aim walked 2 million spots every tick
		limit = Math.min(limit, Math.min(seen(), ClientMonkState.blinkRange() + 1.0));
		double tolerance = Math.max(0.5, cfg.topTolerance);
		for (double d = 1.5; d < limit; d += 0.5) {
			Vec3 at = eye.add(dir.scale(d));
			BlockPos pos = BlockPos.containing(at);
			for (int down = 1; down <= (int) Math.ceil(tolerance) + 1; down++) {
				BlockPos below = pos.below(down);
				VoxelShape shape = level.getBlockState(below).getCollisionShape(level, below);
				if (shape.isEmpty()) {
					continue;
				}
				double top = below.getY() + shape.max(Direction.Axis.Y);
				if (at.y - top > tolerance || top < player.getY() + 2.0) {
					break;
				}
				Vec3 spot = fits(player, level, new Vec3(below.getX() + 0.5, top, below.getZ() + 0.5));
				if (spot != null && eye.distanceTo(spot) <= ClientMonkState.blinkRange() + 0.5) {
					return spot;
				}
				break;
			}
		}
		return null;
	}

	/** The aim line finds no block in the loaded chunks and goes on into chunks this client does not have. */
	private static boolean pastLoaded(LocalPlayer player, ClientLevel level) {
		Vec3 eye = player.getEyePosition();
		Vec3 dir = CrosshairAim.look(player, 1.0F);
		double max = MonkControls.blinkDistance();
		BlockHitResult hit = clipSeen(player, level, max, ClipContext.Fluid.ANY);
		if (hit.getType() != HitResult.Type.MISS) {
			return false;
		}
		for (double d = 8; d <= max; d += 8) {
			Vec3 at = eye.add(dir.scale(d));
			if (at.y < level.getMinY()) {
				return false;
			}
			if (at.y > level.getMaxY()) {
				return max > seen(); // aiming into the sky far away: the server lands you on the ground at the blink distance
			}
			if (!level.hasChunk(net.minecraft.core.SectionPos.blockToSectionCoord(at.x), net.minecraft.core.SectionPos.blockToSectionCoord(at.z))) {
				return true;
			}
		}
		return false;
	}

	/** How far this client has blocks (render distance plus a margin); past that a raycast only walks empty, unloaded space. */
	private static double seen() {
		Minecraft mc = Minecraft.getInstance();
		int chunks = Math.max(mc.options.renderDistance().get(), mc.options.getEffectiveRenderDistance()) + 3;
		return chunks * 16.0 * 1.5;
	}

	/** The aim raycast, cut at the loaded area: aiming 1,000,000 blocks away no longer walks a million blocks each tick. */
	private static BlockHitResult clipSeen(LocalPlayer player, ClientLevel level, double max, ClipContext.Fluid fluid) {
		Vec3 eye = player.getEyePosition();
		Vec3 to = eye.add(CrosshairAim.look(player, 1.0F).scale(Math.min(max, seen())));
		return clipThrough(player, level, eye, to, fluid);
	}

	/**
	 * The aim raycast that goes THROUGH thin barriers (Blink > "pass through barriers"): iron bars, glass, doors, open trapdoors, and closed trapdoors and
	 * beds when there is a hole of 2 blocks under (or over) them with something to stand on within about 3 blocks. What is found beyond is the target.
	 */
	private static BlockHitResult clipThrough(LocalPlayer player, ClientLevel level, Vec3 from, Vec3 to, ClipContext.Fluid fluid) {
		BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, fluid, player));
		Vec3 span = to.subtract(from);
		if (!MonkConfigManager.config().blink.passThroughBarriers || span.lengthSqr() < 1.0E-8) {
			return hit;
		}
		Vec3 unit = span.normalize();
		for (int i = 0; i < 8 && hit.getType() == HitResult.Type.BLOCK; i++) {
			BlockPos pos = hit.getBlockPos();
			net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
			Direction face = hit.getDirection();
			if (!thin(level, pos, state, face)) {
				return hit;
			}
			// the point where the ray leaves this block, then on from there
			Vec3 at = hit.getLocation();
			double exit = Double.MAX_VALUE;
			for (Direction.Axis axis : Direction.Axis.values()) {
				double u = axis.choose(unit.x, unit.y, unit.z);
				double p = axis.choose(at.x, at.y, at.z);
				double cell = axis.choose(pos.getX(), pos.getY(), pos.getZ());
				if (Math.abs(u) > 1.0E-9) {
					exit = Math.min(exit, Math.max(0.0, ((u > 0 ? cell + 1.0 : cell) - p) / u));
				}
			}
			Vec3 next = at.add(unit.scale(exit + 0.02));
			if (next.distanceToSqr(from) >= span.lengthSqr()) {
				return BlockHitResult.miss(to, Direction.getApproximateNearest(span.x, span.y, span.z), BlockPos.containing(to));
			}
			BlockHitResult after = level.clip(new ClipContext(next, to, ClipContext.Block.COLLIDER, fluid, player));
			if (face.getAxis() == Direction.Axis.Y && !state.is(net.minecraft.tags.BlockTags.DOORS) && !(state.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock)
					&& !state.is(net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags.GLASS_BLOCKS) && !state.is(net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags.GLASS_PANES)
					&& !state.is(net.minecraft.tags.BlockTags.FENCE_GATES)
					&& (after.getType() != HitResult.Type.BLOCK || Math.abs(after.getBlockPos().getY() - pos.getY()) > 4)) {
				return hit; // through a trapdoor / bed: only when there is something to stand on within about 3 blocks, else it is solid
			}
			hit = after;
		}
		return hit;
	}

	private static boolean empty(ClientLevel level, BlockPos p) {
		return level.getBlockState(p).getCollisionShape(level, p).isEmpty();
	}

	/**
	 * Whether the aim goes through this block. A "wall" (bars, glass, doors, gates, open trapdoors) only when there is free space right behind it, and a "floor / lid"
	 * (closed trapdoors, beds, composters, cauldrons, hoppers, carpets) only seen from above or below with a hole of 2 free blocks beyond. Otherwise it is solid, as before.
	 */
	private static boolean thin(ClientLevel level, BlockPos pos, net.minecraft.world.level.block.state.BlockState state, Direction face) {
		BlockPos one = pos.relative(face.getOpposite());
		boolean trapdoor = state.is(net.minecraft.tags.BlockTags.TRAPDOORS);
		boolean open = trapdoor && state.hasProperty(net.minecraft.world.level.block.TrapDoorBlock.OPEN) && state.getValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN);
		if (state.is(net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags.GLASS_BLOCKS) || state.is(net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags.GLASS_PANES)
				|| state.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock || state.is(net.minecraft.tags.BlockTags.DOORS)
				|| state.is(net.minecraft.tags.BlockTags.FENCE_GATES) || open) {
			return empty(level, one);
		}
		boolean lid = trapdoor || state.is(net.minecraft.tags.BlockTags.BEDS) || state.is(net.minecraft.world.level.block.Blocks.COMPOSTER) || state.is(net.minecraft.world.level.block.Blocks.HOPPER)
				|| state.is(net.minecraft.tags.BlockTags.CAULDRONS) || state.is(net.minecraft.tags.BlockTags.WOOL_CARPETS) || state.is(net.minecraft.world.level.block.Blocks.MOSS_CARPET);
		if (lid && face.getAxis() == Direction.Axis.Y) {
			return empty(level, one) && empty(level, one.relative(face.getOpposite()));
		}
		return false;
	}

	static double seenDistance() {
		return seen();
	}

	private static Vec3 aimPoint(LocalPlayer player, ClientLevel level) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(CrosshairAim.look(player, 1.0F).scale(MonkControls.blinkDistance()));
		BlockHitResult hit = clipSeen(player, level, MonkControls.blinkDistance(), ClipContext.Fluid.NONE);
		return hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
	}

	/**
	 * Feet position to land on, or null. Unless the server allows mid-air targets, the spot must have a
	 * block (or water) under it; when aiming at nothing, the ground below the aim point is searched.
	 */
	static Vec3 findTarget(LocalPlayer player, ClientLevel level) {
		if (!ClientMonkState.blinkAllowAir()) {
			Vec3 over = overTop(player, level);
			if (over != null) {
				return over;
			}
			Vec3 top = climb(player, level);
			if (top != null) {
				return top;
			}
		}
		Vec3 r = rawTarget(player, level);
		if (r == null || ClientMonkState.blinkAllowAir()) {
			return r;
		}
		AABB box = player.getBoundingBox().move(r.subtract(player.position()));
		if (dev.monkmod.network.MonkNetwork.hasGround(player, level, box)) {
			return r;
		}
		int depth = ClientMonkState.groundSearchDepth();
		if (depth <= 0) {
			return null;
		}
		BlockHitResult down = level.clip(new ClipContext(r.add(0, 0.01, 0), r.subtract(0, depth, 0),
				ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, player));
		if (down.getType() != HitResult.Type.BLOCK || down.getDirection() != Direction.UP) {
			return null;
		}
		Vec3 ground = fits(player, level, down.getLocation());
		if (ground == null || player.getEyePosition().distanceTo(ground) > ClientMonkState.blinkRange() + 2.5) {
			return null;
		}
		return ground;
	}

	private static Vec3 rawTarget(LocalPlayer player, ClientLevel level) {
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(CrosshairAim.look(player, 1.0F).scale(MonkControls.blinkDistance()));
		BlockHitResult hit = clipSeen(player, level, MonkControls.blinkDistance(), ClipContext.Fluid.NONE);
		if (hit.getType() == HitResult.Type.BLOCK) {
			BlockPos pos = hit.getBlockPos();
			Direction face = hit.getDirection();
			VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
			double top = shape.isEmpty() ? 0.0 : shape.max(Direction.Axis.Y);
			// Stairs: land ON the step that was aimed at (its own height there), not on the top of the block or in front of it
			if (level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.StairBlock) {
				Vec3 hp = hit.getLocation();
				for (double inward : new double[] {0.3, 0.0, 0.5}) {
					double sx = hp.x - face.getStepX() * inward;
					double sz = hp.z - face.getStepZ() * inward;
					double h = stepHeight(shape, sx - pos.getX(), sz - pos.getZ());
					if (h >= 0.0) {
						Vec3 onStep = fits(player, level, new Vec3(sx, pos.getY() + h, sz));
						if (onStep != null) {
							return onStep;
						}
					}
				}
			}
			// Aiming at the upper half of a wall: climb on top of it.
			if (face.getAxis() != Direction.Axis.Y && hit.getLocation().y > pos.getY() + top / 2.0) {
				Vec3 onTop = fits(player, level, new Vec3(pos.getX() + 0.5, pos.getY() + top, pos.getZ() + 0.5));
				if (onTop != null) {
					return onTop;
				}
			}
			if (face == Direction.UP) {
				Vec3 onFace = fits(player, level, new Vec3(hit.getLocation().x, pos.getY() + top, hit.getLocation().z));
				if (onFace != null) {
					return onFace;
				}
			}
			BlockPos side = pos.relative(face);
			Vec3 r = fits(player, level, Vec3.atBottomCenterOf(side));
			if (r == null) {
				r = fits(player, level, Vec3.atBottomCenterOf(side.below()));
			}
			return r;
		}
		Vec3 r = fits(player, level, end);
		if (r == null) {
			BlockPos p = BlockPos.containing(end);
			r = fits(player, level, Vec3.atBottomCenterOf(p));
			if (r == null) {
				r = fits(player, level, Vec3.atBottomCenterOf(p.below()));
			}
		}
		return r;
	}

	/** The height of the block's shape right at this point of the block (0..1 each), or -1 where there is nothing: a stair step is lower than the block. */
	private static double stepHeight(VoxelShape shape, double lx, double lz) {
		double best = -1.0;
		for (AABB box : shape.toAabbs()) {
			if (lx >= box.minX - 1.0E-3 && lx <= box.maxX + 1.0E-3 && lz >= box.minZ - 1.0E-3 && lz <= box.maxZ + 1.0E-3) {
				best = Math.max(best, box.maxY);
			}
		}
		return best;
	}

	private static Vec3 fits(LocalPlayer player, ClientLevel level, Vec3 feet) {
		AABB box = player.getBoundingBox().move(feet.subtract(player.position()));
		if (level.noCollision(player, box)) {
			return feet;
		}
		// inside a stair step, a slab or a carpet: step up onto it (stairs and half blocks are climbed, not refused)
		for (double dy = 0.125; dy <= 1.0; dy += 0.125) {
			if (level.noCollision(player, box.move(0, dy, 0))) {
				return feet.add(0, dy, 0);
			}
		}
		return null;
	}
}
