package com.shirizhongyan.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;

import com.shirizhongyan.client.PuppetClient;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 夺魂期间，第一人称那双"手"不该再举着<strong>你自己</strong>的东西。
 *
 * <p>原版 {@code GameRenderer#renderItemInHand} 里那一行写死了传给手部渲染的永远是
 * {@code Minecraft.player}：</p>
 *
 * <pre>
 * this.itemInHandRenderer.renderHandsWithItems(f, poseStack, bufferSource,
 *         <strong>this.minecraft.player</strong>, light);
 * </pre>
 *
 * <p>而且 {@code renderHandsWithItems} 的形参类型就是 {@code LocalPlayer}，里面读的
 * {@code mainHandItem / offHandItem} 也是 {@code ItemInHandRenderer} 每刻从
 * {@code Minecraft.player} 缓存下来的那两份。所以只要镜头挂到别人身上，
 * 屏幕上那双手仍然是你的手、你手里的剑——在一只尸壳的视野里举着一面盾。</p>
 *
 * <p>非玩家实体本来就没有"第一人称手臂"这套模型（原版旁观别的生物时也是直接不画），
 * 所以处理很简单：镜头不在自己身上时，整段手部渲染直接跳过。</p>
 *
 * <h2>为什么不 Redirect 那个调用点</h2>
 *
 * <p>2.9.67 最初是用 {@code @Redirect} 改写 {@code GameRenderer} 里那一行的，结果
 * 2.9.69 一进游戏就崩：<strong>Iris 的光影补丁
 * {@code iris$disableVanillaHandRendering} 也要 Redirect 同一个调用点</strong>。
 * Mixin 的规则是「一个调用点只能被一个 Redirect 成功改写」，两边优先级都是 1000，
 * 我们先注册就把 Iris 挤掉了，于是日志里出现</p>
 *
 * <pre>
 * &#64;Redirect conflict. Skipping mixins.iris.json:MixinGameRenderer from mod iris
 * </pre>
 *
 * <p>接着 Iris 那条 Redirect 判定为应用失败（0/1 targets），抛出
 * {@code InjectionError} 直接把游戏打崩在 {@code Initializing game}。</p>
 *
 * <p>现在改成在 {@code ItemInHandRenderer#renderHandsWithItems} 自己的
 * <strong>方法头</strong>拦：{@code @Inject} 不占用调用点，Iris 想怎么 Redirect 都行；
 * 我们只在它真正要画手的那一刻把它拦下来。两边互不干扰，而且无论光影开没开都成立
 * （光影模式下 Iris 自己就不画原版手，我们这段根本轮不到执行，也不会出错）。</p>
 *
 * <p>也<strong>不能</strong>改成在 {@code renderItemInHand} 的 HEAD 里 {@code cancel()}：
 * 那个方法除了画手，还负责重置投影矩阵、{@code bobHurt/bobView} 的镜头晃动，
 * 以及 {@code ScreenEffectRenderer.renderScreenEffect}——着火、窒息时那层红屏效果。
 * 整段掐掉会让红屏一起消失。这里只掐"画手"这一步，其余照常。</p>
 */
@Mixin(ItemInHandRenderer.class)
public abstract class PuppetHandRenderMixin {

	@Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$hideOwnHandsWhilePossessing(float partialTick, PoseStack poseStack,
			MultiBufferSource.BufferSource buffers, LocalPlayer player, int light, CallbackInfo ci) {
		Minecraft mc = Minecraft.getInstance();
		// 借来的身体不举你自己的手：这时候"手里"什么也没有才对
		if (PuppetClient.active() && mc.getCameraEntity() != mc.player) {
			ci.cancel();
		}
	}
}
