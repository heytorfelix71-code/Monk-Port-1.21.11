package dev.monkmod.client;

import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import dev.monkmod.MonkMod;
import dev.monkmod.ability.PassiveAbilities;
import dev.monkmod.config.MonkConfig;
import dev.monkmod.config.MonkConfigManager;
import dev.monkmod.network.FlySpeedPayload;
import dev.monkmod.network.NightVisionPayload;
import dev.monkmod.network.StareTogglePayload;
import dev.monkmod.network.TimeStopPayload;

/**
 * Mouse wheel and key controls of the monk abilities:
 * Blink key + wheel = blink distance, Sprint key (Ctrl) + wheel = running bonus, Jump key (Space) + wheel
 * = flight speed (while flying). Only one of them reacts at a time, in that order of priority, so the
 * wheel never changes two things at once. Each one also has optional plain keys (unbound by default).
 */
public final class MonkControls {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final float VANILLA_FLY = 0.05F;

	/** Saved in config/monk/client.json. */
	private static final class Saved {
		float runScale = 1.0F;
		float blinkDistance = -1.0F;
	}

	private static Saved saved = new Saved();
	private static boolean dirty;
	private static int saveDelay;

	private MonkControls() {
	}

	private static MonkConfig.Controls cfg() {
		return MonkConfigManager.config().controls;
	}

	// ------------------------------------------------------------------ values

	public static float runScale() {
		return Math.min(saved.runScale, ClientMonkState.runScaleMax());
	}

	/** Chosen blink distance, inside [min, range] of the server. */
	public static float blinkDistance() {
		float max = ClientMonkState.blinkRange();
		float min = Math.min(ClientMonkState.blinkMinRange(), max);
		float d = saved.blinkDistance <= 0 ? max : saved.blinkDistance;
		return Math.max(min, Math.min(max, d));
	}

	// ------------------------------------------------------------------ init / persistence

	static void init() {
		Path path = MonkConfigManager.dir().resolve("client.json");
		if (Files.exists(path)) {
			try (Reader r = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
				Saved s = GSON.fromJson(r, Saved.class);
				if (s != null) {
					saved = s;
				}
			} catch (Exception e) {
				MonkMod.LOGGER.warn("Could not read config/monk/client.json: {}", e.getMessage());
			}
		}
		if (!Float.isFinite(saved.runScale)) {
			saved.runScale = 1.0F;
		}
		PassiveAbilities.installRunScale(MonkControls::runScale);
	}

	private static void markDirty() {
		dirty = true;
		saveDelay = 40;
	}

	private static void save() {
		dirty = false;
		try {
			Files.createDirectories(MonkConfigManager.dir());
			try (Writer w = Files.newBufferedWriter(MonkConfigManager.dir().resolve("client.json"), StandardCharsets.UTF_8)) {
				GSON.toJson(saved, w);
			}
		} catch (Exception e) {
			MonkMod.LOGGER.warn("Could not write config/monk/client.json: {}", e.getMessage());
		}
	}

	// ------------------------------------------------------------------ input

	private static boolean useWasDown;

	/** Time stopped by you: right click on an arrow (or anything thrown) hanging in the air grabs it. */
	private static void catchFrozen(Minecraft client, LocalPlayer player) {
		boolean down = client.options.keyUse.isDown();
		boolean pressed = down && !useWasDown;
		useWasDown = down;
		if (!pressed || client.screen != null || client.level == null || !client.level.tickRateManager().isFrozen()
				|| !ClientMonkState.abilities().has("time_stop")) {
			return;
		}
		net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		net.minecraft.world.phys.Vec3 end = eye.add(CrosshairAim.look(player, 1.0F).scale(6.0));
		net.minecraft.world.entity.Entity best = null;
		double bestDist = Double.MAX_VALUE;
		for (net.minecraft.world.entity.Entity e : client.level.getEntities(player, new net.minecraft.world.phys.AABB(eye, end).inflate(1.0),
				x -> x instanceof net.minecraft.world.entity.projectile.Projectile && x.isAlive())) {
			java.util.Optional<net.minecraft.world.phys.Vec3> hit = e.getBoundingBox().inflate(0.35).clip(eye, end);
			if (hit.isPresent() && eye.distanceToSqr(hit.get()) < bestDist) {
				bestDist = eye.distanceToSqr(hit.get());
				best = e;
			}
		}
		if (best != null && ClientPlayNetworking.canSend(dev.monkmod.network.CatchFrozenPayload.TYPE)) {
			ClientPlayNetworking.send(new dev.monkmod.network.CatchFrozenPayload(best.getId()));
			player.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
		}
	}

