package com.chestwaypoints.client;

import java.util.Locale;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Turns an entity type id like "minecraft:armor_stand" into a readable name like "Armor Stand". */
public final class EntityNames {
	private EntityNames() {
	}

	public static String displayName(Identifier id) {
		// Same key vanilla uses for entity names, e.g. "entity.minecraft.armor_stand".
		String key = "entity." + id.getNamespace() + "." + id.getPath().replace('/', '.');
		// Modded entities without a translation fall back to a tidied-up version of their id.
		return Component.translatableWithFallback(key, prettify(id.getPath())).getString();
	}

	private static String prettify(String path) {
		StringBuilder out = new StringBuilder();

		for (String word : path.split("[_/.]")) {
			if (word.isEmpty()) {
				continue;
			}

			if (out.length() > 0) {
				out.append(' ');
			}

			out.append(word.substring(0, 1).toUpperCase(Locale.ROOT)).append(word.substring(1));
		}

		return out.toString();
	}
}
