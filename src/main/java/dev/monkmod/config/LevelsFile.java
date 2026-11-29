package dev.monkmod.config;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;

/**
 * config/monk/levels.json. Index in {@link #levels} is the monk level the entry unlocks.
 * Each requirement / ability entry is {"type": "...", ...parameters}; abilities may also carry "enabled": false.
 */
public final class LevelsFile {
	public static final int CURRENT_VERSION = 17;

	public int config_version = CURRENT_VERSION;
	public List<LevelEntry> levels = new ArrayList<>();

	public static final class LevelEntry {
		/** Item model id (e.g. monk:icon/tree) or an item id (e.g. minecraft:diamond). */
		public String icon = "monk:icon/meditate";
		/** Optional custom title for this level's advancement ("" = default "Level N"). */
		public String name = "";
		public JsonObject requirement = new JsonObject();
		public List<JsonObject> add = new ArrayList<>();
		public List<String> remove = new ArrayList<>();

		public LevelEntry copy() {
			LevelEntry e = new LevelEntry();
			e.icon = icon;
			e.name = name;
			e.requirement = requirement == null ? new JsonObject() : requirement.deepCopy();
			e.add = new ArrayList<>();
			if (add != null) {
				add.forEach(o -> e.add.add(o.deepCopy()));
			}
			e.remove = remove == null ? new ArrayList<>() : new ArrayList<>(remove);
			return e;
		}
	}

