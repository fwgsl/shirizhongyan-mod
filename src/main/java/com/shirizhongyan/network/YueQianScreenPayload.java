package com.shirizhongyan.network;

import com.shirizhongyan.ShirizhongyanMod;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 服务端 → 客户端：打开「跃迁」刻点选择界面。
 * data 为按 \n 分隔的刻点行（维度|x|y|z|yaw|pitch|名字），空串表示尚无刻点。
 * entityMode = true 表示「送离」：点选刻点后传送的是准星选中的生物，而不是玩家自己。
 * replace = true 表示「替换」：刻点已满 6 个，点选哪一处就用新刻点覆盖哪一处（action 20）。
 */
public record YueQianScreenPayload(String data, boolean entityMode, boolean replace)
		implements CustomPacketPayload {
	public static final Type<YueQianScreenPayload> TYPE =
			new Type<>(ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "yue_qian_screen"));

	public static final StreamCodec<FriendlyByteBuf, YueQianScreenPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, YueQianScreenPayload::data,
			ByteBufCodecs.BOOL, YueQianScreenPayload::entityMode,
			ByteBufCodecs.BOOL, YueQianScreenPayload::replace,
			YueQianScreenPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
