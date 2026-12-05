package dev.monkmod.config;

import java.util.ArrayList;
import java.util.List;

/**
 * General settings, saved as config/monk/monk.json. The level layout lives in levels.json.
 * Field names are the JSON keys, so keep them stable.
 */
public final class MonkConfig {
	/** Settings format; older files are updated on load (see sanitize). */
	public int configVersion = 0;
	public Hud hud = new Hud();
	public Blink blink = new Blink();
	public Equipment equipment = new Equipment();
	public Gameplay gameplay = new Gameplay();
	public Performance performance = new Performance();
	public Flight flight = new Flight();
	public Water water = new Water();
	public Controls controls = new Controls();
	public Mining mining = new Mining();
	public Vision vision = new Vision();
	public PortalLook portal = new PortalLook();

	public enum VisionMode { OUTLINE, DOT }

	public enum PortalStyle { SHADOW, RIFT }

	/** How the shadow portals (Monk level 20) look on this client. */
	public static final class PortalLook {
		/** SHADOW = a see-through copy of a player standing as the door, RIFT = a tall glowing crack. */
		public PortalStyle style = PortalStyle.SHADOW;
		public int color = 0x9966FF;
		/** The portal menu opens with Shift + G pressed twice (on: avoids opening it by accident); off: one Shift + G. */
		public boolean doubleTap = true;
	}

	/** Mob Sense (see mobs through walls): how it looks. It is switched on and off with its key (. by default), off at the start. */
	public static final class Vision {
		/** OUTLINE = a glowing silhouette through the walls, DOT = a small colored square on the screen where the mob is. */
		public VisionMode mode = VisionMode.OUTLINE;
		public int hostileColor = 0xFF3030;
		public int passiveColor = 0x3080FF;
		public boolean showPassive = true;
		/** Only mobs you cannot see directly (behind walls). Off = every mob in range. */
		public boolean onlyHidden = false;
		/** With "only hidden": a mob behind grass, leaves, flowers, snow or water counts as hidden too (not only behind solid blocks). */
		public boolean coverHides = true;
		public int range = 20;
		/** The range while shift is held (also deep underground, in caves). Never more than the distance the game keeps loaded around you. */
		public int sneakRange = 40;
		public int dotSize = 4;
	}

	/** Bare-hand break speed on top of the Mining ability. */
	public static final class Mining {
		/** Multiplies the break speed of the hands on every block (1 = as the ability gives). */
		public float speedMultiplier = 1.0F;
		/** "block=factor" or "#tag=factor": extra speed for those blocks (first match wins). Huge factors break at once. */
		public List<String> blockSpeeds = new ArrayList<>(List.of(
				"minecraft:obsidian=1000", "minecraft:crying_obsidian=1000",
				"#minecraft:dirt=12", "#minecraft:sand=1.5", "minecraft:snow_block=1.5", "minecraft:snow=1.5"));
	}

	public enum HudStyle { RING, BAR, TEXT }

	public enum HudCorner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

	/**
	 * Which keys change the blink distance, the running speed and the flight speed:
	 * ARROWS = the two speed keys (arrows by default), SCROLL = the mouse wheel with a modifier, CUSTOM = only the
	 * separate keys (unbound by default, pick any key you like).
	 */
	public enum ControlScheme { ARROWS, SCROLL, CUSTOM }

	public static final class Hud {
		public boolean enabled = true;
		public HudStyle style = HudStyle.RING;
		public HudCorner corner = HudCorner.BOTTOM_RIGHT;
		public int offsetX = 6;
		public int offsetY = 6;
		public int size = 28;
		public float opacity = 1.0F;
		public boolean showPercent = true;
		public boolean showIcon = true;
		/** Keep the indicator on screen instead of fading out after progress stops changing. */
		public boolean alwaysVisible = false;
		/** Ticks the indicator stays fully visible after the last change. */
		public int visibleTicks = 40;
		public int colorGain = 0x55FF55;
		public int colorLoss = 0xFF5555;
	}

