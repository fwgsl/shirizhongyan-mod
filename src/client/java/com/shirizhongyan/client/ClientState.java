package com.shirizhongyan.client;

import com.shirizhongyan.network.ReverbStatePayload;

import com.shirizhongyan.network.NearbyReverbPayload;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端本地缓存的服务端同步状态（用于 HUD、侵蚀特效与选择界面）。
 */
public final class ClientState {
	public static int sanity = 500;
	/** 理智上限（基础 1000；激发之眼每次 +50，本世最多 10 次，即最多 1500） */
	public static int sanityMax = 500;
	public static final List<String> unlocked = new ArrayList<>();
	public static final List<String> active = new ArrayList<>();
	public static boolean halfBlind = false;
	public static boolean eternalNight = false;
	/** 失明状态：0=无 1=左眼黑 2=右眼黑 3=双眼黑 */
	public static int blindSide = 0;
	/** 嫁接数（嫁接生效期间已嫁接的回响数量，用于癫狂特效递增） */
	public static int graftCount = 0;
	/** 红字抖动提示剩余 tick（>0 时屏幕中央显示抖动红字） */
	public static int shakeTicks = 0;

	/** I 键界面中选中的回响 ID（O 键开关时发送给服务端） */
	public static String currentSelection = null;

	/** 当前世界中被打上「爆燃」烙印的实体网络 ID 集合（服务端同步） */
	public static final Set<Integer> baoranIds = new HashSet<>();

	/**
	 * 附近别人身上的回响（实体网络 id → {@code §b[嫁祸]}）。
	 *
	 * <p>只有开着灵视时服务端才会推这份数据；关掉灵视会收到一个空包，
	 * 这里随之清空——所以「本玩家没开灵视」和「这份表是空的」是同一件事，
	 * 渲染时不必再查一次权限。</p>
	 */
	public static final Map<Integer, String> nearbyReverbs = new ConcurrentHashMap<>();

	public static void setNearbyReverbs(List<NearbyReverbPayload.Entry> entries) {
		nearbyReverbs.clear();
		for (NearbyReverbPayload.Entry e : entries) {
			nearbyReverbs.put(e.entityId(), e.text());
		}
	}

	/** 下线时清场，免得下次进服的一瞬间闪出上个服务器的旧名字 */
	public static void clearNearbyReverbs() {
		nearbyReverbs.clear();
	}

	public static void setBaoranIds(List<Integer> ids) {
		baoranIds.clear();
		baoranIds.addAll(ids);
	}

	private ClientState() {
	}

	public static void update(ReverbStatePayload payload) {
		// 记录上一包生效列表，用于检测"新开启的回响"（开启后轮盘默认选中它）
		List<String> prevActive = new ArrayList<>(active);
		sanity = payload.sanity();
		sanityMax = payload.sanityMax();
		unlocked.clear();
		unlocked.addAll(payload.unlocked());
		active.clear();
		active.addAll(payload.active());
		halfBlind = payload.halfBlind();
		eternalNight = payload.eternalNight();
		blindSide = payload.blindSide();
		shakeTicks = payload.shakeTicks();
		graftCount = payload.graftCount();
		// 回响开启后，轮盘默认选中刚开启的这个回响
		if (!active.isEmpty()) {
			for (String id : active) {
				if (!prevActive.contains(id)) {
					currentSelection = id;
					break;
				}
			}
		}
	}
}
