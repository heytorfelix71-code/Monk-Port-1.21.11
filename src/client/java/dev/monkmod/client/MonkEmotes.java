package dev.monkmod.client;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import net.fabricmc.loader.api.FabricLoader;

import dev.monkmod.MonkMod;

/**
 * The Monk's own meditation animations: two emotes written by this mod (nobody else's work) into the game's "emotes" folder, where Emotecraft
 * loads them: "Monk Meditation (sit)" (cross-legged on the ground, hands on the knees, the whole body lowered) and "Monk Meditation (float)"
 * (the same pose in the air, breathing). Emotecraft is only the engine that plays them, over Fresh Animations / EMF, which erase anything
 * written straight into the model. They are rewritten when this mod's version of them changes, so edit a copy under another name.
 */
public final class MonkEmotes {
	public static final String SIT = "Monk Meditation (sit)";
	public static final String FLOAT = "Monk Meditation (float)";
	private static final String VERSION = "Monk emote v2";
	public static final String RISE = "Monk Meditation (rise)";

	private MonkEmotes() {
	}

	private static final java.util.Map<Integer, Object> CACHE = new java.util.HashMap<>();

	/**
	 * The Monk's own animation for this meditation mode (1 = sit, 2 = float) as an Emotecraft animation, made right here from the description above
	 * with Emotecraft's own reader (nothing has to be in the emotes folder and nothing has to be reloaded). Null when Emotecraft cannot read it.
	 */
	public static Object animation(int mode) {
		if (CACHE.containsKey(mode)) {
			return CACHE.get(mode);
		}
		Object result = null;
		try {
			String json = mode == 3 ? buildRise() : mode == 2 ? build(FLOAT, "Floating cross-legged in the air. " + VERSION, 0.0, 1.0, false)
					: build(SIT, "Sitting cross-legged on the ground. " + VERSION, 0.0, 1.0, true);
			java.util.Map<?, ?> read = (java.util.Map<?, ?>) Class.forName("io.github.kosmx.emotes.server.serializer.UniversalEmoteSerializer")
					.getMethod("readData", java.io.InputStream.class, String.class)
					.invoke(null, new java.io.ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), mode == 3 ? "monk_meditation_rise.json" : mode == 2 ? "monk_meditation_float.json" : "monk_meditation_sit.json");
			if (!read.isEmpty()) {
				result = read.values().iterator().next();
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			MonkMod.LOGGER.warn("[meditation] Emotecraft could not read the Monk's own emote: {}", e.toString());
		}
		CACHE.put(mode, result);
		return result;
	}

	public static void install() {
		try {
			Path dir = FabricLoader.getInstance().getGameDir().resolve("emotes");
			Files.createDirectories(dir);
			write(dir.resolve("monk_meditation_sit.json"), build(SIT, "Sitting cross-legged on the ground. " + VERSION, 0.0, 1.0, true));
			write(dir.resolve("monk_meditation_float.json"), build(FLOAT, "Floating cross-legged in the air. " + VERSION, 0.0, 1.0, false));
		} catch (IOException | RuntimeException e) {
			MonkMod.LOGGER.warn("[meditation] could not write the Monk emotes: {}", e.toString());
		}
	}

	private static void write(Path file, String text) throws IOException {
		if (Files.exists(file) && text.equals(Files.readString(file, StandardCharsets.UTF_8))) {
			return;
		}
		Files.writeString(file, text, StandardCharsets.UTF_8);
		MonkMod.LOGGER.info("[meditation] wrote the emote file {} (Emotecraft loads it when the game starts)", file.getFileName());
	}

	/** The standing pose: where the way down starts and the way up ends. */
	private static void standing(JsonObject move) {
		move.add("head", bone(0, 0, 0, 0, 0, 0));
		move.add("torso", bone(0, 0, 0, 0, 0, 0));
		move.add("rightArm", bone(-5, 2, 0, 0, 0, 0));
		move.add("leftArm", bone(5, 2, 0, 0, 0, 0));
		move.add("rightLeg", bone(-1.9, 12, 0.1, 0, 0, 0));
		move.add("leftLeg", bone(1.9, 12, 0.1, 0, 0, 0));
	}

