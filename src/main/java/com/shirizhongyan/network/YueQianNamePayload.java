package com.shirizhongyan.network;

import com.shirizhongyan.ShirizhongyanMod;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 服务端 → 客户端：打开「刻点命名」界面。
 * 记录新刻点后自动弹出（fromList = false），也可在刻点列表里点「改名」打开（fromList = true）。
 * data / entityMode 一并带回，取消时客户端可原样退回刻点列表；
 * index 为要改名的刻点序号，name 是它现在的名字（可能为空）。
 *
 * @since v2.9.29
 */
public record YueQianNamePayload(String data, int index, String name, boolean fromList,
		boolean entityMode) implements CustomPacketPayload {
	public static final Type<YueQianNamePayload> TYPE =
			new Type<>(ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "yue_qian_name"));

	public static final StreamCodec<FriendlyByteBuf, YueQianNamePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, YueQianNamePayload::data,
			ByteBufCodecs.VAR_INT, YueQianNamePayload::index,
			ByteBufCodecs.STRING_UTF8, YueQianNamePayload::name,
			ByteBufCodecs.BOOL, YueQianNamePayload::fromList,
			ByteBufCodecs.BOOL, YueQianNamePayload::entityMode,
			YueQianNamePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
