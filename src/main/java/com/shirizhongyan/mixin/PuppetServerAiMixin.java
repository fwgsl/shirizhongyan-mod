package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 在<strong>调用点</strong>掐断被夺身体的 AI——这一刀比在 {@code Mob#serverAiStep} 里取消更彻底。
 *
 * <p>{@code PuppetAiMixin} 注入的是 {@code Mob#serverAiStep} 的<strong>方法体</strong>。
 * 但 {@code serverAiStep} 是虚方法，<strong>子类可以覆写它</strong>：
 * 村民、灾厄村民、一部分模组生物都自己写了 {@code serverAiStep}，于是它们根本不经过
 * {@code Mob} 的那段方法体，注入落空——这就是「AI 明明该停了却还在跑」的根因。
 * 表现出来是：它自己选目标、自己寻路、自己抬手。</p>
 *
 * <p>而 {@code LivingEntity#aiStep} 里那句 {@code this.serverAiStep()} 是<strong>唯一的调用点</strong>，
 * 且 {@code aiStep} 极少被覆写（覆写了也会调 {@code super}）。在这里把这次调用直接跳过，
 * 不管目标是什么生物、它的 {@code serverAiStep} 里写了什么花活，都不会被执行。</p>
 */
@Mixin(LivingEntity.class)
public abstract class PuppetServerAiMixin {

	@Shadow
	protected abstract void serverAiStep();

	@Redirect(method = "aiStep",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;serverAiStep()V"))
	private void shirizhongyan$skipServerAiStep(LivingEntity self) {
		if (!DuoXinPo.isPuppetEntity(self)) {
			this.serverAiStep();
		}
	}
}
