package com.shirizhongyan.reverbs;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 远处生灵启动回响时的「钟声」。
 *
 * <p>只要有生物被攻击、真正触发了一次回响，就以它为原点敲一记远钟。
 * 原版声音的可听距离 = {@code volume × 16} 格，早先给 8.5（136 格）时，
 * 玩家自己的背景音乐一响就把钟盖住了——现在直接拉到 40（640 格），
 * 128 格内是「明显压过音乐」的响度，方位也还在。</p>
 *
 * <p>只靠世界音还不够：离得远的那一侧音量只剩一半。所以再给 128 格内每个玩家
 * 单独发一份贴耳的余韵（{@code playNotifySound}，走主音量、不随距离衰减），
 * 远近都一样听得见——这是「钟声在耳边」而不是「钟声在那头」。</p>
 *
 * <p>音高压到 0.5、{@link SoundEvents#BELL_BLOCK} 叠 {@link SoundEvents#BELL_RESONATE}，
 * 听起来才是远处古钟。20 tick 冷却：一群怪同时挨打只响一声，不会叠成噪音。</p>
 */
public final class EchoBell {
	/** 两次钟声的最小间隔（tick） */
	private static final int COOLDOWN_TICKS = 20;
	/** 世界音可听半径 = VOLUME × 16 格 */
	private static final float VOLUME = 40.0F;
	private static final float PITCH = 0.5F;
	/** 贴耳余韵的半径 */
	private static final double NEAR = 128.0D;

	private static long lastChime = Long.MIN_VALUE;

	private EchoBell() {
	}

	public static void chime(ServerLevel level, double x, double y, double z) {
		long now = level.getGameTime();
		if (lastChime != Long.MIN_VALUE && now - lastChime < COOLDOWN_TICKS && now >= lastChime) {
			return;
		}
		lastChime = now;
		// 敲击 + 余韵：单放 BELL_BLOCK 太干，单放 RESONATE 又没有"被撞响"的那一下
		level.playSound(null, x, y, z, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, VOLUME, PITCH);
		level.playSound(null, x, y, z, SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, VOLUME, PITCH);

		// 贴在耳朵上的那一份：不随距离衰减，保证不会被背景音乐吞掉
		double r2 = NEAR * NEAR;
		for (ServerPlayer player : level.players()) {
			if (player.distanceToSqr(x, y, z) <= r2) {
				player.playNotifySound(SoundEvents.BELL_RESONATE, SoundSource.MASTER, 1.3F, PITCH);
			}
		}
	}
}