	public static final class Blink {
		public float range = 16.0F;
		public int cooldownTicks = 40;
		public float fallDamage = 2.0F;
		public boolean previewParticles = true;
		public boolean requireUnarmored = false;
		/** Allow landing in mid-air. Off = you only land on a block (or water). */
		public boolean allowAirTarget = false;
		/** Shortest distance the scroll wheel can choose. */
		public float minRange = 2.0F;
		/** When aiming at nothing, how far below the aim point the ground is searched (blocks). */
		public int groundSearchDepth = 6;
		/** Aiming at a wall (or hill) that is too high to land on: land on its top if it is within range. */
		public boolean climbWalls = true;
		/** Aiming just above a block (a tree, a pillar...) lands on its top. */
		public boolean landOnTops = true;
		/** The aim goes through iron bars, glass, doors, open trapdoors, and through closed trapdoors / beds when there is a hole under (or over) them. */
		public boolean passThroughBarriers = true;
		/** Shift while aiming: held = the blink goes to the free space right below (back into the house from its roof), two quick taps = cancel. Off: one tap of shift cancels, as before. */
		public boolean shiftDown = true;
		/** Aiming past the loaded chunks (far islands seen with Voxy/Distant Horizons): the server loads the way and finds the ground. */
		public boolean farBlink = true;
		/** Aim with what the screen shows under the crosshair (far terrain, trees, islands), reading the depth of one pixel. */
		public boolean screenDepthAim = true;
		/** Blinks up to this far use the direct way (a ray, like the Ender Skills teleport); farther ones load the arrival in the background. */
		public float syncRange = 2000F;
		/** How close above a block top the aim must pass to land on it (blocks). */
		public float topTolerance = 1.5F;
		/** Highest wall the blink climbs, in blocks above the point you aimed at. */
		public int climbHeight = 32;
		/** What the aim preview shows while the blink key is held. */
		public PreviewMode previewMode = PreviewMode.FULL;
		public int previewColor = 0xCC00FA;
		/** Particles per tick of the preview (1 = very light, 10 = dense). */
		public int previewDensity = 4;
		/** Play the teleport sound. */
		public boolean sound = true;
		/** Teleport sound volume in percent. */
		public int soundVolume = 100;
		/** Enderman-like teleport particles where you leave and where you arrive (only you see them). */
		public boolean teleportParticles = true;
		/** How many: 1 (a few) to 10 (a cloud). */
		public int teleportParticleIntensity = 5;
		/** A quick camera effect when you blink: the view is pulled (the field of view stretches) and dark corners flash. */
		public boolean cameraEffect = true;
		public int cameraEffectIntensity = 5;
		/** How long the camera effect lasts, in seconds (it was 0.5; 1.0 now). */
		public float cameraEffectSeconds = 1.0F;
		/** The camera effect also bends and blurs the picture (a post-processing shader, like a warp of the air). */
		public boolean cameraDistortion = true;
		/** Mobs and players near where you arrive are paralyzed for a moment (so they can't hit you at once). */
		public boolean paralyze = true;
		/** After a blink nothing can hurt you for this many seconds (beams, explosions, breath, skulls, fireballs...); 0 = off. */
		public float invulnerableSeconds = 1.0F;
		public float paralyzeSeconds = 2.0F;
		/** The same at the top monk level. */
		public float paralyzeMaxSeconds = 4.0F;
		/** How near the arrival (blocks). */
		public float paralyzeRadius = 5.0F;
		/** Bosses (Wither, Ender Dragon, Warden...) are paralyzed too. */
		public boolean paralyzeBosses = false;
		/** Only the ones that do not see you at the arrival are paralyzed (behind them, or a block in the way); the ones looking at you are not. */
		public boolean paralyzeOnlyUnseen = true;
		/** How much the preview line bends upward like a thrown arc (0 = straight, 100 = high arc). */
		public int previewCurve = 35;
		/** Translucent copy of your own player model where you will land. */
		public ShadowMode shadowMode = ShadowMode.TARGET;
		/** "Along the path": how many shadows at most (the last one is at the destination). */
		public int shadowCount = 4;
		/** "Along the path": smallest distance between two shadows, in blocks. */
		public float shadowSpacing = 3.0F;
		public int shadowColor = 0x9966FF;
		/** Shadow opacity in percent (100 = solid). */
		public int shadowOpacity = 40;
	}

	public enum AnimationMode {
		OWN,
		OFF
	}

	public enum ShadowMode {
		/** No shadow. */
		OFF,
		/** One shadow at the destination. */
		TARGET,
		/** Several shadows along the way, the last one at the destination. */
		PATH
	}

	public enum PreviewMode {
		/** No particles at all. */
		OFF,
		/** A small dot where you will land. */
		DOT,
		/** A dotted line from you to the landing spot. */
		LINE,
		/** A column of particles at the landing spot (the original look). */
		FULL
	}

	/** Water related settings of the water breathing abilities. */
	public enum SneakMode { TAP, HOLD }

