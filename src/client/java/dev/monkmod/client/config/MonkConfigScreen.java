package dev.monkmod.client.config;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import dev.isxander.yacl3.api.ButtonOption;
import dev.isxander.yacl3.api.ConfigCategory;
import dev.isxander.yacl3.api.LabelOption;
import dev.isxander.yacl3.api.ListOption;
import dev.isxander.yacl3.api.Option;
import dev.isxander.yacl3.api.OptionDescription;
import dev.isxander.yacl3.api.OptionGroup;
import dev.isxander.yacl3.api.YetAnotherConfigLib;
import dev.isxander.yacl3.api.controller.ColorControllerBuilder;
import dev.isxander.yacl3.api.controller.EnumControllerBuilder;
import dev.isxander.yacl3.api.controller.FloatFieldControllerBuilder;
import dev.isxander.yacl3.api.controller.FloatSliderControllerBuilder;
import dev.isxander.yacl3.api.controller.IntegerFieldControllerBuilder;
import dev.isxander.yacl3.api.controller.IntegerSliderControllerBuilder;
import dev.isxander.yacl3.api.controller.StringControllerBuilder;
import dev.isxander.yacl3.api.controller.TickBoxControllerBuilder;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Util;

import dev.monkmod.command.MonkCommand;
import dev.monkmod.config.LevelsFile;
import dev.monkmod.config.MonkConfig;
import dev.monkmod.config.MonkConfigManager;
import dev.monkmod.type.MonkType;
import dev.monkmod.type.MonkTypes;
import dev.monkmod.type.ParamSpec;
import dev.monkmod.type.Params;

/**
 * The full in-game editor. Works on copies of the config and only writes them on "Save".
 * In singleplayer the running world picks the changes up immediately (abilities, advancements, HUD).
 */
public final class MonkConfigScreen {
	private MonkConfigScreen() {
	}

	private static MutableComponent t(String key, Object... args) {
		return Component.translatable("monk.config." + key, args);
	}

	private static OptionDescription d(String key) {
		return OptionDescription.of(Component.translatable("monk.config." + key + ".desc"));
	}

	public static Screen create(Screen parent) {
		MonkConfig defaults = new MonkConfig();
		MonkConfig cfg = MonkConfigManager.GSON.fromJson(MonkConfigManager.GSON.toJson(MonkConfigManager.config()), MonkConfig.class);
		cfg.sanitize();
		LevelsFile levels = MonkConfigManager.levelsCopy();

		return YetAnotherConfigLib.createBuilder()
				.title(t("title"))
				.categories(general(cfg, defaults))
				.category(abilities(cfg, defaults, levels))
				.category(levels(levels, parent))
				.category(equipment(cfg, defaults))
				.category(performance(cfg, defaults))
				.save(() -> save(cfg, levels))
				.build()
				.generateScreen(parent);
	}

	private static void save(MonkConfig cfg, LevelsFile levels) {
		List<String> errors = MonkConfigManager.save(cfg, levels);
		Minecraft mc = Minecraft.getInstance();
		IntegratedServer server = mc.getSingleplayerServer();
		if (server != null) {
			server.execute(() -> MonkCommand.applyReload(server));
		}
		if (mc.player != null) {
			if (errors.isEmpty()) {
				mc.player.displayClientMessage(t("saved").withStyle(ChatFormatting.GREEN), false);
			} else {
				mc.player.displayClientMessage(t("saved_with_errors", errors.size()).withStyle(ChatFormatting.RED), false);
				errors.stream().limit(8).forEach(e -> mc.player.displayClientMessage(Component.literal(" - " + e).withStyle(ChatFormatting.GRAY), false));
			}
		}
	}

	// ------------------------------------------------------------------ general

	private static List<ConfigCategory> general(MonkConfig cfg, MonkConfig def) {
		MonkConfig.Hud h = cfg.hud;
		MonkConfig.Hud hd = def.hud;
		OptionGroup hud = OptionGroup.createBuilder().name(t("hud")).description(d("hud"))
				.option(bool("hud.enabled", hd.enabled, () -> h.enabled, v -> h.enabled = v))
				.option(Option.<MonkConfig.HudStyle>createBuilder().name(t("hud.style")).description(d("hud.style"))
						.binding(hd.style, () -> h.style, v -> h.style = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(MonkConfig.HudStyle.class)
								.formatValue(v -> t("hud.style." + v.name().toLowerCase())))
						.build())
				.option(Option.<MonkConfig.HudCorner>createBuilder().name(t("hud.corner")).description(d("hud.corner"))
						.binding(hd.corner, () -> h.corner, v -> h.corner = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(MonkConfig.HudCorner.class)
								.formatValue(v -> t("hud.corner." + v.name().toLowerCase())))
						.build())
				.option(intSlider("hud.offset_x", hd.offsetX, 0, 300, 1, () -> h.offsetX, v -> h.offsetX = v))
				.option(intSlider("hud.offset_y", hd.offsetY, 0, 300, 1, () -> h.offsetY, v -> h.offsetY = v))
				.option(intSlider("hud.size", hd.size, 8, 128, 1, () -> h.size, v -> h.size = v))
				.option(floatSlider("hud.opacity", hd.opacity, 0.05F, 1F, 0.05F, () -> h.opacity, v -> h.opacity = v))
				.option(bool("hud.show_percent", hd.showPercent, () -> h.showPercent, v -> h.showPercent = v))
				.option(bool("hud.show_icon", hd.showIcon, () -> h.showIcon, v -> h.showIcon = v))
				.option(bool("hud.always_visible", hd.alwaysVisible, () -> h.alwaysVisible, v -> h.alwaysVisible = v))
				.option(intSlider("hud.visible_ticks", hd.visibleTicks, 0, 400, 5, () -> h.visibleTicks, v -> h.visibleTicks = v))
				.option(color("hud.color_gain", hd.colorGain, () -> h.colorGain, v -> h.colorGain = v))
				.option(color("hud.color_loss", hd.colorLoss, () -> h.colorLoss, v -> h.colorLoss = v))
				.build();

		MonkConfig.Controls c = cfg.controls;
		MonkConfig.Controls cd = def.controls;
		OptionGroup controls = OptionGroup.createBuilder().name(t("controls")).description(d("controls"))
				.option(LabelOption.create(t("controls.info")))
				.option(Option.<MonkConfig.ControlScheme>createBuilder().name(t("controls.scheme")).description(d("controls.scheme"))
						.binding(cd.scheme, () -> c.scheme, v -> c.scheme = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(MonkConfig.ControlScheme.class)
								.formatValue(v -> t("controls.scheme." + v.name().toLowerCase())))
						.build())
				.option(floatField("controls.blink_step", cd.blinkStep, 0.1F, 100_000F, () -> c.blinkStep, v -> c.blinkStep = v))
				.option(floatSlider("controls.blink_step_percent", cd.blinkStepPercent, 0F, 50F, 1F, () -> c.blinkStepPercent, v -> c.blinkStepPercent = v))
				.option(floatSlider("controls.run_step", cd.runStep, 0.05F, 1F, 0.05F, () -> c.runStep, v -> c.runStep = v))
				.option(floatSlider("controls.walk_share", cd.walkShare, 0F, 1F, 0.05F, () -> c.walkShare, v -> c.walkShare = v))
				.option(floatSlider("controls.max_run_scale", cd.maxRunScale, 0.5F, 5F, 0.25F, () -> c.maxRunScale, v -> c.maxRunScale = v))
				.option(floatSlider("controls.fly_step", cd.flyStep, 0.001F, 0.05F, 0.001F, () -> c.flyStep, v -> c.flyStep = v))
				.option(bool("controls.show_changes", cd.showChanges, () -> c.showChanges, v -> c.showChanges = v))
				.build();

		MonkConfig.Gameplay g = cfg.gameplay;
		MonkConfig.Gameplay gd = def.gameplay;
		OptionGroup gameplay = OptionGroup.createBuilder().name(t("gameplay")).description(d("gameplay"))
				.option(bool("gameplay.announce", gd.announceLevelUps, () -> g.announceLevelUps, v -> g.announceLevelUps = v))
				.option(bool("gameplay.action_bar", gd.actionBarProgress, () -> g.actionBarProgress, v -> g.actionBarProgress = v))
				.option(bool("gameplay.info_everyone", gd.infoCommandForEveryone, () -> g.infoCommandForEveryone, v -> g.infoCommandForEveryone = v))
				.build();
		return List.of(
				ConfigCategory.createBuilder().name(t("category.general")).tooltip(t("category.general.desc"))
						.group(gameplay).group(hud)
						.option(ButtonOption.createBuilder().name(t("open_folder")).description(d("open_folder"))
								.action((screen, opt) -> Util.getPlatform().openPath(MonkConfigManager.dir())).build())
						.build(),
				ConfigCategory.createBuilder().name(t("category.controls")).tooltip(t("category.controls.desc"))
						.group(controls).build());
	}

