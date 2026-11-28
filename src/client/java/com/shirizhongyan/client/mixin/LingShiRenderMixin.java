package com.shirizhongyan.client.mixin;

import com.shirizhongyan.client.LingShi;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * 灵视：把名牌上「不该被看见的那一截」裁掉。
 *
 * <p>服务端把「原名 + 回响标签」整串写进 {@code customName} 同步下来（例如
 * {@code 旺财 §b[嫁祸]}）。没开灵视的玩家没必要连名字都一起失去——这里在绘制前
 * 把尾巴剥掉，他看到的仍是「旺财」；开了灵视的人看到整串。</p>
 *
 * <p>注在 {@link EntityRenderer} 而不是 {@code LivingEntityRenderer}：后者没有覆写
 * {@code renderNameTag}，生物实际走的是父类这份。{@code PlayerRenderer} 也覆写了它，
 * 但内部的 super 调用指向同一个方法，所以这段对玩家同样生效（玩家名字本来不带标签，
 * 不会被动到）。</p>
 */
@Mixin(EntityRenderer.class)
public class LingShiRenderMixin {
	@ModifyVariable(method = "renderNameTag", at = @At("HEAD"), argsOnly = true)
	private Component shirizhongyan$trimReverbTag(Component name) {
		return LingShi.trimNameTag(name);
	}
}
