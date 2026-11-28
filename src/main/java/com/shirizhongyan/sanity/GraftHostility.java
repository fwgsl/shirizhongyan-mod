package com.shirizhongyan.sanity;

import com.shirizhongyan.mixin.MobGoalAccessor;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 把「嫁接」接进原版的目标选择，而不是每 5 秒硬塞一个 {@code setTarget}。
 *
 * <p>旧实现（{@code SanityManager} 里那段「每 100 tick 让附近 Mob 把带响生物设为目标」）
 * 有四个结构性缺陷，正好对应实际看到的几种怪相：</p>
 * <ol>
 *   <li>只在 {@code m.getTarget() == null} 时写。正在追玩家的怪永远不会改口；</li>
 *   <li>猎物池要求「至少另一只」带响生物（{@code rm == m} 跳过自己）。玩家只给<b>一只</b>
 *       生物嫁接时，附近生物找不到任何猎物 —— 于是「加了回响反而不被索敌」；</li>
 *   <li>不判 {@code canAttack} / 种类 / 队伍。牛、羊、村民都会拿到一个自己打不了的目标；</li>
 *   <li>写进去的目标下一次 {@code GoalSelector} 判定就会因原版 goal 的 {@code stop()} 被清掉，
 *       5 秒后写一次、1 tick 后掉一次，表现成「锁了又松」。</li>
 * </ol>
 *
 * <p>现在只做一件事：给附近<b>有攻击力</b>的生物装一条 {@link GraftTargetGoal}，
 * 之后索敌、寻路、视线、追击距离全部由原版 AI 自己跑。至于「该打谁」——
 * 它自己是猎手还是猎物，由 goal 每次开火前现查，所以中途被喂了眼的怪会自己翻面。</p>
 *
 * <p><b>2.9.95 起改成事件驱动</b>：谁身上多了一种回响、谁刚学会嫁接，
 * {@link #wake} 会当场把周围 48 格内会咬人的生物叫醒（装 goal + 清冷却），
 * 不必再等玩家身边那轮 5 秒巡检。巡检仍然保留，但只做兜底——它不再要求
 * 「这一带已经存在带响生物」才动手，否则新喂的那只永远等不到附近生物装 goal。</p>
 */
public final class GraftHostility {
	/**
	 * 已装过 goal 的生物 → 那条 goal。
	 *
	 * <p>值是 {@link WeakReference} 而不是 goal 本身：goal 反过来强引用它的 mob，
	 * WeakHashMap 的 value 又强引用 key，那样 key 永远不会被回收，等于把每一只路过的怪
	 * 都钉在内存里。存弱引用后，实体被丢掉时整条记录就能一起消失。</p>
	 */
	private static final Map<Mob, WeakReference<GraftTargetGoal>> INSTALLED = new WeakHashMap<>();

	private GraftHostility() {
	}

	/**
	 * 扫一片区域，给里面的生物补齐嫁接相关的目标选择。
	 *
	 * <p>由 {@code SanityManager} 定期按玩家位置调一次，纯兜底：已装过的直接跳过，
	 * 所以真正干活只有第一次（或刚加载的区块）。</p>
	 */
	public static void sweep(ServerLevel level, AABB area) {
		for (Mob mob : level.getEntitiesOfClass(Mob.class, area, Mob::isAlive)) {
			install(mob);
		}
	}

	/**
	 * 某只生物「刚有了值得被咬的东西」（回响 / 嫁接能力）：把周围会咬人的生物叫醒。
	 *
	 * <p>只做两件事——没装 goal 的装上，装过的把搜索冷却清零，让它们下一 tick 就能挑。
	 * 具体的扑咬仍由原版目标选择执行，这里不写 {@code setTarget}；
	 * 正在追玩家的怪不会被打断（抢目标会被原版 goal 的 {@code stop()} 抹掉）。</p>
	 */
	public static void wake(LivingEntity center, double radius) {
		if (!(center.level() instanceof ServerLevel level) || !center.isAlive()) {
			return;
		}
		AABB area = center.getBoundingBox().inflate(radius);
		List<Mob> near = new ArrayList<>(level.getEntitiesOfClass(Mob.class, area, Mob::isAlive));
		for (Mob mob : near) {
			GraftTargetGoal goal = install(mob);
			if (goal != null) {
				goal.poke();
			}
		}
	}

	/** @return 这只生物身上的嫁接目标选择（没有攻击力的返回 null） */
	private static GraftTargetGoal install(Mob mob) {
		WeakReference<GraftTargetGoal> ref = INSTALLED.get(mob);
		GraftTargetGoal installed = ref == null ? null : ref.get();
		if (installed != null) {
			return installed;
		}
		// 没有攻击力的生物（牛、羊、鸡……）就是纯粹的猎物：不给它装猎手 goal，
		// 也不去装 MeleeAttackGoal——0 点伤害的顶撞只会让场面更怪。
		if (mob.getAttribute(Attributes.ATTACK_DAMAGE) == null) {
			return null;
		}
		GraftTargetGoal goal = new GraftTargetGoal(mob);
		((MobGoalAccessor) mob).shirizhongyan$targetSelector().addGoal(1, goal);
		INSTALLED.put(mob, new WeakReference<>(goal));
		return goal;
	}
}
