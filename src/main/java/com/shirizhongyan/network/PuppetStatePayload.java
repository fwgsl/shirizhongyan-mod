package com.shirizhongyan.network;

import com.shirizhongyan.ShirizhongyanMod;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * S2C：夺魂状态（{@code entityId} 为被控生物的网络 id，-1 表示已结束）。
 *
 * <p>同时带上肉身的锚点坐标：原版 {@code ServerPlayer#setCamera} 内部会把玩家本体
 * {@code teleportTo} 到镜头实体脚下，所以服务端随后必须把本体送回原位——客户端拿到锚点后
 * 每刻自己钉在那里，免得本地玩家受重力/残余速度影响慢慢漂走，几十秒后触发位置校正弹回。</p>
 */
public record PuppetStatePayload(int entityId, double anchorX, double anchorY, double anchorZ)
		implements CustomPacketPayload {

	public static final Type<PuppetStatePayload> TYPE = new Type<>(
			ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "puppet_state"));

	public static final StreamCodec<FriendlyByteBuf, PuppetStatePayload> CODEC = new StreamCodec<>() {
		@Override
		public PuppetStatePayload decode(FriendlyByteBuf buf) {
			return new PuppetStatePayload(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble());
		}

		@Override
		public void encode(FriendlyByteBuf buf, PuppetStatePayload p) {
			buf.writeVarInt(p.entityId());
			buf.writeDouble(p.anchorX());
			buf.writeDouble(p.anchorY());
			buf.writeDouble(p.anchorZ());
		}
	};

	public boolean active() {
		return entityId >= 0;
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
