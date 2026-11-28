package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 让被「夺魂」接管的身体<strong>一点自己的念头都不剩</strong>。
 *
 * <p>{@code setNoAi(true)} 只能让 {@code Mob#isEffectiveAi()} 返回 false，
 * 而 {@code serverAiStep()} 的调用点是 {@code LivingEntity#aiStep()} 里的
 * {@code else if (this.isEffectiveAi())}。这条路本该够用，但它有两个漏口：</p>
 *
 * <ol>
 *   <li>生物跨区块被卸载再加载时，{@code Mob} 是重新构造的实例，
 *       原版会照 {@code NoAI} 的存档值恢复——只要中途有任何一个模组（或
 *       我们自己的崩溃兜底）把它写回 false，AI 就悄悄回来了；</li>
 *   <li>更根本的是，{@code serverAiStep()} 一旦跑起来，目标选择、寻路、
 *       {@code MoveControl}、{@code LookControl} 会一起抢方向盘，
 *       和每刻写进去的 {@code zza} / {@code xxa} 打架，表现出来就是
 *       「它明明被我控制着，却还在自己转头、自己挪步」。</li>
 * </ol>
 *
 * <p>所以这里在源头下手：只要这具身体正被住着，{@code serverAiStep} 直接掐断，
 * 无论 {@code NoAI} 那个布尔值当时是什么。同时把 {@code isEffectiveAi} 抬成 true——
 * 不是因为要给它 AI，而是为了让 {@code LivingEntity#aiStep()} 走
 * 「AI 分支」而不是「坠落分支」，否则它每刻会把水平速度乘 0.98，
 * 走起来像陷在泥里。</p>
 */
@Mixin(Mob.class)
public abstract class PuppetAiMixin {

	/** 意志已经被抽走：目标选择、寻路、移动与视线控制一律不跑 */
	@Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$puppetHasNoMind(CallbackInfo ci) {
		if (DuoXinPo.isPuppetEntity((Entity) (Object) this)) {
			ci.cancel();
		}
	}

	/**
	 * 让它在原版眼里「醒着」——只为避开 {@code LivingEntity#aiStep()} 里那条
	 * {@code else if (!isEffectiveAi()) { deltaMovement *= 0.98 }} 的减速分支。
	 * 真正的 AI 已经被上面那一刀切掉了，这里不会因此多出任何自主行为。
	 */
	@Inject(method = "isEffectiveAi", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$puppetCountsAsAwake(CallbackInfoReturnable<Boolean> cir) {
		if (DuoXinPo.isPuppetEntity((Entity) (Object) this)) {
			cir.setReturnValue(true);
		}
	}

	/**
	 * 不许捡东西。
	 *
	 * <p>{@code Mob#aiStep()} 里有一段与 {@code serverAiStep} 完全独立的逻辑：
	 * 遍历脚下的掉落物、挑一件穿上。它不走 AI 那条路，所以上面的取消拦不到——
	 * 控制着一只僵尸走过战场，它会自己把地上的剑捡起来穿上，看起来就像「它还有自己的想法」。</p>
	 */
	@Inject(method = "canPickUpLoot", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$puppetDoesNotPickUpLoot(CallbackInfoReturnable<Boolean> cir) {
		if (DuoXinPo.isPuppetEntity((Entity) (Object) this)) {
			cir.setReturnValue(false);
		}
	}
}
