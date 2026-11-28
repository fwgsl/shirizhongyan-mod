package com.shirizhongyan.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * {@code Mob#goalSelector} / {@code Mob#targetSelector} 在 1.21 里是 {@code protected}，
 * 模组在外面拿不到。嫁接索敌需要在生物第一次进入范围时往 {@code targetSelector} 里补一条
 * 目标选择（见 {@code GraftHostility}），所以开一个只读访问器。
 */
@Mixin(Mob.class)
public interface MobGoalAccessor {
	@Accessor("targetSelector")
	GoalSelector shirizhongyan$targetSelector();
}