	/** The meditation pose. s = how far down the bones go (0: they stay at their normal height; the Monk lowers the whole body itself, a bone offset moved the body far too much). */
	private static void seated(JsonObject move, double s, double lean) {
		move.add("head", bone(0, s, 0, 0.18 + lean, 0, 0));
		move.add("torso", bone(0, s, 0, lean, 0, 0));
		move.add("rightArm", bone(-5, 2 + s, 0, -0.95, 0.0, 0.05));
		move.add("leftArm", bone(5, 2 + s, 0, -0.95, 0.0, -0.05));
		// the legs: crossed in front exactly as in the pose the user chose (the legs of the Emotecraft "Meditation (sit)" emote, taken from its file: the knees go
		// out to the sides, the thighs point forward and cross, the feet end up in front). Their torso sits 0.7 px higher than this one, so the leg height is
		// taken relative to it (11.55 / 11.43 instead of 10.85 / 10.73).
		move.add("rightLeg", bone(-7.084, 11.55 + s, -2.3457, -1.6042, -1.0303, 0.1551));
		move.add("leftLeg", bone(7.7469, 11.43 + s, -2.4257, -1.6778, 1.0060, -0.1462));
	}

	/** Half way down: the knees bend and fold out, the back leans forward a little (the crouch of lowering oneself to the ground). */
	private static void crouching(JsonObject move, double s) {
		move.add("head", bone(0, s, 0, 0.16, 0, 0));
		move.add("torso", bone(0, s, 0, 0.16, 0, 0));
		move.add("rightArm", bone(-5, 2 + s, 0, -0.55, 0.0, 0.04));
		move.add("leftArm", bone(5, 2 + s, 0, -0.55, 0.0, -0.04));
		move.add("rightLeg", bone(-4.4, 11.8 + s, -1.0, -0.85, -0.5, 0.08));
		move.add("leftLeg", bone(4.8, 11.7 + s, -1.1, -0.9, 0.5, -0.07));
	}

	private static JsonObject frame(int tick) {
		JsonObject move = new JsonObject();
		move.addProperty("tick", tick);
		move.addProperty("easing", "EASEINOUTQUAD");
		move.addProperty("turn", 0);
		return move;
	}

	/**
	 * One loop of 6 seconds: a slow breath (everything rises a little and settles). The first ticks are the way down from standing: when sitting (level 0 to 19)
	 * it goes through a crouch (28 ticks); floating it is as it always was (24 ticks).
	 */
	private static String build(String name, String description, double shift, double breath, boolean sit) {
		JsonObject root = new JsonObject();
		root.addProperty("name", name);
		root.addProperty("author", "Monk mod");
		root.addProperty("description", description);
		JsonObject emote = new JsonObject();
		int down = sit ? 28 : 24;
		emote.addProperty("isLoop", "true");
		emote.addProperty("returnTick", down); // the loop comes back here: the first ticks are the way down from standing
		emote.addProperty("beginTick", 0);
		emote.addProperty("endTick", down + 90);
		emote.addProperty("stopTick", down + 114); // ticks to stand up again
		emote.addProperty("degrees", false);
		JsonArray moves = new JsonArray();
		int[] ticks = sit ? new int[] {0, 12, down, down + 30, down + 60, down + 90} : new int[] {0, down, down + 30, down + 60, down + 90};
		for (int tick : ticks) {
			JsonObject move = frame(tick);
			if (tick == 0) {
				standing(move);
			} else if (sit && tick == 12) {
				crouching(move, shift);
			} else {
				seated(move, shift, (tick == down + 30 ? -0.03 : 0.0) * breath);
			}
			moves.add(move);
		}
		emote.add("moves", moves);
		root.add("emote", emote);
		return new GsonBuilder().setPrettyPrinting().create().toJson(root);
	}

	/** The way back up when the meditation is cancelled (a key, a jump, Shift): from the seated pose to standing in 14 ticks, a little quicker than the way down. */
	private static String buildRise() {
		JsonObject root = new JsonObject();
		root.addProperty("name", RISE);
		root.addProperty("author", "Monk mod");
		root.addProperty("description", "Getting up from the meditation. " + VERSION);
		JsonObject emote = new JsonObject();
		emote.addProperty("isLoop", "false");
		emote.addProperty("beginTick", 0);
		emote.addProperty("endTick", 14);
		emote.addProperty("stopTick", 16);
		emote.addProperty("degrees", false);
		JsonArray moves = new JsonArray();
		JsonObject first = frame(0);
		seated(first, 0.0, 0.0);
		moves.add(first);
		JsonObject mid = frame(6);
		crouching(mid, 0.0);
		moves.add(mid);
		JsonObject last = frame(14);
		standing(last);
		moves.add(last);
		emote.add("moves", moves);
		root.add("emote", emote);
		return new GsonBuilder().setPrettyPrinting().create().toJson(root);
	}

	private static JsonObject bone(double x, double y, double z, double pitch, double yaw, double roll) {
		JsonObject b = new JsonObject();
		b.addProperty("x", x);
		b.addProperty("y", y);
		b.addProperty("z", z);
		b.addProperty("pitch", pitch);
		b.addProperty("yaw", yaw);
		b.addProperty("roll", roll);
		return b;
	}
}
