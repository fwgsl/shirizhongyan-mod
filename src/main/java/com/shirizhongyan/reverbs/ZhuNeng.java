package com.shirizhongyan.reverbs;

import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/**
 * V1.2 改订第 5 条「贮能」（仅 Fabric，v2.9.27 改订）。
 *
 * <p>规则（v2.9.27 按用户改订）：</p>
 * <ul>
 *   <li>回响期间受到伤害：<b>50% 被吸收</b>蓄进「储能」，剩下 50% 以真实伤害照常承受；</li>
 *   <li><b>单次伤害 ≥ 40 点</b>时无法吸收——这一击既不进储能、也不再额外处决，
 *       原伤害照常结算（护甲、抗性、不灭等一切减伤与保命照旧生效）；</li>
 *   <li>以玩家为中心 <b>5×5×5</b> 内出现 <b>TNT 爆炸或爆燃爆炸</b>时吸收该爆炸：
 *       <b>不产生任何 TNT 爆炸效果、不伤实体、不破坏方块</b>，并按爆炸威力折算成储能，
 *       同时记下「已吸收爆炸」资格；</li>
 *   <li>技能轮盘「贮能·释放」把储能的 <b>50%</b> 装进下一次攻击；
 *       <b>只有吸收过爆炸</b>，这一次攻击才会附带 TNT 效果</li>
 *   <li>附带 TNT 效果时标准 TNT 威力，<b>不破坏方块</b>（ExplosionInteraction.NONE）；</li>
 *   <li>死亡 / 破万法 / 回响结束 / 登出 / 装填后，能量与爆炸资格一起归零。</li>
 * </ul>
 *
 * <p>v2.9.26 里「装填值 ≥30 即附带爆炸」的规则已废除：储能多少只决定额外伤害，
 * 爆炸的唯一来源是吸收过爆炸。</p>
 *
 * <p>按用户要求「可以给予他人效果的效果暂时不做」：释放只造成额外伤害与爆炸，
 * 不给目标附加任何状态效果、标签或标记。</p>
 *
 * <p>伤害事件里不直接 kill()：只有「未被吸收的那一半足以致死」时才打
 * {@code zhuNengKillPending} 标记，由 {@link SanityManager} 的下一服务器刻统一兑现，
 * 避免在 hurt() 回调里重入。</p>
 */
public final class ZhuNeng {
	/** 单次伤害阈值：达到即不吸收，原伤害照常结算 */
	public static final float PIERCE = 40.0f;
	/** 储能上限，防止爆炸链无限滚雪球 */
	public static final float CAP = 200.0f;
	/** 装填比例：储能的 50% 转为下一次攻击的额外伤害 */
	public static final float LOAD_RATIO = 0.5f;
	/** 装填窗口（tick） */
	public static final long WINDOW_TICKS = 200L;
	/** 爆炸吸收范围：以玩家为中心，各轴 ±2.5（即 5×5×5） */
	public static final double ABSORB_RANGE = 2.5;
	/** 每 1 点爆炸威力折算的储能（标准 TNT 威力 4 → 32 点） */
	public static final float BLAST_GAIN = 8.0f;
	/** 释放时附带的 TNT 威力（标准 TNT），配合 NONE 保证不破坏方块 */
	public static final float TNT_POWER = 4.0f;

	/**
	 * 自己释放的爆炸不再被吸收，避免「释放 → 吸收 → 再释放」自我充能死循环。
	 * 爆炸生成是服务端主线程同步调用，故用单个标志即可。
	 */
	public static volatile boolean SELF_BLAST = false;

	private ZhuNeng() {
	}

	public static void onEnable(ServerPlayer player, ReverbPlayerData data) {
		clear(data);
	}

	public static void onDisable(ServerPlayer player, ReverbPlayerData data) {
		clear(data);
	}

	public static void onLogout(java.util.UUID uid) {
		// 数据挂在 ReverbPlayerData 上，登出时由调用方传入的 data 已清理；此处仅留接口保持一致
	}

	public static void clear(ReverbPlayerData data) {
		data.zhuNengStored = 0;
		clearLoaded(data);
		data.zhuNengKillPending = false;
		data.zhuNengBlastCharged = false;
	}

	private static void clearLoaded(ReverbPlayerData data) {
		data.zhuNengLoaded = 0;
		data.zhuNengLoadedUntil = 0;
		data.zhuNengBlastLoaded = false;
	}

