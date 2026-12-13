package com.compasstracker.client;

import java.util.List;
import java.util.UUID;

import com.compasstracker.Payloads;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * The menu that opens when you crouch + right click a compass.
 */
public class TrackerScreen extends Screen {
	private static final int PER_PAGE = 6;
	private static final int PANEL_W = 220;
	private static final int ROW_H = 24;
	private static final int ACCENT = 0xFF2BB8E6;

	private final List<Payloads.PlayerEntry> players;
	private final UUID current;

	private int page = 0;
	private int panelLeft;
	private int panelTop;
	private int panelRight;
	private int panelBottom;
	private int pagerY = -1;
	private int emptyY = -1;

	public TrackerScreen(List<Payloads.PlayerEntry> players, UUID current) {
		this(players, current, 0);
	}

	private TrackerScreen(List<Payloads.PlayerEntry> players, UUID current, int page) {
		super(Component.literal("Track a Player"));
		this.players = players;
		this.current = current;
		this.page = page;
	}

	private int pageCount() {
		return Math.max(1, (this.players.size() + PER_PAGE - 1) / PER_PAGE);
	}

	@Override
	protected void init() {
		int pages = this.pageCount();

		if (this.page >= pages) {
			this.page = pages - 1;
		}

		int start = this.page * PER_PAGE;
		int count = Math.max(0, Math.min(PER_PAGE, this.players.size() - start));
		int rows = Math.max(1, count);
		int panelH = 34 + rows * ROW_H + (pages > 1 ? 26 : 0) + 30;

		int cx = this.width / 2;
		this.panelLeft = cx - PANEL_W / 2;
		this.panelRight = this.panelLeft + PANEL_W;
		this.panelTop = (this.height - panelH) / 2;
		this.panelBottom = this.panelTop + panelH;

		int y = this.panelTop + 34;
		this.pagerY = -1;
		this.emptyY = -1;

		for (int i = 0; i < count; i++) {
			Payloads.PlayerEntry entry = this.players.get(start + i);
			boolean tracked = this.current != null && this.current.equals(entry.id());
			String text = entry.name();

			if (!entry.online()) {
				text += "  [offline]";
			}

			if (tracked) {
				text += "  [tracking]";
			}

			Component label;

			if (tracked) {
				label = Component.literal(text).withStyle(ChatFormatting.GREEN);
			} else if (!entry.online()) {
				label = Component.literal(text).withStyle(ChatFormatting.GRAY);
			} else {
				label = Component.literal(text);
			}

			this.addRenderableWidget(Button.builder(label, button -> this.select(entry))
					.pos(cx - 100, y)
					.size(200, 20)
					.build());
			y += ROW_H;
		}

		if (count <= 0) {
			this.emptyY = y + 6;
			y += ROW_H;
		}

		if (pages > 1) {
			this.pagerY = y;

			Button prev = Button.builder(Component.literal("<"), button -> this.changePage(-1))
					.pos(cx - 100, y)
					.size(40, 20)
					.build();
			prev.active = this.page > 0;
			this.addRenderableWidget(prev);

			Button next = Button.builder(Component.literal(">"), button -> this.changePage(1))
					.pos(cx + 60, y)
					.size(40, 20)
					.build();
			next.active = this.page < pages - 1;
			this.addRenderableWidget(next);

			y += 26;
		}

		Button stop = Button.builder(Component.literal("Stop Tracking"), button -> this.stopTracking())
				.pos(cx - 100, y + 4)
				.size(98, 20)
				.build();
		stop.active = this.current != null;
		this.addRenderableWidget(stop);

		this.addRenderableWidget(Button.builder(Component.literal("Close"), button -> this.onClose())
				.pos(cx + 2, y + 4)
				.size(98, 20)
				.build());
	}

	private void changePage(int delta) {
		this.minecraft.setScreen(new TrackerScreen(this.players, this.current, this.page + delta));
	}

	private void select(Payloads.PlayerEntry entry) {
		ClientPlayNetworking.send(new Payloads.SelectTargetPayload(false, entry.id()));
		this.onClose();
	}

	private void stopTracking() {
		ClientPlayNetworking.send(new Payloads.SelectTargetPayload(true, null));
		this.onClose();
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		super.renderBackground(graphics, mouseX, mouseY, delta);

		graphics.fill(this.panelLeft - 2, this.panelTop - 2, this.panelRight + 2, this.panelBottom + 2, ACCENT);
		graphics.fill(this.panelLeft - 1, this.panelTop - 1, this.panelRight + 1, this.panelBottom + 1, 0xFF0B1118);
		graphics.fill(this.panelLeft, this.panelTop, this.panelRight, this.panelBottom, 0xF0121B24);
		graphics.fill(this.panelLeft, this.panelTop, this.panelRight, this.panelTop + 26, 0xFF182736);
		graphics.fill(this.panelLeft, this.panelTop + 26, this.panelRight, this.panelTop + 27, ACCENT);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		super.render(graphics, mouseX, mouseY, delta);

		int cx = this.width / 2;

		String title = "Track a Player";
		graphics.drawString(this.font, title, cx - this.font.width(title) / 2, this.panelTop + 9, 0xFFFFFFFF);

		if (this.emptyY >= 0) {
			String message = "No players to track yet";
			graphics.drawString(this.font, message, cx - this.font.width(message) / 2, this.emptyY, 0xFFFFB347);
		}

		if (this.pagerY >= 0) {
			String pageText = (this.page + 1) + " / " + this.pageCount();
			graphics.drawString(this.font, pageText, cx - this.font.width(pageText) / 2, this.pagerY + 6, 0xFFB8C7D6);
		}
	}
}
