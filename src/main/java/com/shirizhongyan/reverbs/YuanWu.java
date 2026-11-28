package com.shirizhongyan.reverbs;

import com.shirizhongyan.item.ModItems;
import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 原物（yuan_wu）的实体逻辑。
 *
 * 规则（V1.2 改订）：
 *  - 回响开启后，快捷栏第 1 格固定为一组（64 个）原石，随时自动补满；
 *  - 每放置 1 个原石方块，只扣 1 点理智，原石本身不减；
 *  - 回响结束 / 被破除 / 死亡 / 离开世界时，那组原石与「已经放下去的方块」一并消失；
 *  - 原本占着第 1 格的物品会被<b>收进保管栏</b>（见 {@link #STASH}），回响结束时再还回去：
 *    优先放回背包空格（第 1 格它是从这儿被顶掉的，优先还到第 1 格），实在没空格就丢在脚下；
 *    死亡时则直接在倒下的位置抛出，符合「死后掉落」的常规。
 *
 * 那组原石用的是专属物品 {@code yuan_wu_stone}（见 YuanWuStoneItem），
 * 而不是带 NBT 标记的普通原石——这样它天然无法和玩家自己的原石混在一起，
 * 也不会被塞进箱子后变成真原石。放置结算写在物品的 place() 里。
 */
public final class YuanWu {
	/** 快捷栏第 1 格（0 基下标） */
	public static final int SLOT = 0;
	/** 一组：64 */
	public static final int STACK = 64;
	/** 每放置 1 个方块的理智代价 */
	public static final int PLACE_COST = 1;
	/** 主背包槽位数（快捷栏 8 + 背包 27，不含盔甲与副手） */
	private static final int MAIN_SLOTS = 36;

	/**
	 * 已经放下去的幻石方块。与 {@link ReverbPlayerData} 一样只存内存、不跨存档持久化，
	 * 但会在玩家下线 / 服务器关闭时主动抹除，不把临时方块留在世界里。
	 */
	private static final Map<UUID, Set<Placed>> PLACED = new HashMap<>();

	/**
	 * 被原物顶掉的物品保管栏：UUID → 物品栈列表。
	 *
	 * <p>回响期间第 1 格属于原物，玩家塞进去的东西一律收进这里（不直接挪格子、也不当场丢地上），
	 * 等回响结束再原样还给玩家——有空格就放回背包，没空格才丢在脚下。
	 * 服务器关闭时也会先还给在线玩家，避免关服把东西吞了。</p>
	 */
	private static final Map<UUID, List<ItemStack>> STASH = new HashMap<>();

	private record Placed(ResourceKey<Level> dimension, BlockPos pos) {
	}

	private YuanWu() {
	}

	/** 造一组「原物之石」，附附魔光泽以便和真原石区分 */
	public static ItemStack phantom() {
		ItemStack stack = new ItemStack(ModItems.YUAN_WU_STONE, STACK);
		stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		return stack;
	}

	/** 判断是不是原物之石 */
	public static boolean isPhantom(ItemStack stack) {
		return !stack.isEmpty() && stack.is(ModItems.YUAN_WU_STONE);
	}

	// ==================== 生命周期 ====================

	/**
	 * 回响开启：把第 1 格腾空并换成一组原物之石。
	 * 原本放着的物品收进保管栏，回响结束时原样归还（见 {@link #returnStash}）。
	 */
	public static void onEnable(ServerPlayer player) {
		Adv.onYuanWu(player);
		Inventory inv = player.getInventory();
		ItemStack current = inv.getItem(SLOT);
		int held = 0;
		if (!current.isEmpty() && !isPhantom(current)) {
			inv.setItem(SLOT, ItemStack.EMPTY);
			stash(player, current);
			held = current.getCount();
		}
		inv.setItem(SLOT, phantom());
		inv.selected = SLOT;
		if (held > 0) {
			player.displayClientMessage(Component.literal("§7第 1 格的 " + held
					+ " 件物品已替你收好，原物散去时归还。"), false);
		}
		player.displayClientMessage(Component.literal("§7原物自虚空成形：第 1 格凝出一组原石，每放置一个额外消耗 1 点理智（另计每秒 3 点）。"), false);
	}

	/** 回响关闭 / 破除 / 死亡 / 登出：那组原石与已放下的方块一并消散，保管栏里的物品归还 */
	public static void onDisable(ServerPlayer player) {
		int items = purge(player);
		int blocks = vanishPlaced(player);
		int back = returnStash(player);
		if (items + blocks + back > 0) {
			player.displayClientMessage(Component.literal("§7原物自虚空而来，亦随回响散去：背包里的原石与放下的 "
					+ blocks + " 个方块一同消失" + (back > 0 ? "，你先前的 " + back + " 件物品已归还" : "")
					+ "。"), false);
		}
	}

	/** 清掉背包里所有原物之石（不动世界里的方块），返回清除数量 */
	public static int purge(ServerPlayer player) {
		Inventory inv = player.getInventory();
		int removed = 0;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (isPhantom(inv.getItem(i))) {
				inv.setItem(i, ItemStack.EMPTY);
				removed++;
			}
		}
		return removed;
	}

	// ==================== 已放置的方块 ====================

	/**
	 * 由原物之石的 place() 在真正放下一个方块后调用：记住它的维度与坐标，
	 * 等回响结束时一并抹除。
	 */
	public static void recordPlaced(ServerPlayer player, ServerLevel level, BlockPos pos) {
		if (!SanityManager.getData(player).activeReverbs.contains("yuan_wu")) {
			return;
		}
		PLACED.computeIfAbsent(player.getUUID(), u -> new LinkedHashSet<>())
				.add(new Placed(level.dimension(), pos.immutable()));
	}

	/**
	 * 抹除该玩家放下的所有幻石方块（无掉落）。只删仍然是原石的位置——
	 * 期间被玩家自己挖掉、替换成别的方块或被活塞推走的，一律不碰。
	 */
	public static int vanishPlaced(ServerPlayer player) {
		Set<Placed> set = PLACED.remove(player.getUUID());
		if (set == null || set.isEmpty()) {
			return 0;
		}
		return vanish(player.server, set);
	}

	/** 服务器关闭：把所有在线/离线玩家留下的临时方块清干净，在线玩家的保管栏先归还（免得关服吞物品） */
	public static void vanishAll(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			try {
				returnStash(player);
			} catch (Throwable ignored) {
			}
		}
		STASH.clear();
		for (Set<Placed> set : PLACED.values()) {
			vanish(server, set);
		}
		PLACED.clear();
	}

	private static int vanish(MinecraftServer server, Set<Placed> set) {
		int removed = 0;
		for (Placed p : set) {
			// 断线 / 关服路径下世界可能正在卸载，单格失败不能打断整条清理链
			try {
				ServerLevel level = server.getLevel(p.dimension());
				if (level == null || !level.isLoaded(p.pos())) {
					continue;
				}
				if (level.getBlockState(p.pos()).is(Blocks.STONE)) {
					level.removeBlock(p.pos(), false);
					removed++;
				}
			} catch (Throwable ignored) {
			}
		}
		return removed;
	}

	// ==================== 每刻维持 ====================

	/**
	 * 每刻维持：第 1 格永远是「一组」原物之石；
	 * 玩家把它拖到别的格子、塞进背包或副手，一律清掉。
	 */
	public static void enforce(ServerPlayer player) {
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			if (i != SLOT && isPhantom(inv.getItem(i))) {
				inv.setItem(i, ItemStack.EMPTY);
			}
		}
		ItemStack current = inv.getItem(SLOT);
		if (!isPhantom(current)) {
			// 第 1 格被换成了别的物品：先收进保管栏（回响结束时归还），再补上原物之石
			if (!current.isEmpty()) {
				inv.setItem(SLOT, ItemStack.EMPTY);
				stash(player, current);
			}
			inv.setItem(SLOT, phantom());
		} else if (current.getCount() != STACK) {
			inv.setItem(SLOT, phantom());
		}
	}

	/** 回响没开时也有兜底：残留的原物之石、残留的临时方块、没还完的保管栏一律清掉 */
	public static void cleanup(ServerPlayer player) {
		if (SanityManager.getData(player).activeReverbs.contains("yuan_wu")) {
			return;
		}
		purge(player);
		vanishPlaced(player);
		returnStash(player);
	}

	// ==================== 放置结算 ====================

	/**
	 * 由原物之石的 place() 在「真正放下一个方块」之后调用：
	 * 扣 1 点理智，并把那一组立刻补满。
	 */
	public static void charge(ServerPlayer player) {
		ReverbPlayerData data = SanityManager.getData(player);
		if (!data.activeReverbs.contains("yuan_wu")) {
			return;
		}
		data.sanity -= PLACE_COST;
		Inventory inv = player.getInventory();
		if (isPhantom(inv.getItem(inv.selected))) {
			inv.setItem(inv.selected, phantom());
		}
		if (isPhantom(player.getOffhandItem())) {
			inv.offhand.set(0, phantom());
		}
		SanityManager.syncState(player, data);
	}

	// ==================== 保管栏 ====================

	/** 把被顶掉的物品收进保管栏（不动背包、不丢地上），等回响结束再还 */
	private static void stash(ServerPlayer player, ItemStack stack) {
		if (stack.isEmpty()) {
			return;
		}
		STASH.computeIfAbsent(player.getUUID(), u -> new ArrayList<>()).add(stack.copy());
	}

	/**
	 * 归还保管栏里的全部物品：优先放回背包空格（第 1 格空着就还回第 1 格，它本来就是从那儿被顶掉的），
	 * 没空格就丢在脚下。
	 *
	 * <p>死亡结算时背包已经由原版散落过一轮了，这时候再往背包里塞等于「死后不掉落」，
	 * 所以倒下状态下直接抛在原地，跟随常规掉落。</p>
	 *
	 * @return 归还的件数
	 */
	private static int returnStash(ServerPlayer player) {
		List<ItemStack> list = STASH.remove(player.getUUID());
		if (list == null || list.isEmpty()) {
			return 0;
		}
		boolean dying = player.isDeadOrDying() || player.getHealth() <= 0.0F || player.isRemoved();
		int n = 0;
		for (ItemStack stack : list) {
			if (stack.isEmpty()) {
				continue;
			}
			if (dying || !putAnywhere(player, stack)) {
				player.drop(stack, false);
			}
			n += stack.getCount();
		}
		return n;
	}

	/**
	 * 把物品塞进背包第一个空格（含第 1 格）；成功返回 true。
	 *
	 * <p>只扫主背包 0~35（快捷栏 0~8 + 背包 9~35）——{@code getContainerSize()} 把盔甲 4 格与副手
	 * 也算在内（共 41），照那个范围找空格会把镐子塞进头盔槽，所以这里写死 36。</p>
	 */
	private static boolean putAnywhere(ServerPlayer player, ItemStack stack) {
		Inventory inv = player.getInventory();
		for (int i = 0; i < MAIN_SLOTS; i++) {
			if (inv.getItem(i).isEmpty()) {
				inv.setItem(i, stack);
				return true;
			}
		}
		return false;
	}
}