	public static final class Water {
		/** Hide the air bubbles above the hotbar while you have infinite air. */
		public boolean hideAirBubbles = false;
		/** Monks with water breathing mine at full speed underwater, even floating. */
		public boolean underwaterMining = true;
		/** River currents (vanilla flowing water or mods like Streams) don't push monks who hold their depth. */
		public boolean ignoreCurrents = true;
		/** Not used any more: Shift sinks only while held (no tap toggle). Kept so old config files still load. */
		public SneakMode sneakMode = SneakMode.HOLD;
		/** While you let go, currents (also Streams) carry you. */
		public boolean letGoCurrents = true;
		/** While you let go, magma bubble columns pull you down normally. */
		public boolean letGoColumns = true;
		/** Extra downward speed while you let go (0 = only the normal water gravity). */
		public float sinkSpeed = 0.03F;
		/** Swimming while looking down pushes you down by this much per tick (0 = vanilla); looking straight down it also stops the drift forward. */
		public float diveSpeed = 0.05F;
		/** Swimming while looking up pushes you up by this much per tick (0 = vanilla); looking straight up it also stops the drift forward. */
		public float riseSpeed = 0.05F;
	}

	public static final class Flight {
		/** Vanilla flying speed is 0.05. */
		public float minSpeed = 0.01F;
		public float maxSpeed = 0.10F;
		/** Speed set when monk flight is unlocked or comes back (after armor, death...). */
		public float defaultSpeed = 0.035F;
	}

	/** Client-side controls (scroll wheel modifiers and step sizes). */
	public static final class Controls {
		/** Which keys adjust the blink distance, the running speed and the flight speed. */
		public ControlScheme scheme = ControlScheme.ARROWS;
		/** Each change of the blink distance is at least this % of the current distance (0 = always the fixed step). */
		public float blinkStepPercent = 10.0F;
		public float blinkStep = 1.0F;
		/** Step of the running bonus scale (1.0 = the full bonus of your level). */
		public float runStep = 0.1F;
		/** Share of the running bonus used while walking (not sprinting): 0.25 = a quarter, still following the chosen %. */
		public float walkShare = 0.25F;
		public float maxRunScale = 2.0F;
		public float flyStep = 0.005F;
		/** Show the new value in the action bar when it changes. */
		public boolean showChanges = true;
	}

	public static final class Equipment {
		/** In strict mode anything worn in an armor slot counts as armor (except whitelisted items). */
		public boolean strictArmor = false;
		public List<String> whitelist = new ArrayList<>(List.of(
				"minecraft:carved_pumpkin", "minecraft:skeleton_skull", "minecraft:wither_skeleton_skull",
				"minecraft:zombie_head", "minecraft:creeper_head", "minecraft:player_head",
				"minecraft:piglin_head", "minecraft:dragon_head"));
		public List<String> blacklist = new ArrayList<>();
	}

