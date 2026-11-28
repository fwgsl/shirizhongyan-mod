package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.MorphStates;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 变形期间的台阶高度（v2.9.32，仅 Fabric）。
 *
 * <p>问题：玩家碰撞箱从 0.6 宽变成目标生物的宽度后（铁傀儡 1.4），站上一格方块的边缘时
 * 身体已经越过相邻方块所在的列。{@code Entity#collide} 里「抬腿跨台阶」的判定条件是
 * {@code onGround || 垂直位移受阻}，而玩家起跳的当刻 {@code onGround} 仍为 true——
 * 只要 {@code maxUpStep} 够高，跳跃那一 tick 就会顺手把玩家抬上方块。玩家原本的
 * {@code maxUpStep} 只有 0.6，抬不上去，横向速度又被方块侧面吃掉，于是表现为
 * 「跳跃卡在方块边缘」。</p>
 *
 * <p>处理：变形期间把 {@code maxUpStep} 抬到 1.05（一格方块 + 一点余量），
 * 既能贴着边缘直接走上去，也能在起跳瞬间跨过边缘。复原后自动回到原值 0.6。
 * 只对玩家生效，不影响其它生物。</p>
 */
@Mixin(LivingEntity.class)
public abstract class MorphStepMixin {
	/** 变形后能直接迈上的高度：一格方块 + 一点余量 */
	private static final float MORPH_STEP = 1.05F;

	@Inject(method = "maxUpStep", at = @At("RETURN"), cancellable = true)
	private void shirizhongyan$morphStep(CallbackInfoReturnable<Float> cir) {
		if (!((Object) this instanceof Player player)) {
			return;
		}
		if (MorphStates.typeOf(player.getUUID()) == null) {
			return;
		}
		float current = cir.getReturnValueF();
		if (current < MORPH_STEP) {
			cir.setReturnValue(MORPH_STEP);
		}
	}
}