	/**
	 * Updates a levels.json written by an older version: adds the abilities introduced since then to the
	 * matching default levels, without touching anything the user customised.
	 */
	public boolean migrate() {
		if (config_version >= CURRENT_VERSION) {
			return false;
		}
		if (config_version < 2) {
			for (LevelEntry e : levels) {
				if (e.add == null) {
					e.add = new ArrayList<>();
				}
				// Toxin immunity used to keep (not block) the listed effects: an empty old list means "use the new defaults".
				for (JsonObject a : e.add) {
					if (a.has("type") && "potion_immunity".equals(a.get("type").getAsString())
							&& a.has("ignored_effects") && a.get("ignored_effects").isJsonArray()
							&& a.getAsJsonArray("ignored_effects").isEmpty()) {
						a.remove("ignored_effects");
					}
				}
				if ("monk:icon/bed".equals(e.icon) && e.add.stream().noneMatch(a -> a.has("type") && "night_vision".equals(a.get("type").getAsString()))) {
					JsonObject nv = new JsonObject();
					nv.addProperty("type", "night_vision");
					e.add.add(nv);
				}
			}
		}
		if (config_version < 3 && !levels.isEmpty()) {
			if (!hasType("armor_toughness")) {
				addTo("monk:icon/ghast", "armor_toughness", "armor_toughness", 4.0);
				addTo("monk:icon/ocelot", "armor_toughness", "armor_toughness", 8.0);
				addTo("monk:icon/wither", "armor_toughness", "armor_toughness", 12.0);
			}
			if (!hasType("iron_body")) {
				addTo("monk:icon/wither", "iron_body", "multiplier", 0.6);
			}
			if (!hasType("time_stop")) {
				addTo("monk:icon/ascend", "time_stop", null, 0);
			}
			if (!hasType("regeneration")) {
				addTo("monk:icon/ascend", "regeneration", null, 0);
			}
			LevelEntry top = find("monk:icon/ascend");
			if (top.add.stream().noneMatch(a -> a.has("type") && "catch_arrows".equals(a.get("type").getAsString()))) {
				JsonObject up = new JsonObject();
				up.addProperty("type", "catch_arrows");
				up.addProperty("back_dodge", true);
				up.addProperty("back_catch_chance", 0.2);
				top.add.add(up);
			}
		}
		if (config_version < 4 && !levels.isEmpty()) {
			long hungerEntries = levels.stream().filter(e -> e.add != null)
					.flatMap(e -> e.add.stream()).filter(a -> a.has("type") && "hunger".equals(a.get("type").getAsString())).count();
			if (hungerEntries <= 1) {
				addTo("monk:icon/feather", "hunger", "hunger_chance", 0.75);
				addTo("monk:icon/ascend", "hunger", "hunger_chance", 0.9);
			}
		}
		if (config_version < 5 && levels.size() > 1 && !hasType("natural_diet")) {
			LevelEntry first = levels.get(1); // reward of the first mission
			if (first.add == null) {
				first.add = new ArrayList<>();
			}
			JsonObject diet = new JsonObject();
			diet.addProperty("type", "natural_diet");
			first.add.add(diet);
		}
		if (config_version < 11 && looksLikeDefaults()) {
			// 2.5.0 / 2.6.0 rebalances: same 21 levels, so saved progress still fits.
			rebalanceFromDefaults();
		}
		if (config_version < 7 && !rebalanced && looksLikeDefaults()) {
			JsonObject first = levels.get(0).requirement;
			if (first != null && first.has("type") && "meditate".equals(first.get("type").getAsString())
					&& first.has("time") && first.get("time").getAsInt() == 1200) {
				first.addProperty("time", 2400);
			}
			if (!hasType("knockback_resistance")) {
				addTo("monk:icon/ascend", "armor", "armor", 20.0);
				addTo("monk:icon/ascend", "armor_toughness", "armor_toughness", 14.0);
				addTo("monk:icon/ascend", "knockback_resistance", "knockback_resistance", 5.0);
			}
		}
		if (config_version < 11 && !rebalanced) {
			mergeIronSkin();
		}
		if (config_version < 12 && !hasType("mob_sense") && looksLikeDefaults()) {
			addTo("monk:icon/wither", "mob_sense", null, 0); // 2.16.0: Mob Sense at level 20
		}
		if (config_version < 13 && looksLikeDefaults() && !levels.isEmpty()) {
			JsonObject first = levels.get(0).requirement;
			if (first != null && first.has("type") && "meditate".equals(first.get("type").getAsString())
					&& first.has("time") && first.get("time").getAsInt() == 2400) {
				first.addProperty("time", 6000); // 2.17.0: the first meditation takes five minutes
			}
		}
		if (config_version < 14 && !hasType("shadow_portal") && looksLikeDefaults()) {
			addTo("monk:icon/wither", "shadow_portal", null, 0); // 2.18.0: shadow portals at level 20
		}
		if (config_version < 15 && !levels.isEmpty()) {
			// 2.25.0: Mob Sense comes with the blindness (the level that makes the monk blind), as the sense of the blind monk
			LevelEntry bed = null;
			for (LevelEntry e : levels) {
				if (e.add != null && e.add.stream().anyMatch(a -> a.has("type") && "blindness".equals(a.get("type").getAsString()))) {
					bed = e;
					break;
				}
			}
			if (bed != null && bed.add.stream().noneMatch(a -> a.has("type") && "mob_sense".equals(a.get("type").getAsString()))) {
				JsonObject moved = null;
				for (LevelEntry e : levels) {
					if (e == bed || e.add == null) {
						continue;
					}
					for (java.util.Iterator<JsonObject> it = e.add.iterator(); it.hasNext();) {
						JsonObject a = it.next();
						if (moved == null && a.has("type") && "mob_sense".equals(a.get("type").getAsString())) {
							moved = a; // keeps whatever the player had set in it
							it.remove();
						}
					}
				}
				if (moved != null) {
					bed.add.add(moved);
				}
			}
		}
		if (config_version < 16 && !levels.isEmpty()) {
			// 2.26.0: toxin immunity also blocks the beam of guardians: lists that already hold the creeper entry get the guardian one
			for (LevelEntry e : levels) {
				if (e.add == null) {
					continue;
				}
				for (JsonObject a : e.add) {
					if (!a.has("type") || !"potion_immunity".equals(a.get("type").getAsString()) || !a.has("ignored_effects") || !a.get("ignored_effects").isJsonArray()) {
						continue;
					}
					com.google.gson.JsonArray list = a.getAsJsonArray("ignored_effects");
					boolean creeper = false;
					boolean guardian = false;
					for (com.google.gson.JsonElement x : list) {
						String s = x.isJsonPrimitive() ? x.getAsString() : "";
						creeper |= s.contains("creeper_explosion");
						guardian |= s.contains("guardian") || s.equals("*") || s.contains("all");
					}
					if (creeper && !guardian) {
						list.add("monk:guardian");
					}
				}
			}
		}
		if (config_version < 17 && levels.size() > 1) {
			// 2.44.0: fire and lava protection grow with the levels. The old default gave full immunity the moment the Blaze level was reached
			// (fire resistance 0 and always-immune lava protection); now the damage is cut a lot at first and the immunity is complete at the top level.
			LevelEntry blaze = null;
			for (LevelEntry e : levels) {
				if ("monk:icon/blaze".equals(e.icon)) {
					blaze = e;
				}
			}
			JsonObject fire = blaze == null ? null : abilityOf(blaze, "fire_resistance");
			JsonObject lava = blaze == null ? null : abilityOf(blaze, "lava_protection");
			if (fire != null && lava != null && fire.has("multiplier") && fire.get("multiplier").getAsDouble() == 0.0
					&& lava.has("infinite") && lava.get("infinite").getAsBoolean()) {
				int from = levels.indexOf(blaze);
				int top = levels.size() - 1;
				fire.addProperty("multiplier", 0.35);
				lava.addProperty("infinite", false);
				for (int i = from + 1; i <= top; i++) {
					LevelEntry e = levels.get(i);
					if (e.add == null) {
						e.add = new ArrayList<>();
					}
					e.add.removeIf(a -> a.has("type") && "fire_resistance".equals(a.get("type").getAsString()));
					JsonObject next = new JsonObject();
					next.addProperty("type", "fire_resistance");
					next.addProperty("multiplier", Math.round(0.35 * (1.0 - (i - from) / (double) (top - from)) * 100.0) / 100.0);
					e.add.add(next);
				}
				LevelEntry last = levels.get(top);
				last.add.removeIf(a -> a.has("type") && "lava_protection".equals(a.get("type").getAsString()));
				JsonObject always = new JsonObject();
				always.addProperty("type", "lava_protection");
				always.addProperty("infinite", true);
				last.add.add(always);
				rebalanced = true; // the old file is backed up
			}
		}
		config_version = CURRENT_VERSION;
		return true;
	}

