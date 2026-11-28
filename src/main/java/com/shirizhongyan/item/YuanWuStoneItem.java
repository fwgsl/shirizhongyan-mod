package com.shirizhongyan.item;

import com.shirizhongyan.reverbs.YuanWu;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 「原物之石」：原物回响期间占住快捷栏的那组原石。
 *
 * 放下去的是普通原石，但这个物品本身不是玩家能拿到的东西——
 * 它只在回响生效期间由 {@link YuanWu} 反复补充，回响一结束就被回收。
 * 因此「放置结算」直接写在这里：真正放下一个方块才扣 1 点理智，
 * 既不用挂载入器专属的方块放置事件，也不会在点击箱子／工作台时误扣。
 *
 * 同时记下方块落到哪里，回响结束时由 {@link YuanWu#vanishPlaced} 一并抹除。
 */
public class YuanWuStoneItem extends BlockItem {
	public YuanWuStoneItem(Properties properties) {
		super(Blocks.STONE, properties);
	}

	@Override
	public InteractionResult place(BlockPlaceContext context) {
		Level level = context.getLevel();
		// 方块最终落在 clickedPos，或（点到不可替换的方块时）落在它邻接的那一格。
		// 放置前后各比一次状态：只认「原本不是原石、现在变成原石」的那一格，
		// 这样即便玩家对着自己原有的石头点，也不会把别人的方块登记成临时方块。
		BlockPos a = context.getClickedPos();
		BlockPos b = a.relative(context.getClickedFace());
		BlockState beforeA = level.getBlockState(a);
		BlockState beforeB = b.equals(a) ? beforeA : level.getBlockState(b);

		InteractionResult result = super.place(context);
		if (result.consumesAction() && context.getPlayer() instanceof ServerPlayer player
				&& level instanceof ServerLevel serverLevel) {
			if (!beforeA.is(Blocks.STONE) && level.getBlockState(a).is(Blocks.STONE)) {
				YuanWu.recordPlaced(player, serverLevel, a);
			}
			if (!b.equals(a) && !beforeB.is(Blocks.STONE) && level.getBlockState(b).is(Blocks.STONE)) {
				YuanWu.recordPlaced(player, serverLevel, b);
			}
			YuanWu.charge(player);
		}
		return result;
	}
}