	// ------------------------------------------------------------------ equipment

	private static ConfigCategory equipment(MonkConfig cfg, MonkConfig def) {
		MonkConfig.Equipment e = cfg.equipment;
		MonkConfig.Gameplay g = cfg.gameplay;
		MonkConfig.Gameplay gd = def.gameplay;
		OptionGroup heavyArmor = OptionGroup.createBuilder().name(t("heavy_armor")).description(d("heavy_armor"))
				.option(floatSlider("gameplay.heavy_slowdown", gd.heavyArmorSlowdown, 0F, 0.25F, 0.05F, () -> g.heavyArmorSlowdown, v -> g.heavyArmorSlowdown = v))
				.option(bool("gameplay.heavy_no_tools", gd.heavyArmorNoTools, () -> g.heavyArmorNoTools, v -> g.heavyArmorNoTools = v))
				.option(Option.<String>createBuilder().name(t("gameplay.heavy_list")).description(d("gameplay.heavy_list"))
						.binding(String.join(", ", gd.heavyArmor), () -> String.join(", ", g.heavyArmor), v -> {
							g.heavyArmor.clear();
							for (String part : v.split(",")) {
								if (!part.isBlank()) {
									g.heavyArmor.add(part.trim());
								}
							}
						})
						.controller(StringControllerBuilder::create).build())
				.build();
		return ConfigCategory.createBuilder().name(t("category.equipment")).tooltip(t("category.equipment.desc"))
				.group(heavyArmor)
				.option(LabelOption.create(t("equipment.info")))
				.option(bool("equipment.strict", def.equipment.strictArmor, () -> e.strictArmor, v -> e.strictArmor = v))
				.group(ListOption.<String>createBuilder().name(t("equipment.whitelist")).description(d("equipment.whitelist"))
						.binding(def.equipment.whitelist, () -> e.whitelist, v -> e.whitelist = new ArrayList<>(v))
						.controller(StringControllerBuilder::create).initial("minecraft:").build())
				.group(ListOption.<String>createBuilder().name(t("equipment.blacklist")).description(d("equipment.blacklist"))
						.binding(def.equipment.blacklist, () -> e.blacklist, v -> e.blacklist = new ArrayList<>(v))
						.controller(StringControllerBuilder::create).initial("minecraft:").build())
				.build();
	}

	// ------------------------------------------------------------------ performance