	static void tick(Minecraft client) {
		if (dirty && --saveDelay <= 0) {
			save();
		}
		LocalPlayer player = client.player;
		if (player == null) {
			return;
		}
		MobSense.tick(client);
		catchFrozen(client, player);
		while (MonkModClient.nightVisionKey.consumeClick()) {
			if (ClientMonkState.abilities().has("night_vision") && ClientPlayNetworking.canSend(NightVisionPayload.TYPE)) {
				ClientPlayNetworking.send(NightVisionPayload.INSTANCE);
			}
		}
		while (MonkModClient.timeStopKey.consumeClick()) {
			if (ClientMonkState.abilities().has("time_stop") && client.level != null && client.level.tickRateManager().isFrozen()
					&& (client.hasShiftDown() || client.options.keyShift.isDown())) {
				// Shift + the key with time stopped: start / pause / continue the rewind
				if (ClientPlayNetworking.canSend(dev.monkmod.network.RewindTogglePayload.TYPE)) {
					ClientPlayNetworking.send(dev.monkmod.network.RewindTogglePayload.INSTANCE);
				}
			} else if (ClientMonkState.abilities().has("time_stop") && ClientPlayNetworking.canSend(TimeStopPayload.TYPE)) {
				ClientPlayNetworking.send(TimeStopPayload.INSTANCE);
			}
		}
		while (MonkModClient.stareKey.consumeClick()) {
			if (ClientMonkState.abilities().has("withering_stare") && ClientPlayNetworking.canSend(StareTogglePayload.TYPE)) {
				ClientPlayNetworking.send(StareTogglePayload.INSTANCE);
			}
		}
		while (MonkModClient.blinkFarther.consumeClick()) {
			adjustBlink(player, 1);
		}
		while (MonkModClient.blinkCloser.consumeClick()) {
			adjustBlink(player, -1);
		}
		while (MonkModClient.runFaster.consumeClick()) {
			adjustRun(player, 1);
		}
		while (MonkModClient.runSlower.consumeClick()) {
			adjustRun(player, -1);
		}
		while (MonkModClient.flyFaster.consumeClick()) {
			adjustFly(player, 1);
		}
		while (MonkModClient.flySlower.consumeClick()) {
			adjustFly(player, -1);
		}
		// arrow keys by default: flight speed only while flying; CTRL + arrow: running speed (so they don't clash with other keys)
		boolean arrows = cfg().scheme == MonkConfig.ControlScheme.ARROWS;
		while (MonkModClient.speedUp.consumeClick()) {
			if (arrows) {
				speed(client, player, 1);
			}
		}
		while (MonkModClient.speedDown.consumeClick()) {
			if (arrows) {
				speed(client, player, -1);
			}
		}
	}

	private static void speed(Minecraft client, LocalPlayer player, int dir) {
		if (isDown(MonkModClient.blinkKey) && ClientMonkState.abilities().has("blink")) {
			adjustBlink(player, dir); // holding Blink: the arrows change the blink distance
		} else if (client.hasControlDown()) {
			if (ClientMonkState.abilities().has("swift")) {
				adjustRun(player, dir);
			}
		} else if (player.getAbilities().flying && ClientMonkState.abilities().has("fly")) {
			adjustFly(player, dir);
		}
	}

