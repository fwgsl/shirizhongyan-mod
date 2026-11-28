package com.shirizhongyan.reverbs;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 变形状态表（参考 Identity「变形」模组的做法）。
 *
 * <p>Identity 的原理是：玩家身上挂一个「替身实体」，服务端按 UUID 记录当前身份，
 * 客户端按 UUID 复刻一个不入世界的实体，渲染时把玩家模型替换成替身实体的模型。
 * 本模组不引入独立实体，只记录「这个 UUID 现在长成什么生物」，渲染层按需构造替身。</p>
 *
 * <p>这张表在服务端与客户端各有一份：服务端由 {@link MorphManager} 写入（用于碰撞箱与
 * 生物仇恨判定），客户端由网络包写入（用于模型替换）。</p>
 */
public final class MorphStates {
	private static final Map<UUID, ResourceLocation> TYPES = new ConcurrentHashMap<>();

	private MorphStates() {
	}

	public static void set(UUID player, ResourceLocation type) {
		if (player == null || type == null) {
			return;
		}
		TYPES.put(player, type);
	}

	public static void clear(UUID player) {
		if (player != null) {
			TYPES.remove(player);
		}
	}

	public static ResourceLocation get(UUID player) {
		return player == null ? null : TYPES.get(player);
	}

	public static EntityType<?> typeOf(UUID player) {
		ResourceLocation id = get(player);
		return id == null ? null : BuiltInRegistries.ENTITY_TYPE.get(id);
	}

	/** 变形目标是否为敌对生物（MobCategory.MONSTER，含僵尸、骷髅、苦力怕、猪灵、恶魂等） */
	public static boolean isHostileMorph(UUID player) {
		return isHostileType(typeOf(player));
	}

	public static boolean isHostileType(EntityType<?> type) {
		return type != null && type.getCategory() == MobCategory.MONSTER;
	}

	public static Map<UUID, ResourceLocation> all() {
		return TYPES;
	}

	public static void clearAll() {
		TYPES.clear();
	}
}