	private static ConfigCategory performance(MonkConfig cfg, MonkConfig def) {
		MonkConfig.Performance p = cfg.performance;
		MonkConfig.Performance pd = def.performance;
		MonkConfig.Blink b = cfg.blink;
		MonkConfig.Blink bd = def.blink;
		OptionGroup checks = OptionGroup.createBuilder().name(t("performance")).description(d("performance"))
				.option(intSlider("performance.stare", pd.stareInterval, 1, 40, 1, () -> p.stareInterval, v -> p.stareInterval = v))
				.option(intSlider("performance.enderman", pd.endermanScanInterval, 1, 40, 1, () -> p.endermanScanInterval, v -> p.endermanScanInterval = v))
				.option(intSlider("performance.equipment", pd.equipmentCheckInterval, 1, 40, 1, () -> p.equipmentCheckInterval, v -> p.equipmentCheckInterval = v))
				.build();
		OptionGroup preview = OptionGroup.createBuilder().name(t("blink_preview")).description(d("blink_preview"))
				.option(Option.<MonkConfig.PreviewMode>createBuilder().name(t("blink.preview_mode")).description(d("blink.preview_mode"))
						.binding(bd.previewMode, () -> b.previewMode, v -> b.previewMode = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(MonkConfig.PreviewMode.class)
								.formatValue(v -> t("blink.preview_mode." + v.name().toLowerCase())))
						.build())
				.option(color("blink.preview_color", bd.previewColor, () -> b.previewColor, v -> b.previewColor = v))
				.option(intSlider("blink.preview_density", bd.previewDensity, 1, 10, 1, () -> b.previewDensity, v -> b.previewDensity = v))
				.option(intSlider("blink.preview_curve", bd.previewCurve, 0, 100, 5, () -> b.previewCurve, v -> b.previewCurve = v))
				.option(bool("blink.sound", bd.sound, () -> b.sound, v -> b.sound = v))
				.option(intSlider("blink.sound_volume", bd.soundVolume, 0, 100, 5, () -> b.soundVolume, v -> b.soundVolume = v))
				.build();
		OptionGroup teleportFx = OptionGroup.createBuilder().name(t("blink_fx")).description(d("blink_fx"))
				.option(bool("blink.fx", bd.teleportParticles, () -> b.teleportParticles, v -> b.teleportParticles = v))
				.option(intSlider("blink.fx_intensity", bd.teleportParticleIntensity, 1, 10, 1, () -> b.teleportParticleIntensity, v -> b.teleportParticleIntensity = v))
				.option(bool("blink.camera", bd.cameraEffect, () -> b.cameraEffect, v -> b.cameraEffect = v))
				.option(floatSlider("blink.camera_seconds", bd.cameraEffectSeconds, 0.2F, 4F, 0.1F, () -> b.cameraEffectSeconds, v -> b.cameraEffectSeconds = v))
				.option(intSlider("blink.camera_intensity", bd.cameraEffectIntensity, 1, 10, 1, () -> b.cameraEffectIntensity, v -> b.cameraEffectIntensity = v))
				.option(bool("blink.camera_distortion", bd.cameraDistortion, () -> b.cameraDistortion, v -> b.cameraDistortion = v))
				.build();
		OptionGroup shadow = OptionGroup.createBuilder().name(t("blink_shadow")).description(d("blink_shadow"))
				.option(Option.<MonkConfig.ShadowMode>createBuilder().name(t("blink.shadow_mode")).description(d("blink.shadow_mode"))
						.binding(bd.shadowMode, () -> b.shadowMode, v -> b.shadowMode = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(MonkConfig.ShadowMode.class)
								.formatValue(v -> t("blink.shadow_mode." + v.name().toLowerCase())))
						.build())
				.option(intSlider("blink.shadow_count", bd.shadowCount, 1, 16, 1, () -> b.shadowCount, v -> b.shadowCount = v))
				.option(floatSlider("blink.shadow_spacing", bd.shadowSpacing, 1F, 32F, 0.5F, () -> b.shadowSpacing, v -> b.shadowSpacing = v))
				.option(color("blink.shadow_color", bd.shadowColor, () -> b.shadowColor, v -> b.shadowColor = v))
				.option(intSlider("blink.shadow_opacity", bd.shadowOpacity, 10, 100, 5, () -> b.shadowOpacity, v -> b.shadowOpacity = v))
				.build();
		return ConfigCategory.createBuilder().name(t("category.performance")).tooltip(t("category.performance.desc"))
				.group(checks).group(preview).group(teleportFx).group(shadow).build();
	}

	// ------------------------------------------------------------------ abilities (everything about each power)

	/** Name of an ability type, as players see it. */
	private static MutableComponent typeName(String key) {
		return Component.translatableWithFallback("monk.type.name." + key,
				Component.translatable("monk.advancements.ability." + (key.equals("mining") ? "mining.0" : key)).getString());
	}

	/** Translation key of the default name of one ability entry (some names change with their values). */
	private static String defaultNameKey(String type, JsonObject json) {
		if (type.equals("mining")) {
			int level = json.has("harvest_level") ? json.get("harvest_level").getAsInt() : 0;
			return "monk.advancements.ability.mining." + Math.max(0, Math.min(5, level));
		}
		return "monk.advancements.ability." + type;
	}

	/** Level heading: "Level 5 – Love" style, with the custom title when there is one. */
	private static Component levelTitle(LevelsFile levels, int i) {
		LevelsFile.LevelEntry entry = levels.levels.get(i);
		String req = entry.requirement != null && entry.requirement.has("type") ? entry.requirement.get("type").getAsString() : "?";
		return t("levels.level", i, Component.translatable("monk.config.req." + req));
	}

	private static ConfigCategory abilities(MonkConfig cfg, MonkConfig def, LevelsFile levels) {
		ConfigCategory.Builder category = ConfigCategory.createBuilder().name(t("category.abilities")).tooltip(t("category.abilities.desc"))
				.option(LabelOption.create(t("abilities.info")));
		for (MonkType<?> type : MonkTypes.ABILITIES.values()) {
			String key = type.key();
			if (key.equals("armor_toughness") && !usedInLevels(levels, key)) {
				continue; // Iron Skin is part of Iron Body now
			}
			OptionGroup.Builder group = OptionGroup.createBuilder().name(typeName(key))
					.description(OptionDescription.of(summary("ability", type))).collapsed(true);
			group.option(Option.<Boolean>createBuilder().name(t("abilities.enabled")).description(d("abilities.enabled"))
					.binding(true, () -> !cfg.gameplay.disabledAbilities.contains(key), v -> {
						cfg.gameplay.disabledAbilities.remove(key);
						if (!v) {
							cfg.gameplay.disabledAbilities.add(key);
						}
					})
					.controller(TickBoxControllerBuilder::create).build());
			globalOptions(key, cfg, def).forEach(group::option);
			if (key.equals("mob_sense")) {
				group.option(LabelOption.create(t("category.mob_sense.info")));
			}

			boolean any = false;
			for (int i = 0; i < levels.levels.size(); i++) {
				LevelsFile.LevelEntry entry = levels.levels.get(i);
				if (entry.add == null) {
					continue;
				}
				for (JsonObject ability : entry.add) {
					if (!ability.has("type") || !key.equals(ability.get("type").getAsString())) {
						continue;
					}
					any = true;
					group.option(LabelOption.create(Component.empty().append(levelTitle(levels, i)).withStyle(ChatFormatting.GOLD)));
					group.option(text(ability, "name", "levels.custom_name", Component.translatable(defaultNameKey(key, ability))));
					group.option(text(ability, "description", "levels.custom_desc", null));
					for (ParamSpec spec : type.params().values()) {
						group.option(param(ability, key, spec, "  "));
					}
				}
			}
			if (!any) {
				group.option(LabelOption.create(t("abilities.not_in_levels").withStyle(ChatFormatting.GRAY)));
			}
			category.group(group.build());
		}
		category.group(meditationGroup(cfg, def)); // not mixed into the "general" tab
		category.group(reflexGroup(cfg, def));
		return category.build();
	}