	public static final class Gameplay {
		public boolean announceLevelUps = true;
		/** The toughness a monk grows into (a little more life, less damage taken, more resistance to knockback), up to the level below. */
		public boolean resilience = true;
		public int resilienceLevel = 20;
		/** Extra max health at the full level, in health points (10 = five hearts). */
		public float resilienceHealth = 20.0F;
		/** Share of the damage taken less at the full level, without armor (0.2 = 20% less, even from what ignores armor, like the Warden's sonic boom). */
		public float resilienceDamage = 0.2F;
		/** Knockback resistance added at the full level, without armor (0.3 = 30%). */
		public float resilienceKnockback = 0.3F;
		/** Damage added to a weapon or tool held by a monk with the Strength ability (the item's own damage stays). */
		public float toolBonus = 2.0F;
		/** The same, from the monk level below on. */
		public float toolBonusHigh = 10.0F;
		public int toolBonusLevel = 20;
		/** Sneaking perfectly still for a few seconds (empty hands, no armor) sits the character cross-legged in meditation. */
		public boolean meditationPose = true;
		/** OWN: the meditation pose of this mod is drawn last, over any animation mod. OFF: the pose is left to the animation mods (Emotecraft, EMF/Fresh Animations...). */
		public AnimationMode meditationAnimation = AnimationMode.OWN;
		public int meditationSitSeconds = 3;
		/** Reflex blink: hurt while meditating / idle (from the level that gives Blink) or at the top levels (any time), the monk may blink away to a safe spot. */
		public boolean evasiveBlink = true;
		/** The big reflex blink (meditating / idle) only works after the monk has been calm (still or meditating) this many seconds without a break. */
		public int evasiveRestSeconds = 60;
		/** In a fight the reflex works at any time (any damage but drowning): the chance is tiny when the monk just got Blink and grows to the maximum at the last level. */
		public boolean evasiveCombat = true;
		public float evasiveCombatChance = 0.03F;
		public float evasiveCombatChanceMax = 0.90F;
		/** Blocks from the mob (or from where the monk was hurt) where it lands. */
		public int evasiveCombatMinDistance = 3;
		public int evasiveCombatMaxDistance = 5;
		/** Projectiles (shulker bullets, fireballs, arrows...): just a sidestep. Chance of dodging in place (no teleport at all), else it moves this many blocks. */
		public float evasiveProjectileStayChance = 0.45F;
		public int evasiveProjectileMinDistance = 1;
		public int evasiveProjectileMaxDistance = 2;
		/** A mob's hit lands with no counter and no blink: the monk hides at the nearest spot (up to this many blocks) that the mobs around can neither see nor reach. */
		public boolean evasiveHide = true;
		public int evasiveHideMaxDistance = 24;
		/** Very long AFK (no key, no click for this many minutes): every few seconds more of it, the flight lands farther (so a warden that keeps finding the monk is left behind). */
		public boolean evasiveDeep = true;
		public int evasiveDeepMinutes = 40;
		public int evasiveDeepStepSeconds = 10;
		public int evasiveDeepStepBlocks = 10;
		public int evasiveDeepMaxDistance = 100;
		/** Chance while meditating/idle: at the level that gives Blink ... and just below the top levels. */
		public float evasiveLowChance = 0.25F;
		public float evasiveLowChanceMax = 0.60F;
		/** Radius (blocks) of that blink. */
		public int evasiveLowRadius = 10;
		/** From this level every hit can trigger it (any time, not only idle). */
		public int evasiveHighLevel = 18;
		/** Chance at that level, and at the last level (in between it grows). */
		public float evasiveHighChance = 0.80F;
		public float evasiveHighChanceMax = 0.90F;
		public int evasiveHighMinRadius = 15;
		public int evasiveHighMaxRadius = 20;
		/** Seconds before it can trigger again. */
		public float evasiveCooldownSeconds = 1.0F;
		/** Counter attack: blink next to / behind the mob that hit (it counters even when there is no room to blink). */
		public boolean counterTeleport = true;
		public float counterBehindChance = 0.5F;
		/** Counter attack: chance of a critical and how much more it hits. */
		public float counterCritChance = 0.15F;
		public float counterCritMultiplier = 2.0F;
		/** Counter attack: rare chain that strikes every hostile mob around (chance at the first level ... at the last), within this radius. */
		public float counterAoeChance = 0.03F;
		public float counterAoeChanceMax = 0.10F;
		public int counterAoeRadius = 10;
		/** The eyes close (with a little animation) when the character goes into meditation and open when it ends. */
		public boolean meditationCloseEyes = true;
		/** Sitting in meditation: how high (blocks) the monk hovers over the ground at the top level (it grows with the level from 0). */
		public float meditationSitLiftMax = 0.8F;
		/** Name of an Emotecraft emote to play while sitting in meditation (empty = the pose of this mod). Needs Emotecraft; an unknown name does nothing. */
		public String meditationEmoteSit = "Monk Meditation (sit)";
		/** Name of an Emotecraft emote to play while floating in meditation (empty = the pose of this mod). */
		public String meditationEmoteFloat = "Monk Meditation (float)";
		/** From the level below, a monk who does not play for a few minutes floats in meditation until they play again. */
		public boolean meditationFloat = true;
		public int meditationFloatLevel = 20;
		/** The wait is a random time between these two (minutes, up to 5 hours). */
		/** Not used any more (see the seconds below); kept so old config files still load and convert. */
		public int meditationIdleMinMinutes = 3;
		public int meditationIdleMaxMinutes = 5;
		/** How high the floating monk rises (blocks). */
		public float meditationFloatHeight = 1.2F;
		/** The wait before the floating meditation is a random time between these two, in SECONDS (-1 = take the old minutes setting). */
		public int meditationIdleMinSeconds = -1;
		public int meditationIdleMaxSeconds = -1;
		/**
		 * What the creeper says after the Gentle Plea ("please don't explode"). Empty = the built-in text, translated into the language of each
		 * player. Your own text is shown as it is; to have one per language write "en_us=Please...|pt_br=Por favor..." (the first one is the fallback).
		 */
		public String pleaMessage = "";
		/** The "Blindness" level gives no blindness at all. */
		public boolean noBlindness = false;
		/** Catch Arrows: dodge projectiles coming from behind. Off = for every level, whatever levels.json says. */
		public boolean backDodge = true;
		/** Catch Arrows: chance to catch projectiles from behind. Off = for every level. */
		public boolean backCatch = true;
		/** With time stopped, hold Shift: the world around you runs backwards. */
		public boolean rewindEnabled = true;
		/** How far back it can go, in seconds (what was remembered before you stopped time). */
		public int rewindSeconds = 30;
		/** How far around a monk who can stop time things are remembered, in blocks. */
		public int rewindRadius = 100;
		/** Ticks undone per server tick while rewinding (1 = real speed backwards, 4 = four times faster). */
		public int rewindSpeed = 4;
		/** Rewind also takes the time of day back. */
		public boolean rewindDayTime = false;
		/** Rewind also puts back the blocks that changed. */
		public boolean rewindBlocks = true;
		/** Chance to catch an arrow that comes from behind when the level has no back catch of its own; if it fails the arrow hits you. */
		public float backCatchChance = 0.15F;
		/** Ability types switched off everywhere, whatever levels.json says. */
		public List<String> disabledAbilities = new ArrayList<>();
		/** Progress messages in the action bar when progress changes. */
		public boolean actionBarProgress = false;
		/** Allow /monk info for non-operators. */
		public boolean infoCommandForEveryone = true;
		/** Monks wearing heavy armor are slowed down: lost speed per heavy piece (0.15 = 15%). */
		public float heavyArmorSlowdown = 0.15F;
		/** Monks wearing heavy armor can't break blocks with pickaxes or axes. */
		public boolean heavyArmorNoTools = true;
		/** Armor pieces that count as heavy. */
		public List<String> heavyArmor = new ArrayList<>(List.of(
				"minecraft:iron_helmet", "minecraft:iron_chestplate", "minecraft:iron_leggings", "minecraft:iron_boots",
				"minecraft:diamond_helmet", "minecraft:diamond_chestplate", "minecraft:diamond_leggings", "minecraft:diamond_boots",
				"minecraft:netherite_helmet", "minecraft:netherite_chestplate", "minecraft:netherite_leggings", "minecraft:netherite_boots"));
	}

