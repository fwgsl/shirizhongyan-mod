package com.shirizhongyan.network;

import com.shirizhongyan.ShirizhongyanMod;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * 客户端 → 服务端 的动作包。
 * action: 0 = O 键开关回响（携带 reverbId）；1 = L 键 / 轮盘攫取眼球；
 * 2 = 删除全部回响；3 = 巧物工作台；4 = 折纸确认；5 = 离析崩解；
 * 6/7/8 = 爆燃燃印/引爆/断指；9 = 生生不息息种；10 = 挪移标记 / 松开；
 * 11 = 贮能释放；12 = 跃迁刻点；13 = 跃迁打开刻点界面；14 = 跃迁按序号传送（e 前缀 = 送离生物）；
 * 15 = 跃迁送离（选准星生物后开界面）；
 * 17 = 跃迁刻点改名（reverbId = 序号 \u0001 是否来自列表+是否送离 \u0001 新名字）；
 * 18 = 化形拟态；19 = 双生花复制；20 = 跃迁刻点满 6 个时的选点替换（reverbId = 序号）。
 * v2.9.24 起 3~13、15 一律由 C 技能轮盘悬浮选中后按 Z 发出（轮盘关闭时 Z 重复上次选中项），
 * 只有 0 / 1 还有直触键；2 / 4 / 14 / 17 / 20 是界面内部动作，不进轮盘。
 */
public record ReverbActionPayload(int action, String reverbId) implements CustomPacketPayload {
	public static final Type<ReverbActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "reverb_action"));

	public static final StreamCodec<FriendlyByteBuf, ReverbActionPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, ReverbActionPayload::action,
			ByteBufCodecs.STRING_UTF8, ReverbActionPayload::reverbId,
			ReverbActionPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
