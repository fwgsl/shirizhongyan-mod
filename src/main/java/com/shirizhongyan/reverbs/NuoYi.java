package com.shirizhongyan.reverbs;

import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * V1.2 改订第 4 条「挪移」（仅 Fabric）。
 *
 * <p>规则：回响生效期间，用技能轮盘的「标记」项（C 呼出 → 悬浮选挪移 → Z）
 * 标记准星所指的一只生物；此后每一服务器刻，该生物都会被牵引到准星所指的位置，
 * 并始终与玩家保持固定距离 {@link #FIXED_DISTANCE} 格（撞到方块时缩短到墙前）。
 * 再次使用「标记」即松开；目标死亡、距离超过 32 格、跨维度、玩家死亡、
 * 回响结束 / 被破除 / 登出 / 关服都会自动松开。</p>
 *
 * <p>标记只存在内存里，不写入存档；不修改生物 AI 数据，只压制导航与仇恨。</p>
 */
public final class NuoYi {
	/** 被牵引生物与玩家之间的固定距离（格） */
	public static final double FIXED_DISTANCE = 6.0;
	/** 超出此距离自动松开 */
	private static final double MAX_RANGE = 32.0;

	/** 玩家 UUID → 被标记实体的网络 ID */
	private static final Map<UUID, Integer> MARKED = new HashMap<>();

	private NuoYi() {
	}

	public static void onEnable(ServerPlayer player) {
		MARKED.remove(player.getUUID());
		player.displayClientMessage(Component.literal(
				"§b挪移成形：按 C 呼出技能轮盘，悬浮「挪移·标记」后按 Z 锁定准星所指的生物。"), false);
	}

	public static void onDisable(ServerPlayer player) {
		release(player, false);
	}

	public static void onLogout(UUID uid) {
		MARKED.remove(uid);
	}

	public static void vanishAll() {
		MARKED.clear();
	}

	/** 标记 / 松开（action 10） */
	public static void toggleTarget(ServerPlayer player) {
		ReverbPlayerData data = SanityManager.getData(player);
		if (!data.activeReverbs.contains("nuo_yi")) {
			player.displayClientMessage(Component.literal("§7唯有挪移在身，方能牵引他物。"), false);
			return;
		}
		UUID uid = player.getUUID();
		if (MARKED.containsKey(uid)) {
			MARKED.remove(uid);
			player.displayClientMessage(Component.literal("§7挪移松开，它落回了自己的位置。"), true);
			return;
		}
		Entity target = findLookTarget(player);
		if (target == null) {
			player.displayClientMessage(Component.literal("§7准星所指并无可以牵引的生物。"), true);
			return;
		}
		MARKED.put(uid, target.getId());
		Adv.onNuoYi(player);
		player.displayClientMessage(Component.literal("§b挪移：已锁定 " + target.getName().getString()
				+ "，它会随着准星移动，并与你保持 " + (int) FIXED_DISTANCE + " 格。再次使用可松开。"), true);
	}

	/** 沿视线挑选准星最接近中心的一只生物（排除玩家自身与其他玩家，避免把人拽飞导致客户端失步） */
	public static Entity findLookTarget(ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle().normalize();
		AABB box = AABB.ofSize(player.position(), MAX_RANGE * 2, MAX_RANGE * 2, MAX_RANGE * 2);
		List<LivingEntity> candidates = player.serverLevel().getEntitiesOfClass(LivingEntity.class, box,
				e -> e != player && !(e instanceof Player) && e.isAlive() && !e.isRemoved() && !e.isSpectator());
		Entity best = null;
		double bestScore = Double.MAX_VALUE;
		for (LivingEntity e : candidates) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			double along = to.dot(look);
			if (along <= 0.5 || along > MAX_RANGE) {
				continue;
			}
			double perp = Math.sqrt(Math.max(0.0, to.lengthSqr() - along * along));
			double tol = 0.45 + e.getBbWidth() * 0.5 + along * 0.02;
			if (perp > tol) {
				continue;
			}
			double score = perp + along * 0.01;
			if (score < bestScore) {
				bestScore = score;
				best = e;
			}
		}
		return best;
	}

	/** 每服务器刻牵引一次（由 SanityManager.onServerTick 直接调用，不走每秒循环） */
	public static void tick(ServerPlayer player, ReverbPlayerData data) {
		UUID uid = player.getUUID();
		Integer id = MARKED.get(uid);
		if (id == null) {
			return;
		}
		if (!data.activeReverbs.contains("nuo_yi") || !player.isAlive()) {
			release(player, true);
			return;
		}
		ServerLevel level = player.serverLevel();
		Entity e = level.getEntity(id);
		if (e == null || !e.isAlive() || e.isRemoved() || e.level() != level
				|| e.distanceTo(player) > MAX_RANGE) {
			release(player, true);
			return;
		}

		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle().normalize();
		double dist = FIXED_DISTANCE;
		// 视线被方块挡住时把目标停在自己前方，不塞进墙里
		HitResult clip = player.pick(FIXED_DISTANCE + 2.0, 0.0F, false);
		if (clip.getType() != HitResult.Type.MISS) {
			double d = clip.getLocation().distanceTo(eye);
			dist = Math.max(1.6, d - 0.55);
		}
		Vec3 dest = eye.add(look.scale(dist));
		e.setPos(dest.x, dest.y - e.getBbHeight() * 0.5, dest.z);
		e.setDeltaMovement(Vec3.ZERO);
		e.fallDistance = 0.0F;
		if (e instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setTarget(null);
		}
		if (e instanceof LivingEntity le) {
			le.setJumping(false);
		}
		if (player.server.getTickCount() % 20 == 0) {
			player.displayClientMessage(Component.literal(
					"§b挪移 · " + e.getName().getString() + "　§7轮盘再按一次「标记」可松开"), true);
		}
	}

	private static void release(ServerPlayer player, boolean notify) {
		if (MARKED.remove(player.getUUID()) != null && notify) {
			player.displayClientMessage(Component.literal("§7牵引断开了。"), true);
		}
	}
}
