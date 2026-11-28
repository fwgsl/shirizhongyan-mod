package com.shirizhongyan.item;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * 手指投掷物：右键掷出一枚"雪球"（由技能轮盘「爆燃·断指」扣两颗心获得）。
 * 在爆燃回响生效期间，落地会触发 TNT 爆炸（由 ProjectileMixin 统一处理）。
 *
 * <p><strong>为什么扔出去的是雪球</strong>：沿用它就白送一整套投掷物物理、命中判定、
 * 爆炸挂点（{@code ProjectileMixin} 认的就是 {@code Snowball}），没必要为了一根手指
 * 再注册一个新实体类型。唯一的问题是渲染——`ThrownItemRenderer` 画的是
 * {@code ThrowableItemProjectile#getItem()}，而雪球那一份默认是雪球物品，
 * 飞出去就是一颗白球。</p>
 *
 * <p>好在这个物品栈是<strong>同步数据</strong>（{@code DATA_ITEM_STACK}），
 * 服务端 {@code setItem} 之后客户端拿到的就是同一份：飞在空中的模型、
 * 落地碎开的粒子，全都变成「手指」自己的贴图，不需要额外的渲染器注册。</p>
 */
public class FingerItem extends Item {
	public FingerItem() {
		super(new Item.Properties());
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!level.isClientSide) {
			Snowball snowball = new Snowball(level, player);
			// 换成「手指」的样子：这一行同时管住飞行模型和落地粒子
			snowball.setItem(new ItemStack(ModItems.FINGER));
			snowball.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, 1.5F, 1.0F);
			level.addFreshEntity(snowball);
			level.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS, 0.5F, 1.0F);
			stack.shrink(1);
		}
		player.getCooldowns().addCooldown(this, 10);
		return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
	}
}
