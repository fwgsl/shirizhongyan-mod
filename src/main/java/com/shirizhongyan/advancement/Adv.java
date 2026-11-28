package com.shirizhongyan.advancement;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.shirizhongyan.reverbs.Reverbs;
import com.shirizhongyan.sanity.ReverbPlayerData;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;

/**
 * 自定义成就发放器。成就本体是 data/shirizhongyan/advancement/*.json 里的数据包文件，
 * 这里只负责在合适的时机把 criteria 点亮。
 * <p>
 * 所有成就的 criteria 都只有一个键 "impossible"，所以 award 时固定传该键名。
 */
public final class Adv {
	private static final String NS = "shirizhongyan";
	private static final String CRITERION = "impossible";

	/** 「军团」阈值：累计给 5 只不同生物注入回响（不要求同时/限时） */
	private static final int ARMY_TARGET = 5;
	/** 「理智尚存」阈值：必须严格高于 100（0~100 属「疯狂·绝境」区间，100 本身仍在区间内） */
	private static final int RECOVER_THRESHOLD = 100;
	/** 「继承」判定半径：死者周围 32 格内的玩家都能「看到」 */
	private static final double WITNESS_RADIUS = 32.0;

	/** 曾跌破负数的玩家 */
	private static final Set<UUID> WAS_NEGATIVE = new HashSet<>();
	/** 离析过方块的玩家 */
	private static final Set<UUID> LIXI_BLOCK = new HashSet<>();
	/** 离析过生物的玩家 */
	private static final Set<UUID> LIXI_MOB = new HashSet<>();
	/** 注入记录：玩家 → 曾经注入过回响的生物实体ID 集合（累计，去重，同一只反复注入不重复计数） */
	private static final Map<UUID, Set<Integer>> INJECTS = new HashMap<>();
	/** 不息层数归属：生物实体ID → 施加者 */
	private static final Map<Integer, UUID> BUXI_OWNER = new HashMap<>();
	/** 本次在线期间已点亮过的成就：理智分档等成就每 tick 都会尝试，缓存一层省掉重复查表 */
	private static final Map<UUID, Set<String>> GRANTED = new HashMap<>();

	private Adv() {
	}

	// ==================== 基础发放 ====================

	/** 点亮一个成就；已点亮或成就不存在时静默返回。 */
	public static boolean grant(ServerPlayer player, String id) {
		if (player == null) {
			return false;
		}
		Set<String> done = GRANTED.computeIfAbsent(player.getUUID(), k -> new HashSet<>());
		if (done.contains(id)) {
			return false;
		}
		try {
			AdvancementHolder holder = player.server.getAdvancements()
					.get(ResourceLocation.fromNamespaceAndPath(NS, id));
			if (holder == null) {
				return false;
			}
			boolean awarded = player.getAdvancements().award(holder, CRITERION);
			// 已完成（可能是上个存档点亮的）也记进缓存，避免每 tick 重复走 award
			if (awarded || player.getAdvancements().getOrStartProgress(holder).isDone()) {
				done.add(id);
			}
			return awarded;
		} catch (Throwable ignored) {
			// 成就发放绝不影响游戏逻辑
			return false;
		}
	}

	// ==================== 一次性事件 ====================

	/** 进世界：根节点 + 「欢迎来到新世界……」 */
	public static void onJoin(ServerPlayer player) {
		grant(player, "root");
		grant(player, "welcome");
	}

	/** 解锁/嫁接获得一个回响 */
	public static void onUnlock(ServerPlayer player, ReverbPlayerData data, String reverbId) {
		grant(player, "first_reverb");
		if (reverbId != null) {
			switch (reverbId) {
				case "zhao_zai" -> grant(player, "zhaozai");
				case "qiao_wu" -> grant(player, "qiaowu");
				case "tian_xing_jian" -> grant(player, "tianxingjian");
				case "po_wan_fa" -> grant(player, "powanfa");
				default -> {
				}
			}
		}
		checkMilestones(player, data);
	}

	/** 吃下激发之眼 */
	public static void onInspire(ServerPlayer player) {
		grant(player, "fun_apple");
	}

	/** 技能轮盘「引爆」释放，count 为本次引爆的目标数 */
	public static void onDetonate(ServerPlayer player, int count) {
		if (count >= 3) {
			grant(player, "explode_3");
		}
	}

	/** 生生不息复活玩家自己 */
	public static void onShengRevive(ServerPlayer player) {
		grant(player, "rebirth");
	}

