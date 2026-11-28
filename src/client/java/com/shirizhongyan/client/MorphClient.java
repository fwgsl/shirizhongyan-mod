package com.shirizhongyan.client;

import com.shirizhongyan.ShirizhongyanMod;
import com.shirizhongyan.reverbs.MorphStates;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 客户端变形替身缓存（v2.9.31，v2.9.33 调整失败策略）。
 *
 * <p>服务端只下发「哪个 UUID 变成了什么生物」，客户端自己用 {@code EntityType#create}
 * 造一个<b>不加入世界</b>的实体当替身，每帧把玩家的位置、朝向、动画、装备复制过去，
 * 交给 {@code PlayerMorphRenderMixin} 用该生物自己的渲染器画出来。</p>
 *
 * <p>v2.9.33：构造失败不再永久拉黑，改为 30 秒冷却重试，并且一定会打一条日志——
 * 之前那段静默 catch 会把失败原因吞掉，导致「变形了但模型没变」完全查不出线索。</p>
 */
public final class MorphClient {
	/** UUID → 替身实体（不入世界，只用于渲染） */
	private static final Map<UUID, LivingEntity> CACHE = new HashMap<>();
	/** UUID → 允许重试的时间戳（构造失败后冷却，避免每帧刷日志） */
	private static final Map<UUID, Long> RETRY_AT = new HashMap<>();
	/** UUID → 下次允许重算碰撞箱的 tick（防每帧重算） */
	private static final Map<UUID, Integer> COOLDOWN = new HashMap<>();
	/** 客户端自增 tick（不能用 player.tickCount：重生 / 换维度会归零） */
	private static int TICK = 0;
	/** 失败冷却：3 秒（一次变形 60 秒，足够重试十几次） */
	private static final long FAIL_COOLDOWN = 3_000L;

	private MorphClient() {
	}

	/** 收到 S2C：更新类型，丢掉旧替身（下一帧按新类型重建） */
	public static void accept(UUID player, String typeId) {
		CACHE.remove(player);
		RETRY_AT.remove(player);
		if (typeId == null || typeId.isEmpty()) {
			MorphStates.clear(player);
			ShirizhongyanMod.LOGGER.info("[morph] 客户端收到：{} 复原", player);
			return;
		}
		ResourceLocation id = ResourceLocation.tryParse(typeId);
		if (id == null) {
			MorphStates.clear(player);
			ShirizhongyanMod.LOGGER.warn("[morph] 客户端收到非法类型：{}", typeId);
		} else {
			MorphStates.set(player, id);
			ShirizhongyanMod.LOGGER.info("[morph] 客户端收到：{} → {}", player, typeId);
		}
	}

	/** 取得（必要时构造）某玩家当前的替身；无变形或处于冷却期返回 null */
	public static LivingEntity get(AbstractClientPlayer player) {
		UUID uuid = player.getUUID();
		ResourceLocation id = MorphStates.get(uuid);
		if (id == null) {
			CACHE.remove(uuid);
			return null;
		}
		Long retryAt = RETRY_AT.get(uuid);
		if (retryAt != null && System.currentTimeMillis() < retryAt) {
			return null;
		}
		LivingEntity cached = CACHE.get(uuid);
		if (cached != null) {
			// 换维度 / 换世界后旧替身绑的是旧 Level，重建
			if (cached.level() == player.level()) {
				return cached;
			}
			CACHE.remove(uuid);
		}
		EntityType<?> type = MorphStates.typeOf(uuid);
		if (type == null) {
			ShirizhongyanMod.LOGGER.warn("[morph] 找不到实体类型：{}", id);
			RETRY_AT.put(uuid, System.currentTimeMillis() + FAIL_COOLDOWN);
			return null;
		}
		Level level = player.level();
		Entity created;
		try {
			created = type.create(level);
		} catch (Throwable t) {
			ShirizhongyanMod.LOGGER.warn("[morph] 构造替身失败 {}：{}", id, t.toString());
			RETRY_AT.put(uuid, System.currentTimeMillis() + FAIL_COOLDOWN);
			return null;
		}
		if (!(created instanceof LivingEntity living)) {
			ShirizhongyanMod.LOGGER.warn("[morph] 替身不是 LivingEntity：{} → {}",
					id, created == null ? "null" : created.getClass().getName());
			RETRY_AT.put(uuid, System.currentTimeMillis() + FAIL_COOLDOWN);
			return null;
		}
		living.setNoGravity(true);
		CACHE.put(uuid, living);
		return living;
	}

	/** 把玩家的运动状态抄给替身，让模型动起来（与 Identity 的 render 重定向同一套逻辑） */
	public static void sync(AbstractClientPlayer player, LivingEntity morph) {
		morph.setPos(player.getX(), player.getY(), player.getZ());
		morph.xOld = player.xOld;
		morph.yOld = player.yOld;
		morph.zOld = player.zOld;
		morph.setDeltaMovement(player.getDeltaMovement());

		morph.setYRot(player.getYRot());
		morph.setXRot(player.getXRot());
		morph.yRotO = player.yRotO;
		morph.xRotO = player.xRotO;
		morph.yBodyRot = player.yBodyRot;
		morph.yBodyRotO = player.yBodyRotO;
		morph.yHeadRot = player.yHeadRot;
		morph.yHeadRotO = player.yHeadRotO;

		morph.tickCount = player.tickCount;
		morph.setShiftKeyDown(player.isShiftKeyDown());
		morph.setSprinting(player.isSprinting());
		morph.setSwimming(player.isSwimming());
		morph.setInvisible(player.isInvisible());
		morph.setGlowingTag(player.isCurrentlyGlowing());
		morph.setPose(player.getPose());

		// 走路 / 摆臂：直接抄玩家的动画进度，模型的腿才不会僵着
		float speed = player.walkAnimation.speed();
		float position = player.walkAnimation.position();
		if (morph.walkAnimation instanceof com.shirizhongyan.mixin.WalkAnimationAccessor accessor) {
			accessor.shirizhongyan$setSpeed(speed);
			accessor.shirizhongyan$setSpeedOld(speed);
			accessor.shirizhongyan$setPosition(position);
		}

		// 装备：让僵尸 / 骷髅替身手里真的握着玩家的剑
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			try {
				morph.setItemSlot(slot, player.getItemBySlot(slot));
			} catch (Throwable ignored) {
				// 少数生物的装备槽实现比较挑剔，忽略即可
			}
		}
	}

	/**
	 * 每 tick 校正碰撞箱与视线高度（v2.9.34）。
	 *
	 * <p>之前只服务端调了 {@code refreshDimensions()}，客户端的 {@code dimensions} 与
	 * {@code eyeHeight} 字段一直停在玩家默认值——表现就是「第三人称模型换了，但体型、镜头高度、
	 * 挤不挤得进一格通道完全没变」。这里每 tick 比一次「按变形算出来的尺寸」和「当前实际碰撞箱」，
	 * 不一致就重算，顺便把镜头高度一起带过去。</p>
	 *
	 * <p>加 5 tick 冷却：万一某个生物尺寸异常导致每帧都对不上，也不会疯狂重算。</p>
	 */
	public static void tickClient() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			COOLDOWN.clear();
			return;
		}
		int now = TICK++;
		for (AbstractClientPlayer p : mc.level.players()) {
			UUID id = p.getUUID();
			Integer next = COOLDOWN.get(id);
			if (next != null && now < next) {
				continue;
			}
			EntityDimensions want = p.getDimensions(p.getPose());
			if (Math.abs(want.width() - p.getBbWidth()) < 0.01F
					&& Math.abs(want.height() - p.getBbHeight()) < 0.01F) {
				continue;
			}
			p.refreshDimensions();
			COOLDOWN.put(id, now + 5);
			if (p == mc.player) {
				ShirizhongyanMod.LOGGER.info("[morph] 客户端碰撞箱校正为 {}×{}（视线 {}）",
						String.format("%.2f", p.getBbWidth()),
						String.format("%.2f", p.getBbHeight()),
						String.format("%.2f", p.getEyeHeight()));
			}
		}
		// 离线的玩家从冷却表里清掉，避免长期联机时表无限膨胀
		if (COOLDOWN.size() > mc.level.players().size() + 8) {
			COOLDOWN.keySet().retainAll(mc.level.players().stream().map(Entity::getUUID).toList());
		}
	}

	/** 丢弃某个玩家的替身（渲染异常时回退到玩家模型，1 秒后可重试） */
	public static void drop(UUID player) {
		CACHE.remove(player);
		RETRY_AT.put(player, System.currentTimeMillis() + 1000L);
	}

	/** 断开连接 / 换存档：全部清空 */
	public static void clearAll() {
		CACHE.clear();
		RETRY_AT.clear();
		MorphStates.clearAll();
	}
}
