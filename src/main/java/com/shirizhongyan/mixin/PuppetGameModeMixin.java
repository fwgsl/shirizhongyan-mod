package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 夺魂期间切换游戏模式（创造 ↔ 生存）时，别把镜头从被夺的身体上踢回来。
 *
 * <p>原版 {@code ServerPlayer#setGameMode} 里有一句：</p>
 * <pre>{@code
 * if (gameType == GameType.SPECTATOR) { ... }
 * else { this.setCamera(this); ... }   // ← 除非切旁观，否则镜头一律拉回自己
 * }</pre>
 * <p>于是你在控制一只僵尸时按 F4 / 用命令切回生存，镜头立刻回到你自己的脑袋里；
 * 可服务端的接管状态还在——玩家的移动输入被 {@code PuppetInputMixin} 清着，
 * 客户端却已经对着自己的肉身，结果就是<strong>画面正常、人完全动不了</strong>。</p>
 *
 * <p>这里在切换完成后补一次：还在夺魂就把镜头重新挂回去，并把本体送回锚点
 * （{@code setCamera} 内部会把本体传到镜头实体脚下，不送回去肉身就落在怪物堆里了）。</p>
 */
@Mixin(ServerPlayer.class)
public abstract class PuppetGameModeMixin {

	@Inject(method = "setGameMode", at = @At("TAIL"))
	private void shirizhongyan$keepCameraOnPuppet(GameType gameType, CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValueZ()) {
			return;
		}
		DuoXinPo.reattachCameraIfPossessing((ServerPlayer) (Object) this);
	}
}
