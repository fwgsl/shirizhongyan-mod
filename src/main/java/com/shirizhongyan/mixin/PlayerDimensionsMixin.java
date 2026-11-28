package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.MorphStates;

import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 变形期间把玩家的碰撞箱 / 视线高度换成目标生物（v2.9.31）。
 * 与 Identity 模组的 {@code EntityMixin#getWidth/getHeight/getStandingEyeHeight} 同效。
 */
@Mixin(Player.class)
public abstract class PlayerDimensionsMixin {
	@Inject(method = "getDefaultDimensions", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$morphDimensions(Pose pose, CallbackInfoReturnable<EntityDimensions> cir) {
		Player self = (Player) (Object) this;
		EntityType<?> type = MorphStates.typeOf(self.getUUID());
		if (type == null) {
			return;
		}
		EntityDimensions dims = type.getDimensions();
		if (dims == null || dims.width() <= 0.0F || dims.height() <= 0.0F) {
			return;
		}
		// 末影龙 / 凋灵 / 恶魂这种 Boss 尺寸会把玩家卡死在方块里，夹到 1.5×4 格以内。
		// 宽度上限比高度收得更紧：MC 的地形大多是 1~2 格宽的通道，超过 1.5 宽连平地绕树都费劲，
		// 而铁傀儡（1.4）、劫掠兽（1.95→1.5）、马（1.4）这些常见体型都还在可通行范围内。
		float w = Math.min(dims.width(), 1.5F);
		float h = Math.min(dims.height(), 4.0F);
		cir.setReturnValue(w == dims.width() && h == dims.height()
				? dims
				: EntityDimensions.scalable(w, h));
	}
}
