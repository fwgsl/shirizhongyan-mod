package com.shirizhongyan;

import com.shirizhongyan.item.ModItems;
import com.shirizhongyan.network.ModNetworking;
import com.shirizhongyan.sanity.SanityManager;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.levelgen.structure.Structure;

import com.shirizhongyan.reverbs.ReverbEffects;
import com.shirizhongyan.reverbs.ShuangShengHua;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 获得回响（Shirizhongyan）—— 回响系统模组主入口。
 *
 * 玩法核心：理智系统 + 回响（8 瞬时 + 12 持续）+ 回响之眼（击杀敌对生物掉落）。
 *  - I 键：打开回响选择界面（回车选中）
 *  - O 键：开启/关闭当前选中的回响
 *  - L 键：攫取眼球（两阶段：半盲 → 永夜）
 */
public class ShirizhongyanMod implements ModInitializer {
	// 模组 ID：只能使用小写字母、数字、下划线
	public static final String MOD_ID = "shirizhongyan";

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		// 1. 注册物品
		ModItems.register();
		// 1.5 注册方块（残响显示屏：右键查看 128 格内的生物回响）
		com.shirizhongyan.block.ModBlocks.register();
		// 2. 理智系统 + Tick 循环 + 事件（掉落/伤害/死亡/攻击）
		SanityManager.register();
		// 3. 网络通信（C2S 按键动作）
		ModNetworking.registerC2S();
		// 3.4 夺魂：视角接管期间不许玩家本体隔空出手（事件拦截）
		com.shirizhongyan.reverbs.DuoXinPo.register();
		// 3.5 双生花：完全复制对方的技能（挑飞 / 点燃 / 受击瞬移 / 苦力怕自爆）
		ShuangShengHua.register();
		// 4. 指令：/srzfixanvil —— 把周围损坏铁砧直接替换成最好的铁砧
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			dispatcher.register(Commands.literal("srzfixanvil")
					.requires(src -> src.hasPermission(2))
					.executes(ctx -> {
						CommandSourceStack src = ctx.getSource();
						if (src.getEntity() instanceof ServerPlayer sp) {
							int n = ReverbEffects.fixAnvilsAround(sp);
							src.sendSuccess(() -> Component.literal("§a已将周围 " + n + " 个损坏铁砧替换成最好的铁砧。"), false);
						} else {
							src.sendFailure(Component.literal("§c该指令只能由玩家在游戏内执行。"));
						}
						return 1;
					}));
			// /srzbell [tp] —— 找最近的残响之钟。比 /locate 好用一点：不用记结构 id，
			// 加 tp 就直接把人送过去。半径见 BELL_SEARCH_CHUNKS——原版 /locate 的 100 区块
			// 在新间距下已经够不着了。
			dispatcher.register(Commands.literal("srzbell")
					.requires(src -> src.hasPermission(2))
					.executes(ctx -> findBell(ctx.getSource(), false))
					.then(Commands.literal("tp")
							.executes(ctx -> findBell(ctx.getSource(), true))));
		});

		LOGGER.info("获得回响已启动——回响系统就绪。");
	}

	/** 生成带模组命名空间的资源路径，例如 shirizhongyan:reverb_eye */
	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}

	/** 「残响之钟」的结构标签，/srzbell 拿它查最近的一座 */
	private static final TagKey<Structure> BELL_TAG =
			TagKey.create(Registries.STRUCTURE, ShirizhongyanMod.id("echo_bell"));

	/**
	 * /srzbell 的搜索半径（区块）。
	 *
	 * <p>为什么不是原版的 100：钟的世界生成间距在 2.9.86 从 20 区块拉到了 540 区块
	 * （两座之间约 7000~10000 格），100 区块 = 1600 格连一个网格都没跨出去，
	 * 在出生点附近调用几乎必然「找不到」。</p>
	 *
	 * <p>640 区块 = 10240 格，略大于最大间距，从任意位置出发都能摸到最近的那个网格。
	 * 代价是慢：{@code findNearestMapStructure} 逐环向外扫，最坏情况要走 1.6M 个区块，
	 * 首次调用会明显顿一下（约半秒到一秒），扫完之后原版会缓存这一环的结果。</p>
	 */
	private static final int BELL_SEARCH_CHUNKS = 640;

	/**
	 * /srzbell：把最近的残响之钟找出来。
	 *
	 * <p>{@code findNearestMapStructure} 会按须生成区块来试算，和原版 /locate 一样会卡一下；
	 * 第四个参数 false = 连已经生成过的也算。</p>
	 */
	private static int findBell(CommandSourceStack src, boolean teleport) {
		if (!(src.getEntity() instanceof ServerPlayer sp)) {
			src.sendFailure(Component.literal("§c该指令只能由玩家在游戏内执行。"));
			return 0;
		}
		ServerLevel level = sp.serverLevel();
		// 两段式：先扫 12 区块（≈60k 次判定，几乎瞬间）。玩家通常就站在钟附近按这条指令，
		// 这一段能命中；没命中才退到全图搜索，避免每次都为「确认脚下这座钟」等上一秒。
		BlockPos near = level.findNearestMapStructure(BELL_TAG, sp.blockPosition(), 12, false);
		final BlockPos found = near != null ? near
				: level.findNearestMapStructure(BELL_TAG, sp.blockPosition(), BELL_SEARCH_CHUNKS, false);
		if (found == null) {
			src.sendSuccess(() -> Component.literal(
					"§7方圆 " + BELL_SEARCH_CHUNKS + " 个区块内没有残响之钟，走远些再试。"), false);
			return 0;
		}
		int dist = (int) Math.sqrt(found.distToCenterSqr(sp.getX(), sp.getY(), sp.getZ()));
		if (teleport) {
			sp.teleportTo(level, found.getX() + 0.5, found.getY() + 1.0, found.getZ() + 0.5,
					sp.getYRot(), sp.getXRot());
			src.sendSuccess(() -> Component.literal("§a已送到残响之钟脚下。"), false);
		} else {
			src.sendSuccess(() -> Component.literal("§a最近的残响之钟：§e" + found.getX() + " "
					+ found.getY() + " " + found.getZ() + " §7（约 " + dist + " 格）§8— 加 tp 直接过去"), false);
		}
		return 1;
	}
}
