package dev.monkmod.client;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Animal;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;

import dev.monkmod.MonkMod;
import dev.monkmod.ability.PassiveAbilities;
import dev.monkmod.logic.MonkAccess;
import dev.monkmod.logic.MonkEquipment;
import dev.monkmod.network.ProgressPayload;
import dev.monkmod.network.StatePayload;
import dev.monkmod.requirement.BodyRequirements;

public final class MonkModClient implements ClientModInitializer {
	public static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(MonkMod.id("monk"));
	public static KeyMapping blinkKey;
	public static KeyMapping nightVisionKey;
	public static KeyMapping mobSenseKey;
	public static KeyMapping stareKey;
	public static KeyMapping timeStopKey;
	public static KeyMapping blinkFarther;
	public static KeyMapping blinkCloser;
	public static KeyMapping runFaster;
	public static KeyMapping runSlower;
	public static KeyMapping flyFaster;
	public static KeyMapping flySlower;
	public static KeyMapping speedUp;
	public static KeyMapping speedDown;

	private static KeyMapping unbound(String name) {
		return KeyBindingHelper.registerKeyBinding(new KeyMapping(name, InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY));
	}

	/** "Hide air bubbles" (Abilities > water breathing) only while your air is infinite. */
	private static boolean hideAirBubbles() {
		net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
		return player != null && dev.monkmod.config.MonkConfigManager.config().water.hideAirBubbles
				&& dev.monkmod.logic.MonkHooks.infiniteAir(player);
	}

	@Override
	public void onInitializeClient() {
		blinkKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.monk.blink", InputConstants.Type.KEYSYM, InputConstants.KEY_G, CATEGORY));
		nightVisionKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.monk.night_vision", InputConstants.Type.KEYSYM, InputConstants.KEY_V, CATEGORY));
		mobSenseKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.monk.mob_sense", InputConstants.Type.KEYSYM, InputConstants.KEY_PERIOD, CATEGORY));
		stareKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.monk.withering_stare", InputConstants.Type.KEYSYM, InputConstants.KEY_K, CATEGORY));
		timeStopKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.monk.time_stop", InputConstants.Type.KEYSYM, InputConstants.KEY_J, CATEGORY));
		blinkFarther = unbound("key.monk.blink_farther");
		blinkCloser = unbound("key.monk.blink_closer");
		runFaster = unbound("key.monk.run_faster");
		runSlower = unbound("key.monk.run_slower");
		flyFaster = unbound("key.monk.fly_faster");
		flySlower = unbound("key.monk.fly_slower");
		speedUp = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.monk.speed_up", InputConstants.Type.KEYSYM, InputConstants.KEY_UP, CATEGORY));
		speedDown = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.monk.speed_down", InputConstants.Type.KEYSYM, InputConstants.KEY_DOWN, CATEGORY));
		MonkControls.init();

		MonkAccess.installClient(
				player -> player == Minecraft.getInstance().player ? ClientMonkState.abilities() : dev.monkmod.level.AbilitySet.EMPTY,
				MonkEquipment::computeUnarmored);

		ClientPlayNetworking.registerGlobalReceiver(StatePayload.TYPE, (payload, context) -> ClientMonkState.apply(payload));
		ClientPlayNetworking.registerGlobalReceiver(dev.monkmod.network.BlinkDonePayload.TYPE, (payload, context) -> BlinkClient.onDone(payload));
		ClientPlayNetworking.registerGlobalReceiver(dev.monkmod.network.DodgePayload.TYPE, (payload, context) -> DodgeClient.receive(payload));
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> DodgeClient.reset());
		ClientPlayNetworking.registerGlobalReceiver(dev.monkmod.network.MeditationPayload.TYPE, (payload, context) -> MeditationClient.receive(payload));
		ClientPlayNetworking.registerGlobalReceiver(ProgressPayload.TYPE, (payload, context) -> MonkHud.onProgress(payload.progress(), payload.max()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			ClientMonkState.reset();
			MonkHud.reset();
			CrosshairAim.reset();
			MeditationClient.reset();
		});

		ClientTickEvents.END_CLIENT_TICK.register(CrosshairAim::tick); // the crosshair first: everything below aims from it
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			MonkHud.tick(client);
			MeditationClient.tick();
			BlinkClient.tick(client);
			WaterWalkClient.tick(client);
			DoubleJumpClient.tick(client);
			SwimClient.tick(client);
			MonkControls.tick(client);
			BlinkCamera.frame(); // also ends the distortion when the HUD is hidden (F1)
		});
		// Blink shadow: your own see-through model at the landing spot (only drawn on your client).
		net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.AFTER_ENTITIES.register(BlinkShadow::render);
		net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.AFTER_ENTITIES.register(AimDepth::onRender);
		net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.AFTER_ENTITIES.register(ShadowPortalClient::render);
		ClientPlayNetworking.registerGlobalReceiver(dev.monkmod.network.ShadowPortalPayloads.Ends.TYPE, (payload, context) -> ShadowPortalClient.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(ShadowPortalClient::tick);
		net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ShadowPortalClient.reset());
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MonkMod.id("progress"), MonkHud::render);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MonkMod.id("mob_sense"), MobSense::renderDots);
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MonkMod.id("blink_camera"), BlinkCamera::render);
		// Water breathing with "hide_bubbles": no air bubbles above the hotbar.
		HudElementRegistry.replaceElement(VanillaHudElements.AIR_BAR, vanilla -> (graphics, tick) -> {
			if (!hideAirBubbles()) {
				vanilla.render(graphics, tick);
			}
		});

		// Mirror the server's decisions so the hand swings and no other interaction fires.
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!level.isClientSide() || !player.getItemInHand(hand).isEmpty() || !ClientMonkState.connectedToMonkServer()) {
				return InteractionResult.PASS;
			}
			String next = ClientMonkState.nextRequirement();
			boolean creeper = entity.getType() == EntityType.CREEPER;
			if (("pet".equals(next) && entity instanceof Animal) || ("kiss_creeper".equals(next) && creeper)
					|| (creeper && ClientMonkState.abilities().has("kiss_creeper"))) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() && hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown()
					&& BodyRequirements.Sleep.looksLikeBed(ClientMonkState.nextRequirement(), player, hit.getBlockPos())) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
	}
}