	public static final class Performance {
		/** Ticks between "stare" ray casts (withering stare, wither skeleton staring contest). */
		public int stareInterval = 4;
		/** Ticks between enderman scans for the meditation requirement. */
		public int endermanScanInterval = 5;
		/** Ticks between equipment checks (armor / weapons) per player. */
		public int equipmentCheckInterval = 5;
	}

	public void sanitize() {
		if (hud == null) hud = new Hud();
		if (blink == null) blink = new Blink();
		if (equipment == null) equipment = new Equipment();
		if (gameplay == null) gameplay = new Gameplay();
		if (performance == null) performance = new Performance();
		if (flight == null) flight = new Flight();
		if (water == null) water = new Water();
		// 2.45.0: the meditation uses the Monk's own emotes ("Monk Meditation (sit)" / "(float)", written by this mod); an empty setting or one of the
		// older choices (somebody else's "Meditation" emote) becomes the Monk's own. Set the animation to OFF to switch the emotes off.
		if (gameplay.meditationEmoteSit == null || gameplay.meditationEmoteSit.isBlank() || "Meditation".equalsIgnoreCase(gameplay.meditationEmoteSit)
				|| "Meditation (sit)".equalsIgnoreCase(gameplay.meditationEmoteSit)) {
			gameplay.meditationEmoteSit = "Monk Meditation (sit)";
		}
		if (gameplay.meditationEmoteFloat == null || gameplay.meditationEmoteFloat.isBlank() || "Meditation".equalsIgnoreCase(gameplay.meditationEmoteFloat)
				|| "meditation fly".equalsIgnoreCase(gameplay.meditationEmoteFloat)) {
			gameplay.meditationEmoteFloat = "Monk Meditation (float)";
		}
		if (gameplay.meditationAnimation == null) {
			gameplay.meditationAnimation = AnimationMode.OWN;
		}
		gameplay.meditationSitLiftMax = Math.max(0F, Math.min(3F, gameplay.meditationSitLiftMax));
		gameplay.evasiveLowChance = Math.max(0F, Math.min(1F, gameplay.evasiveLowChance));
		gameplay.evasiveLowChanceMax = Math.max(0F, Math.min(1F, gameplay.evasiveLowChanceMax));
		gameplay.evasiveHighChance = Math.max(0F, Math.min(1F, gameplay.evasiveHighChance));
		gameplay.evasiveHighChanceMax = Math.max(0F, Math.min(1F, gameplay.evasiveHighChanceMax));
		gameplay.evasiveRestSeconds = Math.max(1, Math.min(1800, gameplay.evasiveRestSeconds));
		gameplay.evasiveCombatChance = Math.max(0F, Math.min(1F, gameplay.evasiveCombatChance));
		gameplay.evasiveCombatChanceMax = Math.max(0F, Math.min(1F, gameplay.evasiveCombatChanceMax));
		gameplay.evasiveCombatMinDistance = Math.max(1, Math.min(40, gameplay.evasiveCombatMinDistance));
		gameplay.evasiveCombatMaxDistance = Math.max(gameplay.evasiveCombatMinDistance, Math.min(60, gameplay.evasiveCombatMaxDistance));
		gameplay.evasiveProjectileStayChance = Math.max(0F, Math.min(1F, gameplay.evasiveProjectileStayChance));
		gameplay.evasiveProjectileMinDistance = Math.max(1, Math.min(10, gameplay.evasiveProjectileMinDistance));
		gameplay.evasiveDeepMinutes = Math.max(1, Math.min(600, gameplay.evasiveDeepMinutes));
		gameplay.evasiveDeepStepSeconds = Math.max(1, Math.min(300, gameplay.evasiveDeepStepSeconds));
		gameplay.evasiveDeepStepBlocks = Math.max(1, Math.min(50, gameplay.evasiveDeepStepBlocks));
		gameplay.evasiveDeepMaxDistance = Math.max(10, Math.min(300, gameplay.evasiveDeepMaxDistance));
		gameplay.evasiveHideMaxDistance = Math.max(4, Math.min(64, gameplay.evasiveHideMaxDistance));
		gameplay.evasiveProjectileMaxDistance = Math.max(gameplay.evasiveProjectileMinDistance, Math.min(20, gameplay.evasiveProjectileMaxDistance));
		gameplay.counterBehindChance = Math.max(0F, Math.min(1F, gameplay.counterBehindChance));
		gameplay.counterCritChance = Math.max(0F, Math.min(1F, gameplay.counterCritChance));
		gameplay.counterCritMultiplier = Math.max(1F, Math.min(20F, gameplay.counterCritMultiplier));
		gameplay.counterAoeChance = Math.max(0F, Math.min(1F, gameplay.counterAoeChance));
		gameplay.counterAoeChanceMax = Math.max(0F, Math.min(1F, gameplay.counterAoeChanceMax));
		gameplay.counterAoeRadius = Math.max(3, Math.min(32, gameplay.counterAoeRadius));
		gameplay.evasiveLowRadius = Math.max(5, Math.min(40, gameplay.evasiveLowRadius));
		gameplay.evasiveHighLevel = Math.max(1, Math.min(1000, gameplay.evasiveHighLevel));
		gameplay.evasiveHighMinRadius = Math.max(5, Math.min(60, gameplay.evasiveHighMinRadius));
		gameplay.evasiveHighMaxRadius = Math.max(gameplay.evasiveHighMinRadius, Math.min(60, gameplay.evasiveHighMaxRadius));
		gameplay.evasiveCooldownSeconds = Math.max(0F, Math.min(30F, gameplay.evasiveCooldownSeconds));
		gameplay.meditationSitSeconds = clamp(gameplay.meditationSitSeconds, 1, 300);
		gameplay.meditationFloatLevel = clamp(gameplay.meditationFloatLevel, 0, 1000);
		gameplay.meditationIdleMinMinutes = clamp(gameplay.meditationIdleMinMinutes, 1, 300);
		gameplay.meditationIdleMaxMinutes = clamp(gameplay.meditationIdleMaxMinutes, gameplay.meditationIdleMinMinutes, 300);
		if (gameplay.meditationIdleMinSeconds < 0) {
			gameplay.meditationIdleMinSeconds = gameplay.meditationIdleMinMinutes * 60; // from the old setting in minutes
		}
		if (gameplay.meditationIdleMaxSeconds < 0) {
			gameplay.meditationIdleMaxSeconds = gameplay.meditationIdleMaxMinutes * 60;
		}
		gameplay.meditationIdleMinSeconds = clamp(gameplay.meditationIdleMinSeconds, 3, 18000);
		gameplay.meditationIdleMaxSeconds = clamp(gameplay.meditationIdleMaxSeconds, gameplay.meditationIdleMinSeconds, 18000);
		gameplay.meditationFloatHeight = Math.max(0.0F, Math.min(5.0F, gameplay.meditationFloatHeight));
		gameplay.toolBonus = Math.max(0.0F, Math.min(2048.0F, gameplay.toolBonus));
		gameplay.toolBonusHigh = Math.max(0.0F, Math.min(2048.0F, gameplay.toolBonusHigh));
		gameplay.toolBonusLevel = clamp(gameplay.toolBonusLevel, 0, 1000);
		gameplay.resilienceLevel = clamp(gameplay.resilienceLevel, 1, 1000);
		gameplay.resilienceHealth = Math.max(0.0F, Math.min(200.0F, gameplay.resilienceHealth));
		gameplay.resilienceDamage = Math.max(0.0F, Math.min(0.9F, gameplay.resilienceDamage));
		gameplay.resilienceKnockback = Math.max(0.0F, Math.min(1.0F, gameplay.resilienceKnockback));
		if (gameplay.pleaMessage == null) {
			gameplay.pleaMessage = "";
		}
		gameplay.pleaMessage = gameplay.pleaMessage.replaceAll("\\p{Cntrl}", " ").trim();
		if (gameplay.pleaMessage.length() > 400) {
			gameplay.pleaMessage = gameplay.pleaMessage.substring(0, 400);
		}
		if (water.sneakMode == null) water.sneakMode = SneakMode.TAP;
		water.sinkSpeed = Math.max(0F, Math.min(1F, water.sinkSpeed));
		water.diveSpeed = Math.max(0F, Math.min(0.3F, water.diveSpeed));
		water.riseSpeed = Math.max(0F, Math.min(0.3F, water.riseSpeed));
		if (blink.previewMode == null) blink.previewMode = PreviewMode.FULL;
		if (!blink.previewParticles) {
			blink.previewMode = PreviewMode.OFF;
			blink.previewParticles = true;
		}
		blink.climbHeight = clamp(blink.climbHeight, 0, 255);
		blink.syncRange = Math.max(64F, Math.min(29_999_984F, blink.syncRange));
		blink.previewDensity = clamp(blink.previewDensity, 1, 10);
		blink.previewColor &= 0xFFFFFF;
		blink.previewCurve = clamp(blink.previewCurve, 0, 100);
		if (blink.shadowMode == null) blink.shadowMode = ShadowMode.TARGET;
		blink.shadowCount = clamp(blink.shadowCount, 1, 16);
		blink.shadowSpacing = Math.max(1F, Math.min(32F, blink.shadowSpacing));
		blink.shadowColor &= 0xFFFFFF;
		blink.shadowOpacity = clamp(blink.shadowOpacity, 10, 100);
		blink.soundVolume = clamp(blink.soundVolume, 0, 100);
		blink.teleportParticleIntensity = clamp(blink.teleportParticleIntensity, 1, 10);
		blink.cameraEffectIntensity = clamp(blink.cameraEffectIntensity, 1, 10);
		blink.cameraEffectSeconds = Math.max(0.2F, Math.min(4.0F, blink.cameraEffectSeconds));
		blink.paralyzeSeconds = Math.max(0F, Math.min(60F, blink.paralyzeSeconds));
		blink.invulnerableSeconds = Math.max(0F, Math.min(10F, blink.invulnerableSeconds));
		blink.paralyzeMaxSeconds = Math.max(0F, Math.min(60F, blink.paralyzeMaxSeconds));
		blink.paralyzeRadius = Math.max(1F, Math.min(32F, blink.paralyzeRadius));
		if (configVersion >= 2 && configVersion < 3) {
			// 2.9.0: the blink goes up to 5000 blocks; whoever had the old maximum gets the new one
			if (blink.range >= 255F) {
				blink.range = 5000F;
			}
			configVersion = 3;
		}
		if (configVersion < 2) {
			// 2.5.0: monk flight was far too fast.
			flight.minSpeed = Math.min(flight.minSpeed, 0.01F);
			flight.maxSpeed = Math.min(flight.maxSpeed, 0.10F);
			if (controls != null) {
				controls.flyStep = Math.min(controls.flyStep, 0.005F);
			}
			configVersion = 3;
		}
		if (configVersion < 4) {
			// 2.9.3: running / flight speed moved from Ctrl/Space + mouse wheel to the arrow keys
			configVersion = 4;
		}
		if (configVersion < 5) {
			// 2.13.3: far blink off made every blink at a distance do nothing, silently; it is turned on once
			blink.farBlink = true;
			configVersion = 5;
		}
		if (configVersion < 6) {
			// 2.16.1: Mob Sense shows every mob in range by default (the hidden-only check cost frames); set once
			if (vision == null) vision = new Vision();
			vision.onlyHidden = false;
			configVersion = 6;
		}
		flight.defaultSpeed = Math.max(flight.minSpeed, Math.min(flight.maxSpeed, flight.defaultSpeed));
		if (controls == null) controls = new Controls();
		if (mining == null) mining = new Mining();
		if (vision == null) vision = new Vision();
		if (vision.mode == null) vision.mode = VisionMode.OUTLINE;
		if (portal == null) portal = new PortalLook();
		if (portal.style == null) portal.style = PortalStyle.SHADOW;
		portal.color &= 0xFFFFFF;
		vision.hostileColor &= 0xFFFFFF;
		vision.passiveColor &= 0xFFFFFF;
		vision.range = clamp(vision.range, 5, 100);
		vision.sneakRange = clamp(vision.sneakRange, 10, 100);
		vision.dotSize = clamp(vision.dotSize, 2, 16);
		gameplay.backCatchChance = Math.max(0F, Math.min(1F, gameplay.backCatchChance));
		gameplay.rewindSeconds = clamp(gameplay.rewindSeconds, 1, 300);
		gameplay.rewindRadius = clamp(gameplay.rewindRadius, 16, 256);
		gameplay.rewindSpeed = clamp(gameplay.rewindSpeed, 1, 20);
		if (configVersion < 7) {
			// 2.20.0: the rewind remembers 30 seconds (10 before) and takes things back much more completely
			gameplay.rewindSeconds = 30;
			configVersion = 7;
		}
		if (configVersion < 8) {
			// 2.57.0: the counter against every mob around is a bit more likely (3% -> 10%); a value the player changed is kept
			if (Math.abs(gameplay.counterAoeChance - 0.01F) < 1.0E-4F && Math.abs(gameplay.counterAoeChanceMax - 0.05F) < 1.0E-4F) {
				gameplay.counterAoeChance = 0.03F;
				gameplay.counterAoeChanceMax = 0.10F;
			}
			configVersion = 8;
		}
		if (configVersion < 9) {
			// 2.61.0: Mob Sense reaches 20 blocks by default (48 before); a range the player set is kept
			if (vision.range == 48) {
				vision.range = 20;
			}
			configVersion = 9;
		}
		if (configVersion < 10) {
			// 2.64.0: a little less dodging a projectile in place (45%, it was 60%); a chance the player set is kept
			if (gameplay.evasiveProjectileStayChance == 0.6F) {
				gameplay.evasiveProjectileStayChance = 0.45F;
			}
			configVersion = 10;
		}
		if (mining.blockSpeeds == null) mining.blockSpeeds = new ArrayList<>();
		mining.speedMultiplier = Math.max(0F, Math.min(100_000F, mining.speedMultiplier));
		if (controls.scheme == null) controls.scheme = ControlScheme.ARROWS;
		if (gameplay.heavyArmor == null) gameplay.heavyArmor = new ArrayList<>();
		gameplay.heavyArmorSlowdown = Math.max(0F, Math.min(0.25F, gameplay.heavyArmorSlowdown));
		blink.minRange = Math.max(0.5F, Math.min(blink.range, blink.minRange));
		blink.groundSearchDepth = clamp(blink.groundSearchDepth, 0, 64);
		flight.minSpeed = Math.max(0.001F, Math.min(1F, flight.minSpeed));
		flight.maxSpeed = Math.max(flight.minSpeed, Math.min(2F, flight.maxSpeed));
		controls.blinkStep = Math.max(0.1F, Math.min(100_000F, controls.blinkStep));
		controls.blinkStepPercent = Math.max(0F, Math.min(100F, controls.blinkStepPercent));
		controls.runStep = Math.max(0.01F, Math.min(5F, controls.runStep));
		controls.walkShare = Math.max(0F, Math.min(1F, controls.walkShare));
		controls.maxRunScale = Math.max(0F, Math.min(10F, controls.maxRunScale));
		controls.flyStep = Math.max(0.001F, Math.min(0.5F, controls.flyStep));
		if (hud.style == null) hud.style = HudStyle.RING;
		if (hud.corner == null) hud.corner = HudCorner.BOTTOM_RIGHT;
		hud.size = clamp(hud.size, 8, 128);
		hud.opacity = Math.max(0.05F, Math.min(1F, hud.opacity));
		hud.visibleTicks = clamp(hud.visibleTicks, 0, 1200);
		blink.range = Math.max(1F, Math.min(29_999_984F, blink.range));
		blink.cooldownTicks = clamp(blink.cooldownTicks, 0, 1200);
		blink.fallDamage = Math.max(0F, blink.fallDamage);
		if (equipment.whitelist == null) equipment.whitelist = new ArrayList<>();
		if (equipment.blacklist == null) equipment.blacklist = new ArrayList<>();
		if (gameplay.disabledAbilities == null) gameplay.disabledAbilities = new ArrayList<>();
		performance.stareInterval = clamp(performance.stareInterval, 1, 40);
		performance.endermanScanInterval = clamp(performance.endermanScanInterval, 1, 40);
		performance.equipmentCheckInterval = clamp(performance.equipmentCheckInterval, 1, 40);
	}

	private static int clamp(int v, int min, int max) {
		return Math.max(min, Math.min(max, v));
	}
}