	/** Meditation (sit / float, also on its own when idle), with its settings in sections. Lives in the abilities tab. */
	private static OptionGroup meditationGroup(MonkConfig cfg, MonkConfig def) {
		MonkConfig.Gameplay g = cfg.gameplay;
		MonkConfig.Gameplay gd = def.gameplay;
		return OptionGroup.createBuilder().name(t("group.meditation")).description(d("group.meditation")).collapsed(true)
				.option(LabelOption.create(t("label.med_look").withStyle(ChatFormatting.GOLD)))
				.option(bool("gameplay.meditation_pose", gd.meditationPose, () -> g.meditationPose, v -> g.meditationPose = v))
				.option(Option.<MonkConfig.AnimationMode>createBuilder().name(t("gameplay.meditation_animation")).description(d("gameplay.meditation_animation"))
						.binding(gd.meditationAnimation, () -> g.meditationAnimation, v -> g.meditationAnimation = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(MonkConfig.AnimationMode.class)
								.formatValue(v -> t("gameplay.meditation_animation." + v.name().toLowerCase())))
						.build())
				.option(Option.<String>createBuilder().name(t("gameplay.meditation_emote_sit")).description(d("gameplay.meditation_emote_sit"))
						.binding(gd.meditationEmoteSit, () -> g.meditationEmoteSit, v -> g.meditationEmoteSit = v == null ? "" : v.trim())
						.controller(StringControllerBuilder::create).build())
				.option(Option.<String>createBuilder().name(t("gameplay.meditation_emote_float")).description(d("gameplay.meditation_emote_float"))
						.binding(gd.meditationEmoteFloat, () -> g.meditationEmoteFloat, v -> g.meditationEmoteFloat = v == null ? "" : v.trim())
						.controller(StringControllerBuilder::create).build())
				.option(bool("gameplay.meditation_close_eyes", gd.meditationCloseEyes, () -> g.meditationCloseEyes, v -> g.meditationCloseEyes = v))
				.option(LabelOption.create(t("label.med_sit").withStyle(ChatFormatting.GOLD)))
				.option(intSlider("gameplay.meditation_sit_seconds", gd.meditationSitSeconds, 1, 300, 1, () -> g.meditationSitSeconds, v -> g.meditationSitSeconds = v))
				.option(LabelOption.create(t("label.med_float").withStyle(ChatFormatting.GOLD)))
				.option(bool("gameplay.meditation_float", gd.meditationFloat, () -> g.meditationFloat, v -> g.meditationFloat = v))
				.option(intSlider("gameplay.meditation_float_level", gd.meditationFloatLevel, 0, 100, 1, () -> g.meditationFloatLevel, v -> g.meditationFloatLevel = v))
				.option(intSlider("gameplay.meditation_idle_min", gd.meditationIdleMinSeconds, 3, 18000, 1, () -> g.meditationIdleMinSeconds, v -> g.meditationIdleMinSeconds = v))
				.option(intSlider("gameplay.meditation_idle_max", gd.meditationIdleMaxSeconds, 3, 18000, 1, () -> g.meditationIdleMaxSeconds, v -> g.meditationIdleMaxSeconds = v))
				.option(floatSlider("gameplay.meditation_height", gd.meditationFloatHeight, 0F, 5F, 0.1F, () -> g.meditationFloatHeight, v -> g.meditationFloatHeight = v))
				.build();
	}

	/** The reflex blink (teleports away when hurt while meditating / idle), in sections. Lives in the abilities tab. */
	private static OptionGroup reflexGroup(MonkConfig cfg, MonkConfig def) {
		MonkConfig.Gameplay g = cfg.gameplay;
		MonkConfig.Gameplay gd = def.gameplay;
		return OptionGroup.createBuilder().name(t("group.reflex")).description(d("group.reflex")).collapsed(true)
				.option(LabelOption.create(t("label.ref_when").withStyle(ChatFormatting.GOLD)))
				.option(bool("gameplay.evasive_blink", gd.evasiveBlink, () -> g.evasiveBlink, v -> g.evasiveBlink = v))
				.option(intSlider("gameplay.evasive_idle_seconds", gd.evasiveRestSeconds, 1, 600, 1, () -> g.evasiveRestSeconds, v -> g.evasiveRestSeconds = v))
				.option(LabelOption.create(t("label.ref_low").withStyle(ChatFormatting.GOLD)))
				.option(floatSlider("gameplay.evasive_low_chance", gd.evasiveLowChance, 0F, 1F, 0.05F, () -> g.evasiveLowChance, v -> g.evasiveLowChance = v))
				.option(floatSlider("gameplay.evasive_low_chance_max", gd.evasiveLowChanceMax, 0F, 1F, 0.05F, () -> g.evasiveLowChanceMax, v -> g.evasiveLowChanceMax = v))
				.option(intSlider("gameplay.evasive_low_radius", gd.evasiveLowRadius, 5, 40, 1, () -> g.evasiveLowRadius, v -> g.evasiveLowRadius = v))
				.option(LabelOption.create(t("label.ref_high").withStyle(ChatFormatting.GOLD)))
				.option(intSlider("gameplay.evasive_high_level", gd.evasiveHighLevel, 1, 50, 1, () -> g.evasiveHighLevel, v -> g.evasiveHighLevel = v))
				.option(floatSlider("gameplay.evasive_high_chance", gd.evasiveHighChance, 0F, 1F, 0.05F, () -> g.evasiveHighChance, v -> g.evasiveHighChance = v))
				.option(floatSlider("gameplay.evasive_high_chance_max", gd.evasiveHighChanceMax, 0F, 1F, 0.05F, () -> g.evasiveHighChanceMax, v -> g.evasiveHighChanceMax = v))
				.option(intSlider("gameplay.evasive_high_min_radius", gd.evasiveHighMinRadius, 5, 60, 1, () -> g.evasiveHighMinRadius, v -> g.evasiveHighMinRadius = v))
				.option(intSlider("gameplay.evasive_high_max_radius", gd.evasiveHighMaxRadius, 5, 60, 1, () -> g.evasiveHighMaxRadius, v -> g.evasiveHighMaxRadius = v))
				.option(LabelOption.create(t("label.ref_fight").withStyle(ChatFormatting.GOLD)))
				.option(bool("gameplay.evasive_combat", gd.evasiveCombat, () -> g.evasiveCombat, v -> g.evasiveCombat = v))
				.option(floatSlider("gameplay.evasive_combat_chance", gd.evasiveCombatChance, 0F, 1F, 0.01F, () -> g.evasiveCombatChance, v -> g.evasiveCombatChance = v))
				.option(floatSlider("gameplay.evasive_combat_chance_max", gd.evasiveCombatChanceMax, 0F, 1F, 0.01F, () -> g.evasiveCombatChanceMax, v -> g.evasiveCombatChanceMax = v))
				.option(intSlider("gameplay.evasive_combat_min", gd.evasiveCombatMinDistance, 1, 40, 1, () -> g.evasiveCombatMinDistance, v -> g.evasiveCombatMinDistance = v))
				.option(intSlider("gameplay.evasive_combat_max", gd.evasiveCombatMaxDistance, 1, 60, 1, () -> g.evasiveCombatMaxDistance, v -> g.evasiveCombatMaxDistance = v))
				.option(LabelOption.create(t("label.ref_proj").withStyle(ChatFormatting.GOLD)))
				.option(floatSlider("gameplay.evasive_proj_stay", gd.evasiveProjectileStayChance, 0F, 1F, 0.05F, () -> g.evasiveProjectileStayChance, v -> g.evasiveProjectileStayChance = v))
				.option(intSlider("gameplay.evasive_proj_min", gd.evasiveProjectileMinDistance, 1, 10, 1, () -> g.evasiveProjectileMinDistance, v -> g.evasiveProjectileMinDistance = v))
				.option(intSlider("gameplay.evasive_proj_max", gd.evasiveProjectileMaxDistance, 1, 20, 1, () -> g.evasiveProjectileMaxDistance, v -> g.evasiveProjectileMaxDistance = v))
				.option(LabelOption.create(t("label.ref_deep").withStyle(ChatFormatting.GOLD)))
				.option(bool("gameplay.evasive_deep", gd.evasiveDeep, () -> g.evasiveDeep, v -> g.evasiveDeep = v))
				.option(intSlider("gameplay.evasive_deep_minutes", gd.evasiveDeepMinutes, 1, 180, 1, () -> g.evasiveDeepMinutes, v -> g.evasiveDeepMinutes = v))
				.option(intSlider("gameplay.evasive_deep_seconds", gd.evasiveDeepStepSeconds, 1, 120, 1, () -> g.evasiveDeepStepSeconds, v -> g.evasiveDeepStepSeconds = v))
				.option(intSlider("gameplay.evasive_deep_blocks", gd.evasiveDeepStepBlocks, 1, 50, 1, () -> g.evasiveDeepStepBlocks, v -> g.evasiveDeepStepBlocks = v))
				.option(intSlider("gameplay.evasive_deep_max", gd.evasiveDeepMaxDistance, 10, 300, 5, () -> g.evasiveDeepMaxDistance, v -> g.evasiveDeepMaxDistance = v))
				.option(LabelOption.create(t("label.ref_hide").withStyle(ChatFormatting.GOLD)))
				.option(bool("gameplay.evasive_hide", gd.evasiveHide, () -> g.evasiveHide, v -> g.evasiveHide = v))
				.option(intSlider("gameplay.evasive_hide_max", gd.evasiveHideMaxDistance, 4, 64, 1, () -> g.evasiveHideMaxDistance, v -> g.evasiveHideMaxDistance = v))
				.option(LabelOption.create(t("label.ref_other").withStyle(ChatFormatting.GOLD)))
				.option(floatSlider("gameplay.evasive_cooldown", gd.evasiveCooldownSeconds, 0F, 30F, 0.5F, () -> g.evasiveCooldownSeconds, v -> g.evasiveCooldownSeconds = v))
				.build();
	}

