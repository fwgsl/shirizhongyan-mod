package com.shirizhongyan.client.mixin;

import com.shirizhongyan.client.LingShi;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 灵视：让半径 32 格内的生物浮出描边，而且<strong>只有开了灵视的本地玩家看得见</strong>。
 *
 * <p>挑中 {@code Minecraft#shouldEntityAppearGlowing} 这一个点是有讲究的：它是
 * {@code LevelRenderer#renderLevel} 里决定「这个实体走不走 outline buffer」的唯一判据，
 * 原版只有两句话——</p>
 *
 * <pre>{@code
 * return entity.isCurrentlyGlowing()
 *     || player != null && player.isSpectator() && options.keySpectatorOutlines.isDown()
 *        && entity.getType() == EntityType.PLAYER;
 * }</pre>
 *
 * <p>而发光标记本身（{@code getSharedFlag(6)}）是<strong>实体级同步数据</strong>，
 * 一旦服务端给生物挂上 Glowing，全场所有人都看得见。要在「只有我看得见」的前提下实现，
 * 就只能在这层客户端判定上加一条，绝不能用真效果。描边颜色取自
 * {@code entity.getTeamColor()}，没队伍时是白色轮廓，与原版光谱效果一致。</p>
 *
 * <p>用 {@code @Inject} 而不是 {@code @Redirect}/{@code @Overwrite}：这个方法随时可能有别的
 * 模组（尤其光影）插手，{@code @Inject} 不独占调用点，能和任何东西共存。</p>
 */
@Mixin(Minecraft.class)
public class LingShiGlowMixin {
	@Inject(method = "shouldEntityAppearGlowing", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$lingShiGlow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (LingShi.shouldGlow(entity)) {
			cir.setReturnValue(true);
		}
	}
}
