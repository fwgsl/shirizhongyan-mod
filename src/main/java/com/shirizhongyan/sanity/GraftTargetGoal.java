package com.shirizhongyan.sanity;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * 「嫁接」在生物之间制造仇恨的那一条目标选择。
 *
 * <p>两个方向，由它<b>当下</b>有没有嫁接能力决定（不是装 goal 时定死——
 * 一只怪可能中途才被喂了眼，那时它该从「被猎」翻成「猎手」）：</p>
 * <ul>
 *   <li><b>自己是猎手</b>（有嫁接能力）：主动去咬周围「身上带响」的生物——它要的是回响。</li>
 *   <li><b>自己是猎物</b>（没有嫁接能力）：把周围「带嫁接」的异类当成猎物——
 *       肉身对那种东西有本能的敌意。</li>
 * </ul>
 *
 * <p><b>为什么不再「见谁咬谁」</b>：2.9.88 那版猎手分支只判了「自己有没有能力」，
 * 于是带嫁接的怪把整片草原的牛羊村民都算进猎物，玩家看到的就是
 * 「有回响的生物莫名其妙攻击其他生物」。现在目标必须真的带响。</p>
 *
 * <p>为什么不用「每 5 秒扫一遍、直接 {@code setTarget}」那套：那条路绕开了原版的
 * 目标选择，写进去的目标下一 tick 就会被 {@code TargetGoal#stop()} 抹掉，
 * 表现为「怪看了一眼又走了」。走 goal 这条路，寻路、视线、冷却、追击距离全部交回原版。</p>
 *
 * <p>三条硬规则，避免把普通场景搅乱：</p>
 * <ol>
 *   <li><b>不抢已有的目标</b>：{@code getTarget() != null} 时直接放弃这一轮；</li>
 *   <li><b>同类不互咬（带例外）</b>：猎物一侧排除同类；但「自己带嫁接的怪物」会连同类一起咬，
 *       例外只给 {@link MobCategory#MONSTER}；</li>
 *   <li><b>不碰玩家与村民</b>：玩家走原版仇恨，村民/流浪商人永远不是猎物。</li>
 * </ol>
 */
public final class GraftTargetGoal extends TargetGoal {
	/** 搜索半径（格） */
	private static final double SEARCH = 16.0;
	/** 目标允许被追出的距离（格），超出就放弃，交给下一轮重新挑 */
	private static final double CHASE = 32.0;

	/** 两次搜索之间的最短间隔（tick），避免每 tick 扫一遍实体 */
	private int scanCooldown;

	public GraftTargetGoal(Mob mob) {
		// mustSee = false：隔着草与栅栏也能察觉到「活物」，与僵尸闻玩家的手感一致
		// mustReach = false：能不能走到由寻路自己决定，别在选目标阶段就否决
		super(mob, false, false);
		this.setUnseenMemoryTicks(200);
	}

	/**
	 * 附近刚有生物多了一种回响 / 刚学会嫁接：把冷却清零，让它下一 tick 就能挑。
	 *
	 * <p>刻意<b>不</b>去抢手里已有的目标：原版的 {@code NearestAttackableTargetGoal}
	 * 一旦发现 target 不是自己的，会在 {@code stop()} 里无条件把它清成 null，
	 * 于是两条 goal 每 tick 互相覆盖——表现成怪在原地一抽一抽、锁了又松。
	 * 正在追玩家的怪就让它继续追，腾出手的（没有目标的那些）立刻扑上去。</p>
	 */
	public void poke() {
		this.scanCooldown = 0;
	}

	/** 此刻是不是猎手：有嫁接能力就主动猎，没有就只当被猎的一方 */
	private boolean hunterNow() {
		return MobReverbManager.isGraftCapable(this.mob);
	}

	@Override
	public boolean canUse() {
		if (this.mob.level().isClientSide || !this.mob.isAlive()) {
			return false;
		}
		if (--this.scanCooldown > 0) {
			return false;
		}
		this.scanCooldown = 10 + this.mob.getRandom().nextInt(20);

		// 已经有活着的目标：不抢。原版正在追谁就让它继续追谁。
		LivingEntity current = this.mob.getTarget();
		if (current != null && current.isAlive()) {
			return false;
		}
		LivingEntity found = this.findPrey();
		if (found == null) {
			return false;
		}
		this.targetMob = found;
		return true;
	}

	@Override
	public void start() {
		super.start();
		this.mob.setTarget(this.targetMob);
	}

	@Override
	public boolean canContinueToUse() {
		LivingEntity t = this.mob.getTarget();
		if (t == null || t != this.targetMob || !t.isAlive()) {
			return false;
		}
		if (!this.mob.canAttack(t)) {
			return false;
		}
		// 没有视线时给一点记忆时间（unseenMemoryTicks），跑远了就放弃
		return this.mob.distanceToSqr(t) <= CHASE * CHASE;
	}

	/**
	 * 只清掉「我们自己设进去的那个目标」。
	 *
	 * <p>{@link TargetGoal#stop()} 会无条件 {@code mob.setTarget(null)}，
	 * 如果这时候目标已经被原版 goal 换成了玩家，那一刀会把玩家的仇恨一起抹掉。</p>
	 */
	@Override
	public void stop() {
		if (this.targetMob != null && this.mob.getTarget() == this.targetMob) {
			this.mob.setTarget(null);
		}
		this.targetMob = null;
	}

	private LivingEntity findPrey() {
		AABB box = this.mob.getBoundingBox().inflate(SEARCH, SEARCH * 0.5, SEARCH);
		List<LivingEntity> list = this.mob.level().getEntitiesOfClass(LivingEntity.class, box, this::isValidPrey);
		LivingEntity best = null;
		double bestDist = Double.MAX_VALUE;
		for (LivingEntity e : list) {
			double d = this.mob.distanceToSqr(e);
			if (d < bestDist) {
				bestDist = d;
				best = e;
			}
		}
		return best;
	}

	private boolean isValidPrey(LivingEntity e) {
		if (e == this.mob || !e.isAlive() || e.isSpectator()) {
			return false;
		}
		if (e instanceof Player) {
			return false;
		}
		if (e instanceof AbstractVillager) {
			return false;
		}
		if (DuoXinPo.isPuppetEntity(e)) {
			return false;
		}
		boolean hunter = hunterNow();
		// 同类不互咬——但「被回响点着」的怪物是例外：僵尸会扑向自己的同类。
		// 这条例外只给 MONSTER（僵尸/骷髅/蜘蛛…），铁傀儡、狼、牛羊之间仍不互斗。
		if (e.getType() == this.mob.getType()
				&& !(hunter && this.mob.getType().getCategory() == MobCategory.MONSTER)) {
			return false;
		}
		// 同队（计分板 team）也不打
		if (this.mob.isAlliedTo(e)) {
			return false;
		}
		if (!this.mob.canAttack(e)) {
			return false;
		}
		if (hunter) {
			// 猎手只要「身上带响」的：它抢的是回响，不是随手咬人
			return MobReverbManager.hasReverb(e);
		}
		// 普通生物只围攻「带嫁接」的
		return MobReverbManager.isGraftCapable(e);
	}
}
