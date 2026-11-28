package com.shirizhongyan.reverbs;

import com.shirizhongyan.network.MorphPayload;
import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.ShirizhongyanMod;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.phys.AABB;

import java.util.Map;
import java.util.UUID;

/**
 * 变形（化形 / 双生花）的统一管理器（v2.9.31，仅 Fabric）。
 *
 * <p>参考 Identity 模组的「变形」实现：把玩家当前要变成的生物类型按 UUID 记在
 * {@link MorphStates} 里，客户端据此渲染替身模型，服务端据此改碰撞箱、并让敌对生物不再索敌。
 * 化形与双生花共用同一套变形通道，谁后施展谁生效，各自到点只撤掉自己那一层。</p>
 */
public final class MorphManager {
	/** 提示前缀 */
	private static final String P = "§b";

	private MorphManager() {
	}

	/**
	 * 让玩家变形为 {@code type}，持续到 {@code until}（服务器 tick）。
	 *
	 * @param source 施展来源回响 id（"hua_xing" / "shuang_sheng_hua"）
	 */
	public static void apply(ServerPlayer player, ReverbPlayerData data, EntityType<?> type,
			long until, String source) {
		if (player == null || data == null || type == null) {
			return;
		}
		ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
		if (id == null) {
			return;
		}
		// 真实模型 + 真实碰撞箱已经取代了原来的「只放大体型」，把旧的 scale 摘掉避免二次缩放
		HuaXing.removeScale(player);
		data.morphType = id.toString();
		data.morphUntil = until;
		data.morphSource = source;
		MorphStates.set(player.getUUID(), id);
		player.refreshDimensions();
		ShirizhongyanMod.LOGGER.info("[morph] {} 服务端尺寸切换 → {}（{}×{}）",
				player.getGameProfile().getName(), id.getPath(),
				String.format("%.2f", player.getBbWidth()), String.format("%.2f", player.getBbHeight()));
		broadcast(player);
	}

	/** 撤掉变形，恢复玩家自己的模型与碰撞箱 */
	public static void clear(ServerPlayer player, ReverbPlayerData data) {
		if (player == null) {
			return;
		}
		if (data != null) {
			data.morphType = "";
			data.morphUntil = 0;
			data.morphSource = "";
		}
		MorphStates.clear(player.getUUID());
		HuaXing.removeScale(player);
		player.refreshDimensions();
		broadcast(player);
	}

	/** 变形是否属于 {@code source} 这一层 */
	public static boolean ownedBy(ReverbPlayerData data, String source) {
		return data != null && source != null && source.equals(data.morphSource);
	}

	/** 每刻维护：到点复原；敌对生物若还盯着变形玩家，强制放弃目标 */
	public static void tick(ServerPlayer player, ReverbPlayerData data, long now) {
		if (data.morphUntil > 0 && now > data.morphUntil) {
			String old = data.morphType;
			clear(player, data);
			if (!old.isEmpty()) {
				player.displayClientMessage(Component.literal("§7变形散去，你重回自己的躯壳。"), true);
			}
		}
		// 兜底：变形为敌对生物期间，附近已经锁定玩家的敌对生物每半秒被强制清一次目标
		// （MobTargetMixin 拦的是「新索敌」，这里补「旧仇恨」）
		if (now % 10 == 0 && MorphStates.isHostileMorph(player.getUUID())
				&& !data.activeReverbs.isEmpty()) {
			dropHostileTargets(player);
			angerGolems(player);
		}
		// 尺寸自愈：其它模组改 Pose / 换维度时碰撞箱可能被打回玩家尺寸，每 5 tick 校一次
		if (!data.morphType.isEmpty() && now % 5 == 0) {
			EntityDimensions want = player.getDimensions(player.getPose());
			if (Math.abs(want.width() - player.getBbWidth()) > 0.01F
					|| Math.abs(want.height() - player.getBbHeight()) > 0.01F) {
				player.refreshDimensions();
			}
		}
	}

	/** 让周围 32 格的敌对生物忘掉这个玩家 */
	private static void dropHostileTargets(ServerPlayer player) {
		AABB box = player.getBoundingBox().inflate(32.0D);
		for (Mob mob : player.serverLevel().getEntitiesOfClass(Mob.class, box)) {
			if (mob.getTarget() == player && MorphStates.isHostileType(mob.getType())) {
				mob.setTarget(null);
			}
		}
	}

	/**
	 * 反过来的一层：铁傀儡 / 雪傀儡这类「专门打怪」的傀儡，原本靠
	 * {@code NearestAttackableTargetGoal<Monster>} 索敌，而玩家不是 {@code Monster} 实例，
	 * 所以变成僵尸也不会被它们盯上。这里每半秒把敌对形态的玩家直接写成它们的目标，
	 * 让「伪装成怪」也有代价——真怪不打你，但守卫会打你。
	 */
	private static void angerGolems(ServerPlayer player) {
		AABB box = player.getBoundingBox().inflate(16.0D);
		for (Mob mob : player.serverLevel().getEntitiesOfClass(Mob.class, box)) {
			if (!(mob instanceof IronGolem) && !(mob instanceof SnowGolem)) {
				continue;
			}
			if (mob.getTarget() == player) {
				continue;
			}
			if (!mob.canAttackType(player.getType())) {
				continue;
			}
			mob.setTarget(player);
		}
	}

	/** 广播某个玩家的变形状态（空类型 = 复原） */
	public static void broadcast(ServerPlayer player) {
		if (player == null || player.server == null) {
			return;
		}
		ResourceLocation id = MorphStates.get(player.getUUID());
		MorphPayload payload = new MorphPayload(player.getUUID(), id == null ? "" : id.toString());
		for (ServerPlayer other : player.server.getPlayerList().getPlayers()) {
			ServerPlayNetworking.send(other, payload);
		}
	}

	/** 新玩家进服时，把当前所有变形中的玩家状态补发给他 */
	public static void syncTo(ServerPlayer joiner) {
		if (joiner == null || joiner.server == null) {
			return;
		}
		MinecraftServer server = joiner.server;
		for (Map.Entry<UUID, ResourceLocation> entry : MorphStates.all().entrySet()) {
			if (entry.getKey().equals(joiner.getUUID())) {
				continue;
			}
			ServerPlayNetworking.send(joiner,
					new MorphPayload(entry.getKey(), entry.getValue().toString()));
		}
		// 自己若正在变形（重连），也补一包给自己
		ResourceLocation own = MorphStates.get(joiner.getUUID());
		if (own != null) {
			ServerPlayNetworking.send(joiner, new MorphPayload(joiner.getUUID(), own.toString()));
		}
	}

	/** 变形目标名（用于提示语） */
	public static String morphName(ServerPlayer player) {
		EntityType<?> type = MorphStates.typeOf(player.getUUID());
		return type == null ? "" : type.getDescription().getString();
	}

	/** 供扩展用：把一只生物的整体外形套到玩家身上 */
	public static void applyLiving(ServerPlayer player, ReverbPlayerData data, LivingEntity target,
			long until, String source) {
		if (target != null) {
			apply(player, data, target.getType(), until, source);
		}
	}

	/** 是否已变形（任意来源） */
	public static boolean isMorphed(ServerPlayer player) {
		return player != null && MorphStates.get(player.getUUID()) != null;
	}

	/** 清理提示语用 */
	public static String prefix() {
		return P;
	}
}
