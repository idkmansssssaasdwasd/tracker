package com.compasstracker.client;

import java.util.Locale;

import com.compasstracker.Payloads;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Top-of-screen compass strip showing which way (and how far) the tracked player is.
 */
public final class TrackerHud {
	private TrackerHud() {
	}

	private static final int STRIP_WIDTH = 200;
	private static final int ACCENT = 0xFF2BB8E6;

	public static void render(GuiGraphics graphics, DeltaTracker tickCounter) {
		if (ClientTrackerState.status == Payloads.STATUS_NONE) {
			return;
		}

		Minecraft mc = Minecraft.getInstance();

		if (mc.player == null || mc.level == null) {
			return;
		}

		Font font = mc.font;
		int centerX = graphics.guiWidth() / 2;
		String name = ClientTrackerState.targetName;

		// Nothing to point at right now: just show a status line.
		if (!ClientTrackerState.hasPosition()) {
			String message;
			int color;

			switch (ClientTrackerState.status) {
				case Payloads.STATUS_OTHER_DIMENSION -> {
					message = name + " is in " + prettyDimension(ClientTrackerState.dimension);
					color = 0xFFFFB347;
				}
				case Payloads.STATUS_LAST_SEEN_OTHER_DIMENSION -> {
					message = name + " is offline - last seen in " + prettyDimension(ClientTrackerState.dimension);
					color = 0xFFFFB347;
				}
				default -> {
					message = name + " is offline";
					color = 0xFFFF6B6B;
				}
			}

			int w = font.width(message);
			graphics.fill(centerX - w / 2 - 6, 4, centerX + w / 2 + 6, 19, 0xB0000000);
			graphics.fill(centerX - w / 2 - 6, 4, centerX + w / 2 + 6, 5, color);
			graphics.drawString(font, message, centerX - w / 2, 8, color);
			return;
		}

		boolean lastSeen = ClientTrackerState.isLastSeen();

		float partial = tickCounter.getGameTimeDeltaPartialTick(false);
		double px = mc.player.getX();
		double py = mc.player.getY();
		double pz = mc.player.getZ();

		double dx = ClientTrackerState.sx - px;
		double dy = ClientTrackerState.sy - py;
		double dz = ClientTrackerState.sz - pz;
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);

		// Angle from where we are looking to where the target is (-180..180, 0 = straight ahead).
		double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
		double viewYaw = mc.player.getViewYRot(partial);
		double relative = wrapDegrees(targetYaw - viewYaw);

		int half = STRIP_WIDTH / 2;
		int x0 = centerX - half;
		int y0 = 5;
		int stripY = y0 + 17;

		// Panel
		graphics.fill(x0 - 8, y0 - 3, x0 + STRIP_WIDTH + 8, y0 + 33, 0xB0000000);
		graphics.fill(x0 - 8, y0 - 3, x0 + STRIP_WIDTH + 8, y0 - 2, lastSeen ? 0xFFFFB347 : ACCENT);

		// Name (left) and distance (right)
		if (lastSeen) {
			graphics.drawString(font, "Last seen: " + name + " (offline)", x0, y0 + 1, 0xFFFFC46B);
		} else {
			graphics.drawString(font, "Tracking " + name, x0, y0 + 1, 0xFF7FE9FF);
		}

		String distanceText = formatDistance(distance);
		graphics.drawString(font, distanceText, x0 + STRIP_WIDTH - font.width(distanceText), y0 + 1, 0xFFFFFFFF);

		// Strip line and ticks
		graphics.fill(x0, stripY, x0 + STRIP_WIDTH, stripY + 1, 0xFF4A5A6A);
		int[] ticks = {-90, -45, 0, 45, 90};

		for (int tick : ticks) {
			int tx = centerX + (int) Math.round(tick / 90.0 * half);
			graphics.fill(tx, stripY - 3, tx + 1, stripY + 4, tick == 0 ? 0xFFFFFFFF : 0xFF6F8294);
		}

		// Marker
		boolean behind = Math.abs(relative) > 90.0;
		int markerX;

		if (behind) {
			markerX = relative > 0 ? x0 + STRIP_WIDTH : x0;
		} else {
			markerX = centerX + (int) Math.round(relative / 90.0 * half);
		}

		double time = System.nanoTime() / 1.0e9;
		double pulse = 0.5 + 0.5 * Math.sin(time * 4.0);
		int glowAlpha = 70 + (int) (90 * pulse);
		boolean amber = behind || lastSeen;
		int glow = amber ? argb(glowAlpha, 255, 179, 71) : argb(glowAlpha, 63, 217, 255);
		int core = amber ? 0xFFFFC46B : 0xFFD8FBFF;

		diamond(graphics, markerX, stripY, 7, glow);
		diamond(graphics, markerX, stripY, 4, core);

		// Target coordinates
		String info = "X " + (int) Math.floor(ClientTrackerState.sx)
				+ "   Y " + (int) Math.floor(ClientTrackerState.sy)
				+ "   Z " + (int) Math.floor(ClientTrackerState.sz);
		graphics.drawString(font, info, centerX - font.width(info) / 2, y0 + 24, 0xFFB8C7D6);
	}

	private static void diamond(GuiGraphics graphics, int cx, int cy, int radius, int color) {
		for (int i = -radius; i <= radius; i++) {
			int w = radius - Math.abs(i);
			graphics.fill(cx - w, cy + i, cx + w + 1, cy + i + 1, color);
		}
	}

	private static int argb(int a, int r, int g, int b) {
		return (a << 24) | (r << 16) | (g << 8) | b;
	}

	private static double wrapDegrees(double degrees) {
		double wrapped = degrees % 360.0;

		if (wrapped >= 180.0) {
			wrapped -= 360.0;
		}

		if (wrapped < -180.0) {
			wrapped += 360.0;
		}

		return wrapped;
	}

	/** "minecraft:the_nether" -> "the nether". */
	private static String prettyDimension(String id) {
		if (id == null || id.isEmpty()) {
			return "another dimension";
		}

		int colon = id.indexOf(':');
		String path = (colon >= 0 ? id.substring(colon + 1) : id).replace('_', ' ');
		return path.equals("overworld") ? "the overworld" : path;
	}

	private static String formatDistance(double blocks) {
		if (blocks >= 1000.0) {
			return String.format(Locale.ROOT, "%.1f km", blocks / 1000.0);
		}

		return Math.round(blocks) + " m";
	}
}