	private static boolean usedInLevels(LevelsFile levels, String key) {
		for (LevelsFile.LevelEntry e : levels.levels) {
			if (e.add != null && e.add.stream().anyMatch(a -> a.has("type") && key.equals(a.get("type").getAsString()))) {
				return true;
			}
		}
		return false;
	}

	/** Settings that belong to one power as a whole (not to a level). */
	private static List<Option<?>> globalOptions(String key, MonkConfig cfg, MonkConfig def) {
		List<Option<?>> list = new ArrayList<>();
		switch (key) {
			case "time_stop" -> {
				MonkConfig.Gameplay gr = cfg.gameplay;
				MonkConfig.Gameplay gdr = def.gameplay;
				list.add(bool("gameplay.rewind", gdr.rewindEnabled, () -> gr.rewindEnabled, v -> gr.rewindEnabled = v));
				list.add(intSlider("gameplay.rewind_seconds", gdr.rewindSeconds, 1, 300, 1, () -> gr.rewindSeconds, v -> gr.rewindSeconds = v));
				list.add(intSlider("gameplay.rewind_radius", gdr.rewindRadius, 16, 256, 4, () -> gr.rewindRadius, v -> gr.rewindRadius = v));
				list.add(intSlider("gameplay.rewind_speed", gdr.rewindSpeed, 1, 20, 1, () -> gr.rewindSpeed, v -> gr.rewindSpeed = v));
				list.add(bool("gameplay.rewind_day", gdr.rewindDayTime, () -> gr.rewindDayTime, v -> gr.rewindDayTime = v));
				list.add(bool("gameplay.rewind_blocks", gdr.rewindBlocks, () -> gr.rewindBlocks, v -> gr.rewindBlocks = v));
			}
			case "shadow_portal" -> {
				MonkConfig.PortalLook pl = cfg.portal;
				MonkConfig.PortalLook pd = def.portal;
				list.add(Option.<MonkConfig.PortalStyle>createBuilder().name(t("portal.style")).description(d("portal.style"))
						.binding(pd.style, () -> pl.style, v -> pl.style = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(MonkConfig.PortalStyle.class)
								.formatValue(v -> t("portal.style." + v.name().toLowerCase())))
						.build());
				list.add(color("portal.color", pd.color, () -> pl.color, v -> pl.color = v));
				list.add(bool("portal.double_tap", pd.doubleTap, () -> pl.doubleTap, v -> pl.doubleTap = v));
			}
			case "mob_sense" -> {
				MonkConfig.Vision vi = cfg.vision;
				MonkConfig.Vision vd = def.vision;
				list.add(Option.<MonkConfig.VisionMode>createBuilder().name(t("vision.mode")).description(d("vision.mode"))
						.binding(vd.mode, () -> vi.mode, v -> vi.mode = v)
						.controller(o -> EnumControllerBuilder.create(o).enumClass(MonkConfig.VisionMode.class)
								.formatValue(v -> t("vision.mode." + v.name().toLowerCase())))
						.build());
				list.add(color("vision.hostile_color", vd.hostileColor, () -> vi.hostileColor, v -> vi.hostileColor = v));
				list.add(color("vision.passive_color", vd.passiveColor, () -> vi.passiveColor, v -> vi.passiveColor = v));
				list.add(bool("vision.show_passive", vd.showPassive, () -> vi.showPassive, v -> vi.showPassive = v));
				list.add(bool("vision.only_hidden", vd.onlyHidden, () -> vi.onlyHidden, v -> vi.onlyHidden = v));
				list.add(bool("vision.cover_hides", vd.coverHides, () -> vi.coverHides, v -> vi.coverHides = v));
				list.add(intSlider("vision.range", vd.range, 5, 100, 1, () -> vi.range, v -> vi.range = v));
				list.add(intSlider("vision.sneak_range", vd.sneakRange, 10, 100, 1, () -> vi.sneakRange, v -> vi.sneakRange = v));
				list.add(intSlider("vision.dot_size", vd.dotSize, 2, 16, 1, () -> vi.dotSize, v -> vi.dotSize = v));
			}
			case "blink" -> {
				MonkConfig.Blink b = cfg.blink;
				MonkConfig.Blink bd = def.blink;
				list.add(logSlider("blink.range", bd.range, 1F, 29_999_984F, () -> b.range, v -> b.range = v));
				list.add(bool("blink.paralyze", bd.paralyze, () -> b.paralyze, v -> b.paralyze = v));
				list.add(floatSlider("blink.invulnerable_seconds", bd.invulnerableSeconds, 0F, 5F, 0.25F, () -> b.invulnerableSeconds, v -> b.invulnerableSeconds = v));
				list.add(floatSlider("blink.paralyze_seconds", bd.paralyzeSeconds, 0F, 20F, 0.5F, () -> b.paralyzeSeconds, v -> b.paralyzeSeconds = v));
				list.add(floatSlider("blink.paralyze_max_seconds", bd.paralyzeMaxSeconds, 0F, 20F, 0.5F, () -> b.paralyzeMaxSeconds, v -> b.paralyzeMaxSeconds = v));
				list.add(floatSlider("blink.paralyze_radius", bd.paralyzeRadius, 1F, 16F, 0.5F, () -> b.paralyzeRadius, v -> b.paralyzeRadius = v));
				list.add(bool("blink.paralyze_bosses", bd.paralyzeBosses, () -> b.paralyzeBosses, v -> b.paralyzeBosses = v));
				list.add(bool("blink.paralyze_unseen", bd.paralyzeOnlyUnseen, () -> b.paralyzeOnlyUnseen, v -> b.paralyzeOnlyUnseen = v));
				list.add(floatSlider("blink.min_range", bd.minRange, 0.5F, 16F, 0.5F, () -> b.minRange, v -> b.minRange = v));
				list.add(intSlider("blink.cooldown", bd.cooldownTicks, 0, 400, 5, () -> b.cooldownTicks, v -> b.cooldownTicks = v));
				list.add(floatSlider("blink.fall_damage", bd.fallDamage, 0F, 20F, 0.5F, () -> b.fallDamage, v -> b.fallDamage = v));
				list.add(bool("blink.require_unarmored", bd.requireUnarmored, () -> b.requireUnarmored, v -> b.requireUnarmored = v));
				list.add(bool("blink.allow_air", bd.allowAirTarget, () -> b.allowAirTarget, v -> b.allowAirTarget = v));
				list.add(bool("blink.climb", bd.climbWalls, () -> b.climbWalls, v -> b.climbWalls = v));
				list.add(bool("blink.land_on_tops", bd.landOnTops, () -> b.landOnTops, v -> b.landOnTops = v));
				list.add(bool("blink.shift_down", bd.shiftDown, () -> b.shiftDown, v -> b.shiftDown = v));
				list.add(bool("blink.pass_barriers", bd.passThroughBarriers, () -> b.passThroughBarriers, v -> b.passThroughBarriers = v));
				list.add(bool("blink.far", bd.farBlink, () -> b.farBlink, v -> b.farBlink = v));
				list.add(bool("blink.screen_depth", bd.screenDepthAim, () -> b.screenDepthAim, v -> b.screenDepthAim = v));
				list.add(floatSlider("blink.top_tolerance", bd.topTolerance, 0.5F, 4F, 0.25F, () -> b.topTolerance, v -> b.topTolerance = v));
				list.add(intSlider("blink.climb_height", bd.climbHeight, 0, 255, 1, () -> b.climbHeight, v -> b.climbHeight = v));
				list.add(intSlider("blink.ground_depth", bd.groundSearchDepth, 0, 64, 1, () -> b.groundSearchDepth, v -> b.groundSearchDepth = v));
			}
			case "strength" -> {
				// with a weapon or tool in the hand: its own damage plus a flat bonus, bigger from the set level on
				MonkConfig.Gameplay gs = cfg.gameplay;
				MonkConfig.Gameplay gsd = def.gameplay;
				list.add(floatSlider("gameplay.tool_bonus", gsd.toolBonus, 0F, 50F, 0.5F, () -> gs.toolBonus, v -> gs.toolBonus = v));
				list.add(floatSlider("gameplay.tool_bonus_high", gsd.toolBonusHigh, 0F, 100F, 0.5F, () -> gs.toolBonusHigh, v -> gs.toolBonusHigh = v));
				list.add(intSlider("gameplay.tool_bonus_level", gsd.toolBonusLevel, 0, 100, 1, () -> gs.toolBonusLevel, v -> gs.toolBonusLevel = v));
			}
			case "iron_body" -> {
				// the toughness a monk grows into (a little more life, less damage and more knockback resistance, full at level 20)
				MonkConfig.Gameplay gi = cfg.gameplay;
				MonkConfig.Gameplay gid = def.gameplay;
				list.add(bool("gameplay.resilience", gid.resilience, () -> gi.resilience, v -> gi.resilience = v));
				list.add(intSlider("gameplay.resilience_level", gid.resilienceLevel, 1, 100, 1, () -> gi.resilienceLevel, v -> gi.resilienceLevel = v));
				list.add(floatSlider("gameplay.resilience_health", gid.resilienceHealth, 0F, 40F, 1F, () -> gi.resilienceHealth, v -> gi.resilienceHealth = v));
				list.add(floatSlider("gameplay.resilience_damage", gid.resilienceDamage, 0F, 0.9F, 0.01F, () -> gi.resilienceDamage, v -> gi.resilienceDamage = v));
				list.add(floatSlider("gameplay.resilience_knockback", gid.resilienceKnockback, 0F, 1F, 0.05F, () -> gi.resilienceKnockback, v -> gi.resilienceKnockback = v));
			}
			case "kiss_creeper" -> {
				MonkConfig.Gameplay gk = cfg.gameplay;
				list.add(Option.<String>createBuilder().name(t("gameplay.plea_message")).description(d("gameplay.plea_message"))
						.binding(def.gameplay.pleaMessage, () -> gk.pleaMessage, v -> gk.pleaMessage = v)
						.controller(StringControllerBuilder::create).build());
			}
			case "blindness" -> {
				MonkConfig.Gameplay g = cfg.gameplay;
				list.add(bool("blindness.none", def.gameplay.noBlindness, () -> g.noBlindness, v -> g.noBlindness = v));
			}
			case "fly" -> {
				MonkConfig.Flight f = cfg.flight;
				MonkConfig.Flight fd = def.flight;
				list.add(floatSlider("flight.min_speed", fd.minSpeed, 0.01F, 0.1F, 0.005F, () -> f.minSpeed, v -> f.minSpeed = v));
				list.add(floatSlider("flight.max_speed", fd.maxSpeed, 0.02F, 0.5F, 0.005F, () -> f.maxSpeed, v -> f.maxSpeed = v));
				list.add(floatSlider("flight.default_speed", fd.defaultSpeed, 0.01F, 0.2F, 0.005F, () -> f.defaultSpeed, v -> f.defaultSpeed = v));
			}
			case "mining" -> {
				MonkConfig.Mining mn = cfg.mining;
				MonkConfig.Mining md = def.mining;
				list.add(floatSlider("mining.speed_multiplier", md.speedMultiplier, 0F, 20F, 0.25F, () -> mn.speedMultiplier, v -> mn.speedMultiplier = v));
				list.add(Option.<String>createBuilder().name(t("mining.block_speeds")).description(d("mining.block_speeds"))
						.binding(String.join(", ", md.blockSpeeds), () -> String.join(", ", mn.blockSpeeds), v -> {
							mn.blockSpeeds = new ArrayList<>();
							for (String part : v.split(",")) {
								if (!part.isBlank()) {
									mn.blockSpeeds.add(part.trim());
								}
							}
						})
						.controller(StringControllerBuilder::create).build());
			}
			case "water_breathing_partial" -> {
				MonkConfig.Water w = cfg.water;
				MonkConfig.Water wd = def.water;
				list.add(bool("water.hide_bubbles", wd.hideAirBubbles, () -> w.hideAirBubbles, v -> w.hideAirBubbles = v));
				list.add(bool("water.underwater_mining", wd.underwaterMining, () -> w.underwaterMining, v -> w.underwaterMining = v));
				list.add(bool("water.ignore_currents", wd.ignoreCurrents, () -> w.ignoreCurrents, v -> w.ignoreCurrents = v));
				list.add(bool("water.let_go_currents", wd.letGoCurrents, () -> w.letGoCurrents, v -> w.letGoCurrents = v));
				list.add(bool("water.let_go_columns", wd.letGoColumns, () -> w.letGoColumns, v -> w.letGoColumns = v));
				list.add(floatSlider("water.sink_speed", wd.sinkSpeed, 0F, 0.3F, 0.01F, () -> w.sinkSpeed, v -> w.sinkSpeed = v));
				list.add(floatSlider("water.dive_speed", wd.diveSpeed, 0F, 0.3F, 0.01F, () -> w.diveSpeed, v -> w.diveSpeed = v));
				list.add(floatSlider("water.rise_speed", wd.riseSpeed, 0F, 0.3F, 0.01F, () -> w.riseSpeed, v -> w.riseSpeed = v));
			}
			case "catch_arrows" -> {
				MonkConfig.Gameplay gp = cfg.gameplay;
				MonkConfig.Gameplay gd = def.gameplay;
				list.add(bool("gameplay.back_dodge", gd.backDodge, () -> gp.backDodge, v -> gp.backDodge = v));
				list.add(bool("gameplay.back_catch", gd.backCatch, () -> gp.backCatch, v -> gp.backCatch = v));
				list.add(floatSlider("gameplay.back_catch_chance", gd.backCatchChance, 0F, 1F, 0.05F, () -> gp.backCatchChance, v -> gp.backCatchChance = v));
			}
			default -> {
			}
		}
		return list;
	}

