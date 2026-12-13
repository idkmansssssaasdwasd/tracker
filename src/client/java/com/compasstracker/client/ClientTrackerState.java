package com.compasstracker.client;

import java.util.UUID;

import com.compasstracker.Payloads;

/**
 * Client-side copy of what the server told us about the tracked player.
 */
public final class ClientTrackerState {
	private ClientTrackerState() {
	}

	public static int status = Payloads.STATUS_NONE;
	public static UUID targetId = null;
	public static String targetName = "";
	public static String dimension = "";

	/** Newest position received from the server. */
	public static double x;
	public static double y;
	public static double z;

	/** Smoothed position used for drawing (updated once per frame). */
	public static double sx;
	public static double sy;
	public static double sz;

	private static boolean snap = true;
	private static long lastNanos = 0L;

	public static void apply(Payloads.TrackUpdatePayload payload) {
		if (payload.status() == Payloads.STATUS_NONE) {
			reset();
			return;
		}

		boolean newTarget = targetId == null || !targetId.equals(payload.target());

		if (payload.name() != null && !payload.name().isEmpty()) {
			targetName = payload.name();
		} else if (newTarget) {
			targetName = "Target";
		}

		targetId = payload.target();
		dimension = payload.dimension() == null ? "" : payload.dimension();

		if (payload.status() == Payloads.STATUS_ACTIVE || payload.status() == Payloads.STATUS_LAST_SEEN) {
			if (newTarget || status != payload.status()) {
				snap = true;
			}

			x = payload.x();
			y = payload.y();
			z = payload.z();
		}

		status = payload.status();
	}

	public static void reset() {
		status = Payloads.STATUS_NONE;
		targetId = null;
		targetName = "";
		dimension = "";
		snap = true;
	}

	public static boolean isActive() {
		return status == Payloads.STATUS_ACTIVE;
	}

	/** True when we have a position to point at: live player or an offline player's last spot. */
	public static boolean hasPosition() {
		return status == Payloads.STATUS_ACTIVE || status == Payloads.STATUS_LAST_SEEN;
	}

	/** True when pointing at the spot where an offline player was last seen. */
	public static boolean isLastSeen() {
		return status == Payloads.STATUS_LAST_SEEN;
	}

	/** Call once per rendered frame while active. Smoothly moves the drawn position toward the newest one. */
	public static void smooth() {
		long now = System.nanoTime();
		double dt = lastNanos == 0L ? 0.016 : Math.min(0.1, (now - lastNanos) / 1.0e9);
		lastNanos = now;

		if (snap) {
			sx = x;
			sy = y;
			sz = z;
			snap = false;
			return;
		}

		double alpha = 1.0 - Math.exp(-dt * 18.0);
		sx += (x - sx) * alpha;
		sy += (y - sy) * alpha;
		sz += (z - sz) * alpha;
	}
}
