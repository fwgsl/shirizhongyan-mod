package com.shirizhongyan.reverbs;

import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

/**
 * V1.2 改订第 11 条「化形」（v2.9.31，仅 Fabric）。
 *
 * <p>轮盘「拟态」取准星所指生物（16 格内）的<b>外形与身体</b>：服务端把玩家当前形态记进
 * {@link MorphStates}，客户端按该生物类型构造一个「替身实体」，在 {@code PlayerRenderer}
 * 渲染时把玩家模型整个换成替身模型的渲染（原理参考 Identity 模组的变形），碰撞箱与视线高度
 * 也换成目标生物的尺寸。不复制它的任何能力、属性与血量。</p>
 *
 * <p>变成敌对生物（僵尸、骷髅、苦力怕等）后，周围的敌对生物不再索敌玩家（见
 * {@code MobTargetMixin}）。持续 60 秒，再用一次可换个目标，回响结束 / 死亡 / 登出立即复原。</p>
 */
public final class HuaXing {
	/** 持续时间：60 秒 */
	public static final long DURATION = 1200L;
	/** 体型修饰符 id：化形与双生花共用同一个，避免两层叠着放大 */
	public static final ResourceLocation BODY_SCALE =
			ResourceLocation.fromNamespaceAndPath("shirizhongyan", "body_scale");
	/** 每次拟态的额外理智 */
	public static final int COST = 10;

	private HuaXing() {
	}

	public static void morph(ServerPlayer player, ReverbPlayerData data) {
		if (!data.activeReverbs.contains("hua_xing")) {
			player.displayClientMessage(Component.literal("§7唯有化形在身，方能借他人之形。"), true);
			return;
		}
		Entity target = NuoYi.findLookTarget(player);
		if (target == null || target instanceof ServerPlayer) {
			player.displayClientMessage(Component.literal("§7准星所指并无可借形的生物。"), true);
			return;
		}
		long until = player.server.getTickCount() + DURATION;
		data.huaXingType = BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()).toString();
		data.huaXingUntil = until;
		MorphManager.apply(player, data, target.getType(), until, "hua_xing");
		SanityManager.spendExtra(player, COST);
		String tail = MorphStates.isHostileMorph(player.getUUID())
				? "，敌对生物已把你当作同类" : "";
		Adv.onMorph(player);
		player.displayClientMessage(Component.literal("§b你变成了「" + target.getName().getString()
				+ "」" + tail + "，60 秒后复原（理智 -" + COST + "）。"), true);
	}

	public static void tick(ServerPlayer player, ReverbPlayerData data) {
		if (data.huaXingUntil > 0 && player.server.getTickCount() > data.huaXingUntil) {
			data.huaXingType = "";
			data.huaXingUntil = 0;
			if (MorphManager.ownedBy(data, "hua_xing")) {
				MorphManager.clear(player, data);
			}
		}
	}

	/** 回响结束 / 死亡 / 登出：抹掉变形与记录 */
	public static void clear(ServerPlayer player, ReverbPlayerData data) {
		if (player != null) {
			removeScale(player);
		}
		if (data != null) {
			data.huaXingType = "";
			data.huaXingUntil = 0;
			if (player != null && MorphManager.ownedBy(data, "hua_xing")) {
				MorphManager.clear(player, data);
			}
		}
	}

	/** 目标身高相对玩家 1.8 格的倍率，夹在 0.4~3.0 之间（避免蠹虫级别看不见、Boss 级卡地形） */
	public static float scaleFor(Entity target) {
		float raw = target.getBbHeight() / 1.8F;
		return Math.max(0.4F, Math.min(3.0F, raw));
	}

	/** 体型 = 1 + 修饰值（ADD_MULTIPLIED_BASE），先移除旧值再添加 */
	public static void applyScale(ServerPlayer player, float scale) {
		AttributeInstance attr = player.getAttribute(Attributes.SCALE);
		if (attr == null) {
			return;
		}
		attr.removeModifier(BODY_SCALE);
		attr.addTransientModifier(new AttributeModifier(BODY_SCALE, scale - 1.0D,
				AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
	}

	public static void removeScale(ServerPlayer player) {
		AttributeInstance attr = player.getAttribute(Attributes.SCALE);
		if (attr != null) {
			attr.removeModifier(BODY_SCALE);
		}
	}
}
