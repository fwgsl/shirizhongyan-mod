package com.shirizhongyan.network;

import com.shirizhongyan.ShirizhongyanMod;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 服务端 → 客户端：残响显示屏的扫描结果。
 *
 * <p>条目做成一行一条的纯文本而不是结构体列表：一行只有几十字节，
 * 40 行也就几 KB，比给每条记录写一遍 StreamCodec 省事得多，
 * 且以后要在行里加字段（方位、血量、状态）不用动网络层。</p>
 *
 * <p>行格式：{@code 名字 \t 距离 \t dx \t dy \t dz \t 种类 \t 回响}，
 * 其中「种类」是 {@code p}（玩家）或 {@code m}（生物），
 * 「回响」是一句人话，例如 {@code 我听到了「嫁祸」的回响}，可为空。</p>
 *
 */
public record EchoRadarDataPayload(String data, int total, int withReverb, int players, int radius)
		implements CustomPacketPayload {
	public static final Type<EchoRadarDataPayload> TYPE =
			new Type<>(ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "echo_radar_data"));

	private static final int MAX_CHARS = 262144;

	public static final StreamCodec<FriendlyByteBuf, EchoRadarDataPayload> CODEC = StreamCodec.of(
			(buf, v) -> {
				buf.writeUtf(v.data(), MAX_CHARS);
				buf.writeVarInt(v.total());
				buf.writeVarInt(v.withReverb());
				buf.writeVarInt(v.players());
				buf.writeVarInt(v.radius());
			},
			buf -> new EchoRadarDataPayload(
					buf.readUtf(MAX_CHARS), buf.readVarInt(), buf.readVarInt(),
					buf.readVarInt(), buf.readVarInt()));

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
