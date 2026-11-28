package com.shirizhongyan.reverbs;

import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.sanity.ReverbPlayerData;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 致富（zhi_fu）的实体逻辑 —— V1.2 改订第 3 条，仅 Fabric 端。
 *
 * 持续期间每秒在身边 3 格内凝出一份矿物掉落物：
 *  - 稀有度按权重递进，越稀有，额外扣除的理智越多；
 *  - 额外理智与每秒基础消耗叠加，掉出来的东西不消耗背包材料；
 *  - 本次开启累计份数只用于提示，关闭即清空，不写入存档。
 *
 * 权重共 1000 份，与核对稿的百分比一一对应：
 * 煤 400 / 粗铜 250 / 粗铁 180 / 粗金 90 / 绿宝石 50 / 钻石 20 / 合金碎片 9 / 合金锭 1。
 *
 * <p>v2.9.22 平衡：额外消耗整体上调并拉开档差（2~20 点），使「越稀有越贵」
 * 真正体现在理智条上；平均约 3.1 点/秒，连同每秒基础 4 点约 7.1 点/秒。
 * 这里不走 {@code SanityManager.spendExtra} 的封顶通道——每秒只结算一次，
 * 不存在「按目标数量滚雪球」的失控，保留稀有物落地时的那一记重扣。</p>
 */
public final class ZhiFu {
	/** 掉落表：物品、权重（总和 1000）、额外理智、名称、提示色 */
	private record Ore(net.minecraft.world.item.Item item, int weight, int sanityCost,
					   String label, String color) {
	}

	private static final List<Ore> TABLE = List.of(
			new Ore(Items.COAL, 400, 2, "煤炭", "§7"),
			new Ore(Items.RAW_COPPER, 250, 2, "粗铜", "§6"),
			new Ore(Items.RAW_IRON, 180, 3, "粗铁", "§f"),
			new Ore(Items.RAW_GOLD, 90, 5, "粗金", "§e"),
			new Ore(Items.EMERALD, 50, 8, "绿宝石", "§a"),
			new Ore(Items.DIAMOND, 20, 12, "钻石", "§b"),
			new Ore(Items.NETHERITE_SCRAP, 9, 16, "下界合金碎片", "§5"),
			new Ore(Items.NETHERITE_INGOT, 1, 20, "下界合金锭", "§d")
	);

	/** 本次开启已凝出的份数（仅用于提示，登出/关闭即清） */
	private static final Map<UUID, Integer> DROPPED = new HashMap<>();

	private ZhiFu() {
	}

	public static void onEnable(ServerPlayer player, ReverbPlayerData data) {
		DROPPED.put(player.getUUID(), 0);
		player.displayClientMessage(Component.literal(
				"§e致富已启：矿物自虚空中凝出，越稀有，从你身上取走的理智越多。"), false);
	}

	public static void onDisable(ServerPlayer player, ReverbPlayerData data) {
		Integer n = DROPPED.remove(player.getUUID());
		if (n != null && n > 0) {
			player.displayClientMessage(Component.literal(
					"§7致富散去，本轮共凝出 " + n + " 份矿物。"), false);
		}
	}

	/** 由 ReverbEffects.tick 每秒调用一次 */
	public static void tick(ServerPlayer player, ReverbPlayerData data) {
		ServerLevel level = player.serverLevel();
		Ore ore = roll(player.getRandom().nextInt(1000));
		double dx = (player.getRandom().nextDouble() - 0.5) * 6.0;
		double dz = (player.getRandom().nextDouble() - 0.5) * 6.0;
		double x = player.getX() + dx;
		double y = player.getY() + 1.2;
		double z = player.getZ() + dz;

		ItemEntity drop = new ItemEntity(level, x, y, z, new ItemStack(ore.item()));
		drop.setPickUpDelay(10);
		drop.setDeltaMovement(0, 0.12, 0);
		level.addFreshEntity(drop);
		if (ore.item() == Items.NETHERITE_INGOT) {
			Adv.onZhiFuNetherite(player);
		}

		data.sanity -= ore.sanityCost();
		int n = DROPPED.merge(player.getUUID(), 1, Integer::sum);
		if (ore.weight() <= 20) {
			level.playSound(null, x, y, z, SoundEvents.PLAYER_LEVELUP,
					SoundSource.PLAYERS, 0.6f, 1.4f);
		}
		player.displayClientMessage(Component.literal(String.format(
				"§e致富：%s%s§e ×1 · 额外理智 -%d · 本轮第 %d 份",
				ore.color(), ore.label(), ore.sanityCost(), n)), true);
	}

	private static Ore roll(int r) {
		int acc = 0;
		for (Ore ore : TABLE) {
			acc += ore.weight();
			if (r < acc) {
				return ore;
			}
		}
		return TABLE.get(0);
	}

	/** 登出时清掉提示计数 */
	public static void onLogout(UUID uid) {
		DROPPED.remove(uid);
	}
}
