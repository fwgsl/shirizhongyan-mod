package com.shirizhongyan.sanity;

import com.shirizhongyan.mixin.MobGoalAccessor;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;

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
 */
public final class GraftHostility {
	/** 已装过 goal 的生物实例（弱引用：实体卸载后自然回收） */
	private static final Map<Mob, Boolean> INSTALLED = new WeakHashMap<>();

	private GraftHostility() {
	}

	/**
	 * 扫一片区域，给里面的生物补齐嫁接相关的目标选择。
	 *
	 * <p>由 {@code SanityManager} 每 5 秒按玩家位置调一次。这一带既没有带嫁接、
	 * 也没有带响的生物时立即返回，平时几乎零开销。</p>
	 */
	public static void sweep(ServerLevel level, AABB area) {
		boolean anyInteresting = false;
		for (Mob m : level.getEntitiesOfClass(Mob.class, area,
				m -> m.isAlive() && (MobReverbManager.carriesGraft(m) || MobReverbManager.hasReverb(m)))) {
			anyInteresting = true;
			break;
		}
		if (!anyInteresting) {
			return;
		}
		for (Mob mob : level.getEntitiesOfClass(Mob.class, area, Mob::isAlive)) {
			install(mob);
		}
	}

	private static void install(Mob mob) {
		if (INSTALLED.containsKey(mob)) {
			return;
		}
		// 没有攻击力的生物（牛、羊、鸡……）就是纯粹的猎物：不给它装猎手 goal，
		// 也不去装 MeleeAttackGoal——0 点伤害的顶撞只会让场面更怪。
		if (mob.getAttribute(Attributes.ATTACK_DAMAGE) == null) {
			return;
		}
		((MobGoalAccessor) mob).shirizhongyan$targetSelector()
				.addGoal(1, new GraftTargetGoal(mob));
		INSTALLED.put(mob, Boolean.TRUE);
	}
}
