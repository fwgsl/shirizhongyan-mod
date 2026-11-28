package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.MoveControl;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 被夺的身体不许自己迈步。
 *
 * <p>{@code MoveControl} 是寻路结果的<b>唯一落地点</b>：它把 {@code PathNavigation} 算出的下一个
 * 节点翻译成 {@code speed} / {@code zza} / {@code xxa}。被夺期间这几个值只应该来自玩家的按键
 * （{@code DuoXinPo#drive}），所以这里直接掐断控制器本身——比每刻跟它抢方向盘干净。</p>
 */
@Mixin(MoveControl.class)
public abstract class PuppetMoveControlMixin {
	@Shadow
	@Final
	protected Mob mob;

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$puppetNeverStepsOnItsOwn(CallbackInfo ci) {
		if (DuoXinPo.isPuppetEntity(mob)) {
			ci.cancel();
		}
	}
}
