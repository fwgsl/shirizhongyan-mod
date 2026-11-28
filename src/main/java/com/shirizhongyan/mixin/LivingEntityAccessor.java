package com.shirizhongyan.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 访问 LivingEntity.dead（protected）字段，用于不灭回响的死亡兜底复活。
 *
 * <p>夺魂那套不需要 accessor：{@code LivingEntity.zza / xxa} 本来就是 public，
 * {@code Mob.setSpeed(float)} 也有公开方法，直接改就行。</p>
 */
@Mixin(LivingEntity.class)
public interface LivingEntityAccessor {

	@Accessor("dead")
	void shirizhongyan$setDead(boolean dead);
}
