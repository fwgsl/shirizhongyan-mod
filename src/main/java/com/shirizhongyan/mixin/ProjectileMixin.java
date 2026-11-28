package com.shirizhongyan.mixin;

import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 爆燃回响：拦截弹射物撞击事件。
 * 爆燃生效玩家扔出的弹射物（喷溅/滞留药水除外）在**真落地或击中实体**时造成 TNT 爆炸。
 * 箭穿过树叶/草丛/花等非固体方块时不炸（避免一路炸）。
 */
@Mixin(Projectile.class)
public class ProjectileMixin {

	@Inject(method = "onHit", at = @At("RETURN"))
	private void shirizhongyan$baoRanExplode(HitResult result, CallbackInfo ci) {
		Projectile self = (Projectile) (Object) this;
		if (self.level().isClientSide()) {
			return;
		}
		if (self instanceof ThrownPotion) {
			return;
		}
		if (result.getType() == HitResult.Type.MISS) {
			return;
		}
		// 方块命中：只在撞上固体方块时才炸；穿过树叶/草/花/雪等非固体不炸
		if (result.getType() == HitResult.Type.BLOCK && result instanceof BlockHitResult bhr) {
			var bs = self.level().getBlockState(bhr.getBlockPos());
			// 碰撞箱为空 = 箭可穿过（草、树叶、花、火把、雪层等），不炸
			if (bs.getCollisionShape(self.level(), bhr.getBlockPos()).isEmpty()) {
				return;
			}
		}
		if (self.getOwner() instanceof ServerPlayer sp) {
			ReverbPlayerData data = SanityManager.getData(sp);
			if (data.activeReverbs.contains("bao_ran")) {
				((ServerLevel) self.level()).explode(self, self.getX(), self.getY(), self.getZ(), 3.0f,
						Level.ExplosionInteraction.TNT);
				// 爆炸后立即移除弹射物，避免箭被爆炸冲击波炸飞后再次落地触发爆炸
				self.discard();
			}
		}
	}
}
