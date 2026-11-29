package dev.monkmod.logic;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;

import dev.monkmod.data.MonkAttachments;

/** Small shared behaviours: chat reactions and calming creepers. */
public final class MonkInteractions {
	private MonkInteractions() {
	}

	/** "<Cow> <3" in the player's chat, like the original mod. */
	public static void say(ServerPlayer player, Entity speaker, String key) {
		player.sendSystemMessage(Component.translatable("chat.type.text", speaker.getDisplayName(), Component.translatable(key)));
	}

	/** "&lt;Creeper&gt; Please don't explode!" in the language of the player, or the text chosen in the settings. */
	public static void plea(ServerPlayer player, Entity speaker) {
		player.sendSystemMessage(Component.translatable("chat.type.text", speaker.getDisplayName(), pleaText(player)));
	}

	private static final java.util.regex.Pattern LANG_PART = java.util.regex.Pattern.compile("^([A-Za-z]{2}_[A-Za-z]{2})\\s*=\\s*(.+)$");

	/**
	 * The plea for this player. Empty setting: the built-in text, translated by the game into the player's language. Otherwise the text of
	 * the setting; with "xx_yy=text" parts separated by "|", the one for the player's language (then the same language family, then
	 * English, then the first one).
	 */
	static Component pleaText(ServerPlayer player) {
		String raw = dev.monkmod.config.MonkConfigManager.config().gameplay.pleaMessage;
		if (raw == null || raw.isBlank()) {
			return Component.translatable("monk.plea.default");
		}
		String lang = player.clientInformation().language().toLowerCase(java.util.Locale.ROOT);
		String first = null;
		String exact = null;
		String close = null;
		String english = null;
		for (String part : raw.split("\\|")) {
			String text = part.trim();
			String code = null;
			java.util.regex.Matcher m = LANG_PART.matcher(text);
			if (m.matches()) {
				code = m.group(1).toLowerCase(java.util.Locale.ROOT);
				text = m.group(2).trim();
			}
			if (text.isEmpty()) {
				continue;
			}
			if (first == null) {
				first = text;
			}
			if (code != null) {
				if (code.equals(lang)) {
					exact = text;
				} else if (close == null && lang.length() >= 2 && code.startsWith(lang.substring(0, 2))) {
					close = text;
				}
				if (english == null && code.startsWith("en")) {
					english = text;
				}
			}
		}
		String pick = exact != null ? exact : close != null ? close : english != null ? english : first;
		return pick == null ? Component.translatable("monk.plea.default") : Component.literal(pick);
	}

	/** The creeper stops fusing and will never target anyone again (persisted on the entity). */
	public static void calmCreeper(Entity entity) {
		entity.setAttached(MonkAttachments.CALMED, true);
		if (entity instanceof Mob mob) {
			mob.setTarget(null);
			mob.getNavigation().stop();
		}
		if (entity instanceof Creeper creeper) {
			creeper.setSwellDir(-1);
		}
	}
}
