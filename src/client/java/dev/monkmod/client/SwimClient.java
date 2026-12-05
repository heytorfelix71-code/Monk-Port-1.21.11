package dev.monkmod.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.phys.Vec3;

import dev.monkmod.ability.PassiveAbilities;
import dev.monkmod.level.AbilitySet;

/**
 * Monk swimming (water breathing abilities): faster swimming and "never sink".
 * Never sink is switched ON by double-tapping jump (one tap is enough for a monk with the fly ability, whose double tap starts flying;
 * that monk also gets it automatically on entering the water). Holding sneak (shift) sinks you while it is held (it holds the new depth when you let go); a double tap of sneak switches it OFF (you sink while it is off) and only jump
 * switches it on again. It also goes off when half of the body is out of the water. Pure movement, no potion effect.
 */
final class SwimClient {
	/** Two jump presses closer than this many ticks are a double tap. */
	private static final int DOUBLE_TAP_TICKS = 7;

	private static boolean holding;
	/** After sneak (or a high dive) the fly-ability monk doesn't get it automatically again until jump is pressed. */
	private static boolean autoBlocked;
	private static double anchorY = Double.NaN;
	private static boolean jumpWasDown;
	private static boolean sneakWasDown;
	private static long ticks;
	private static long lastJumpPress = -1000;
	private static long lastSneakPress = -1000;

	private SwimClient() {
	}

	/** After a high dive: you go down and never-sink stays off until you switch it on. */
	static void startSinking() {
		setHolding(false);
		autoBlocked = true;
	}