	/** Called from the mouse handler mixin; true = the wheel was used by the mod (hotbar stays). */
	public static boolean onScroll(double amount) {
		Minecraft client = Minecraft.getInstance();
		LocalPlayer player = client.player;
		if (player == null || client.screen != null || amount == 0 || player.isSpectator()) {
			return false;
		}
		if (cfg().scheme != MonkConfig.ControlScheme.SCROLL) {
			return false; // the wheel keeps scrolling the hotbar
		}
		int dir = amount > 0 ? 1 : -1;
		// Priority: blink key, then sprint key, then jump key. Only one acts.
		if (isDown(MonkModClient.blinkKey) && ClientMonkState.abilities().has("blink")) {
			adjustBlink(player, dir);
			return true;
		}
		if (isDown(client.options.keySprint) && ClientMonkState.abilities().has("swift")) {
			adjustRun(player, dir);
			return true;
		}
		if (isDown(client.options.keyJump) && player.getAbilities().flying && ClientMonkState.abilities().has("fly")) {
			adjustFly(player, dir);
			return true;
		}
		return false;
	}

	private static boolean isDown(KeyMapping key) {
		return key != null && key.isDown();
	}

	// ------------------------------------------------------------------ adjustments

	private static void adjustBlink(LocalPlayer player, int dir) {
		if (!ClientMonkState.abilities().has("blink")) {
			return;
		}
		float max = ClientMonkState.blinkRange();
		float min = Math.min(ClientMonkState.blinkMinRange(), max);
		// the step follows the distance (10% by default), so huge distances don't take thousands of presses
		float current = blinkDistance();
		double step = Math.max(cfg().blinkStep, current * cfg().blinkStepPercent / 100.0);
		double next = current + dir * step;
		if (next >= 100) {
			double mag = Math.pow(10, Math.floor(Math.log10(next)) - 1); // round to two significant digits
			next = Math.round(next / mag) * mag;
		}
		float value = (float) Math.max(min, Math.min(max, next));
		saved.blinkDistance = value;
		markDirty();
		show(player, Component.translatable("monk.controls.blink_distance", fmt(value), fmt(max)));
	}

	private static void adjustRun(LocalPlayer player, int dir) {
		if (!ClientMonkState.abilities().has("swift")) {
			return;
		}
		MonkConfig.Controls c = cfg();
		float cap = ClientMonkState.runScaleMax();
		float value = Math.round((runScale() + dir * c.runStep) * 100.0F) / 100.0F;
		value = Math.max(0.0F, Math.min(cap, value));
		saved.runScale = value;
		markDirty();
		// Shown as a share of the full potential: 100% = everything the last level gives.
		float full = Math.max(0.01F, c.maxRunScale);
		show(player, Component.translatable("monk.controls.run_speed_max", Math.round(value / full * 100.0F) + "%", Math.round(cap / full * 100.0F) + "%"));
	}

	private static void adjustFly(LocalPlayer player, int dir) {
		if (!ClientMonkState.abilities().has("fly") || !ClientPlayNetworking.canSend(FlySpeedPayload.TYPE)) {
			return;
		}
		float current = player.getAbilities().getFlyingSpeed();
		float value = Math.round((current + dir * cfg().flyStep) * 1000.0F) / 1000.0F;
		value = Math.max(ClientMonkState.flyMin(), Math.min(ClientMonkState.flyMax(), value));
		player.getAbilities().setFlyingSpeed(value); // instant feedback; the server confirms
		ClientPlayNetworking.send(new FlySpeedPayload(value));
		// 100% = normal creative flight; the highest allowed speed (0.10 by default) is 200%.
		show(player, Component.translatable("monk.controls.fly_speed_max", Math.round(value / VANILLA_FLY * 100.0F) + "%",
				Math.round(ClientMonkState.flyMax() / VANILLA_FLY * 100.0F) + "%"));
	}

	private static void show(LocalPlayer player, Component message) {
		if (cfg().showChanges) {
			player.displayClientMessage(message, true);
		}
	}

	private static String fmt(float v) {
		return v == Math.rint(v) ? Integer.toString((int) v) : String.format(Locale.ROOT, "%.1f", v);
	}
}
