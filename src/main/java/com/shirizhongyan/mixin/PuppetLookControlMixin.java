package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.control.LookControl;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 被夺的身体不许自己转头。
 *
 * <p>{@code LookControl#tick()} 是「视线」的唯一执行点：目标、巡视点、随机张望，最后都落到
 * 这里改 {@code yHeadRot} / {@code xRot}。{@code PuppetAiMixin} 已经从 {@code serverAiStep}
 * 一刀切了整段 AI，这一层是补刀——万一有哪条路径绕过 {@code serverAiStep} 把控制器的 tick
 * 直接调了起来，玩家的鼠标也会被它抢走，表现为「我转着视角，它自己又扭回去」。</p>
 */
@Mixin(LookControl.class)
public abstract class PuppetLookControlMixin {
	@Shadow
	@Final
	protected Mob mob;

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$puppetNeverLooksOnItsOwn(CallbackInfo ci) {
		if (DuoXinPo.isPuppetEntity(mob)) {
			ci.cancel();
		}
	}
}
