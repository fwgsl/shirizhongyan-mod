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
 * 服务端 → 客户端 的状态同步包。
 * 包含理智值、已解锁回响、生效回响、半盲/永夜标记、红字抖动提示（shakeTicks），
 * 用于 HUD 实时显示、侵蚀特效与选择界面。
 */
public record ReverbStatePayload(int sanity, int sanityMax, List<String> unlocked, List<String> active,
		boolean halfBlind, boolean eternalNight, int shakeTicks, int blindSide, int graftCount) implements CustomPacketPayload {
	public static final Type<ReverbStatePayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "reverb_state"));

	public static final StreamCodec<FriendlyByteBuf, ReverbStatePayload> CODEC = new StreamCodec<>() {
		@Override
		public ReverbStatePayload decode(FriendlyByteBuf buf) {
			int sanity = buf.readVarInt();
			int sanityMax = buf.readVarInt();
			int nU = buf.readVarInt();
			List<String> unlocked = new ArrayList<>();
			for (int i = 0; i < nU; i++) {
				unlocked.add(buf.readUtf());
			}
			int nA = buf.readVarInt();
			List<String> active = new ArrayList<>();
			for (int i = 0; i < nA; i++) {
				active.add(buf.readUtf());
			}
			boolean halfBlind = buf.readBoolean();
			boolean eternalNight = buf.readBoolean();
			int shake = buf.readVarInt();
			int blindSide = buf.readVarInt();
			int graftCount = buf.readVarInt();
			return new ReverbStatePayload(sanity, sanityMax, unlocked, active, halfBlind, eternalNight, shake, blindSide, graftCount);
		}

		@Override
		public void encode(FriendlyByteBuf buf, ReverbStatePayload p) {
			buf.writeVarInt(p.sanity());
			buf.writeVarInt(p.sanityMax());
			buf.writeVarInt(p.unlocked().size());
			for (String s : p.unlocked()) {
				buf.writeUtf(s);
			}
			buf.writeVarInt(p.active().size());
			for (String s : p.active()) {
				buf.writeUtf(s);
			}
			buf.writeBoolean(p.halfBlind());
			buf.writeBoolean(p.eternalNight());
			buf.writeVarInt(p.shakeTicks());
			buf.writeVarInt(p.blindSide());
			buf.writeVarInt(p.graftCount());
		}
	};

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
