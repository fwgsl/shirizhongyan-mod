package com.shirizhongyan.client.mixin;

import com.shirizhongyan.client.ClientState;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 侵蚀阶段 HUD 抖动：
 * 血条    理智 <350  抖动
 * 护甲    理智 <200  抖动
 * 饥饿值  理智 <50   抖动
 * 物品栏  理智 <50   抖动
 * 理智 <0（疯狂）时全部元素以较大幅度同相位抖动，视觉上整屏一起抖。
 */
@Mixin(Gui.class)
public class MixinGui {

	/** 同帧同相位伪随机偏移：同一 tick 内所有元素偏移一致，产生整体平移效果 */
	private static double jitter(int amp) {
		long t = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.tickCount : 0;
		double r = Math.sin(t * 127.1 + 311.7) * 43758.5453;
		r = r - Math.floor(r);
		return (r - 0.5) * 2 * amp;
	}

	private static int ampFor() {
		return ClientState.sanity < 0 ? 6 : 2;
	}

	private static boolean shaking(int threshold) {
		return ClientState.sanity < threshold;
	}

	// ===== 血条：理智 <350 抖动（疯狂时 6px 大抖动） =====
	@Inject(method = "renderHearts", at = @At("HEAD"))
	private static void heartsHead(GuiGraphics gg, Player player, int i1, int i2, int i3, int i4, float f,
			int i5, int i6, int i7, boolean b, CallbackInfo ci) {
		if (shaking(350)) {
			gg.pose().pushPose();
			gg.pose().translate(jitter(ampFor()), jitter(ampFor()), 0);
		}
	}

	@Inject(method = "renderHearts", at = @At("RETURN"))
	private static void heartsReturn(GuiGraphics gg, Player player, int i1, int i2, int i3, int i4, float f,
			int i5, int i6, int i7, boolean b, CallbackInfo ci) {
		if (shaking(350)) {
			gg.pose().popPose();
		}
	}

	// ===== 护甲：理智 <350 抖动（与血条同步，血条抖护甲必抖） =====
	@Inject(method = "renderArmor", at = @At("HEAD"))
	private static void armorHead(GuiGraphics gg, Player player, int i1, int i2, int i3, int i4, CallbackInfo ci) {
		if (shaking(350)) {
			gg.pose().pushPose();
			gg.pose().translate(jitter(ampFor()), jitter(ampFor()), 0);
		}
	}

	@Inject(method = "renderArmor", at = @At("RETURN"))
	private static void armorReturn(GuiGraphics gg, Player player, int i1, int i2, int i3, int i4, CallbackInfo ci) {
		if (shaking(350)) {
			gg.pose().popPose();
		}
	}

	// ===== 饥饿值：理智 <350（中度侵蚀起）抖动 =====
	@Inject(method = "renderFood", at = @At("HEAD"))
	private static void foodHead(GuiGraphics gg, Player player, int i1, int i2, CallbackInfo ci) {
		if (shaking(350)) {
			gg.pose().pushPose();
			gg.pose().translate(jitter(ampFor()), jitter(ampFor()), 0);
		}
	}

	@Inject(method = "renderFood", at = @At("RETURN"))
	private static void foodReturn(GuiGraphics gg, Player player, int i1, int i2, CallbackInfo ci) {
		if (shaking(350)) {
			gg.pose().popPose();
		}
	}

	// ===== 物品栏（快捷栏）：理智 <50 抖动 =====
	@Inject(method = "renderItemHotbar", at = @At("HEAD"))
	private static void hotbarHead(GuiGraphics gg, DeltaTracker tracker, CallbackInfo ci) {
		if (shaking(50)) {
			gg.pose().pushPose();
			gg.pose().translate(jitter(ampFor()), jitter(ampFor()), 0);
		}
	}

	@Inject(method = "renderItemHotbar", at = @At("RETURN"))
	private static void hotbarReturn(GuiGraphics gg, DeltaTracker tracker, CallbackInfo ci) {
		if (shaking(50)) {
			gg.pose().popPose();
		}
	}

	// ===== 经验条：理智 <350（中度侵蚀及以后）抖动 =====
	@Inject(method = "renderExperienceBar", at = @At("HEAD"))
	private static void expHead(GuiGraphics gg, int i1, CallbackInfo ci) {
		if (shaking(350)) {
			gg.pose().pushPose();
			gg.pose().translate(jitter(ampFor()), jitter(ampFor()), 0);
		}
	}

	@Inject(method = "renderExperienceBar", at = @At("RETURN"))
	private static void expReturn(GuiGraphics gg, int i1, CallbackInfo ci) {
		if (shaking(350)) {
			gg.pose().popPose();
		}
	}

	// ===== 经验等级数字：理智 <350（中度侵蚀及以后）抖动 =====
	@Inject(method = "renderExperienceLevel", at = @At("HEAD"))
	private static void expLevelHead(GuiGraphics gg, DeltaTracker tracker, CallbackInfo ci) {
		if (shaking(350)) {
			gg.pose().pushPose();
			gg.pose().translate(jitter(ampFor()), jitter(ampFor()), 0);
		}
	}

	@Inject(method = "renderExperienceLevel", at = @At("RETURN"))
	private static void expLevelReturn(GuiGraphics gg, DeltaTracker tracker, CallbackInfo ci) {
		if (shaking(350)) {
			gg.pose().popPose();
		}
	}
}
