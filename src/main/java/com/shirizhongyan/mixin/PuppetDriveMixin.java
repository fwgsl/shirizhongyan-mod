package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 让「夺魂」的按键<strong>在同一刻生效</strong>——这是手感跟不跟手的分水岭。
 *
 * <p>原来输入是在服务器刻的末尾（{@code SanityManager} 的每秒/每刻循环）写进
 * {@code zza / xxa} 的。可原版 {@code LivingEntity#aiStep} 的顺序是：</p>
 * <pre>
 * aiStep()
 *   ├─ serverAiStep()      ← AI（已被掐断）
 *   ├─ 跳跃判定
 *   ├─ xxa *= 0.98, zza *= 0.98
 *   └─ travel(vec3)        ← 消费 zza / xxa，算这一 tick 的位移
 * </pre>
 * <p>在末尾写入，意味着这次的按键要等到<strong>下一 tick</strong> 才被 {@code travel} 消费；
 * 再叠上实体位置同步的插值，表现出来就是「起步慢半拍、松手还在滑」——
 * 也就是看起来像漂移的那种感觉。</p>
 *
 * <p>写在这里（{@code aiStep} 的头部），按键按下的这一 tick 就落进 {@code travel} 里，
 * 松手的这一 tick 也会立刻停下（{@code zza = 0}，原版摩擦马上把速度吃掉）。</p>
 */
@Mixin(LivingEntity.class)
public abstract class PuppetDriveMixin {

	@Inject(method = "aiStep", at = @At("HEAD"))
	private void shirizhongyan$drivePuppetThisTick(CallbackInfo ci) {
		if ((Object) this instanceof Mob mob) {
			DuoXinPo.applyInput(mob);
		}
	}
}
