package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 被夺的身体不寻路。
 *
 * <p>{@code PathNavigation#tick()} 推进寻路进度，并且会在节点到达时把「走多快、往哪拐」写进
 * {@code MoveControl}。它算得再准，最后也被上一层的 {@code PuppetMoveControlMixin} 挡住；
 * 这里直接停在这条链的起点，省下每刻一次 A* 推进，也避免残留的 {@code Path} 在解绑后
 * 又把它带着跑两步。</p>
 */
@Mixin(PathNavigation.class)
public abstract class PuppetNavigationMixin {
	@Shadow
	@Final
	protected Mob mob;

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$puppetNeverPathsOnItsOwn(CallbackInfo ci) {
		if (DuoXinPo.isPuppetEntity(mob)) {
			ci.cancel();
		}
	}
}
