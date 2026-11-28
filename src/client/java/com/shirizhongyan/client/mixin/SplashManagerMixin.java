package com.shirizhongyan.client.mixin;

import com.shirizhongyan.client.SplashTexts;
import net.minecraft.client.gui.components.SplashRenderer;
import net.minecraft.client.resources.SplashManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.time.LocalDate;
import java.util.Random;

/**
 * 以一定概率把主界面 splash 换成自制标语，其余情况原样交给原版。
 *
 * 关键：这里只做概率拦截，不再 100% 抢答。
 * 原版 getSplash() 会先看系统日期，命中圣诞/元旦/万圣节就直接返回节日彩蛋，
 * 平时则从 splashes.txt（原版 400 多条）随机抽。只要有部分调用放行，
 * 原版随机标语与节日彩蛋就能正常出现；这三个节日当天则完全放行，不抢。
 *
 * 另：本 mod 不再自带 assets/minecraft/texts/splashes.txt。
 * 那个文件会整份顶掉原版标语列表（连 "Minceraft" 都没了），是「看不到原版标语」的根因。
 */
@Mixin(SplashManager.class)
public class SplashManagerMixin {

	private static final Random SHIRIZHONGYAN_RANDOM = new Random();

	@Inject(method = "getSplash", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$maybeUseCustomSplash(CallbackInfoReturnable<SplashRenderer> cir) {
		if (SplashTexts.ALL.isEmpty() || shirizhongyan$isVanillaHoliday()) {
			return;
		}
		if (SHIRIZHONGYAN_RANDOM.nextFloat() >= SplashTexts.CHANCE) {
			return;
		}
		String pick = SplashTexts.ALL.get(SHIRIZHONGYAN_RANDOM.nextInt(SplashTexts.ALL.size()));
		cir.setReturnValue(new SplashRenderer(pick));
	}

	/** 原版有彩蛋的三天，一律不抢，让节日标语照常出现。 */
	private static boolean shirizhongyan$isVanillaHoliday() {
		LocalDate today = LocalDate.now();
		int month = today.getMonthValue();
		int day = today.getDayOfMonth();
		return (month == 12 && day == 25) || (month == 1 && day == 1) || (month == 10 && day == 31);
	}
}
