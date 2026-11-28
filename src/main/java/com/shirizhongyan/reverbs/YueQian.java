package com.shirizhongyan.reverbs;

import com.shirizhongyan.network.YueQianNamePayload;
import com.shirizhongyan.network.YueQianScreenPayload;
import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * V1.2 改订第 6 条「跃迁」（仅 Fabric，v2.9.26；2.9.28 补送离与同位置判定）。
 *
 * <p>技能轮盘里三项：「刻点」记录当前位置（action 12），「跃迁」打开刻点界面（action 13），
 * 「送离」选中准星所指生物后打开刻点界面（action 15）；界面点某一条发 action 14，
 * reverbId 为序号，送离模式带前缀 e。</p>
 *
 * <p>刻点最多 6 个，满了覆盖最旧的；每次真正发生位移才扣 15 点理智并进入 3 秒冷却，
 * 可跨维度。<b>目标本来就在该刻点上时不消耗理智、不进冷却</b>。
 * 刻点只存在内存，不写入存档，回响结束 / 死亡 / 登出即消散。</p>
 */
public final class YueQian {
	public static final int MAX_POINTS = 6;
	public static final int COST = 15;
	public static final long COOLDOWN = 60L;
	/** 送离挂起时长：30 秒 */
	public static final long PENDING_TICKS = 600L;

	private YueQian() {
	}

	/** 名字最长 16 个字符，去掉分隔符与控制字符，避免破坏行格式 */
	public static final int NAME_MAX = 16;

	/** 刻点线格式：维度| x | y | z | yaw | pitch | 名字（名字可为空） */
	private record Point(ResourceLocation dim, double x, double y, double z, float yaw, float pitch,
			String name) {		String encode() {
			return dim + "|" + x + "|" + y + "|" + z + "|" + yaw + "|" + pitch + "|" + name;
		}

		Point withName(String newName) {
			return new Point(dim, x, y, z, yaw, pitch, sanitize(newName));
		}

		static Point decode(String line) {
			String[] a = line.split("\\|", -1);
			if (a.length < 6) {
				return null;
			}
			try {
				ResourceLocation loc = ResourceLocation.tryParse(a[0]);
				if (loc == null) {
					return null;
				}
				return new Point(loc, Double.parseDouble(a[1]), Double.parseDouble(a[2]),
						Double.parseDouble(a[3]), Float.parseFloat(a[4]), Float.parseFloat(a[5]),
						a.length >= 7 ? sanitize(a[6]) : "");
			} catch (NumberFormatException e) {
				return null;
			}
		}
	}

