package com.compasstracker;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * All network packets used by the mod.
 */
public final class Payloads {
	private Payloads() {
	}

	/** Tracking was cleared / nothing is being tracked. */
	public static final int STATUS_NONE = 0;
	/** Target is in the same dimension, position is valid. */
	public static final int STATUS_ACTIVE = 1;
	/** Target is online but in a different dimension. */
	public static final int STATUS_OTHER_DIMENSION = 2;
	/** Target is offline and we have no position for them. */
	public static final int STATUS_OFFLINE = 3;
	/** Target is offline; position is the last spot they stood (same dimension as the tracker). */
	public static final int STATUS_LAST_SEEN = 4;
	/** Target is offline; they were last seen in a different dimension. */
	public static final int STATUS_LAST_SEEN_OTHER_DIMENSION = 5;

	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(CompassTrackerMod.MOD_ID, path);
	}

	/** One selectable player in the menu. */
	public record PlayerEntry(UUID id, String name, boolean online) {
	}

	/** Server -> Client: open the tracking menu with these players. */
	public record OpenMenuPayload(List<PlayerEntry> players, UUID current) implements CustomPacketPayload {
		public static final Type<OpenMenuPayload> TYPE = new Type<>(Payloads.id("open_menu"));
		public static final StreamCodec<FriendlyByteBuf, OpenMenuPayload> CODEC = StreamCodec.ofMember(OpenMenuPayload::write, OpenMenuPayload::read);

		private static OpenMenuPayload read(FriendlyByteBuf buf) {
			int size = buf.readVarInt();
			List<PlayerEntry> list = new ArrayList<>(size);

			for (int i = 0; i < size; i++) {
				UUID id = buf.readUUID();
				String name = buf.readUtf(64);
				boolean online = buf.readBoolean();
				list.add(new PlayerEntry(id, name, online));
			}

			UUID current = buf.readBoolean() ? buf.readUUID() : null;
			return new OpenMenuPayload(list, current);
		}

		private void write(FriendlyByteBuf buf) {
			buf.writeVarInt(this.players.size());

			for (PlayerEntry entry : this.players) {
				buf.writeUUID(entry.id());
				buf.writeUtf(entry.name());
				buf.writeBoolean(entry.online());
			}

			buf.writeBoolean(this.current != null);

			if (this.current != null) {
				buf.writeUUID(this.current);
			}
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Client -> Server: start tracking a player, or stop tracking (clear = true). */
	public record SelectTargetPayload(boolean clear, UUID target) implements CustomPacketPayload {
		public static final Type<SelectTargetPayload> TYPE = new Type<>(Payloads.id("select_target"));
		public static final StreamCodec<FriendlyByteBuf, SelectTargetPayload> CODEC = StreamCodec.ofMember(SelectTargetPayload::write, SelectTargetPayload::read);

		private static SelectTargetPayload read(FriendlyByteBuf buf) {
			boolean clear = buf.readBoolean();
			UUID target = clear ? null : buf.readUUID();
			return new SelectTargetPayload(clear, target);
		}

		private void write(FriendlyByteBuf buf) {
			buf.writeBoolean(this.clear);

			if (!this.clear) {
				buf.writeUUID(this.target);
			}
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server -> Client: live position/status of the tracked player. */
	public record TrackUpdatePayload(int status, UUID target, String name, double x, double y, double z, String dimension) implements CustomPacketPayload {
		public static final Type<TrackUpdatePayload> TYPE = new Type<>(Payloads.id("track_update"));
		public static final StreamCodec<FriendlyByteBuf, TrackUpdatePayload> CODEC = StreamCodec.ofMember(TrackUpdatePayload::write, TrackUpdatePayload::read);

		private static TrackUpdatePayload read(FriendlyByteBuf buf) {
			int status = buf.readVarInt();
			UUID target = buf.readBoolean() ? buf.readUUID() : null;
			String name = buf.readUtf(64);
			double x = buf.readDouble();
			double y = buf.readDouble();
			double z = buf.readDouble();
			String dimension = buf.readUtf(128);
			return new TrackUpdatePayload(status, target, name, x, y, z, dimension);
		}

		private void write(FriendlyByteBuf buf) {
			buf.writeVarInt(this.status);
			buf.writeBoolean(this.target != null);

			if (this.target != null) {
				buf.writeUUID(this.target);
			}

			buf.writeUtf(this.name == null ? "" : this.name);
			buf.writeDouble(this.x);
			buf.writeDouble(this.y);
			buf.writeDouble(this.z);
			buf.writeUtf(this.dimension == null ? "" : this.dimension);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}
}