	// ------------------------------------------------------------------ levels (the path: challenges and rewards)

	private static ConfigCategory levels(LevelsFile levels, Screen parent) {
		ConfigCategory.Builder category = ConfigCategory.createBuilder().name(t("category.levels")).tooltip(t("category.levels.desc"))
				.option(LabelOption.create(t("levels.info", levels.levels.size())))
				.option(ButtonOption.createBuilder().name(t("levels.reset")).description(d("levels.reset"))
						.action((screen, opt) -> {
							MonkConfigManager.resetLevelsToDefault();
							Minecraft.getInstance().setScreen(create(parent));
						}).build());

		for (int i = 0; i < levels.levels.size(); i++) {
			LevelsFile.LevelEntry entry = levels.levels.get(i);
			String reqType = entry.requirement != null && entry.requirement.has("type") ? entry.requirement.get("type").getAsString() : "?";
			OptionGroup.Builder group = OptionGroup.createBuilder()
					.name(levelTitle(levels, i))
					.description(OptionDescription.of(t("levels.level.desc")))
					.collapsed(true);
			Component defaultTitle = i == 0 ? Component.translatable("monk.advancements.level.start") : Component.translatable("monk.advancements.level", i);
			group.option(Option.<String>createBuilder().name(t("levels.name_default", defaultTitle)).description(d("levels.name"))
					.binding("", () -> entry.name == null ? "" : entry.name, v -> entry.name = v)
					.controller(StringControllerBuilder::create).build());
			group.option(Option.<String>createBuilder().name(t("levels.icon")).description(d("levels.icon"))
					.binding(entry.icon, () -> entry.icon, v -> entry.icon = v)
					.controller(StringControllerBuilder::create).build());

			MonkType<?> req = MonkTypes.REQUIREMENTS.get(reqType);
			group.option(LabelOption.create(t("levels.requirement", Component.translatable("monk.config.req." + reqType)).withStyle(ChatFormatting.GOLD)));
			if (req != null) {
				for (ParamSpec spec : req.params().values()) {
					group.option(param(entry.requirement, reqType, spec, "  "));
				}
			}

			if (entry.add != null && !entry.add.isEmpty()) {
				group.option(LabelOption.create(t("levels.rewards").withStyle(ChatFormatting.GOLD)));
				for (JsonObject ability : entry.add) {
					String abType = ability.has("type") ? ability.get("type").getAsString() : "?";
					MonkType<?> type = MonkTypes.ABILITIES.get(abType);
					group.option(Option.<Boolean>createBuilder()
							.name(Component.literal("  ").append(Component.translatable(defaultNameKey(abType, ability))))
							.description(OptionDescription.of(type == null ? t("levels.unknown_ability")
									: Component.empty().append(summary("ability", type)).append("\n\n").append(t("levels.edit_in_abilities"))))
							.binding(true, () -> !ability.has("enabled") || ability.get("enabled").getAsBoolean(), v -> {
								if (v) {
									ability.remove("enabled");
								} else {
									ability.addProperty("enabled", false);
								}
							})
							.controller(TickBoxControllerBuilder::create).build());
				}
			}
			if (entry.remove != null && !entry.remove.isEmpty()) {
				group.option(LabelOption.create(t("levels.removes", String.join(", ", entry.remove))));
			}
			category.group(group.build());
		}
		return category.build();
	}