	private static JsonObject abilityOf(LevelEntry e, String type) {
		if (e.add != null) {
			for (JsonObject a : e.add) {
				if (a.has("type") && type.equals(a.get("type").getAsString())) {
					return a;
				}
			}
		}
		return null;
	}

	/** 2.8.2: "Iron Skin" (armor_toughness) became part of Iron Body. */
	private void mergeIronSkin() {
		for (LevelEntry e : levels) {
			if (e.remove != null) {
				e.remove.replaceAll(r -> "armor_toughness".equals(r) ? "iron_body" : r);
			}
			if (e.add == null) {
				continue;
			}
			JsonObject skin = null;
			JsonObject body = null;
			for (JsonObject a : e.add) {
				String type = a.has("type") ? a.get("type").getAsString() : "";
				if (type.equals("armor_toughness")) {
					skin = a;
				} else if (type.equals("iron_body")) {
					body = a;
				}
			}
			if (skin == null) {
				continue;
			}
			e.add.remove(skin);
			if (body == null) {
				body = new JsonObject();
				body.addProperty("type", "iron_body");
				body.addProperty("multiplier", 1.0);
				e.add.add(body);
			}
			body.addProperty("armor_toughness", skin.has("armor_toughness") ? skin.get("armor_toughness").getAsDouble() : 1.0);
		}
	}

	private void rebalanceFromDefaults() {
		LevelsFile fresh = DefaultLevels.create();
		for (int i = 0; i < levels.size() && i < fresh.levels.size(); i++) {
			LevelEntry old = levels.get(i);
			LevelEntry neu = fresh.levels.get(i);
			neu.name = old.name;
			if (old.add == null) {
				continue;
			}
			for (JsonObject a : old.add) {
				if (!a.has("name") && !a.has("description")) {
					continue;
				}
				for (JsonObject b : neu.add) {
					if (b.get("type").equals(a.get("type")) && !b.has("name") && !b.has("description")) {
						if (a.has("name")) {
							b.add("name", a.get("name"));
						}
						if (a.has("description")) {
							b.add("description", a.get("description"));
						}
						break;
					}
				}
			}
		}
		levels = fresh.levels;
		rebalanced = true;
	}

	/** Set when migrate() replaced the levels with the new balance (the old file is backed up). */
	public transient boolean rebalanced;

	/** Same level path (icons) as the defaults: the player never reshaped the levels themselves. */
	private boolean looksLikeDefaults() {
		LevelsFile fresh = DefaultLevels.create();
		if (fresh.levels.size() != levels.size()) {
			return false;
		}
		for (int i = 0; i < levels.size(); i++) {
			if (!java.util.Objects.equals(fresh.levels.get(i).icon, levels.get(i).icon)) {
				return false;
			}
		}
		return true;
	}

	private boolean hasType(String type) {
		for (LevelEntry e : levels) {
			if (e.add != null && e.add.stream().anyMatch(a -> a.has("type") && type.equals(a.get("type").getAsString()))) {
				return true;
			}
		}
		return false;
	}

	/** Level with this icon, or the last level when the icons were customised. */
	private LevelEntry find(String icon) {
		LevelEntry found = levels.get(levels.size() - 1);
		for (LevelEntry e : levels) {
			if (icon.equals(e.icon)) {
				found = e;
				break;
			}
		}
		if (found.add == null) {
			found.add = new ArrayList<>();
		}
		return found;
	}

	private void addTo(String icon, String type, String param, double value) {
		JsonObject o = new JsonObject();
		o.addProperty("type", type);
		if (param != null) {
			o.addProperty(param, value);
		}
		find(icon).add.add(o);
	}

	public LevelsFile copy() {
		LevelsFile f = new LevelsFile();
		f.config_version = config_version;
		levels.forEach(l -> f.levels.add(l.copy()));
		return f;
	}
}
