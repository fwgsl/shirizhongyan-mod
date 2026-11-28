package com.shirizhongyan.network;

import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.reverbs.HuaXing;
import com.shirizhongyan.reverbs.NuoYi;
import com.shirizhongyan.reverbs.ShuangShengHua;
import com.shirizhongyan.reverbs.DuoXinPo;
import com.shirizhongyan.reverbs.YueQian;
import com.shirizhongyan.reverbs.ZhuNeng;
import com.shirizhongyan.sanity.SanityManager;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import com.shirizhongyan.network.OpenPaperScreenPayload;

/**
 * 网络包注册（服务端部分）：
 *  C2S：ReverbActionPayload（0 开关回响 / 1 攫取 / 2 删除全部 / 3 工作台 /
 *  4 折纸 / 5 崩解 / 6 燃印 / 7 引爆 / 8 断指 / 9 息种 / 10 挪移标记 /
 *  11 贮能释放 / 12 跃迁刻点 / 13 跃迁开界面 / 14 跃迁传送 /
 *  15 跃迁送离（选生物后开界面）/ 17 跃迁刻点改名 /
 *  18 化形拟态 / 19 双生花复制 / 20 跃迁满 6 点时的选点替换）。
 *  v2.9.24 起 3~13、15 全部由 C 技能轮盘悬浮选中后按 Z 发出，1 另保留 L 直触；
 *  2 / 4 / 14 / 17 / 20 是界面内部动作，不进轮盘。
 *  S2C 的接收逻辑在客户端源集 ClientNetworking 中。
 */
public final class ModNetworking {
	private ModNetworking() {
	}

	public static void registerC2S() {
		PayloadTypeRegistry.playC2S().register(ReverbActionPayload.TYPE, ReverbActionPayload.CODEC);
		// 夺魂：客户端每刻抬上来的操作输入
		PayloadTypeRegistry.playC2S().register(PuppetInputPayload.TYPE, PuppetInputPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(PuppetStatePayload.TYPE, PuppetStatePayload.CODEC);
		PayloadTypeRegistry.playS2C().register(OpenPaperScreenPayload.TYPE, OpenPaperScreenPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(BaoranTagPayload.TYPE, BaoranTagPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(YueQianScreenPayload.TYPE, YueQianScreenPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(YueQianNamePayload.TYPE, YueQianNamePayload.CODEC);
		PayloadTypeRegistry.playS2C().register(MorphPayload.TYPE, MorphPayload.CODEC);
		// 残响显示屏：客户端右键 → 请求扫描；服务端扫完把清单发回去
		PayloadTypeRegistry.playC2S().register(EchoRadarRequestPayload.TYPE, EchoRadarRequestPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(EchoRadarDataPayload.TYPE, EchoRadarDataPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(NearbyReverbPayload.TYPE, NearbyReverbPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(EchoRadarRequestPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> {
				// 只认「人就在屏幕跟前」的请求：8 格内、对方块确实是显示屏
				BlockPos pos = payload.pos();
				if (!player.level().getBlockState(pos).is(com.shirizhongyan.block.ModBlocks.ECHO_DISPLAY)) {
					return;
				}
				if (player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 64.0) {
					return;
				}
				com.shirizhongyan.radar.EchoRadar.scan(player, pos);
			});
		});
		ServerPlayNetworking.registerGlobalReceiver(PuppetInputPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			context.server().execute(() -> DuoXinPo.onInput(player, payload));
		});
		ServerPlayNetworking.registerGlobalReceiver(ReverbActionPayload.TYPE, (payload, context) -> {
			context.server().execute(() -> {
				ServerPlayer player = context.player();
				// 「手势」：轮盘技能发出即算试过一次（3 工作台 / 5~13 各技能 / 15 送离 / 18 化形 / 19 双生花）
				if (payload.action() == 3 || (payload.action() >= 5 && payload.action() <= 13)
						|| payload.action() == 15 || payload.action() == 18 || payload.action() == 19
						|| payload.action() == 21 || payload.action() == 22 || payload.action() == 23) {
					Adv.onSkill(player);
				}
				if (payload.action() == 0) {
					SanityManager.toggleReverb(player, payload.reverbId());
				} else if (payload.action() == 1) {
					// 攫取：住进别人身体里时，掏的是它的眼眶；在自己身上才是原本那套
					// （挖自己轮盘里的眼睛、扣血、推进一步失明）。
					if (!DuoXinPo.sacrificePuppetEye(player)) {
						SanityManager.sacrifice(player);
					}
				} else if (payload.action() == 2) {
					SanityManager.deleteReverb(player, payload.reverbId());
				} else if (payload.action() == 3) {
					SanityManager.openWorkbench(player);
				} else if (payload.action() == 4) {
					SanityManager.givePaperItem(player, payload.reverbId());
				} else if (payload.action() == 5) {
					SanityManager.liXiBreakBlock(player, SanityManager.getData(player));
				} else if (payload.action() == 6) {
					SanityManager.baoRanMark(player);
				} else if (payload.action() == 7) {
					SanityManager.baoRanDetonate(player);
				} else if (payload.action() == 8) {
					SanityManager.giveFinger(player);
				} else if (payload.action() == 9) {
					SanityManager.shengMark(player);
				} else if (payload.action() == 10) {
					NuoYi.toggleTarget(player);
				} else if (payload.action() == 11) {
					ZhuNeng.release(player);
				} else if (payload.action() == 12) {
					YueQian.recordPoint(player);
				} else if (payload.action() == 13) {
					YueQian.openScreen(player);
				} else if (payload.action() == 14) {
					YueQian.teleport(player, payload.reverbId());
				} else if (payload.action() == 15) {
					YueQian.selectEntity(player);
				} else if (payload.action() == 17) {
					YueQian.rename(player, payload.reverbId());
				} else if (payload.action() == 18) {
					HuaXing.morph(player, SanityManager.getData(player));
				} else if (payload.action() == 19) {
					ShuangShengHua.copy(player, SanityManager.getData(player));
				} else if (payload.action() == 20) {
					YueQian.replaceAt(player, payload.reverbId());
				} else if (payload.action() == 21) {
					DuoXinPo.possess(player);
				} else if (payload.action() == 22) {
					DuoXinPo.recall(player);
				} else if (payload.action() == 23) {
					com.shirizhongyan.structure.BellBuild.tryBuild(player);
				}
			});
		});
	}
}
