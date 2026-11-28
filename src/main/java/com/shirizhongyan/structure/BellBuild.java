package com.shirizhongyan.structure;

import com.shirizhongyan.ShirizhongyanMod;
import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 巧物：消耗一批材料，在原地「折」出一座完整的残响之钟。
 *
 * <p>这是巨钟的第二条来路。自然生成一座世界只有四座（见 {@link BellLimit}），
 * 但它们撒在野外、找起来费劲；巧物这条路是把钟搬到自家院子里——代价是一整箱材料。
 * 手工造的钟不占那四个名额。</p>
 *
 * <p>材料表只是「象征性折算」：整座钟有八百多块，逐块收不现实，也没人会为了造座钟去挖九组铜。
 * 这里取的是钟的骨架与钟体——铜、深色橡木、石砖，外加显示屏那点铁与红石。</p>
 */
public final class BellBuild {
	public static final int ACTION = 23;

	/** 两次造钟之间的最短间隔（60 秒） */
	private static final long COOLDOWN = 1200L;

	/** 材料清单：按「钟上真正用得最多的那几样」折算 */
	public static final Map<Item, Integer> MATERIALS = new LinkedHashMap<>();

	static {
		MATERIALS.put(Items.COPPER_BLOCK, 64);            // 钟体
		MATERIALS.put(Items.STRIPPED_DARK_OAK_LOG, 32);   // 骨架立柱
		MATERIALS.put(Items.DARK_OAK_LOG, 24);            // 横梁
		MATERIALS.put(Items.STONE_BRICKS, 32);            // 台面与地基
		MATERIALS.put(Items.IRON_BLOCK, 8);               // 格栅
		MATERIALS.put(Items.REDSTONE_BLOCK, 4);           // 显示屏核心
		MATERIALS.put(Items.GLOWSTONE, 4);                // 显示屏背光
		MATERIALS.put(Items.DARK_OAK_FENCE, 8);           // 护栏
	}

	private static long lastBuild = -COOLDOWN;

	private BellBuild() {
	}

	/** 背包里的材料够不够造一座（客户端用它决定技能栏里显不显示这一项） */
	public static boolean hasMaterials(net.minecraft.world.entity.player.Player player) {
		if (player == null) {
			return false;
		}
		for (Map.Entry<Item, Integer> e : MATERIALS.entrySet()) {
			if (count(player, e.getKey()) < e.getValue()) {
				return false;
			}
		}
		return true;
	}

