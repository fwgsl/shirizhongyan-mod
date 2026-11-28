package com.shirizhongyan.client.mixin;

import com.shirizhongyan.client.LingShi;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 灵视：生物头顶那行回响名牌，平时对所有人隐藏，只有开了灵视的人看得见。
 *
 * <p>注入的是 <strong>{@code LivingEntityRenderer}</strong> 而不是它的父类
 * {@code EntityRenderer}——这两者都声明了 {@code shouldShowName}，但生物走的是子类那一份，
 * 而子类<strong>并没有调用 super</strong>。打在父类上对怪物毫无作用，这是个很容易踩的坑。</p>
 *
 * <p>藏的是「数据」的可见性，不是「数据」本身：{@code setCustomName} 的同步照旧进行，
 * 所以灵视一开，名字立刻就在那儿；关掉立刻消失，中间不需要服务端配合。</p>
 */
@Mixin(LivingEntityRenderer.class)
public class LingShiNameTagMixin {
	@Inject(method = "shouldShowName", at = @At("RETURN"), cancellable = true)
	private void shirizhongyan$hideReverbNameTag(LivingEntity entity, CallbackInfoReturnable<Boolean> cir) {
		if (!cir.getReturnValue()) {
			return;                       // 本来就不显示，不用管
		}
		// 顺手记下种类名：服务端拼不出中文类型名，只有客户端知道这怪叫「僵尸」
		LingShi.rememberTypeName(entity);
		if (LingShi.hidesNameTag(entity)) {
			cir.setReturnValue(false);
		}
	}
}