	/** Translated summary of an ability / requirement type (English text as fallback). */
	private static Component summary(String kind, MonkType<?> type) {
		return Component.translatableWithFallback("monk.type." + kind + "." + type.key(), type.summary());
	}

	/** Optional free text ("name" / "description") stored in an ability entry; empty = default text. */
	private static Option<String> text(JsonObject json, String field, String key, Component defaultValue) {
		MutableComponent label = Component.literal("  ").append(t(key));
		if (defaultValue != null) {
			label.append(Component.literal(" — ").withStyle(ChatFormatting.DARK_GRAY)).append(t("levels.default_is", defaultValue).withStyle(ChatFormatting.GRAY));
		}
		return Option.<String>createBuilder().name(label).description(d(key))
				.binding("", () -> json.has(field) && json.get(field).isJsonPrimitive() ? json.get(field).getAsString() : "", v -> {
					if (v == null || v.isBlank()) {
						json.remove(field);
					} else {
						json.addProperty(field, v);
					}
				})
				.controller(StringControllerBuilder::create).build();
	}

	/** Builds an editable option for one parameter stored inside a JSON entry. */
	private static Option<?> param(JsonObject json, String owner, ParamSpec spec, String indent) {
		Params view = new Params(json, Map.of(spec.name(), spec));
		String base = "monk.param." + owner + "." + spec.name();
		Component name = Component.literal(indent).append(Component.translatableWithFallback(base, spec.name()));
		OptionDescription desc = OptionDescription.of(Component.translatableWithFallback(base + ".desc", spec.comment()));
		String key = spec.name();
		return switch (spec.type()) {
			case INT -> Option.<Integer>createBuilder().name(name).description(desc)
					.binding(((Number) spec.defaultValue()).intValue(), () -> view.getInt(key), v -> json.addProperty(key, v))
					.controller(o -> IntegerFieldControllerBuilder.create(o).range((int) spec.min(), (int) Math.min(Integer.MAX_VALUE, spec.max())))
					.build();
			case FLOAT -> Option.<Float>createBuilder().name(name).description(desc)
					.binding(((Number) spec.defaultValue()).floatValue(), () -> view.getFloat(key), v -> json.addProperty(key, v))
					.controller(o -> FloatFieldControllerBuilder.create(o).range((float) spec.min(), (float) spec.max()))
					.build();
			case BOOL -> Option.<Boolean>createBuilder().name(name).description(desc)
					.binding((Boolean) spec.defaultValue(), () -> view.getBool(key), v -> json.addProperty(key, v))
					.controller(TickBoxControllerBuilder::create)
					.build();
			case STRING -> Option.<String>createBuilder().name(name).description(desc)
					.binding((String) spec.defaultValue(), () -> view.getString(key), v -> json.addProperty(key, v))
					.controller(StringControllerBuilder::create)
					.build();
			case STRING_LIST -> Option.<String>createBuilder().name(name)
					.description(OptionDescription.of(Component.translatableWithFallback(base + ".desc", spec.comment())
							.append("\n").append(t("levels.comma_separated"))))
					.binding(String.join(",", view.getList(key)), () -> String.join(",", view.getList(key)), v -> {
						JsonArray array = new JsonArray();
						for (String s : v.split(",", -1)) {
							array.add(s.trim());
						}
						json.add(key, array);
					})
					.controller(StringControllerBuilder::create)
					.build();
		};
	}

