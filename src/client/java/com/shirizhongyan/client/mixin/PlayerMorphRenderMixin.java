package com.shirizhongyan.client.mixin;

import com.shirizhongyan.ShirizhongyanMod;
import com.shirizhongyan.client.MorphClient;
import com.shirizhongyan.reverbs.MorphStates;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 变形渲染重定向（v2.9.31，v2.9.33 加诊断）。
 *
 * <p>做法照 Identity 模组的 {@code PlayerEntityRendererMixin}：不为玩家渲染玩家模型，
 * 而是把位置 / 朝向 / 姿态 / 步态抄给客户端自建的替身实体，调用该生物自己的渲染器绘制。
 * 渲染失败时丢弃替身，本帧回退玩家的正常模型，不会把游戏搞崩。</p>
 *
 * <p>v2.9.33：变形期间不再补画玩家名字牌（之前会顶着一个自己的名字，很出戏）；
 * 并在替身为空时打一条限流日志，方便定位「变形了但模型没变」到底是哪一环断的。</p>
 */
@Mixin(PlayerRenderer.class)
public abstract class PlayerMorphRenderMixin {
	/** 诊断日志限流（毫秒） */
	private static long shirizhongyan$lastWarn = 0L;
	/** 成功日志只打一次 */
	private static boolean shirizhongyan$loggedOk = false;

	@Inject(method = "render(Lnet/minecraft/client/player/AbstractClientPlayer;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$renderMorph(AbstractClientPlayer player, float entityYaw, float partialTick,
			PoseStack pose, MultiBufferSource buffer, int light, CallbackInfo ci) {
		LivingEntity morph = MorphClient.get(player);
		if (morph == null) {
			shirizhongyan$debugMiss(player);
			return;
		}
		try {
			MorphClient.sync(player, morph);
			@SuppressWarnings("unchecked")
			EntityRenderer<LivingEntity> renderer = (EntityRenderer<LivingEntity>)
					Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(morph);
			if (renderer == null) {
				MorphClient.drop(player.getUUID());
				shirizhongyan$warn("getRenderer 返回 null，type=" + morph.getType());
				return;
			}
			renderer.render(morph, entityYaw, partialTick, pose, buffer, light);
			if (!shirizhongyan$loggedOk) {
				shirizhongyan$loggedOk = true;
				ShirizhongyanMod.LOGGER.info("[morph] 渲染替换已生效：{} → {}（渲染器 {}）",
						player.getGameProfile().getName(), morph.getType(), renderer.getClass().getSimpleName());
			}
			ci.cancel();
		} catch (Throwable t) {
			shirizhongyan$warn("渲染失败，回退玩家模型：" + t);
			MorphClient.drop(player.getUUID());
		}
	}

	/** 替身为空时给出「卡在哪一环」的线索，2 秒最多一条 */
	private void shirizhongyan$debugMiss(AbstractClientPlayer player) {
		long now = System.currentTimeMillis();
		if (now - shirizhongyan$lastWarn < 2000L) {
			return;
		}
		shirizhongyan$lastWarn = now;
		Object state = MorphStates.get(player.getUUID());
		if (state == null) {
			// 客户端还没收到变形状态：网络包没到（或状态已被清掉）
			ShirizhongyanMod.LOGGER.info("[morph] 玩家 {} 本地无变形状态（客户端未收到 MorphPayload）",
					player.getGameProfile().getName());
		} else {
			ShirizhongyanMod.LOGGER.warn("[morph] 玩家 {} 状态={} 但替身构造失败（见上一条 warn）",
					player.getGameProfile().getName(), state);
		}
	}

	private static void shirizhongyan$warn(String msg) {
		long now = System.currentTimeMillis();
		if (now - shirizhongyan$lastWarn < 1000L) {
			return;
		}
		shirizhongyan$lastWarn = now;
		ShirizhongyanMod.LOGGER.warn("[morph] {}", msg);
	}
}
