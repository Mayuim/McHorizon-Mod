package com.mchorizon.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;

/**
 * The mchorizon:avalanche plugin message from MCEvents: where every Avalanche snowball is, each tick (UTF-8 JSON).
 * Registering it tells the server this mod can draw the snowballs itself.
 */
public record AvalanchePayload(String json) implements CustomPacketPayload {
	public static final Type<AvalanchePayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("mchorizon", "avalanche"));
	public static final StreamCodec<FriendlyByteBuf, AvalanchePayload> CODEC =
			CustomPacketPayload.codec(AvalanchePayload::write, AvalanchePayload::read);

	private static AvalanchePayload read(FriendlyByteBuf buf) {
		byte[] bytes = new byte[buf.readableBytes()];
		buf.readBytes(bytes);
		return new AvalanchePayload(new String(bytes, StandardCharsets.UTF_8));
	}

	private void write(FriendlyByteBuf buf) {
		buf.writeBytes(json.getBytes(StandardCharsets.UTF_8));
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