	/** 还差什么（材料不齐时给一句人话，而不是「材料不足」四个字） */
	private static String missing(net.minecraft.world.entity.player.Player player) {
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<Item, Integer> e : MATERIALS.entrySet()) {
			int have = count(player, e.getKey());
			if (have < e.getValue()) {
				if (sb.length() > 0) {
					sb.append("、");
				}
				sb.append(e.getKey().getDescription().getString())
						.append(" ").append(e.getValue() - have).append(" 个");
			}
		}
		return sb.toString();
	}

	private static int count(net.minecraft.world.entity.player.Player player, Item item) {
		int n = 0;
		for (ItemStack st : player.getInventory().items) {
			if (st.is(item)) {
				n += st.getCount();
			}
		}
		// 副手也算
		ItemStack off = player.getOffhandItem();
		if (off.is(item)) {
			n += off.getCount();
		}
		return n;
	}

	/** 技能轮盘「造钟」：把材料折成一座钟 */
	public static void tryBuild(ServerPlayer player) {
		if (!SanityManager.peekActiveReverbs(player).contains("qiao_wu")) {
			say(player, "§7巧物尚未回响，铜与木在你手里只是铜与木。");
			return;
		}
		if (!hasMaterials(player)) {
			say(player, "§c材料还不够——还缺 " + missing(player) + "。");
			return;
		}
		ServerLevel level = player.serverLevel();
		long now = level.getGameTime();
		if (now - lastBuild < COOLDOWN) {
			long left = (COOLDOWN - (now - lastBuild)) / 20L;
			say(player, "§7手上的活还没收拾干净，再等 " + Math.max(1, left) + " 秒。");
			return;
		}

		BlockPos origin = targetOrigin(player);
		if (origin == null) {
			say(player, "§c这里放不下一座钟——找一片开阔地，对着地面用。");
			return;
		}
		if (!fits(level, origin)) {
			say(player, "§c这里塞不下。钟有十三格宽、二十四格高，得找块空地。");
			return;
		}

		StructureTemplate template = level.getStructureManager()
				.get(ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "echo_bell"))
				.orElse(null);
		if (template == null) {
			say(player, "§c钟的图纸丢了（结构文件缺失）。");
			return;
		}

		consume(player);
		template.placeInWorld(level, origin, origin, new StructurePlaceSettings(), level.random, Block.UPDATE_CLIENTS);
		lastBuild = now;
		say(player, "§b铜与木在你指间折起，一层压一层——钟立起来了。");
		level.playSound(null, origin, net.minecraft.sounds.SoundEvents.BELL_RESONATE,
				net.minecraft.sounds.SoundSource.BLOCKS, 2.0f, 0.6f);
	}

	/**
	 * 钟该立在哪：准星指着的地面，原点要往回退六格——钟的中心在模板的 (6, *, 6)。
	 *
	 * <p>y 再退一格，是因为模板 y=0 那层是地基，退一格才能让地基和地面吃平，
	 * 而不是整座钟浮在地面之上。</p>
	 */
	private static BlockPos targetOrigin(ServerPlayer player) {
		HitResult hit = player.pick(12.0, 0.0f, false);
		BlockPos base;
		if (hit.getType() == HitResult.Type.BLOCK && hit instanceof BlockHitResult bhr) {
			base = bhr.getBlockPos().relative(bhr.getDirection());
		} else {
			base = player.blockPosition().relative(player.getDirection(), 8);
		}
		if (!player.serverLevel().isLoaded(base)) {
			return null;
		}
		return base.offset(-6, -1, -6);
	}

	/**
	 * 这块地放不放得下：模板 13×24×13，其中两成是实心方块（钟体、骨架）。
	 *
	 * <p>判定的是「除了模板自己那两成，还有没有别的实心块占着位置」。所以基准线放在 30%：
	 * 空地大约是 20%（模板自己的方块），长满树的林地会明显超过。</p>
	 */
	private static boolean fits(ServerLevel level, BlockPos origin) {
		int solid = 0;
		int total = 0;
		for (int y = 2; y < 24; y++) {
			for (int x = 0; x < 13; x++) {
				for (int z = 0; z < 13; z++) {
					BlockPos p = origin.offset(x, y, z);
					if (!level.isLoaded(p)) {
						return false;
					}
					BlockState st = level.getBlockState(p);
					total++;
					if (!st.isAir() && st.getFluidState().isEmpty() && !st.canBeReplaced()) {
						solid++;
					}
				}
			}
		}
		return total == 0 || solid < total * 0.30;
	}

	private static void consume(net.minecraft.world.entity.player.Player player) {
		for (Map.Entry<Item, Integer> e : MATERIALS.entrySet()) {
			int need = e.getValue();
			for (int i = 0; i < player.getInventory().items.size() && need > 0; i++) {
				ItemStack st = player.getInventory().items.get(i);
				if (!st.is(e.getKey())) {
					continue;
				}
				int take = Math.min(need, st.getCount());
				st.shrink(take);
				need -= take;
			}
			if (need > 0) {
				ItemStack off = player.getOffhandItem();
				if (off.is(e.getKey())) {
					off.shrink(Math.min(need, off.getCount()));
				}
			}
		}
	}

	private static void say(ServerPlayer player, String msg) {
		player.displayClientMessage(Component.literal(msg), false);
	}
}