	/** 离析崩解方块 / 抹除生物，两者都做到才点亮「一个白衣医者的思量……」 */
	public static void onLiXiBlock(ServerPlayer player) {
		LIXI_BLOCK.add(player.getUUID());
		if (LIXI_MOB.contains(player.getUUID())) {
			grant(player, "medical");
		}
	}

	public static void onLiXiMob(ServerPlayer player) {
		LIXI_MOB.add(player.getUUID());
		if (LIXI_BLOCK.contains(player.getUUID())) {
			grant(player, "medical");
		}
	}

	/** 给生物注入回响：首次点亮「回响主人」，累计 5 只不同生物点亮「军团」 */
	public static void onInject(ServerPlayer player, LivingEntity mob) {
		grant(player, "mob_reverb");
		if (mob == null) {
			return;
		}
		// 累计制：不设时间窗口，同一只生物反复注入只算一只
		Set<Integer> injected = INJECTS.computeIfAbsent(player.getUUID(), k -> new HashSet<>());
		injected.add(mob.getId());
		if (injected.size() >= ARMY_TARGET) {
			grant(player, "army");
		}
	}

	/**
	 * 生物杀死带回响的生物并继承 → 「继承」。
	 * <p>文案是「看到一只生物杀死带回响的生物并继承回响」，所以判定依据是**目击**：
	 * 死者 32 格内的存活玩家全部点亮；此外若凶手是玩家驯服的生物，其主人无论远近也点亮。
	 */
	public static void onInherit(LivingEntity dead, LivingEntity killer) {
		if (dead == null || !(dead.level() instanceof ServerLevel level)) {
			return;
		}
		Set<UUID> granted = new HashSet<>();
		for (ServerPlayer witness : level.getEntitiesOfClass(ServerPlayer.class,
				dead.getBoundingBox().inflate(WITNESS_RADIUS), ServerPlayer::isAlive)) {
			if (grant(witness, "inherit")) {
				granted.add(witness.getUUID());
			}
		}
		if (killer instanceof TamableAnimal tameable
				&& tameable.getOwner() instanceof ServerPlayer owner
				&& !granted.contains(owner.getUUID())) {
			grant(owner, "inherit");
		}
	}

	/** 生生不息自动复活驯服宠物（主人身上有 sheng_sheng 回响）→ 主人点亮「抽搐之谜」 */
	public static void onPetRevive(ServerPlayer owner) {
		grant(owner, "twitch");
	}

	// ==================== v2.9.41 引导链 ====================

	/** 第一次用 L 攫取眼球 → 「第一只眼睛」 */
	public static void onSacrifice(ServerPlayer player) {
		grant(player, "first_sacrifice");
	}

	/** 第一次开启回响 → 「它在耳边说话」 */
	public static void onReverbEnable(ServerPlayer player) {
		grant(player, "first_activate");
	}

	/** 第一次主动关闭回响 → 「关上那扇门」 */
	public static void onReverbDisable(ServerPlayer player) {
		grant(player, "first_off");
	}

	/** 第一次从技能轮盘释放技能 → 「手势」 */
	public static void onSkill(ServerPlayer player) {
		grant(player, "first_skill");
	}

	/** 第一次嫁接 → 「嫁接」 */
	public static void onGraft(ServerPlayer player) {
		grant(player, "graft_first");
	}

	/** 吃激发之眼：满 10 次点亮「上限」 */
	public static void onInspireUse(ServerPlayer player, int uses) {
		if (uses >= 10) {
			grant(player, "inspire_10");
		}
	}

	/** 第一次化形 → 「我不做人了」 */
	public static void onMorph(ServerPlayer player) {
		grant(player, "morph_first");
	}

	/** 第一次双生花 → 「同生」 */
	public static void onShuangCopy(ServerPlayer player) {
		grant(player, "shuang_first");
	}

	/** 第一次跃迁传送 → 「一步之遥」 */
	public static void onTeleport(ServerPlayer player) {
		grant(player, "teleport_first");
	}

	/** 第一次挪移标记 → 「提线」 */
	public static void onNuoYi(ServerPlayer player) {
		grant(player, "nuoyi_first");
	}

	/** 第一次开启滞空 → 「脱离重力」 */
	public static void onZhiKong(ServerPlayer player) {
		grant(player, "zhikong_first");
	}

	/** 第一次吸收爆炸到贮能 → 「存款」 */
	public static void onZhuNengBlast(ServerPlayer player) {
		grant(player, "zhuneng_first");
	}

	/** 巧物工作台做出纸剑 → 「纸剑」 */
	public static void onPaperSword(ServerPlayer player) {
		grant(player, "paper_sword");
	}

