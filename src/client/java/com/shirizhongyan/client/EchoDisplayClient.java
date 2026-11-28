package com.shirizhongyan.client;

import com.shirizhongyan.block.ModBlocks;
import com.shirizhongyan.network.EchoRadarRequestPayload;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;

import net.minecraft.world.InteractionResult;

/**
 * 残响显示屏的客户端侧：右键屏幕时自己把这次交互吃掉，然后直接发请求包。
 *
 * <p>不用原版的方块交互通道，是因为客户端一旦把右键交回原版，手持方块时会先
 * 本地预测放一块、等服务端拒绝再回滚——屏幕上闪一下白边，很难看。</p>
 */
public final class EchoDisplayClient {
	private EchoDisplayClient() {
	}

	public static void register() {
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (!world.isClientSide || !ModBlocks.isDisplay(world, hit)) {
				return InteractionResult.PASS;
			}
			ClientPlayNetworking.send(new EchoRadarRequestPayload(hit.getBlockPos()));
			return InteractionResult.SUCCESS;
		});
	}
}
