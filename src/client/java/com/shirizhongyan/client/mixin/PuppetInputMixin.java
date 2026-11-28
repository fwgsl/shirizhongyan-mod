package com.shirizhongyan.client.mixin;

import com.shirizhongyan.client.PuppetClient;

import net.minecraft.client.player.KeyboardInput;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 夺魂期间抽走玩家肉身的移动输入。
 *
 * <p>不这么做的话，你按着 W 一边操控生物、一边把自己也推着走——服务端每刻把你拉回原点，
 * 客户端却以为自己在往前走，几十秒后就会触发位置校正、把自己弹回原地。</p>
 *
 * <p>注入点选在 {@code KeyboardInput.tick} 的末尾而不是 {@code LocalPlayer.aiStep} 的开头，
 * 因为按键状态是在 {@code Input.tick} 里读的，早于它清零等于没清。</p>
 */
@Mixin(KeyboardInput.class)
public abstract class PuppetInputMixin {

	@Inject(method = "tick", at = @At("TAIL"))
	private void shirizhongyan$freezeOwnBody(boolean isMovingSlowly, float strafeAndForwardFactor, CallbackInfo ci) {
		// 只有「镜头确实挂在那具身体上」才清。切游戏模式的那一瞬间原版会把镜头拉回自己，
		// 如果还照旧清空输入，就变成画面正常、人却完全按不动。
		if (!PuppetClient.shouldFreezeOwnBody()) {
			return;
		}
		KeyboardInput self = (KeyboardInput) (Object) this;
		self.leftImpulse = 0.0F;
		self.forwardImpulse = 0.0F;
		self.jumping = false;
		self.shiftKeyDown = false;
		self.up = false;
		self.down = false;
		self.left = false;
		self.right = false;
	}
}
