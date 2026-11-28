package com.shirizhongyan.network;

import com.shirizhongyan.ShirizhongyanMod;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * S2C：同步当前世界中被打上「爆燃」烙印的实体网络 ID 集合。
 * 因为实体 tag（getTags()）不同步到客户端，必须显式下发。
 * 客户端据此在实体头顶渲染红色「爆燃」浮动字。
 */
public record BaoranTagPayload(List<Integer> entityIds) implements CustomPacketPayload {
	public static final Type<BaoranTagPayload> TYPE = new Type<>(
			ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "baoran_tag"));

	public static final StreamCodec<FriendlyByteBuf, BaoranTagPayload> CODEC = new StreamCodec<>() {
		@Override
		public BaoranTagPayload decode(FriendlyByteBuf buf) {
			int n = buf.readVarInt();
			List<Integer> ids = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				ids.add(buf.readVarInt());
			}
			return new BaoranTagPayload(ids);
		}

		@Override
		public void encode(FriendlyByteBuf buf, BaoranTagPayload p) {
			buf.writeVarInt(p.entityIds().size());
			for (int id : p.entityIds()) {
				buf.writeVarInt(id);
			}
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
