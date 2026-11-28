package com.shirizhongyan.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;

import net.minecraft.client.renderer.entity.player.PlayerRenderer;

/**
 * 客户端入口：按键注册、HUD、网络 S2C 接收、纸皇冠 3D 渲染。
 */
public class ShirizhongyanModClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		KeyBindings.register();
		SanityHud.register();
		// 夺魂期间屏幕左侧的「肉身」面板：距离 / 方位 / 血量
		PuppetHud.register();
		ClientNetworking.register();
		// 残响显示屏：右键屏幕 → 请求服务端扫描 128 格
		EchoDisplayClient.register();
		BaoranTagRenderer.register();
		// 变形：每 tick 校正客户端碰撞箱 / 视线高度（否则模型换了、体型与镜头还停在玩家）
		ClientTickEvents.END_CLIENT_TICK.register(client -> MorphClient.tickClient());
		// 夺魂：每刻把按键与朝向抬给服务端，并在本地把镜头朝向对齐（省掉同步往返）
		ClientTickEvents.END_CLIENT_TICK.register(client -> PuppetClient.tick(client));
		// 纸皇冠：玩家头部渲染白色纸质王冠（类似 Kebab's Crowns）
		LivingEntityFeatureRendererRegistrationCallback.EVENT.register((entityType, entityRenderer, registrationHelper, context) -> {
			if (entityRenderer instanceof PlayerRenderer playerRenderer) {
				registrationHelper.register(new PaperCrownLayer(playerRenderer));
			}
		});
	}
}
