package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.YuanWu;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 「原物之石」被丢出去时应当<strong>直接消散</strong>，而不是变成地上一个能被捡走的石头堆。
 *
 * <p>那组石头不是真物品——它只是回响生效期间顶在第 1 格里的占位符（见 {@link YuanWu#phantom()}），
 * 回响一结束就会被收回。一旦它能以 {@code ItemEntity} 的形式离开背包，麻烦就来了：
 * 它会在世界里躺 5 分钟、能被漏斗吸走、能被别的玩家捡进箱子，回响结束后依旧存在；
 * 死亡掉落、把物品拖出背包（Q）也一样。所以干脆在"生成掉落物"这一步把它掐掉。</p>
 *
 * <p>注入 {@code Player#drop(ItemStack, boolean, boolean)} 而不是 {@code ServerPlayer} 同名方法：
 * 后者是先调 {@code super.drop(...)} 再 {@code addFreshEntity}，父类那份被掐掉就直接拿到
 * {@code null}，实体根本不会进世界；客户端那一份也一并掐掉，不会出现"本地先丢出去一帧、
 * 服务端又不认"的鬼影。注意：物品栈在这之前已经从背包里移除了，所以"取消"等于"消失"，
 * 不会留在原位。</p>
 *
 * <p>只认原物之石（{@link YuanWu#isPhantom}），普通原石与其它物品一概照旧。</p>
 */
@Mixin(Player.class)
public abstract class YuanWuDropMixin {

	@Inject(
			method = "drop(Lnet/minecraft/world/item/ItemStack;ZZ)Lnet/minecraft/world/entity/item/ItemEntity;",
			at = @At("HEAD"),
			cancellable = true)
	private void shirizhongyan$phantomStoneVanishes(ItemStack stack, boolean dropAround, boolean traceItem,
			CallbackInfoReturnable<ItemEntity> cir) {
		if (!stack.isEmpty() && YuanWu.isPhantom(stack)) {
			cir.setReturnValue(null);
		}
	}
}
