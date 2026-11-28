package com.shirizhongyan.network;

import com.shirizhongyan.ShirizhongyanMod;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 客户端 → 服务端：玩家右键了「残响显示屏」，请把周围 128 格的残响清单发下来。
 *
 * <p>没有直接借用原版右键交互（{@code UseBlockCallback} 服务端侧）而是自带一个请求包，
 * 是为了让客户端可以放心地把这次右键「吃掉」——否则手持方块右键屏幕时，客户端会先
 * 预测放一个方块再被服务端回滚，视觉上闪一下。</p>
 */
public record EchoRadarRequestPayload(BlockPos pos) implements CustomPacketPayload {
	public static final Type<EchoRadarRequestPayload> TYPE =
			new Type<>(ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "echo_radar_request"));

	public static final StreamCodec<FriendlyByteBuf, EchoRadarRequestPayload> CODEC = StreamCodec.of(
			(buf, v) -> buf.writeBlockPos(v.pos()),
			buf -> new EchoRadarRequestPayload(buf.readBlockPos()));

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
