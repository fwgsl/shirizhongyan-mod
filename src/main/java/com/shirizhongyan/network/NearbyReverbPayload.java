package com.shirizhongyan.network;

import com.shirizhongyan.ShirizhongyanMod;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * 服务端 → 客户端：附近「别人身上的回响」，供灵视者在名牌下方显示。
 *
 * <p>只在本地玩家开着灵视时才会收到（关掉那一刻还会收到一个空包用于清场），
 * 所以客户端不需要再判断一次权限——没开灵视的人根本没这份数据。</p>
 *
 * <p>用实体网络 id 而不是 UUID：客户端拿 {@code level.getEntity(id)} 就能定位，
 * 省掉一次 UUID→实体 的查找。</p>
 */
public record NearbyReverbPayload(List<Entry> entries) implements CustomPacketPayload {
	/** 一条：哪只实体、头顶该挂什么字（已带 §b 颜色码） */
	public record Entry(int entityId, String text) {
	}

	public static final Type<NearbyReverbPayload> TYPE =
			new Type<>(ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "nearby_reverb"));

	public static final StreamCodec<FriendlyByteBuf, NearbyReverbPayload> CODEC = StreamCodec.of(
			(buf, v) -> {
				buf.writeVarInt(v.entries().size());
				for (Entry e : v.entries()) {
					buf.writeVarInt(e.entityId());
					buf.writeUtf(e.text());
				}
			},
			buf -> {
				int n = buf.readVarInt();
				List<Entry> list = new ArrayList<>(n);
				for (int i = 0; i < n; i++) {
					list.add(new Entry(buf.readVarInt(), buf.readUtf()));
				}
				return new NearbyReverbPayload(list);
			});

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
