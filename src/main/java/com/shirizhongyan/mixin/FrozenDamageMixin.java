package com.shirizhongyan.mixin;

import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 寒冰（冻脆）：被冻实的生物挨近战更疼。
 *
 * <p>为什么要动 mixin —— Fabric 的 {@code ALLOW_DAMAGE} 只能回答「准不准打」，
 * 拿到的是伤害的副本，改不了数值。要让「冻结目标额外吃 25%」成立，
 * 只能在 {@code LivingEntity#hurt} 的入口把 {@code amount} 换掉。</p>
 *
 * <p>只认开着自己的「寒冰」的玩家打出的伤害：别的来源（火、摔落、别的怪物）
 * 即使目标冻着也不加成，免得冰冻变成所有人的公共增益。</p>
 */
@Mixin(LivingEntity.class)
public class FrozenDamageMixin {
	/** 冻实目标额外承受的比例 */
	private static final float FROZEN_BONUS = 0.25f;

	@ModifyVariable(method = "hurt", at = @At("HEAD"), ordinal = 0, argsOnly = true)
	private float shirizhongyan$frozenBonus(float value, DamageSource source, float amount) {
		float dmg = value;
		if (dmg <= 0.0f) {
			return dmg;
		}
		LivingEntity self = (LivingEntity) (Object) this;
		if (!self.isFullyFrozen()) {
			return dmg;
		}
		if (source.getEntity() instanceof ServerPlayer sp
				&& SanityManager.getData(sp).activeReverbs.contains("han_bing")) {
			return dmg * (1.0f + FROZEN_BONUS);
		}
		return dmg;
	}
}
