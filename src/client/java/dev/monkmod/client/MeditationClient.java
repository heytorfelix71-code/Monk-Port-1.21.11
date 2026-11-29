package dev.monkmod.client;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;

import dev.monkmod.network.MeditationPayload;

/** Who is meditating (told by the server) and the pose they take: cross-legged on the ground, hands on the knees. */
public final class MeditationClient {
	/** Entity id to {mode, tick it expires}: the server refreshes the pose every two seconds. */
	private static final Map<Integer, long[]> POSES = new HashMap<>();

	private MeditationClient() {
	}

	static void receive(MeditationPayload payload) {
		Minecraft mc = Minecraft.getInstance();
		if (payload.mode() == 0 || mc.level == null) {
			POSES.remove(payload.entity());
			return;
		}
		POSES.put(payload.entity(), new long[] {payload.mode(), mc.level.getGameTime() + 100});
	}

	static void reset() {
		POSES.clear();
	}

	/** 0 = not meditating, 1 = sitting, 2 = floating. */
	public static int mode(int entityId) {
		long[] pose = POSES.get(entityId);
		if (pose == null) {
			return 0;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null || mc.level.getGameTime() > pose[1]) {
			POSES.remove(entityId);
			return 0;
		}
		return (int) pose[0];
	}

	/**
	 * Cross-legged (the thighs flat, the feet crossing in front), back straight, the forearms resting on the knees. The whole body is
	 * lowered about 11 pixels so the legs lie on the ground; floating, it breathes up and down a little.
	 */
	public static void pose(PlayerModel m, int mode, float age) {
		float lower = 11.0F + (mode == 2 ? (float) Math.sin(age * 0.07F) * 0.6F : 0.0F);
		m.body.y = lower;
		m.body.xRot = 0.0F;
		m.body.yRot = 0.0F;
		m.head.y = lower;
		m.rightArm.y = 2.0F + lower;
		m.leftArm.y = 2.0F + lower;
		m.rightLeg.y = 12.0F + lower;
		m.leftLeg.y = 12.0F + lower;
		m.rightLeg.xRot = -1.45F;
		m.leftLeg.xRot = -1.45F;
		m.rightLeg.yRot = -0.45F;
		m.leftLeg.yRot = 0.45F;
		m.rightLeg.zRot = 0.0F;
		m.leftLeg.zRot = 0.0F;
		m.rightArm.xRot = -0.95F;
		m.leftArm.xRot = -0.95F;
		m.rightArm.yRot = 0.0F;
		m.leftArm.yRot = 0.0F;
		m.rightArm.zRot = 0.05F;
		m.leftArm.zRot = -0.05F;
	}
}