	/** 致富掉出下界合金锭 → 「富可敌国」 */
	public static void onZhiFuNetherite(ServerPlayer player) {
		grant(player, "zhifu_netherite");
	}

	/** 忘忧债务满 → 「负债」 */
	public static void onWangYouDebt(ServerPlayer player) {
		grant(player, "wangyou_debt");
	}

	/** 第一次开启原物 → 「空手」 */
	public static void onYuanWu(ServerPlayer player) {
		grant(player, "yuanwu_first");
	}

	/** 理智跌到 -50 被强制夺命 → 「崩塌」（隐藏成就） */
	public static void onCollapse(ServerPlayer player) {
		grant(player, "sanity_collapse");
	}

	// ==================== 不息（抽搐之谜） ====================

	/** 记录「不息」层数的施加者 */
	public static void bindBuxi(int entityId, ServerPlayer applier) {
		if (applier != null) {
			BUXI_OWNER.put(entityId, applier.getUUID());
		}
	}

	/** 带不息层数的生物死亡又站起来了 → 施加者点亮「抽搐之谜」 */
	public static void onBuxiRevive(net.minecraft.server.MinecraftServer server, int entityId) {
		UUID ownerId = BUXI_OWNER.get(entityId);
		if (ownerId == null) {
			return;
		}
		ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
		if (owner != null) {
			grant(owner, "twitch");
			BUXI_OWNER.remove(entityId);
		}
	}

	// ==================== 每秒轮询 ====================

	/** 每 tick 调用（内部按秒节流），处理纯状态类成就。 */
	public static void tick(ServerPlayer player, ReverbPlayerData data, long now) {
		UUID id = player.getUUID();
		// 理智分档引导：400 → 100 → 负数，逐级点亮
		if (data.sanity <= 400) {
			grant(player, "sanity_400");
		}
		if (data.sanity <= 100) {
			grant(player, "sanity_100");
		}
		if (data.sanity < 0) {
			WAS_NEGATIVE.add(id);
			grant(player, "sanity_negative");
		} else if (WAS_NEGATIVE.contains(id) && data.sanity > RECOVER_THRESHOLD) {
			WAS_NEGATIVE.remove(id);
			grant(player, "sanity_recover");
		}
		if (now % 20 == 0) {
			checkMilestones(player, data);
		}
		// 全知：遍历全部成就较重，5 秒查一次即可
		if (now % 100 == 0) {
			checkAllAchievements(player);
		}
	}

	/** 数量型成就：嫁接满 4 个、同时开启 5 个回响、集齐全部回响 */
	private static void checkMilestones(ServerPlayer player, ReverbPlayerData data) {
		if (data.graftPool.size() >= 4) {
			grant(player, "graft_4");
		}
		// 「疯癫边缘」：同时开启 5 个回响（轮盘上限就是 5，撑满即得，与癫人/嫁接无关）
		if (data.activeReverbs.size() >= 5) {
			grant(player, "crazy_edge");
		}
		checkAllReverbs(player, data);
	}

	/** 「全集」：轮盘里凑齐模组全部回响（癫人临时塞进 unlocked 的不算真掌握） */
	private static void checkAllReverbs(ServerPlayer player, ReverbPlayerData data) {
		int total = Reverbs.ALL.size();
		if (total <= 0 || data.unlocked.size() < total) {
			return;
		}
		for (String id : Reverbs.ALL.keySet()) {
			if (!data.unlocked.contains(id) || data.tempReverbs.contains(id)) {
				return;
			}
		}
		grant(player, "all_reverbs");
	}

	/** 「全知」：本模组除自己以外全部成就已点亮 */
	private static void checkAllAchievements(ServerPlayer player) {
		int total = 0;
		for (AdvancementHolder holder : player.server.getAdvancements().getAllAdvancements()) {
			ResourceLocation rid = holder.id();
			if (!NS.equals(rid.getNamespace()) || "all_achievements".equals(rid.getPath())) {
				continue;
			}
			total++;
			if (!player.getAdvancements().getOrStartProgress(holder).isDone()) {
				return;
			}
		}
		if (total > 0) {
			grant(player, "all_achievements");
		}
	}

	/** 玩家断线时清理临时状态（「军团」的累计计数保留，重连不清零） */
	public static void onDisconnect(ServerPlayer player) {
		UUID id = player.getUUID();
		WAS_NEGATIVE.remove(id);
		LIXI_BLOCK.remove(id);
		LIXI_MOB.remove(id);
		BUXI_OWNER.values().removeIf(id::equals);
		GRANTED.remove(id);
	}
}
