package com.shirizhongyan.item;

import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 花环：由 8 朵任意花合成，右键使用恢复 50 理智（一次性消耗。
 */
public class WreathItem extends Item {
	public static final int SANITY_RESTORE = 50;

	public WreathItem() {
		super(new Item.Properties());
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!level.isClientSide && player instanceof ServerPlayer sp) {
			int added = SanityManager.addSanity(sp, SANITY_RESTORE);
			if (added > 0) {
				stack.shrink(1);
				sp.displayClientMessage(Component.literal("§a花环的草木清香涤荡心神，理智 +" + added + "。"), false);
				level.playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 1.0f, 1.2f);
			} else {
				sp.displayClientMessage(Component.literal("§c理智充盈，花环的清香无处安放。"), false);
			}
			return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
		}
		return InteractionResultHolder.pass(stack);
	}
}
