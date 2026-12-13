package com.compasstracker;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public class CompassTrackerMod implements ModInitializer {
	public static final String MOD_ID = "compasstracker";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	/** How often (in server ticks) the tracked position is sent to the tracker. 2 = 10 times per second. */
	private static final int UPDATE_INTERVAL_TICKS = 2;
	/** How often (in server ticks) the last-known position of every online player is refreshed (30 seconds). */
	private static final int STORE_REFRESH_TICKS = 600;
	/** How often (in server ticks) the last-known positions are written to disk (5 minutes). */
	private static final int STORE_SAVE_TICKS = 6000;

	/** tracker UUID -> target UUID */
	private static final Map<UUID, UUID> TARGETS = new HashMap<>();
	/** tracker UUID -> last status that was sent (so we don't spam non-active states) */
	private static final Map<UUID, Integer> LAST_STATUS = new HashMap<>();

	private static int tickCounter = 0;
	private static int storeTicks = 0;

	@Override
	public void onInitialize() {
		PayloadTypeRegistry.playS2C().register(Payloads.OpenMenuPayload.TYPE, Payloads.OpenMenuPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(Payloads.TrackUpdatePayload.TYPE, Payloads.TrackUpdatePayload.CODEC);
		PayloadTypeRegistry.playC2S().register(Payloads.SelectTargetPayload.TYPE, Payloads.SelectTargetPayload.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(Payloads.SelectTargetPayload.TYPE,
				(payload, context) -> handleSelect(context.player(), payload));

		// Crouch + right click a compass in the air...
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (!isMenuGesture(player, hand)) {
				return InteractionResult.PASS;
			}

			if (player instanceof ServerPlayer serverPlayer) {
				openMenu(serverPlayer);
			}

			return InteractionResult.SUCCESS;
		});

		// ...or while looking at a block.
		UseBlockCallback.EVENT.register((player, level, hand, hitResult) -> {
			if (!isMenuGesture(player, hand)) {
				return InteractionResult.PASS;
			}

			if (player instanceof ServerPlayer serverPlayer) {
				openMenu(serverPlayer);
			}

			return InteractionResult.SUCCESS;
		});

		ServerTickEvents.END_SERVER_TICK.register(CompassTrackerMod::tick);

		// Last-known positions (so offline players can still be tracked).
		ServerLifecycleEvents.SERVER_STARTING.register(server -> LastSeenStore.load());

		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				LastSeenStore.update(player);
			}

			LastSeenStore.save();
		});

		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LastSeenStore.save());

		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> LastSeenStore.update(handler.player));

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			TARGETS.remove(id);
			LAST_STATUS.remove(id);

			// Remember the exact spot they logged off at.
			LastSeenStore.update(handler.player);
			LastSeenStore.save();
		});
	}

	private static boolean isMenuGesture(Player player, InteractionHand hand) {
		return !player.isSpectator()
				&& player.isShiftKeyDown()
				&& player.getItemInHand(hand).is(Items.COMPASS);
	}

	private static ServerPlayer find(List<ServerPlayer> players, UUID id) {
		for (ServerPlayer player : players) {
			if (player.getUUID().equals(id)) {
				return player;
			}
		}

		return null;
	}

	private static String dimensionOf(ServerPlayer player) {
		return player.level().dimension().identifier().toString();
	}

	private static void openMenu(ServerPlayer player) {
		if (!ServerPlayNetworking.canSend(player, Payloads.OpenMenuPayload.TYPE)) {
			return;
		}

		MinecraftServer server = player.level().getServer();
		List<Payloads.PlayerEntry> entries = new ArrayList<>();
		Set<UUID> onlineIds = new HashSet<>();

		// Online players in the same dimension.
		for (ServerPlayer other : server.getPlayerList().getPlayers()) {
			onlineIds.add(other.getUUID());

			if (other == player) {
				continue;
			}

			if (!dimensionOf(other).equals(dimensionOf(player))) {
				continue;
			}

			entries.add(new Payloads.PlayerEntry(other.getUUID(), other.getName().getString(), true));
		}

		// Offline players we know a last position for.
		for (Map.Entry<UUID, LastSeenStore.Entry> known : LastSeenStore.all().entrySet()) {
			if (onlineIds.contains(known.getKey())) {
				continue;
			}

			entries.add(new Payloads.PlayerEntry(known.getKey(), known.getValue().name(), false));
		}

		// Online first, then offline; alphabetical inside each group.
		entries.sort((a, b) -> {
			if (a.online() != b.online()) {
				return a.online() ? -1 : 1;
			}

			return a.name().compareToIgnoreCase(b.name());
		});

		ServerPlayNetworking.send(player, new Payloads.OpenMenuPayload(entries, TARGETS.get(player.getUUID())));
	}

	private static void handleSelect(ServerPlayer player, Payloads.SelectTargetPayload payload) {
		UUID trackerId = player.getUUID();

		if (payload.clear() || payload.target() == null) {
			TARGETS.remove(trackerId);
			LAST_STATUS.remove(trackerId);

			if (ServerPlayNetworking.canSend(player, Payloads.TrackUpdatePayload.TYPE)) {
				ServerPlayNetworking.send(player, new Payloads.TrackUpdatePayload(Payloads.STATUS_NONE, null, "", 0, 0, 0, ""));
			}

			player.displayClientMessage(Component.literal("Tracking stopped").withStyle(ChatFormatting.YELLOW), true);
			return;
		}

		UUID targetId = payload.target();

		if (targetId.equals(trackerId)) {
			player.displayClientMessage(Component.literal("You can't track yourself").withStyle(ChatFormatting.RED), true);
			return;
		}

		MinecraftServer server = player.level().getServer();
		ServerPlayer target = find(server.getPlayerList().getPlayers(), targetId);

		if (target == null) {
			// Offline: track the last spot they stood.
			LastSeenStore.Entry last = LastSeenStore.get(targetId);

			if (last == null) {
				player.displayClientMessage(Component.literal("No known position for that player").withStyle(ChatFormatting.RED), true);
				return;
			}

			TARGETS.put(trackerId, targetId);
			LAST_STATUS.remove(trackerId);
			sendUpdate(player, null, targetId);

			player.displayClientMessage(Component.literal("Now tracking " + last.name() + " (offline - last seen spot)").withStyle(ChatFormatting.GOLD), true);
			return;
		}

		if (!dimensionOf(target).equals(dimensionOf(player))) {
			player.displayClientMessage(Component.literal(target.getName().getString() + " is in a different dimension").withStyle(ChatFormatting.RED), true);
			return;
		}

		TARGETS.put(trackerId, targetId);
		LAST_STATUS.remove(trackerId);
		sendUpdate(player, target, targetId);

		player.displayClientMessage(Component.literal("Now tracking " + target.getName().getString()).withStyle(ChatFormatting.GREEN), true);
	}

	private static void tick(MinecraftServer server) {
		// Keep last-known positions fresh (also covers crashes) and saved.
		storeTicks++;

		if (storeTicks % STORE_REFRESH_TICKS == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				LastSeenStore.update(player);
			}
		}

		if (storeTicks % STORE_SAVE_TICKS == 0) {
			LastSeenStore.save();
		}

		if (TARGETS.isEmpty()) {
			return;
		}

		tickCounter++;

		if (tickCounter % UPDATE_INTERVAL_TICKS != 0) {
			return;
		}

		List<ServerPlayer> online = server.getPlayerList().getPlayers();
		Iterator<Map.Entry<UUID, UUID>> iterator = TARGETS.entrySet().iterator();

		while (iterator.hasNext()) {
			Map.Entry<UUID, UUID> entry = iterator.next();
			ServerPlayer tracker = find(online, entry.getKey());

			if (tracker == null) {
				iterator.remove();
				LAST_STATUS.remove(entry.getKey());
				continue;
			}

			sendUpdate(tracker, find(online, entry.getValue()), entry.getValue());
		}
	}

	private static void sendUpdate(ServerPlayer tracker, ServerPlayer target, UUID targetId) {
		int status;
		Payloads.TrackUpdatePayload payload;
		String trackerDimension = dimensionOf(tracker);

		if (target != null) {
			String targetDimension = dimensionOf(target);

			if (targetDimension.equals(trackerDimension)) {
				status = Payloads.STATUS_ACTIVE;
				payload = new Payloads.TrackUpdatePayload(status, targetId, target.getName().getString(), target.getX(), target.getY(), target.getZ(), targetDimension);
			} else {
				status = Payloads.STATUS_OTHER_DIMENSION;
				payload = new Payloads.TrackUpdatePayload(status, targetId, target.getName().getString(), 0, 0, 0, targetDimension);
			}
		} else {
			LastSeenStore.Entry last = LastSeenStore.get(targetId);

			if (last == null) {
				status = Payloads.STATUS_OFFLINE;
				payload = new Payloads.TrackUpdatePayload(status, targetId, "", 0, 0, 0, "");
			} else if (last.dimension().equals(trackerDimension)) {
				status = Payloads.STATUS_LAST_SEEN;
				payload = new Payloads.TrackUpdatePayload(status, targetId, last.name(), last.x(), last.y(), last.z(), last.dimension());
			} else {
				status = Payloads.STATUS_LAST_SEEN_OTHER_DIMENSION;
				payload = new Payloads.TrackUpdatePayload(status, targetId, last.name(), 0, 0, 0, last.dimension());
			}
		}

		Integer previous = LAST_STATUS.put(tracker.getUUID(), status);
		boolean changed = previous == null || previous.intValue() != status;

		// The live position is streamed every update; every other state is only sent when it changes.
		if ((status == Payloads.STATUS_ACTIVE || changed) && ServerPlayNetworking.canSend(tracker, Payloads.TrackUpdatePayload.TYPE)) {
			ServerPlayNetworking.send(tracker, payload);
		}
	}
}
