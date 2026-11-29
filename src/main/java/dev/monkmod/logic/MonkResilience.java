package dev.monkmod.logic;

import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import dev.monkmod.MonkMod;
import dev.monkmod.config.MonkConfig;
import dev.monkmod.config.MonkConfigManager;
import dev.monkmod.data.MonkData;

/**
 * The toughness a monk grows into, on top of the abilities of the levels: a little more life, a little less damage taken and a little more
 * resistance to being knocked around, growing level by level and reaching its full (modest) value at the set level (20). The damage and the
 * knockback part only count while wearing no armor, like the rest of the monk's body.
 */
public final class MonkResilience {
	private static final Identifier HEALTH = MonkMod.id("resilience_health");
	private static final Identifier KNOCKBACK = MonkMod.id("resilience_knockback");

	private MonkResilience() {
	}

	/** 0..1: how far the monk is on the way to the full effect. */
	private static float progress(MonkConfig.Gameplay g, int level) {
		return g.resilience ? Math.min(1.0F, level / (float) Math.max(1, g.resilienceLevel)) : 0.0F;
	}

	/** Every tick: the life and knockback modifiers follow the level (they only change when the wanted value changes). */
	public static void tick(ServerPlayer player, MonkData data, MonkPlayerState state) {
		MonkConfig.Gameplay g = MonkConfigManager.config().gameplay;
		float p = progress(g, data.level());
		double health = Math.floor(g.resilienceHealth * p);
		double knockback = state.unarmored() ? g.resilienceKnockback * p : 0.0;
		set(player, Attributes.MAX_HEALTH, HEALTH, health);
		set(player, Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK, knockback);
		if (player.getHealth() > player.getMaxHealth()) {
			player.setHealth(player.getMaxHealth());
		}
	}

	private static void set(ServerPlayer player, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, Identifier id, double amount) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		AttributeModifier current = instance.getModifier(id);
		if (amount <= 0.0) {
			if (current != null) {
				instance.removeModifier(id);
			}
		} else if (current == null || current.amount() != amount) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	/** The share of the damage a hit still does (1 = all of it): a monk with no armor takes a little less from everything, even from what ignores armor. */
	public static float damageFactor(ServerPlayer player, MonkData data, MonkPlayerState state, DamageSource source) {
		MonkConfig.Gameplay g = MonkConfigManager.config().gameplay;
		if (!g.resilience || !state.unarmored() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return 1.0F;
		}
		return 1.0F - Math.max(0.0F, Math.min(0.9F, g.resilienceDamage)) * progress(g, data.level());
	}
}
