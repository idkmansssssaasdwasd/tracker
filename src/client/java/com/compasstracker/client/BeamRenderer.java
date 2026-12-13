package com.compasstracker.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;

/**
 * Draws the glowing light beam, ground ripples and floating orb on the tracked player's location
 * (or, for an offline player, on the spot where they were last seen).
 *
 * <p>If the player is farther away than we can draw, the beam is placed in the correct direction at the
 * edge of the draw distance (and scaled up) so you can always see which way to go.
 */
public final class BeamRenderer {
	private BeamRenderer() {
	}

	public static void render(WorldRenderContext context) {
		if (!ClientTrackerState.hasPosition()) {
			return;
		}

		Minecraft mc = Minecraft.getInstance();

		if (mc.level == null || mc.player == null) {
			return;
		}

		ClientTrackerState.smooth();

		Vec3 cam = context.worldState().cameraRenderState.pos;

		// Positions relative to the camera (keeps float precision fine at huge coordinates).
		double dx = ClientTrackerState.sx - cam.x;
		double dz = ClientTrackerState.sz - cam.z;
		double dy = ClientTrackerState.sy - cam.y;
		double horizontal = Math.sqrt(dx * dx + dz * dz);

		double maxShown = Math.max(64.0, mc.options.renderDistance().get() * 16.0 - 16.0);
		double shown = horizontal;

		if (horizontal > maxShown) {
			double factor = maxShown / horizontal;
			dx *= factor;
			dz *= factor;
			shown = maxShown;
		}

		// Everything gets bigger with distance so it stays easy to see.
		double s = Math.max(1.0, shown / 36.0);
		// Live players are cyan; the spot where an offline player was last seen is amber and calmer.
		boolean ghost = ClientTrackerState.isLastSeen();
		float tr = ghost ? 1.00f : 0.20f;
		float tg = ghost ? 0.62f : 0.85f;
		float tb = ghost ? 0.15f : 1.00f;
		float cr = ghost ? 1.00f : 0.85f;
		float cg = ghost ? 0.90f : 1.00f;
		float cb = ghost ? 0.65f : 1.00f;
		double speed = ghost ? 0.6 : 1.0;

		double time = System.nanoTime() / 1.0e9 * speed;
		float pulse = 0.5f + 0.5f * (float) Math.sin(time * 3.0);

		PoseStack pose = context.matrices();
		VertexConsumer vc = context.consumers().getBuffer(RenderTypes.debugFilledBox());

		double bottom = dy - 2.0;
		double top = dy + 420.0;

		// 1) Bright inner core of the beam.
		double core = 0.10 * s;
		box(pose, vc, dx - core, bottom, dz - core, dx + core, top, dz + core,
				ARGB.colorFromFloat(0.95f, cr, cg, cb),
				ARGB.colorFromFloat(0.35f, tr, tg, tb));

		// 2) Floating orb (core first, halo later so blending works).
		double orbY = dy + 2.6 * Math.min(s, 2.5) + Math.sin(time * 2.0) * 0.20 * s;
		double orbCore = 0.16 * s;
		box(pose, vc, dx - orbCore, orbY - orbCore, dz - orbCore, dx + orbCore, orbY + orbCore, dz + orbCore,
				ARGB.colorFromFloat(1.0f, 1.0f, 1.0f, 1.0f),
				ARGB.colorFromFloat(1.0f, cr, cg, cb));

		// 3) Two expanding ripples on the ground.
		for (int i = 0; i < 2; i++) {
			float phase = (float) ((time * 0.7 + i * 0.5) % 1.0);
			double r = (0.5 + phase * 2.0) * s;
			double th = 0.08 * s;
			double y0 = dy + 0.02;
			double y1 = y0 + 0.06 * s;
			int c = ARGB.colorFromFloat((1.0f - phase) * 0.55f, Math.min(1.0f, tr + 0.1f), Math.min(1.0f, tg + 0.1f), tb);

			box(pose, vc, dx - r - th, y0, dz - r - th, dx + r + th, y1, dz - r, c, c); // north
			box(pose, vc, dx - r - th, y0, dz + r, dx + r + th, y1, dz + r + th, c, c); // south
			box(pose, vc, dx - r - th, y0, dz - r, dx - r, y1, dz + r, c, c); // west
			box(pose, vc, dx + r, y0, dz - r, dx + r + th, y1, dz + r, c, c); // east
		}

		// 4) Soft outer glow of the beam (drawn last, it is the biggest and most transparent).
		double glow = (0.30 + 0.05 * pulse) * s;
		box(pose, vc, dx - glow, bottom, dz - glow, dx + glow, top, dz + glow,
				ARGB.colorFromFloat(0.28f + 0.10f * pulse, tr, tg, tb),
				ARGB.colorFromFloat(0.04f, tr, tg * 0.85f, tb));

		// 5) Orb halo.
		double halo = 0.30 * s;
		box(pose, vc, dx - halo, orbY - halo, dz - halo, dx + halo, orbY + halo, dz + halo,
				ARGB.colorFromFloat(0.35f, tr, tg, tb),
				ARGB.colorFromFloat(0.35f, tr, tg, tb));
	}

	/** Axis aligned box with a vertical colour gradient (cBottom at minY, cTop at maxY). Coordinates are camera-relative. */
	private static void box(PoseStack pose, VertexConsumer vc, double x0, double y0, double z0, double x1, double y1, double z1, int cBottom, int cTop) {
		Matrix4f m = pose.last().pose();
		float ax = (float) x0;
		float ay = (float) y0;
		float az = (float) z0;
		float bx = (float) x1;
		float by = (float) y1;
		float bz = (float) z1;

		// Front (-Z)
		vc.addVertex(m, ax, ay, az).setColor(cBottom);
		vc.addVertex(m, bx, ay, az).setColor(cBottom);
		vc.addVertex(m, bx, by, az).setColor(cTop);
		vc.addVertex(m, ax, by, az).setColor(cTop);
		// Back (+Z)
		vc.addVertex(m, bx, ay, bz).setColor(cBottom);
		vc.addVertex(m, ax, ay, bz).setColor(cBottom);
		vc.addVertex(m, ax, by, bz).setColor(cTop);
		vc.addVertex(m, bx, by, bz).setColor(cTop);
		// Left (-X)
		vc.addVertex(m, ax, ay, bz).setColor(cBottom);
		vc.addVertex(m, ax, ay, az).setColor(cBottom);
		vc.addVertex(m, ax, by, az).setColor(cTop);
		vc.addVertex(m, ax, by, bz).setColor(cTop);
		// Right (+X)
		vc.addVertex(m, bx, ay, az).setColor(cBottom);
		vc.addVertex(m, bx, ay, bz).setColor(cBottom);
		vc.addVertex(m, bx, by, bz).setColor(cTop);
		vc.addVertex(m, bx, by, az).setColor(cTop);
		// Top
		vc.addVertex(m, ax, by, az).setColor(cTop);
		vc.addVertex(m, bx, by, az).setColor(cTop);
		vc.addVertex(m, bx, by, bz).setColor(cTop);
		vc.addVertex(m, ax, by, bz).setColor(cTop);
		// Bottom
		vc.addVertex(m, ax, ay, bz).setColor(cBottom);
		vc.addVertex(m, bx, ay, bz).setColor(cBottom);
		vc.addVertex(m, bx, ay, az).setColor(cBottom);
		vc.addVertex(m, ax, ay, az).setColor(cBottom);
	}
}
