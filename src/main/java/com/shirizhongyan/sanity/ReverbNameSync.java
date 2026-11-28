package com.shirizhongyan.sanity;

import com.shirizhongyan.network.NearbyReverbPayload;
import com.shirizhongyan.reverbs.ReverbLabel;
import com.shirizhongyan.reverbs.Reverbs;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 灵视：把附近「别人身上的回响」推给开着灵视的人。
 *
 * <p>头顶名牌能纯客户端裁切，是因为服务端已经把整串名字同步下来了；但<strong>别人</strong>
 * 身上的回响不在任何同步字段里——玩家自己的回响只存在于他自己的数据包中，
 * 客户端无从得知。所以这一层必须由服务端下发。</p>
 *
 * <p>只发给开着灵视的人，且只发 32 格内：没开的人收不到任何数据，
 * 也就没有任何「先拿到再藏起来」的机会。关掉灵视的那一刻会补一个空包，
 * 把客户端残留的旧名字清掉。</p>
 */
public final class ReverbNameSync {
	/** 与灵视同半径 */
	private static final double R2 = 32.0 * 32.0;
	/** 多久推一次（10 tick = 0.5 秒，够跟得上走位，又不至于刷包） */
	private static final int INTERVAL = 10;

	/** 上次是否推过非空数据：用于判断「关掉灵视时需要发一个空包清场」 */
	private static final Set<UUID> SENT = new HashSet<>();

	private ReverbNameSync() {
	}

	public static void tick(MinecraftServer server) {
		if (server.getTickCount() % INTERVAL != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean ling = SanityManager.peekActiveReverbs(player).contains("ling_shi");
			if (!ling) {
				if (SENT.remove(player.getUUID())) {
					ServerPlayNetworking.send(player, new NearbyReverbPayload(List.of()));
				}
				continue;
			}
			SENT.add(player.getUUID());
			ServerPlayNetworking.send(player, new NearbyReverbPayload(collect(player)));
		}
	}

	private static List<NearbyReverbPayload.Entry> collect(ServerPlayer viewer) {
		List<NearbyReverbPayload.Entry> list = new ArrayList<>();
		for (LivingEntity e : viewer.serverLevel().getEntitiesOfClass(LivingEntity.class,
				viewer.getBoundingBox().inflate(32.0),
				e -> e != viewer && e.isAlive() && e.distanceToSqr(viewer) <= R2)) {
			String tag = tagOf(e);
			if (!tag.isEmpty()) {
				list.add(new NearbyReverbPayload.Entry(e.getId(), tag));
			}
		}
		return list;
	}

	/** 这只实体此刻身上挂着的回响，拼成 {@code §b[嫁祸 不灭]}；没有就返回空串 */
	private static String tagOf(LivingEntity e) {
		List<String> names = new ArrayList<>();
		if (e instanceof ServerPlayer sp) {
			// 玩家的是「此刻正开着哪些」，和显示屏念的是同一份数据
			for (String id : SanityManager.peekActiveReverbs(sp)) {
				names.add(nameOf(id));
			}
		} else {
			for (String id : MobReverbManager.orderedReverbs(e)) {
				names.add(MobReverbManager.name(id));
			}
		}
		if (names.isEmpty()) {
			return "";
		}
		return ReverbLabel.reverbTag(names);
	}

	private static String nameOf(String id) {
		var r = Reverbs.ALL.get(id);
		return r == null ? id : r.name;
	}
}
