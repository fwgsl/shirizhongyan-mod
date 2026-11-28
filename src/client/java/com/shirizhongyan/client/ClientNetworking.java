package com.shirizhongyan.client;

import com.shirizhongyan.network.BaoranTagPayload;
import com.shirizhongyan.network.EchoRadarDataPayload;
import com.shirizhongyan.network.MorphPayload;
import com.shirizhongyan.network.NearbyReverbPayload;
import com.shirizhongyan.network.OpenPaperScreenPayload;
import com.shirizhongyan.network.PuppetStatePayload;
import com.shirizhongyan.network.ReverbStatePayload;
import com.shirizhongyan.network.YueQianNamePayload;
import com.shirizhongyan.network.YueQianScreenPayload;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

/**
 * 客户端网络注册：S2C 状态同步包的接收。
 * （客户端专属逻辑必须放在 client 源集，主源集无法引用客户端 API）
 */
public final class ClientNetworking {
	private ClientNetworking() {
	}

	public static void register() {
		PayloadTypeRegistry.playS2C().register(ReverbStatePayload.TYPE, ReverbStatePayload.CODEC);
		// 夺魂：服务端告知视角挂到了谁身上（-1 表示已收回）
		ClientPlayNetworking.registerGlobalReceiver(PuppetStatePayload.TYPE, (payload, context) -> {
			context.client().execute(() -> PuppetClient.onState(payload));
		});
		ClientPlayNetworking.registerGlobalReceiver(ReverbStatePayload.TYPE, (payload, context) -> {
			context.client().execute(() -> ClientState.update(payload));
		});
		// 巧物折纸：服务端确认条件后通知客户端弹窗（类型已在服务端注册，这里只挂接收器）
		ClientPlayNetworking.registerGlobalReceiver(OpenPaperScreenPayload.TYPE, (payload, context) -> {
			context.client().execute(PaperCraftScreen::open);
		});
		// 爆燃烙印实体列表同步
		ClientPlayNetworking.registerGlobalReceiver(BaoranTagPayload.TYPE, (payload, context) -> {
			context.client().execute(() -> ClientState.setBaoranIds(payload.entityIds()));
		});
		// 灵视：附近别人身上的回响（只有开着灵视才会收到）
		ClientPlayNetworking.registerGlobalReceiver(NearbyReverbPayload.TYPE, (payload, context) -> {
			context.client().execute(() -> ClientState.setNearbyReverbs(payload.entries()));
		});
		// 残响显示屏：服务端扫完 128 格，把清单推过来 → 开界面
		ClientPlayNetworking.registerGlobalReceiver(EchoRadarDataPayload.TYPE, (payload, context) -> {
			context.client().execute(() -> EchoRadarScreen.open(payload));
		});
		// 跃迁：服务端下发刻点列表 → 打开选择界面（类型已在服务端注册）
		ClientPlayNetworking.registerGlobalReceiver(YueQianScreenPayload.TYPE, (payload, context) -> {
			String data = payload.data();
			boolean entityMode = payload.entityMode();
			boolean replace = payload.replace();
			context.client().execute(() -> YueQianScreen.open(data, entityMode, replace));
		});
		// 跃迁：记录新刻点后 / 列表点「改」→ 打开命名界面
		ClientPlayNetworking.registerGlobalReceiver(YueQianNamePayload.TYPE, (payload, context) -> {
			String data = payload.data();
			int index = payload.index();
			String name = payload.name();
			boolean fromList = payload.fromList();
			boolean entityMode = payload.entityMode();
			context.client().execute(() -> YueQianNameScreen.open(data, index, name, fromList, entityMode));
		});
		// 变形（化形 / 双生花）：服务端下发某玩家当前形态 → 客户端重建渲染替身
		ClientPlayNetworking.registerGlobalReceiver(MorphPayload.TYPE, (payload, context) -> {
			java.util.UUID uuid = payload.player();
			String typeId = payload.typeId();
			context.client().execute(() -> MorphClient.accept(uuid, typeId));
		});
		// 残响显示屏：服务端扫完 128 格，把清单发下来直接弹界面
		// 断开连接：清空所有变形替身，避免回到主菜单还在渲染上局生物
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			MorphClient.clearAll();
			PuppetClient.reset();
			// 生效回响列表也别留着：否则上局开着灵视，回到主菜单再进新世界，
			// 新世界的第一包还没到之前，描边会短暂地自己亮一下。
			ClientState.active.clear();
		});
	}
}
