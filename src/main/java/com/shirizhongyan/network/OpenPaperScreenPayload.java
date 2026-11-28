package com.shirizhongyan.network;

import com.shirizhongyan.ShirizhongyanMod;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 服务端 → 客户端：打开「巧物折纸」选择界面（服务端已确认条件，客户端直接弹窗）。
 */
public record OpenPaperScreenPayload() implements CustomPacketPayload {
	public static final Type<OpenPaperScreenPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "open_paper_screen"));

	public static final StreamCodec<FriendlyByteBuf, OpenPaperScreenPayload> CODEC = StreamCodec.of(
			(buf, v) -> {
			},
			buf -> new OpenPaperScreenPayload());

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
