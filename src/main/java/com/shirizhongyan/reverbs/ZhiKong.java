package com.shirizhongyan.reverbs;

import com.shirizhongyan.advancement.Adv;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Abilities;

/**
 * V1.2 改订第 10 条「滞空」（v2.9.30，仅 Fabric）。
 *
 * <p>回响期间玩家像创造模式一样悬停飞行：开启即置 {@code mayfly}，每秒兜底补一次
 * （死亡 / 换维度 / 其他模组清能力后也能立刻恢复）。回响结束、破除或死亡后收回飞行，
 * 创造 / 观察者模式不受影响。</p>
 *
 * <p>按用户口径「可以给予他人效果的效果暂时不做」，原稿里「把飞行借给他人、自己代价翻倍」
 * 的次级技能没有实现，只保留作用于自己的飞行。</p>
 */
public final class ZhiKong {
	private ZhiKong() {
	}

	public static void onEnable(ServerPlayer player) {
		grant(player);
		Adv.onZhiKong(player);
		player.displayClientMessage(Component.literal("§b滞空：你像摆脱了重量，可以悬停于空中。"), true);
	}

	/** 每秒兜底：能力被清掉就补回来（创造 / 观察者本来就会飞，不碰） */
	public static void tick(ServerPlayer player) {
		if (player.isCreative() || player.isSpectator()) {
			return;
		}
		if (!player.getAbilities().mayfly) {
			grant(player);
		}
	}

	public static void onDisable(ServerPlayer player) {
		if (player.isCreative() || player.isSpectator()) {
			return;
		}
		Abilities ab = player.getAbilities();
		ab.mayfly = false;
		ab.flying = false;
		player.onUpdateAbilities();
	}

	private static void grant(ServerPlayer player) {
		Abilities ab = player.getAbilities();
		ab.mayfly = true;
		player.onUpdateAbilities();
	}
}