	/**
	 * 伤害事件入口。返回 true 表示本次伤害被接管（原伤害取消）。
	 * 未达到 40 点时，把一半存进能量槽，另一半用真实伤害直接扣血。
	 */
	public static boolean absorb(ServerPlayer player, ReverbPlayerData data, float amount) {
		if (SanityManager.forceKill || !data.activeReverbs.contains("zhu_neng") || amount <= 0) {
			return false;
		}
		if (amount >= PIERCE) {
			// 单次 40 点以上：这一击吸收不了，也不再额外处决——
			// 返回 false 让原伤害照常结算（护甲、抗性、不灭等全部照旧生效）
			player.displayClientMessage(Component.literal(
					"§4贮能承不住这一击——无法吸收，这一下照实吃。"), true);
			return false;
		}
		float stored = amount * 0.5f;
		float rest = amount - stored;
		data.zhuNengStored = Math.min(CAP, data.zhuNengStored + stored);
		player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 0.7f, 1.3f);
		float hp = player.getHealth();
		if (hp - rest > 0.5f) {
			player.setHealth(hp - rest);
		} else {
			data.zhuNengKillPending = true;
		}
		player.displayClientMessage(Component.literal(String.format(
				"§6贮能 +%.1f　·　已蓄 %.0f / %.0f", stored, data.zhuNengStored, CAP)), true);
		return true;
	}

	/**
	 * 吸收一次 TNT / 爆燃爆炸（由 ExplosionMixin 在爆炸真正发生前调用）。
	 * 爆炸本身已在入口被取消：无实体伤害、无击退、无火、无粒子音效、不破坏方块。
	 */
	public static void absorbExplosion(ServerPlayer player, ReverbPlayerData data, float radius) {
		float gain = BLAST_GAIN * Math.max(1.0f, radius);
		data.zhuNengStored = Math.min(CAP, data.zhuNengStored + gain);
		data.zhuNengBlastCharged = true;
		Adv.onZhuNengBlast(player);
		player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.6f);
		player.displayClientMessage(Component.literal(String.format(
				"§6吸收爆炸 +%.0f　·　已蓄 %.0f / %.0f　·　释放后可打出 TNT",
				gain, data.zhuNengStored, CAP)), true);
	}

	/** 技能轮盘「释放」（action 11）：把储能的 50% 与已吸收的爆炸装进下一次攻击 */
	public static void release(ServerPlayer player) {
		ReverbPlayerData data = SanityManager.getData(player);
		if (!data.activeReverbs.contains("zhu_neng")) {
			player.displayClientMessage(Component.literal("§7唯有贮能在身，方能蓄而发之。"), true);
			return;
		}
		if (data.zhuNengStored <= 0.01f && !data.zhuNengBlastCharged) {
			player.displayClientMessage(Component.literal("§7尚无储能可放，也未曾吸收爆炸。"), true);
			return;
		}
		data.zhuNengLoaded = data.zhuNengStored * LOAD_RATIO;
		data.zhuNengLoadedUntil = player.server.getTickCount() + WINDOW_TICKS;
		data.zhuNengBlastLoaded = data.zhuNengBlastCharged;
		data.zhuNengStored = 0;
		data.zhuNengBlastCharged = false;
		player.displayClientMessage(Component.literal(String.format(
				"§6已装填 %.1f 点%s", data.zhuNengLoaded,
				data.zhuNengBlastLoaded ? "，并蓄着一次 TNT——下一次攻击命中即释放。"
						: "——下一次攻击命中即释放（未吸收过爆炸，不带 TNT）。")), true);
	}

	/** 攻击者命中实体时结算装填（由 SanityManager 的伤害监听调用） */
	public static void onAttack(ServerPlayer player, Entity target) {
		ReverbPlayerData data = SanityManager.getData(player);
		if ((data.zhuNengLoaded <= 0.01f && !data.zhuNengBlastLoaded) || target == player) {
			return;
		}
		if (data.zhuNengLoadedUntil > 0 && player.server.getTickCount() > data.zhuNengLoadedUntil) {
			clearLoaded(data);
			player.displayClientMessage(Component.literal("§7装填散了。"), true);
			return;
		}
		float dmg = data.zhuNengLoaded;
		boolean blast = data.zhuNengBlastLoaded;
		// 先退膛再结算，避免爆炸/额外伤害再次触发本回调时重复释放
		clearLoaded(data);
		if (dmg > 0.01f && target instanceof LivingEntity le && le.isAlive()) {
			le.hurt(player.damageSources().magic(), dmg);
		}
		if (blast) {
			SELF_BLAST = true;
			try {
				// NONE = 不破坏方块；只保留 TNT 的实体伤害与击退
				target.level().explode(player, target.getX(), target.getY(), target.getZ(),
						TNT_POWER, Level.ExplosionInteraction.NONE);
			} finally {
				SELF_BLAST = false;
			}
		}
		player.displayClientMessage(Component.literal(String.format(
				"§6贮能释放 %.1f 点%s", dmg, blast ? "，炸开了（方块无损）。" : "。")), true);
	}

	/** 每服务器刻：兑现「剩余半伤致死」、清理过期装填 */
	public static boolean tick(ServerPlayer player, ReverbPlayerData data) {
		if (data.zhuNengKillPending && player.isAlive()) {
			clear(data);
			SanityManager.forceKill = true;
			try {
				player.kill();
			} finally {
				SanityManager.forceKill = false;
			}
			return true;
		}
		if ((data.zhuNengLoaded > 0 || data.zhuNengBlastLoaded) && data.zhuNengLoadedUntil > 0
				&& player.server.getTickCount() > data.zhuNengLoadedUntil) {
			clearLoaded(data);
		}
		return false;
	}
}
