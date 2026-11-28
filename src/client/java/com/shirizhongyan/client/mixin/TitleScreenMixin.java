package com.shirizhongyan.client.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 主界面「刷新」按钮：重开一次 TitleScreen，用来重新抽一次 splash 标语。
 *
 * 标语本身由 SplashManagerMixin 负责（按概率替换），这里不再插手。
 * 旧版这里用反射遍历所有 String 字段试图改写 splash，实际一个都改不到，
 * 已删除——真正生效的一直是 SplashManagerMixin。
 */
@Mixin(TitleScreen.class)
public abstract class TitleScreenMixin extends Screen {

	private TitleScreenMixin(Component title) {
		super(title);
	}

	@Inject(method = "init", at = @At("TAIL"))
	private void shirizhongyan$onInit(CallbackInfo ci) {
		int x = this.width / 2 + 130;
		int y = this.height / 4 + 48 + 45;
		Button btn = Button.builder(
				Component.literal("刷新"),
				b -> Minecraft.getInstance().setScreen(new TitleScreen())
		).bounds(x, y, 60, 20).build();
		this.addRenderableWidget(btn);
	}
}