	private static void setHolding(boolean on) {
		if (holding == on) {
			return;
		}
		holding = on;
		anchorY = Double.NaN;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.displayClientMessage(Component.translatable(on ? "monk.swim.hold_on" : "monk.swim.hold_off"), true);
		}
	}

	private static PassiveAbilities.WaterBreathing ability() {
		AbilitySet set = ClientMonkState.abilities();
		PassiveAbilities.WaterBreathing full = set.get("water_breathing_full", PassiveAbilities.WaterBreathing.class);
		return full != null ? full : set.get("water_breathing_partial", PassiveAbilities.WaterBreathing.class);
	}

	static void tick(Minecraft client) {
		LocalPlayer player = client.player;
		if (player == null || client.isPaused()) {
			return;
		}
		ticks++;
		boolean jump = client.options.keyJump.isDown();
		boolean jumpPressed = jump && !jumpWasDown;
		jumpWasDown = jump;
		PassiveAbilities.WaterBreathing ability = ability();
		boolean sneak = player.isShiftKeyDown();
		boolean sneakPressed = sneak && !sneakWasDown;
		sneakWasDown = sneak;
		if (ability == null || !player.isInWater() || player.isPassenger() || player.getAbilities().flying || player.isSpectator()) {
			holding = false;
			autoBlocked = false;
			anchorY = Double.NaN;
			dev.monkmod.logic.MonkHooks.clientLetGo = false;
			dev.monkmod.logic.MonkHooks.clientHolding = false;
			return;
		}
		dev.monkmod.config.MonkConfig.Water water = dev.monkmod.config.MonkConfigManager.config().water;
		Vec3 motion = player.getDeltaMovement();

		// Faster swimming: a small push in the direction you are already moving (bounded, it never runs away).
		float boost = ability.params().getFloat("swim_boost");
		if (boost > 0 && (motion.horizontalDistanceSqr() > 4.0E-4 || player.isSwimming())) {
			double k = 1.0 + boost;
			motion = new Vec3(motion.x * k, player.isSwimming() ? motion.y * k : motion.y, motion.z * k);
		}

		// Faster ascent while holding jump.
		float up = ability.params().getFloat("swim_up");
		if (up > 0 && jump && !player.isShiftKeyDown() && !player.isSwimming()) {
			motion = new Vec3(motion.x, Math.min(0.6, motion.y + up), motion.z);
		}

		// Diving: swimming while looking down pushes you down harder, and the more you look down the less you drift forward
		// (looking straight down you go straight down; look a little down and you still move forward as you dive)
		if (water.diveSpeed > 0 && player.isSwimming() && !jump) {
			double pitch = player.getLookAngle().y;
			if (pitch < -0.3) {
				double t = Math.min(1.0, (-pitch - 0.3) / 0.7);
				double drift = 1.0 - 0.2 * t * t;
				motion = new Vec3(motion.x * drift, Math.max(-0.8, motion.y - water.diveSpeed * (0.3 + 0.7 * t)), motion.z * drift);
			}
		}

		// Rising: the same help the other way. Swimming while looking up pushes you up harder, and looking straight up you go straight up.
		if (water.riseSpeed > 0 && player.isSwimming() && !sneak) {
			double pitch = player.getLookAngle().y;
			if (pitch > 0.3) {
				double t = Math.min(1.0, (pitch - 0.3) / 0.7);
				double drift = 1.0 - 0.2 * t * t;
				motion = new Vec3(motion.x * drift, Math.min(0.8, motion.y + water.riseSpeed * (0.3 + 0.7 * t)), motion.z * drift);
			}
		}

		// keys that move you sideways or forwards: swimming with one of them held is moving on purpose
		boolean moveKeys = client.options.keyUp.isDown() || client.options.keyDown.isDown() || client.options.keyLeft.isDown()
				|| client.options.keyRight.isDown();

		if (ability.params().getBool("hold_depth")) {
			// at least half of the body in the water, or it is not "swimming" any more: the ability switches off
			boolean deep = player.getFluidHeight(FluidTags.WATER) >= player.getBbHeight() * 0.5;
			boolean flyMonk = ClientMonkState.abilities().has("fly");
			if (!deep) {
				holding = false;
				autoBlocked = false;
				anchorY = Double.NaN;
			} else {
				if (sneakPressed) {
					if (ticks - lastSneakPress <= DOUBLE_TAP_TICKS) { // two taps of sneak, like the two of jump that switch it on: you sink again
						lastSneakPress = -1000;
						setHolding(false);
						autoBlocked = true;
					} else {
						lastSneakPress = ticks;
					}
				}
				if (jumpPressed) {
					if (flyMonk) {
						autoBlocked = false;
						setHolding(true);
					} else if (ticks - lastJumpPress <= DOUBLE_TAP_TICKS) {
						lastJumpPress = -1000;
						setHolding(true);
					} else {
						lastJumpPress = ticks;
					}
				}
				if (flyMonk && !autoBlocked && !holding && !sneak) {
					setHolding(true); // with the fly ability it is automatic, as it always was
				}
			}
			dev.monkmod.logic.MonkHooks.clientLetGo = !holding;
			dev.monkmod.logic.MonkHooks.clientHolding = holding;
			if (!holding) {
				if (sneak && !jump && !player.onGround() && water.sinkSpeed > 0) {
					motion = new Vec3(motion.x, Math.max(-0.6, motion.y - water.sinkSpeed), motion.z);
				}
			} else if (sneak && !jump && !player.onGround()) {
				// shift held: you sink for as long as it is held (the ability stays on); on release the new depth is the one that is held
				if (water.sinkSpeed > 0) {
					motion = new Vec3(motion.x, Math.max(-0.6, motion.y - water.sinkSpeed), motion.z);
				}
				anchorY = player.getY();
			} else if (jump || player.onGround() || (player.isSwimming() && moveKeys)) {
				// moving on purpose: follow. A swimmer who lets go of the movement keys keeps the depth (the swimming pose used to hold
				// on for a while and let you sink slowly, which looked like "never sink" had switched off)
				anchorY = player.getY();
			} else {
				if (Double.isNaN(anchorY)) {
					anchorY = player.getY();
				}
				double dy = Math.max(-0.1, Math.min(0.1, anchorY - player.getY()));
				motion = new Vec3(motion.x, dy, motion.z);
			}
		}
		player.setDeltaMovement(motion);
	}
}
