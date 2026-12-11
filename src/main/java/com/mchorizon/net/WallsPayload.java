package com.mchorizon.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;

/**
 * The mchorizon:walls plugin message from MCEvents: the client-simulated Walls timeline (UTF-8 JSON, no length prefix).
 * Registering it also tells the server this mod can play Walls client-side.
 */
public record WallsPayload(String json) implements CustomPacketPayload {
	public static final Type<WallsPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("mchorizon", "walls"));
	public static final StreamCodec<FriendlyByteBuf, WallsPayload> CODEC =
			CustomPacketPayload.codec(WallsPayload::write, WallsPayload::read);

	private static WallsPayload read(FriendlyByteBuf buf) {
		byte[] bytes = new byte[buf.readableBytes()];
		buf.readBytes(bytes);
		return new WallsPayload(new String(bytes, StandardCharsets.UTF_8));
	}

	private void write(FriendlyByteBuf buf) {
		buf.writeBytes(json.getBytes(StandardCharsets.UTF_8));
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
