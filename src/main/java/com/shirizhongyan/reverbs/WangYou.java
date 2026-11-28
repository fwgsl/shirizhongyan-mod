package com.shirizhongyan.reverbs;

import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 忘忧（wang_you）的实体逻辑。
 *
 * 规则（V1.2 改订第 2 条，2026-11-06 用户补充后）：
 *  - 回响期间对一切伤害完全免疫，每一笔被免去的伤害都记在账上（"已承受伤害"）；
 *  - 累计达到 50 点时，忘忧当场散去，死亡立刻兑现；
 *  - 但与「不灭」同持时永远不兑现：两个回响一个挡伤害、一个挡死亡，叠在一起就没有「死」这回事，
 *    旧债只封顶在 50 点，人不会死（可主动平息忘忧，把那笔债交给不灭的「疼」账本去背）；
 *  - 未到 50 点而回响结束（主动平息 / 理智崩塌 / 登出）时，
 *    一次性承受账上的 50%：无视护甲、抗性与其它回响的真实伤害，可致死（除非不灭仍在身上）。
 *  - 唯独被「破万法」强行破除时，旧债不打折：账上记了多少就一次承受多少。
 *  - 玩家已经死亡时账本作废，不再二次结算。
 *
 * 死亡不写在伤害回调里，而是标记 {@code wangYouKillPending}，
 * 由 {@link SanityManager} 的下一个服务器刻统一执行，避免在 hurt() 中重入。
 */
public final class WangYou {
	/** 死亡阈值：累计被免去的伤害点数 */
	public static final float LIMIT = 50.0f;
	/** 结束时结算的比例 */
	public static final float SETTLE_RATIO = 0.5f;

	private WangYou() {
	}

	/** 回响开启：账本清零 */
	public static void onEnable(ServerPlayer player, ReverbPlayerData data) {
		data.wangYouDebt = 0;
		data.wangYouKillPending = false;
		player.displayClientMessage(Component.literal(
				"§b忘忧已启：一切伤痛暂且不入此身；平息之时，须偿还欠下的一半。"), false);
	}

	/**
	 * 回响关闭 / 破除 / 理智崩塌 / 登出：先结算旧债，再清账本。
	 * 调用方已经把 wang_you 从 activeReverbs 中移除，所以结算伤害不会再被忘忧自己免掉。
	 */
	public static void onDisable(ServerPlayer player, ReverbPlayerData data) {
		onDisable(player, data, false);
	}

	/**
	 * @param dispelled true 表示被「破万法」强行破除 —— 旧债不再打对折，
	 *                  账上记了多少就一次承受多少（无视护甲抗性，可致死）
	 */
	public static void onDisable(ServerPlayer player, ReverbPlayerData data, boolean dispelled) {
		float debt = data.wangYouDebt;
		data.wangYouDebt = 0;
		data.wangYouKillPending = false;
		if (debt <= 0.01f || !player.isAlive()) {
			return;
		}
		float dmg = dispelled ? debt : debt * SETTLE_RATIO;
		player.displayClientMessage(Component.literal(dispelled
				? String.format("§4破万法撕开了忘忧——%.1f 点旧债尽数回身，一次偿清。", dmg)
				: String.format("§4忘忧散去——旧债 %.1f 点，此刻一次偿还 %.1f 点。", debt, dmg)), false);
		settle(player, dmg);
	}

	/**
	 * 结算为「真实伤害」：直接扣生命值，不走 hurt() 管线，
	 * 因此不受护甲、抗性提升、保护附魔或其它回响的减免影响。
	 * 若这一下足以致死，用 forceKill + kill() 走完整死亡流程；
	 * 但若不灭仍在身上，就只扣到 1 点为止，并把全额记进它的「疼」账本。
	 */
	private static void settle(ServerPlayer player, float dmg) {
		ServerLevel level = player.serverLevel();
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 1.0f, 0.7f);
		ReverbPlayerData data = SanityManager.getData(player);
		if (data.activeReverbs.contains("bu_mie")) {
			// 不灭还在身上：这笔旧债一样压不死人。伤害照扣，扣到 1 点为止，
			// 全额记进不灭的「疼」账本——记满千点照样会被疼死，只是没有当场爆毙那么突然。
			SanityManager.addBuMiePain(player, data, dmg);
			float hp = player.getHealth();
			player.setHealth(hp - dmg > 0.5f ? hp - dmg : 1.0f);
			return;
		}
		float hp = player.getHealth();
		if (hp - dmg > 0.5f) {
			player.setHealth(hp - dmg);
		} else {
			SanityManager.forceKill = true;
			try {
				player.kill();
			} finally {
				SanityManager.forceKill = false;
			}
		}
	}

	/**
	 * 伤害事件里调用：把这一笔伤害记进账，返回 true 表示本次伤害应被完全免掉。
	 * 累计到阈值时只打标记，实际死亡交给服务器刻执行。
	 */
	public static boolean absorb(ServerPlayer player, ReverbPlayerData data, float amount) {
		if (SanityManager.forceKill || !data.activeReverbs.contains("wang_you")) {
			return false;
		}
		data.wangYouDebt += Math.max(0.0f, amount);
		if (data.wangYouDebt >= LIMIT) {
			// 不灭同持：旧债再重也压不垮，记账封顶便算了
			if (SanityManager.isUndyingPair(data)) {
				data.wangYouDebt = LIMIT;
				return true;
			}
			data.wangYouKillPending = true;
			Adv.onWangYouDebt(player);
			player.displayClientMessage(Component.literal(
					"§4忘忧承不住了——五十点旧债，一次偿清。"), false);
		} else {
			player.displayClientMessage(Component.literal(String.format(
					"§7忘忧代你承下 %.1f 点 · 已欠 %.1f / %.0f（平息时偿还 %.1f）",
					amount, data.wangYouDebt, LIMIT, data.wangYouDebt * SETTLE_RATIO)), true);
		}
		return true;
	}

	// 注：原来这里有个 denyDeath（ALLOW_DEATH 兜底），现在统一由
	// SanityManager.hasDeathWard + ALLOW_DEATH / die() mixin 处理，忘忧不再单独占一条路径。

	/** 每个服务器刻：兑现已经攒够的死亡。返回 true 表示本刻玩家已被处决。 */
	public static boolean tick(ServerPlayer player, ReverbPlayerData data) {
		if (!data.wangYouKillPending || !player.isAlive()) {
			return false;
		}
		data.wangYouKillPending = false;
		// 与不灭同持时永远不兑现：忘忧挡伤害、不灭挡死亡，两重叠在一起就没有「死」这回事
		if (SanityManager.isUndyingPair(data)) {
			return false;
		}
		data.wangYouDebt = 0;   // 直接处决，不再叠加一次「结束结算」
		SanityManager.forceKill = true;
		try {
			player.kill();
		} finally {
			SanityManager.forceKill = false;
		}
		return true;
	}
}
