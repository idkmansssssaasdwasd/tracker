package com.compasstracker.client;

import com.compasstracker.CompassTrackerMod;
import com.compasstracker.Payloads;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;

public class CompassTrackerClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// Server tells us to open the player-selection menu.
		ClientPlayNetworking.registerGlobalReceiver(Payloads.OpenMenuPayload.TYPE, (payload, context) -> {
			Minecraft client = context.client();
			client.execute(() -> client.setScreen(new TrackerScreen(payload.players(), payload.current())));
		});

		// Server streams the tracked player's position/status.
		ClientPlayNetworking.registerGlobalReceiver(Payloads.TrackUpdatePayload.TYPE, (payload, context) -> {
			Minecraft client = context.client();
			client.execute(() -> ClientTrackerState.apply(payload));
		});

		// Forget everything when leaving a world/server.
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(ClientTrackerState::reset));

		// Compass strip + distance readout at the top of the screen.
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(CompassTrackerMod.MOD_ID, "tracker_hud"), TrackerHud::render);

		// Glowing light beam in the world.
		WorldRenderEvents.BEFORE_TRANSLUCENT.register(BeamRenderer::render);
	}
}
