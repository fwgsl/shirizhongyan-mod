package com.shirizhongyan.block;

import com.shirizhongyan.ShirizhongyanMod;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 方块注册。「残响显示屏」本身没有逻辑：
 * 右键的响应走 Fabric 的 {@link UseBlockCallback}，扫描逻辑在
 * {@link com.shirizhongyan.radar.EchoRadar}（服务端处理，结果用 S2C 包发下来）。
 *
 * <p>六面同一种屏面贴图——它只是一块屏的格子，拼在墙上不该看出正反面。</p>
 *
 * <p><b>挖掘门槛</b>：只有「带精准采集的钻石镐（或下界合金镐）」撬得下来。
 * 等级靠 {@code needs_diamond_tool} 标签 + {@link BlockBehaviour.Properties#requiresCorrectToolForDrops()}
 * 一起判定（{@code ItemStack#isCorrectToolForDrops} 会同时看工具种类和等级），
 * 精准采集单独查附魔；不满足就在 {@link PlayerBlockBreakEvents#BEFORE} 里直接取消这次破坏。</p>
 */
public final class ModBlocks {
	/** 残响显示屏：暗青屏面，六面都是屏，右键弹出 128 格内的生物回响清单 */
	public static final Block ECHO_DISPLAY = new Block(BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_CYAN)
			.strength(3.0F, 6.0F)
			.requiresCorrectToolForDrops()
			.sound(SoundType.COPPER)
			.lightLevel(state -> 11));

	public static final Item ECHO_DISPLAY_ITEM = new BlockItem(ECHO_DISPLAY, new Item.Properties());

	private ModBlocks() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.BLOCK, ShirizhongyanMod.id("echo_display"), ECHO_DISPLAY);
		Registry.register(BuiltInRegistries.ITEM, ShirizhongyanMod.id("echo_display"), ECHO_DISPLAY_ITEM);

		// 客户端侧（world.isClientSide）一律 PASS，交给客户端源集的接收器去发请求包；
		// 服务端把这次右键吃掉，免得手持方块时又往屏幕上放了一块。
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (!isDisplay(world, hit)) {
				return InteractionResult.PASS;
			}
			if (world.isClientSide) {
				return InteractionResult.PASS;
			}
			return InteractionResult.CONSUME;
		});

		// 挖掘门槛：带精准采集的钻石镐以上才撬得下来。离析崩解不走这里（那不是玩家挖的），
		// 所以「离析掉一块 → 整座钟消失」不会被这道门挡住。
		PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
			if (!state.is(ECHO_DISPLAY)) {
				return true;
			}
			if (player.isCreative() || player.isSpectator()) {
				return true;
			}
			ItemStack tool = player.getMainHandItem();
			boolean tierOk = tool.isCorrectToolForDrops(ECHO_DISPLAY.defaultBlockState());
			boolean silk = hasSilkTouch(world, tool);
			if (tierOk && silk) {
				return true;
			}
			player.displayClientMessage(Component.literal(tierOk
					? "这层屏面只认「精准采集」——镐上没有那道丝，撬下来只会碎成粉。"
					: "屏面的铜壳咬得住钻石，咬不住你手里这把。").withStyle(ChatFormatting.DARK_RED), true);
			return false;
		});
	}

	/** 工具上有没有「精准采集」（1.21 起附魔常量是 ResourceKey，要从注册表取 Holder 才查得到等级） */
	private static boolean hasSilkTouch(Level level, ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		var enchantments = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
		return EnchantmentHelper.getItemEnchantmentLevel(
				enchantments.getHolderOrThrow(Enchantments.SILK_TOUCH), stack) > 0;
	}

	public static boolean isDisplay(Level world, BlockHitResult hit) {
		if (hit == null) {
			return false;
		}
		BlockPos pos = hit.getBlockPos();
		return world.getBlockState(pos).is(ECHO_DISPLAY);
	}

	/** 供别处判断「这格是不是显示屏」（离析整钟崩解时要靠它分辨） */
	public static boolean isDisplay(Level level, BlockPos pos) {
		return level.getBlockState(pos).is(ECHO_DISPLAY);
	}
}
