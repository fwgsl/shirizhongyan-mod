package com.shirizhongyan.mixin;

import net.minecraft.world.entity.WalkAnimationState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 走路动画状态访问器（v2.9.31）：变形替身要复制玩家的步态相位，
 * 但 {@link WalkAnimationState} 的位置与上一刻速度是私有字段且没有 setter。
 */
@Mixin(WalkAnimationState.class)
public interface WalkAnimationAccessor {
	@Accessor("speedOld")
	void shirizhongyan$setSpeedOld(float value);

	@Accessor("speed")
	void shirizhongyan$setSpeed(float value);

	@Accessor("position")
	void shirizhongyan$setPosition(float value);
}
