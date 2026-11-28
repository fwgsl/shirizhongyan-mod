package com.shirizhongyan.client.mixin;

import com.shirizhongyan.client.PuppetClient;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 镜头的俯仰：理由同 {@link PuppetViewYawMixin}——绕开插值，直接取玩家这一帧的
 * {@code getXRot()}。
 *
 * <p>俯仰的抖动比水平更明显：抬头低头时 {@code xRot} 的变化幅度大，插值端点被
 * 服务端包往回拽的那一点会被放大成"抬头抬头抬头、突然掉回去"的抽动。
 * 这里只认一个来源，就没有第二个力可以跟它打架。</p>
 *
 * <p>{@code getViewXRot} 只在 {@code Entity} 上实现（{@code LivingEntity} 没有覆写），
 * 所以这一刀必须开在 {@code Entity} 上，否则注入点根本不存在。</p>
 */
@Mixin(Entity.class)
public abstract class PuppetViewPitchMixin {

	@Inject(method = "getViewXRot", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$viewPitchFollowsMouse(float partialTick, CallbackInfoReturnable<Float> cir) {
		LocalPlayer self = Minecraft.getInstance().player;
		// (Object) this 不可能是 self：被夺的是 Mob，玩家是 LocalPlayer。
		// 这个判断只是防止将来有人把镜头挂到玩家身上时递归。
		if (self != null && (Object) this != self && PuppetClient.isPuppet((Entity) (Object) this)) {
			cir.setReturnValue(self.getXRot());
		}
	}
}
