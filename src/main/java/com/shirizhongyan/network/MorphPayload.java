package com.shirizhongyan.network;

import com.shirizhongyan.ShirizhongyanMod;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/**
 * S2C：同步某个玩家的变形状态（v2.9.31）。
 *
 * <p>{@code typeId} 为空串表示复原。客户端收到后重建渲染用的替身实体，
 * 之后 PlayerRenderer 的渲染会被替换成该生物的模型。</p>
 */
public record MorphPayload(UUID player, String typeId) implements CustomPacketPayload {
	public static final Type<MorphPayload> TYPE = new Type<>(
			ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "morph"));

	public static final StreamCodec<FriendlyByteBuf, MorphPayload> CODEC = new StreamCodec<>() {
		@Override
		public MorphPayload decode(FriendlyByteBuf buf) {
			return new MorphPayload(buf.readUUID(), buf.readUtf(128));
		}

		@Override
		public void encode(FriendlyByteBuf buf, MorphPayload p) {
			buf.writeUUID(p.player());
			buf.writeUtf(p.typeId() == null ? "" : p.typeId(), 128);
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
