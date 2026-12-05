package dev.monkmod.client;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.world.entity.Entity;

import dev.monkmod.network.DodgePayload;

/**
 * The dodge in place: when the monk lets a projectile fly past without moving from the block, the body slides a little to one side and
 * leans, the legs open and the arms go out from the body, then it all comes back. About half a second, eased in and out.
 */
public final class DodgeClient {
	/** Ticks of the whole dodge, of the way in and of the way back. */
	private static final float LENGTH = 11F;
	private static final float IN = 2.5F;
	private static final float OUT = 4F;
	/** entity id -> {age at the start, side (1 right, -1 left)} */
	private static final Map<Integer, float[]> DODGES = new HashMap<>();

	private DodgeClient() {
	}

	static void receive(DodgePayload p) {
		Minecraft mc = Minecraft.getInstance();
		Entity e = mc.level == null ? null : mc.level.getEntity(p.entityId());
		if (e != null) {
			DODGES.put(p.entityId(), new float[] {e.tickCount, p.right() ? 1F : -1F});
		}
	}

	/** How far into the dodge (0 = none, 1 = fully out of the way) at this age of the entity (ticks with the partial tick). */
	public static float amount(int entityId, float age) {
		if (DODGES.isEmpty()) {
			return 0F;
		}
		float[] d = DODGES.get(entityId);
		if (d == null) {
			return 0F;
		}
		float t = age - d[0];
		if (t < 0F || t > LENGTH) {
			if (t > LENGTH + 5F || t < -20F) {
				DODGES.remove(entityId);
			}
			return 0F;
		}
		float a = t < IN ? t / IN : t > LENGTH - OUT ? (LENGTH - t) / OUT : 1F;
		return a * a * (3F - 2F * a); // smooth
	}

	public static float side(int entityId) {
		float[] d = DODGES.get(entityId);
		return d == null ? 1F : d[1];
	}

	/** Legs apart and arms away from the body, over whatever pose the model already has. */
	public static void pose(PlayerModel m, int entityId, float age) {
		float a = amount(entityId, age);
		if (a <= 0F) {
			return;
		}
		m.rightArm.zRot += 0.55F * a;
		m.leftArm.zRot -= 0.55F * a;
		m.rightLeg.zRot += 0.24F * a;
		m.leftLeg.zRot -= 0.24F * a;
		m.rightLeg.x -= 0.6F * a;
		m.leftLeg.x += 0.6F * a;
	}

	static void reset() {
		DODGES.clear();
	}
}
