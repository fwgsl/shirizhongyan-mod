package com.shirizhongyan.sanity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 生物版「爆燃」的引信。
 *
 * <p>玩家侧有三个引爆来源：轮盘「燃印」烙上、轮盘「引爆」手动炸、带烙印的目标死亡时自动炸。
 * 生物没有轮盘，旧代码只做了「命中就 {@code addTag("srz_baoran")}」这一步——标签贴上去之后
 * <b>再没有任何人负责点它</b>，于是表现为：带爆燃的怪给别的生物打了烙印，
 * 烙印一直挂在头顶，既不会炸、也不消失；而带爆燃的怪自己死了，尸体上也不会炸开。</p>
 *
 * <p>这里把两条缺失的引爆路径补齐，规则与玩家侧对齐：</p>
 * <ul>
 *   <li><b>回响结束</b>：爆燃的效果窗口一结束，它烙下的所有目标一起炸开
 *       （玩家是「引信烧尽/手动引爆」，生物用「回响结束」代替）；</li>
 *   <li><b>持有者死亡</b>：尸体原地炸一次（玩家侧的「回响期间死亡也会炸开」），
 *       同时把它烙下的目标一并引爆——否则主人死了就再没人点这些引信。</li>
 * </ul>
 *
 * <p>爆炸一律 {@link Level.ExplosionInteraction#NONE}：不破坏方块，与玩家侧一致。
 * 威力随目标最大生命上涨（2.5 起步，每 20 点生命 +1，封顶 7.0），
 * 目标自身必死（除非身上压着「不息」层数，交给原版免死链路处理）。</p>
 */
public final class MobBaoRan {
	/** 烙印归属：被烙的目标 UUID → 引信记录 */
	private static final Map<UUID, Fuse> FUSES = new HashMap<>();
	/** 正在引爆：防止连锁爆炸把引爆流程重入成死循环 */
	private static boolean DETONATING = false;

	private MobBaoRan() {
	}

	/** 一条引信：谁烙的、在哪个世界、什么时候能点 */
	private record Fuse(ServerLevel level, UUID owner) {
	}

	/**
	 * 生物版「燃印」：命中即烙。
	 *
	 * <p>重复命中只刷新归属（引信不需要重新计时——它的引爆时机是「回响结束」与「持有者死亡」，
	 * 不是固定倒计时）。</p>
	 */
	public static void brand(LivingEntity target, LivingEntity owner) {
		if (target == null || owner == null || target == owner) {
			return;
		}
		// 正在引爆：这次伤害是本模组自己制造的，别再给目标重新烙一遍
		// （否则目标死亡时 AFTER_DEATH 的「带烙印死亡」分支会再炸一次，一印两响）
		if (DETONATING || !target.isAlive()) {
			return;
		}
		if (target.level().isClientSide || !(target.level() instanceof ServerLevel level)) {
			return;
		}
		SanityManager.applyBaoRanBrand(target);
		FUSES.put(target.getUUID(), new Fuse(level, owner.getUUID()));
	}

	/** 爆燃窗口结束（{@link MobReverbManager#onWindowEnd} 调用）：把这个人烙下的目标全部炸掉 */
	public static void detonateOwnedBy(LivingEntity owner) {
		if (owner == null || DETONATING) {
			return;
		}
		UUID oid = owner.getUUID();
		for (UUID id : new ArrayList<>(FUSES.keySet())) {
			Fuse f = FUSES.get(id);
			if (f == null || !f.owner().equals(oid)) {
				continue;
			}
			FUSES.remove(id);
			LivingEntity target = resolve(f, id);
			if (target != null) {
				detonate(target, f);
			}
		}
	}

	/** 持有者死亡：尸体原地炸一次，并把它烙下的引信一并点着 */
	public static void explodeSelf(LivingEntity dead) {
		if (dead == null || dead.level().isClientSide) {
			return;
		}
		// 它自己身上就带着爆燃烙印时，AFTER_DEATH 的「带烙印死亡」分支已经炸过一次了
		if (dead.getTags().contains("srz_baoran")) {
			return;
		}
		float power = Math.min(7.0f, 2.5f + dead.getMaxHealth() * 0.05f);
		dead.level().explode(dead, dead.getX(), dead.getY(), dead.getZ(), power,
				Level.ExplosionInteraction.NONE);
		detonateOwnedBy(dead);
	}

	/** 每秒扫一次：目标已经死了/标签被摘了/实体卸载了，就把引信清掉 */
	public static void tick() {
		if (FUSES.isEmpty()) {
			return;
		}
		for (UUID id : new ArrayList<>(FUSES.keySet())) {
			Fuse f = FUSES.get(id);
			if (f == null) {
				continue;
			}
			LivingEntity target = resolve(f, id);
			if (target == null) {
				FUSES.remove(id);
			}
		}
	}

	/** 服务端停止时清表，别把 ServerLevel 引用留在静态字段里 */
	public static void clearAll() {
		FUSES.clear();
		DETONATING = false;
	}

	/** 这条目标身上还挂着引信吗（调试/显示用） */
	public static boolean hasFuse(LivingEntity target) {
		return FUSES.containsKey(target.getUUID());
	}

	private static LivingEntity resolve(Fuse f, UUID id) {
		Entity e = f.level().getEntity(id);
		if (e instanceof LivingEntity le && le.isAlive() && le.getTags().contains("srz_baoran")) {
			return le;
		}
		return null;
	}

	/**
	 * 引爆一个目标：先摘标签再结算，避免 AFTER_DEATH 里的「带烙印死亡」分支再炸一次。
	 *
	 * <p>{@link #DETONATING} 必须在 {@code explode} 之前就立起来——爆炸本身也会走一遍
	 * {@code hurt}，那一下的伤害源带着持印者的名字，会被「命中即烙」重新烙上去。</p>
	 */
	private static void detonate(LivingEntity target, Fuse f) {
		if (!(target.level() instanceof ServerLevel level)) {
			return;
		}
		Entity owner = f.level().getEntity(f.owner());
		float power = Math.min(7.0f, 2.5f + target.getMaxHealth() * 0.05f);
		double x = target.getX(), y = target.getY(), z = target.getZ();
		DETONATING = true;
		try {
			SanityManager.removeBaoRanBrand(target);
			level.explode(target, x, y, z, power, Level.ExplosionInteraction.NONE);
			target.hurt(target.damageSources().explosion(target, owner), Float.MAX_VALUE);
			target.igniteForSeconds(10.0f);
		} finally {
			DETONATING = false;
			// 收尾再摘一次：万一中途被别的路径（连锁爆炸）重新烙上，尸体上不该留着引信
			SanityManager.removeBaoRanBrand(target);
		}
	}
}
