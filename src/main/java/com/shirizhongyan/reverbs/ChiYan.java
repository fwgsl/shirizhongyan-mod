package com.shirizhongyan.reverbs;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * V1.2 改订第 13 条「赤炎」（v2.9.30，仅 Fabric）。
 *
 * <p>回响期间自身一直燃烧，并每秒自伤 1 点（无视护甲，走魔法伤害；忘忧、贮能这些
 * 减免逻辑照常生效）；周围 6 格内的生物一并被点燃；脚下 3×3×3 的空地每秒有小概率
 * 窜起火苗（只在能站住火的位置生成，不会凭空烧穿方块）。</p>
 *
 * <p>每秒消耗沿用 Reverbs 里的基础 + 每秒值，自伤是额外的代价。</p>
 */
public final class ChiYan {
	private ChiYan() {
	}

	public static void onEnable(ServerPlayer player) {
		player.setRemainingFireTicks(80);
		player.displayClientMessage(Component.literal("§c赤炎缠身：你开始燃烧，四周也将随之起火。"), true);
	}

	public static void tick(ServerPlayer player, ServerLevel level) {
		// 自身持续燃烧
		player.setRemainingFireTicks(60);
		// 每秒 1 点自伤（魔法伤害绕过护甲；不灭、忘忧等自己的减免逻辑照常生效）
		if (player.getHealth() > 1.0F) {
			player.hurt(player.damageSources().magic(), 1.0F);
		}

		// 点燃周围生物
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(player.position(), 12, 8, 12),
				en -> en != player && en.isAlive() && !en.fireImmune())) {
			e.setRemainingFireTicks(60);
		}

		// 脚下窜火：只在「空气 + 下方能支住火」的位置生成，概率 35%
		BlockPos center = player.blockPosition();
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -2; dz <= 2; dz++) {
					if (player.getRandom().nextFloat() > 0.35F) {
						continue;
					}
					BlockPos pos = center.offset(dx, dy, dz);
					if (!level.isLoaded(pos) || !level.getBlockState(pos).isAir()) {
						continue;
					}
					BlockState fire = Blocks.FIRE.defaultBlockState();
					if (fire.canSurvive(level, pos) && BaseFireBlock.canBePlacedAt(level, pos,
							player.getDirection())) {
						level.setBlockAndUpdate(pos, fire);
					}
				}
			}
		}
	}
}
