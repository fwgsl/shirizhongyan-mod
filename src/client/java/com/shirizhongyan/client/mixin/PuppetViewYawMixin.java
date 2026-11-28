package com.shirizhongyan.client.mixin;

import com.shirizhongyan.client.PuppetClient;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 镜头的水平朝向：被夺的身体<strong>直接借玩家此刻的朝向</strong>。
 *
 * <p>原版相机最后取的是 {@code getViewYRot(partialTick)}，也就是「上一刻」与「这一刻」
 * 之间做 {@code Mth.rotLerp}。这个插值在正常第一人称下是对的，因为镜头就是玩家自己，
 * 两个端点由同一个人按同一个节奏维护。可一旦镜头换成别人（被夺的身体），端点就有三个写者：</p>
 * <ul>
 *   <li>{@code PuppetClient} 在客户端刻末尾写一次（20Hz）；</li>
 *   <li>被夺身体自己的 {@code baseTick} 在刻开头把 {@code yRotO} 记一次（20Hz，但排在前面）；</li>
 *   <li>服务端每刻广播旋转，客户端 {@code lerpTo} 把 {@code lerpYRot} 记成服务端值，
 *       再由 {@code lerpPositionAndRotationStep} 每刻往回拽一点——<strong>这是"转不动"的来源</strong>。</li>
 * </ul>
 *
 * <p>三个写者的相位互不对齐，于是 {@code getViewYRot} 在相邻两帧之间忽而向前、忽而向后。
 * 快速甩鼠标时，屏幕上看到的就是<strong>鬼畜式抖动</strong>；慢慢转时，被插值往回拽的那点量
 * 又让视角显得"很沉、很难转"。</p>
 *
 * <p><strong>解法是绕开插值本身</strong>：被夺的身体不要自己的插值端点，直接返回玩家
 * <strong>当前这一帧</strong>的 {@code getYRot()}。鼠标增量本身就是每帧（
 * {@code MouseHandler#handleAccumulatedMovement} 每帧调用）写进玩家朝向的，
 * 所以这个值天然是帧级连续的——比 20Hz 的实体插值更跟手，也不可能抖：
 * 它只有一个来源。</p>
 *
 * <p>注意这里取的是 {@code getYRot()} 而不是 {@code getViewYRot(partialTick)}。
 * 后者对 {@code LivingEntity} 走的是头部朝向 {@code yHeadRot} 的插值——即使
 * {@code Player#serverAiStep} 每刻同步 {@code yHeadRot = getYRot()}，
 * 它仍旧要经过一次插值，等于把刚绕开的那个问题又请了回来。</p>
 */
@Mixin(LivingEntity.class)
public abstract class PuppetViewYawMixin {

	@Inject(method = "getViewYRot", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$viewYawFollowsMouse(float partialTick, CallbackInfoReturnable<Float> cir) {
		LocalPlayer self = Minecraft.getInstance().player;
		// (Object) this != self：玩家自己取朝向时绝不能走这里，否则会把自己的镜头
		// 也变成"无插值"，正常第一人称的手感就变了。
		if (self != null && (Object) this != self && PuppetClient.isPuppet((Entity) (Object) this)) {
			cir.setReturnValue(self.getYRot());
		}
	}
}
