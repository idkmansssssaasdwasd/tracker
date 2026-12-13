package com.compasstracker;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.server.level.ServerPlayer;

import net.fabricmc.loader.api.FabricLoader;

/**
 * Remembers the last spot every player stood, so they can still be tracked after they log off.
 * Saved to {@code compasstracker-last-seen.json} in the game / server folder.
 */
public final class LastSeenStore {
	private LastSeenStore() {
	}

	public record Entry(String name, double x, double y, double z, String dimension) {
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Map<UUID, Entry> ENTRIES = new HashMap<>();

	private static Path file() {
		return FabricLoader.getInstance().getGameDir().resolve("compasstracker-last-seen.json");
	}

	public static Entry get(UUID id) {
		return ENTRIES.get(id);
	}

	public static Map<UUID, Entry> all() {
		return Collections.unmodifiableMap(ENTRIES);
	}

	/** Remember where this player is standing right now. */
	public static void update(ServerPlayer player) {
		ENTRIES.put(player.getUUID(), new Entry(
				player.getName().getString(),
				player.getX(),
				player.getY(),
				player.getZ(),
				player.level().dimension().identifier().toString()));
	}

	public static void load() {
		ENTRIES.clear();
		Path file = file();

		if (!Files.exists(file)) {
			return;
		}

		try (Reader reader = Files.newBufferedReader(file)) {
			JsonElement root = JsonParser.parseReader(reader);

			if (root == null || !root.isJsonObject()) {
				return;
			}

			for (Map.Entry<String, JsonElement> json : root.getAsJsonObject().entrySet()) {
				try {
					UUID id = UUID.fromString(json.getKey());
					JsonObject o = json.getValue().getAsJsonObject();
					ENTRIES.put(id, new Entry(
							o.get("name").getAsString(),
							o.get("x").getAsDouble(),
							o.get("y").getAsDouble(),
							o.get("z").getAsDouble(),
							o.get("dimension").getAsString()));
				} catch (RuntimeException e) {
					CompassTrackerMod.LOGGER.warn("Skipping bad entry '{}' in {}", json.getKey(), file.getFileName());
				}
			}
		} catch (IOException | RuntimeException e) {
			CompassTrackerMod.LOGGER.warn("Could not read {}", file.getFileName(), e);
		}
	}

	public static void save() {
		JsonObject root = new JsonObject();

		for (Map.Entry<UUID, Entry> entry : ENTRIES.entrySet()) {
			JsonObject o = new JsonObject();
			o.addProperty("name", entry.getValue().name());
			o.addProperty("x", entry.getValue().x());
			o.addProperty("y", entry.getValue().y());
			o.addProperty("z", entry.getValue().z());
			o.addProperty("dimension", entry.getValue().dimension());
			root.add(entry.getKey().toString(), o);
		}

		Path file = file();
		Path temp = file.resolveSibling(file.getFileName() + ".tmp");

		try {
			Files.writeString(temp, GSON.toJson(root));
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			CompassTrackerMod.LOGGER.warn("Could not write {}", file.getFileName(), e);
		}
	}
}
