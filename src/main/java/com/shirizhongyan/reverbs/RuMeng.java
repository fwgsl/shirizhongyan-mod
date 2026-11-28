package com.shirizhongyan.reverbs;

import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 入梦：从「每秒给一片人减速」改成<b>定点让人睡过去</b>。
 *
 * <p>每秒补位一次：只要同时睡着的不满 {@link #MAX_SLEEPING} 只，就按距离由近到远
 * 把半径 20 格内还醒着的生物一个个哄睡，直到睡满。睡着的是真的停摆——
 * 原版 AI 直接关掉（{@code setNoAi(true)}），再叠上失明、虚弱、挖掘疲劳与重度迟缓，
 * 不是「走得慢」而是「不动了」。</p>
 *
 * <p><b>一打就醒。</b>醒来会重新接管 AI，并且把仇恨直接挂到打它的人身上——
 * 所以这一手的用法是「先摘掉几只，再收拾剩下的」，而不是开着它正面砍人：
 * 你要么在它睡着时绕过去，要么就得承受它醒来的那一下。</p>
 *
 * <p>退出路径必须全收：睡满 20 秒自动醒、施法者关掉回响 / 死亡 / 下线时全醒、
 * 目标自己死了也会被清掉。少收一条就会在存档里留下一只永远不动的怪。</p>
 */
public final class RuMeng {
	/** 同时最多睡几只（原版单体，这里给到 5 只，数量上有明显提升） */
	private static final int MAX_SLEEPING = 5;
	/** 沉睡时长（tick） */
	private static final int DURATION = 400;
	/** 施法半径（玩家版） */
	private static final double RADIUS = 20.0;
	/**
	 * 施法半径（生物版）。
	 *
	 * <p>生物版原本是「6 格内全部漂浮」，机制换了但面儿不扩——怪物贴身就是 6 格，
	 * 一只带响的怪不该在 20 格外把人半个战场全按静音。</p>
	 */
	private static final double MOB_RADIUS = 6.0;
	/** 每哄睡一只的额外理智（只有玩家施法才扣） */
	private static final int COST_PER_TARGET = 5;
	/**
	 * 被打醒之后的<b>免疫期</b>（tick）。
	 *
	 * <p>没有这个，被打醒的怪下一秒就被补位的那一轮重新哄睡——玩家看到的是
	 * 「打了一下，又瞬间不动」，像是这一下白打。5 秒足够它扑到你脸上。</p>
	 */
	private static final int WAKE_IMMUNITY = 100;

	/** 被打醒过的生物：UUID → 免疫期结束的 tick */
	private static final Map<UUID, Integer> WOKEN_AT = new HashMap<>();

	/** 睡着的那一只 */
	private record Sleeper(ServerLevel level, UUID owner, int until, boolean prevNoAi) {
	}

	/**
	 * 睡着时打在这只生物身上的标记。
	 *
	 * <p>为什么需要它：{@code setNoAi(true)} 是实体状态，会跟着区块一起进出存档。
	 * 如果这只怪睡着的时候区块被卸载，醒来计时到了我们也够不着它，
	 * 那么它下次被加载时会带着「AI 关着」的状态回到世上——一只永远不动的怪。
	 * 有这个 tag，重载时就能立刻认出它并把 AI 还回去。</p>
	 */
	public static final String SLEEP_TAG = "srz_asleep";

	private static final Map<UUID, Sleeper> SLEEPING = new HashMap<>();

	private RuMeng() {
	}

	// ==================== 驱动 ====================

	/** 玩家版：每秒补位一次 */
	public static void tick(ServerPlayer player, ServerLevel level) {
		tickCaster(player, level, RADIUS, MAX_SLEEPING, true);
	}

	/**
	 * 生物版：与玩家版<b>同一套行为</b>——每秒补位、最多 5 只、停摆 20 秒、
	 * 一打就醒且醒来仇恨挂动手者。
	 *
	 * <p>两版唯一的区别是范围（6 格）与「不扣理智」（生物没有理智槽）。
	 * 以前生物版给的是 {@code LEVITATION}，同一名字在两个身体上完全不是一回事：
	 * 玩家被哄睡是「不动了」，生物被漂起来反而还在打人。现在统一成停摆。</p>
	 */
	public static void tickMob(LivingEntity caster, ServerLevel level) {
		tickCaster(caster, level, MOB_RADIUS, MAX_SLEEPING, false);
	}

	private static void tickCaster(LivingEntity caster, ServerLevel level, double radius, int max, boolean charge) {
		int now = (int) level.getGameTime();
		// 过期的免疫记录顺手清掉，别让这张表跟着存档一直涨
		WOKEN_AT.entrySet().removeIf(e -> now > e.getValue());
		expire(now, caster.getUUID());

		int sleeping = countOwned(caster.getUUID());
		if (sleeping >= max) {
			return;
		}
		double r2 = radius * radius;
		List<Mob> candidates = new ArrayList<>(level.getEntitiesOfClass(Mob.class,
				net.minecraft.world.phys.AABB.ofSize(caster.position(), radius * 2, 20, radius * 2),
				m -> m.isAlive() && m != caster && !SLEEPING.containsKey(m.getUUID())
						// 刚被打醒的这几秒不再哄睡，否则「一打就醒」等于没醒
						&& !WOKEN_AT.containsKey(m.getUUID())
						// 站在地上的才睡：半空中被吼停会直接悬在那儿
						&& (m.onGround() || m.isInWater())
						&& m.distanceToSqr(caster) <= r2));
		candidates.sort(Comparator.comparingDouble(m -> m.distanceToSqr(caster)));

		for (Mob m : candidates) {
			if (sleeping >= max) {
				break;
			}
			// 玩家在睡着的生物会「占位」——同一只怪不会被两个施法者同时哄睡
			if (SLEEPING.containsKey(m.getUUID())) {
				continue;
			}
			putToSleep(m, level, caster.getUUID(), now + DURATION);
			sleeping++;
			if (charge && caster instanceof ServerPlayer sp) {
				SanityManager.spendExtra(sp, COST_PER_TARGET);
			}
		}
	}

	private static void putToSleep(Mob mob, ServerLevel level, UUID owner, int until) {
		boolean prev = mob.isNoAi();
		mob.setNoAi(true);
		// 把残余速度抹掉：被击退到半空时吼停，会像被钉在空中一样悬着
		mob.setDeltaMovement(0, 0, 0);
		mob.getNavigation().stop();
		mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, DURATION, 6, false, false));
		mob.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, DURATION, 4, false, false));
		mob.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, DURATION, 4, false, false));
		mob.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, DURATION, 0, false, false));
		mob.addTag(SLEEP_TAG);
		level.sendParticles(ParticleTypes.CLOUD,
				mob.getX(), mob.getY() + mob.getBbHeight() * 0.7, mob.getZ(),
				8, 0.3, 0.15, 0.3, 0.01);
		SLEEPING.put(mob.getUUID(), new Sleeper(level, owner, until, prev));
	}

	// ==================== 醒来 ====================

	/**
	 * 被打了：立刻醒，并把仇恨挂到动手的人身上。
	 *
	 * <p>由 {@code SanityManager} 的伤害入口调用——任何伤害都会唤醒，
	 * 包括别的生物打的（此时没有玩家可挂仇恨，只是醒）。</p>
	 */
	public static void wake(LivingEntity entity, LivingEntity by) {
		Sleeper s = SLEEPING.get(entity.getUUID());
		if (s == null) {
			return;
		}
		restore(entity, s);
		// 醒了就别马上又睡回去：接下来 5 秒内它不会被重新哄睡
		WOKEN_AT.put(entity.getUUID(), (int) entity.level().getGameTime() + WAKE_IMMUNITY);
		if (by != null && entity instanceof Mob mob) {
			mob.setTarget(by);
			mob.setLastHurtByMob(by);
			mob.setLastHurtByPlayer(by instanceof ServerPlayer sp ? sp : null);
		}
	}

	/**
	 * 施法者关回响 / 死亡 / 下线：他睡着的全部醒来。
	 *
	 * <p><b>不能边遍历边调 {@link #restore}</b>——restore 自己会从 {@link #SLEEPING}
	 * 里删条目，删完再 {@code it.remove()} 就是 ConcurrentModificationException。
	 * 这里先拍快照，逐个恢复；实体已经不在这个世界的，只清记录。</p>
	 */
	public static void wakeAll(UUID owner) {
		List<Map.Entry<UUID, Sleeper>> snapshot = new ArrayList<>(SLEEPING.entrySet());
		for (Map.Entry<UUID, Sleeper> e : snapshot) {
			if (!e.getValue().owner().equals(owner)) {
				continue;
			}
			Entity ent = e.getValue().level().getEntity(e.getKey());
			if (ent instanceof LivingEntity le) {
				restore(le, e.getValue());
			} else {
				SLEEPING.remove(e.getKey());
			}
		}
	}

	/**
	 * 到点 / 目标死亡：收掉这一条。
	 *
	 * <p>同一个坑：{@link #restore} 会自己删条目，所以这里也必须走快照，
	 * 不能一边 {@code it.remove()} 一边让 restore 动 Map。</p>
	 */
	private static void expire(int now, UUID owner) {
		List<Map.Entry<UUID, Sleeper>> snapshot = new ArrayList<>(SLEEPING.entrySet());
		for (Map.Entry<UUID, Sleeper> e : snapshot) {
			Sleeper s = e.getValue();
			if (!s.owner().equals(owner)) {
				continue;
			}
			Entity ent = s.level().getEntity(e.getKey());
			boolean gone = now > s.until() || ent == null || !ent.isAlive();
			if (!gone) {
				continue;
			}
			if (ent instanceof LivingEntity le) {
				restore(le, s);
			} else {
				SLEEPING.remove(e.getKey());
			}
		}
	}

	/**
	 * 区块重载时的兜底：带着沉睡标记回来的生物，先把 AI 还给它。
	 *
	 * <p>睡眠计时已经无从查起（内存态随卸载丢了），所以这里一律唤醒——
	 * 一只提前醒来的怪，比一只永远不动的怪好得多。</p>
	 */
	public static void wakeOnLoad(Mob mob) {
		if (!mob.getTags().contains(SLEEP_TAG)) {
			return;
		}
		mob.removeTag(SLEEP_TAG);
		mob.setNoAi(false);
		mob.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
		mob.removeEffect(MobEffects.WEAKNESS);
		mob.removeEffect(MobEffects.DIG_SLOWDOWN);
		mob.removeEffect(MobEffects.BLINDNESS);
		SLEEPING.remove(mob.getUUID());
	}

	private static void restore(LivingEntity entity, Sleeper s) {
		entity.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
		entity.removeEffect(MobEffects.WEAKNESS);
		entity.removeEffect(MobEffects.DIG_SLOWDOWN);
		entity.removeEffect(MobEffects.BLINDNESS);
		if (entity instanceof Mob mob) {
			mob.setNoAi(s.prevNoAi());
			mob.removeTag(SLEEP_TAG);
		}
		SLEEPING.remove(entity.getUUID());
	}

	private static int countOwned(UUID owner) {
		int n = 0;
		for (Sleeper s : SLEEPING.values()) {
			if (s.owner().equals(owner)) {
				n++;
			}
		}
		return n;
	}
}