	// ------------------------------------------------------------------ helpers

	private static Option<Boolean> bool(String key, boolean def, Supplier<Boolean> get, Consumer<Boolean> set) {
		return Option.<Boolean>createBuilder().name(t(key)).description(d(key))
				.binding(def, get, set).controller(TickBoxControllerBuilder::create).build();
	}

	private static Option<Integer> intSlider(String key, int def, int min, int max, int step, Supplier<Integer> get, Consumer<Integer> set) {
		return Option.<Integer>createBuilder().name(t(key)).description(d(key))
				.binding(def, get, set).controller(o -> IntegerSliderControllerBuilder.create(o).range(min, max).step(step)).build();
	}

	private static Option<Float> floatSlider(String key, float def, float min, float max, float step, Supplier<Float> get, Consumer<Float> set) {
		return Option.<Float>createBuilder().name(t(key)).description(d(key))
				.binding(def, get, set).controller(o -> FloatSliderControllerBuilder.create(o).range(min, max).step(step)).build();
	}

	/**
	 * A slider for a very wide range (1 to 30,000,000 blocks): it moves on a logarithmic scale, so every part of it is
	 * usable, and shows the real value in blocks.
	 */
	private static Option<Float> logSlider(String key, float def, float min, float max, Supplier<Float> get, Consumer<Float> set) {
		double lmin = Math.log(min);
		double lmax = Math.log(max);
		java.util.function.Function<Float, Float> pos = v -> (float) ((Math.log(Math.max(min, Math.min(max, v))) - lmin) / (lmax - lmin) * 1000.0);
		java.util.function.Function<Float, Float> val = p -> {
			double v = Math.exp(lmin + (lmax - lmin) * Math.max(0, Math.min(1000, p)) / 1000.0);
			if (v >= 100) {
				double mag = Math.pow(10, Math.floor(Math.log10(v)) - 1); // two significant digits: 120, 4500, 1,000,000
				v = Math.round(v / mag) * mag;
			} else {
				v = Math.round(v);
			}
			return (float) Math.max(min, Math.min(max, v));
		};
		return Option.<Float>createBuilder().name(t(key)).description(d(key))
				.binding(pos.apply(def), () -> pos.apply(get.get()), p -> set.accept(val.apply(p)))
				.controller(o -> FloatSliderControllerBuilder.create(o).range(0F, 1000F).step(1F)
						.formatValue(p -> Component.literal(String.format(java.util.Locale.ROOT, "%,d", (long) (float) val.apply(p)).replace(',', '.'))))
				.build();
	}

	private static Option<Float> floatField(String key, float def, float min, float max, Supplier<Float> get, Consumer<Float> set) {
		return Option.<Float>createBuilder().name(t(key)).description(d(key))
				.binding(def, get, set).controller(o -> FloatFieldControllerBuilder.create(o).range(min, max)).build();
	}

	private static Option<Color> color(String key, int def, Supplier<Integer> get, Consumer<Integer> set) {
		return Option.<Color>createBuilder().name(t(key)).description(d(key))
				.binding(new Color(def), () -> new Color(get.get()), v -> set.accept(v.getRGB() & 0xFFFFFF))
				.controller(ColorControllerBuilder::create).build();
	}
}