	/** 清掉竖线与换行（行内分隔符）与不可见控制字符，并截到 NAME_MAX */
	public static String sanitize(String raw) {
		if (raw == null) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < raw.length() && sb.length() < NAME_MAX; i++) {
			char c = raw.charAt(i);
			if (c == '|' || c == '\n' || c == '\r' || c < ' ') {
				continue;
			}
			sb.append(c);
		}
		return sb.toString().trim();
	}

	public static void onEnable(ServerPlayer player, ReverbPlayerData data) {
		data.yueQianPoints.clear();
		clearPending(data);
	}

	public static void onDisable(ServerPlayer player, ReverbPlayerData data) {
		data.yueQianPoints.clear();
		clearPending(data);
	}

	public static void clear(ReverbPlayerData data) {
		data.yueQianPoints.clear();
		clearPending(data);
	}

	private static void clearPending(ReverbPlayerData data) {
		data.yueQianPendingEntity = -1;
		data.yueQianPendingUntil = 0;
		data.yueQianPendingPoint = "";
	}

	/** action 12：记下当前位置 */
	public static void recordPoint(ServerPlayer player) {
		ReverbPlayerData data = SanityManager.getData(player);
		if (!data.activeReverbs.contains("yue_qian")) {
			player.displayClientMessage(Component.literal("§7唯有跃迁在身，方能留下刻点。"), true);
			return;
		}
		Point p = new Point(player.serverLevel().dimension().location(),
				player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(), "");
		// 已满 6 个：不再自动顶掉最旧的一个，而是让玩家自己挑一处替换
		if (data.yueQianPoints.size() >= MAX_POINTS) {
			data.yueQianPendingPoint = p.encode();
			player.displayClientMessage(Component.literal(String.format(
					"§b刻点已满 %d 个，选一处用新刻点（%s）替下。", MAX_POINTS, shortDim(p.dim()))), true);
			ServerPlayNetworking.send(player, new YueQianScreenPayload(
					String.join("\n", data.yueQianPoints), false, true));
			return;
		}
		data.yueQianPoints.add(p.encode());
		int index = data.yueQianPoints.size() - 1;
		player.displayClientMessage(Component.literal(String.format(
				"§b刻点 %d 已记下（%s），可为它起个名字。", index + 1, shortDim(p.dim()))), true);
		// 记完立刻弹命名框：直接回车即用默认名，按 ESC 跳过
		ServerPlayNetworking.send(player, new YueQianNamePayload(
				String.join("\n", data.yueQianPoints), index, "", false, false));
	}

	/** action 20：把满 6 个时暂存的新刻点写到玩家选中的那一处 */
	public static void replaceAt(ServerPlayer player, String indexText) {
		ReverbPlayerData data = SanityManager.getData(player);
		if (!data.activeReverbs.contains("yue_qian")) {
			return;
		}
		if (data.yueQianPendingPoint.isEmpty()) {
			player.displayClientMessage(Component.literal("§7没有待替换的刻点。"), true);
			return;
		}
		int index;
		try {
			index = Integer.parseInt(indexText);
		} catch (NumberFormatException | NullPointerException e) {
			return;
		}
		if (index < 0 || index >= data.yueQianPoints.size()) {
			return;
		}
		Point incoming = Point.decode(data.yueQianPendingPoint);
		if (incoming == null) {
			data.yueQianPendingPoint = "";
			return;
		}
		data.yueQianPoints.set(index, incoming.encode());
		data.yueQianPendingPoint = "";
		data.yueQianPendingEntity = -1;
		data.yueQianPendingUntil = 0;
		player.displayClientMessage(Component.literal("§b刻点 " + (index + 1) + " 已换成（"
				+ shortDim(incoming.dim()) + "），可为它起个名字。"), true);
		ServerPlayNetworking.send(player, new YueQianNamePayload(
				String.join("\n", data.yueQianPoints), index, "", false, false));
	}

	/** action 17：改某个刻点的名字；reverbId 形如「序号 \u0001 旗标 \u0001 名字」 */
	public static void rename(ServerPlayer player, String payloadText) {
		ReverbPlayerData data = SanityManager.getData(player);
		if (!data.activeReverbs.contains("yue_qian") || payloadText == null) {
			return;
		}
		String[] parts = payloadText.split("\u0001", -1);
		if (parts.length < 3) {
			return;
		}
		int index;
		try {
			index = Integer.parseInt(parts[0]);
		} catch (NumberFormatException e) {
			return;
		}
		if (index < 0 || index >= data.yueQianPoints.size()) {
			return;
		}
		String flags = parts[1];
		boolean fromList = flags.length() > 0 && flags.charAt(0) == '1';
		boolean entityMode = flags.length() > 1 && flags.charAt(1) == '1';
		Point p = Point.decode(data.yueQianPoints.get(index));
		if (p == null) {
			return;
		}
		Point named = p.withName(parts[2]);
		data.yueQianPoints.set(index, named.encode());
		player.displayClientMessage(Component.literal("§b刻点 " + (index + 1) + " 已命名为「"
				+ displayName(named.name(), index) + "」。"), true);
		// 从列表页进来改名的，改完把列表原样送回，省得再按一次轮盘
		if (fromList) {
			ServerPlayNetworking.send(player, new YueQianScreenPayload(
					String.join("\n", data.yueQianPoints), entityMode, false));
		}
	}

	/** 展示名：自定为空时退回「刻点 N」 */
	public static String displayName(String name, int index) {
		return name == null || name.isBlank() ? "刻点 " + (index + 1) : name;
	}

	/** action 13：把刻点列表发给客户端，打开「传送自己」界面 */
	public static void openScreen(ServerPlayer player) {
		ReverbPlayerData data = SanityManager.getData(player);
		if (!data.activeReverbs.contains("yue_qian")) {
			player.displayClientMessage(Component.literal("§7唯有跃迁在身，方能穿行刻点。"), true);
			return;
		}
		clearPending(data);
		ServerPlayNetworking.send(player,
				new YueQianScreenPayload(String.join("\n", data.yueQianPoints), false, false));
	}

	/** action 15：选中准星所指生物，打开「送离」界面，之后点刻点把它送过去 */
	public static void selectEntity(ServerPlayer player) {
		ReverbPlayerData data = SanityManager.getData(player);
		if (!data.activeReverbs.contains("yue_qian")) {
			player.displayClientMessage(Component.literal("§7唯有跃迁在身，方能送离他物。"), true);
			return;
		}
		Entity target = NuoYi.findLookTarget(player);
		if (target == null) {
			clearPending(data);
			player.displayClientMessage(Component.literal("§7准星所指并无可以送离的生物。"), true);
			return;
		}
		data.yueQianPendingEntity = target.getId();
		data.yueQianPendingUntil = player.server.getTickCount() + PENDING_TICKS;
		player.displayClientMessage(Component.literal("§b已选中 " + target.getName().getString()
				+ "，选一处刻点把它送过去。"), true);
		ServerPlayNetworking.send(player,
				new YueQianScreenPayload(String.join("\n", data.yueQianPoints), true, false));
	}

	/** action 14：按序号传送；reverbId 带前缀 e 表示送离准星选中的生物 */
	public static void teleport(ServerPlayer player, String indexText) {
		ReverbPlayerData data = SanityManager.getData(player);
		if (!data.activeReverbs.contains("yue_qian")) {
			return;
		}
		boolean entityMode = indexText != null && indexText.startsWith("e");
		String num = entityMode ? indexText.substring(1) : indexText;
		int index;
		try {
			index = Integer.parseInt(num);
		} catch (NumberFormatException | NullPointerException e) {
			return;
		}
		if (index < 0 || index >= data.yueQianPoints.size()) {
			return;
		}
		long now = player.server.getTickCount();
		Point p = Point.decode(data.yueQianPoints.get(index));
		if (p == null) {
			return;
		}
		ServerLevel dest = player.server.getLevel(ResourceKey.create(Registries.DIMENSION, p.dim()));
		if (dest == null) {
			player.displayClientMessage(Component.literal("§7那处刻点已不在世间。"), true);
			return;
		}

		Entity subject = player;
		if (entityMode) {
			if (data.yueQianPendingEntity < 0 || now > data.yueQianPendingUntil) {
				clearPending(data);
				player.displayClientMessage(Component.literal("§7待送离的目标已消散。"), true);
				return;
			}
			Entity e = player.serverLevel().getEntity(data.yueQianPendingEntity);
			if (e == null || !e.isAlive() || e.isRemoved()) {
				clearPending(data);
				player.displayClientMessage(Component.literal("§7待送离的目标已消散。"), true);
				return;
			}
			subject = e;
		}

		// 目标本来就在刻点上：不扣理智、不进冷却，也不刷屏位移
		if (samePlace(subject, dest, p)) {
			clearPending(data);
			player.displayClientMessage(Component.literal("§7本就在此处，未消耗理智。"), true);
			return;
		}

		if (now - data.yueQianLastTeleport < COOLDOWN) {
			player.displayClientMessage(Component.literal("§7刻点尚未稳定。"), true);
			return;
		}
		if (data.sanity < COST) {
			player.displayClientMessage(Component.literal("§7理智不足以跃迁。"), true);
			return;
		}

		data.sanity -= COST;
		data.yueQianLastTeleport = now;
		if (entityMode) {
			subject.teleportTo(dest, p.x(), p.y(), p.z(),
					Collections.<RelativeMovement>emptySet(), p.yaw(), p.pitch());
			player.displayClientMessage(Component.literal("§b" + subject.getName().getString()
					+ " 已被送往「" + displayName(p.name(), index) + "」（理智 -" + COST + "）。"), true);
		} else {
			player.teleportTo(dest, p.x(), p.y(), p.z(), p.yaw(), p.pitch());
			Adv.onTeleport(player);
			player.displayClientMessage(Component.literal("§b跃迁至「" + displayName(p.name(), index)
					+ "」（理智 -" + COST + "）。"), true);
		}
		clearPending(data);
		SanityManager.syncState(player, data);
	}

	/** 同维度且目标位置与刻点相差不到 0.5 格即视为「同一位置」 */
	private static boolean samePlace(Entity entity, ServerLevel dest, Point p) {
		if (!entity.level().dimension().equals(dest.dimension())) {
			return false;
		}
		return entity.position().distanceToSqr(new Vec3(p.x(), p.y(), p.z())) < 0.25;
	}

	/** 界面用的可读维度名（只取路径末段，避免出现长命名空间） */
	public static String shortDim(ResourceLocation dim) {
		String s = dim.getPath();
		return s.isEmpty() ? dim.toString() : s;
	}

	/** 供界面按行解析，返回每条的展示文本：序号. 名字 · 维度 (x, y, z) */
	public static List<String> displayLines(String data) {
		List<String> out = new ArrayList<>();
		if (data == null || data.isEmpty()) {
			return out;
		}
		int i = 1;
		for (String line : data.split("\n")) {
			Point p = Point.decode(line);
			if (p == null) {
				continue;
			}
			String name = displayName(p.name(), i - 1);
			if (name.length() > 10) {
				name = name.substring(0, 10) + "…";
			}
			out.add(String.format("%d. %s · %s (%d, %d, %d)", i++, name, shortDim(p.dim()),
					(int) p.x(), (int) p.y(), (int) p.z()));
		}
		return out;
	}

	/** 界面「改名」按钮取当前名字用；越界或空行返回空串 */
	public static String nameAt(String data, int index) {
		if (data == null || data.isEmpty()) {
			return "";
		}
		String[] rows = data.split("\n");
		if (index < 0 || index >= rows.length) {
			return "";
		}
		Point p = Point.decode(rows[index]);
		return p == null ? "" : p.name();
	}
}
