package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;
import com.shirizhongyan.reverbs.MorphStates;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 「变成敌对生物后，敌对生物不再攻击玩家」（v2.9.31），以及「不索敌被夺魂的身体」（v2.9.57）。
 *
 * <p>原理与 Identity 模组的 {@code ActiveTargetGoalMixin} 一致：在仇恨目标真正写入前拦下。
 * 这一层管「新索敌」，已有旧仇恨由 {@code MorphManager#tick} 每半秒兜底清除。</p>
 *
 * <p>被夺的身体除了 {@code canBeSeenAsEnemy()}（{@link PuppetTargetMixin}）这道筛子，
 * 这里再补一道：凡是走 {@code setTarget} 直写的路径（受击反击 {@code HurtByTargetGoal}、
 * 寄生/感染类目标选择、模组自己的索敌）都写不进去。两道闸门重叠着，才不会被某一条
 * 「不看 canAttack 的旁路」漏过去。</p>
 */
@Mixin(Mob.class)
public abstract class MobTargetMixin {
	@Shadow
	private LivingEntity target;

	@Inject(method = "setTarget", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$refuseMorphedPlayer(LivingEntity newTarget, CallbackInfo ci) {
		if (newTarget == null) {
			return;
		}
		// 被夺魂住着的身体不是任何人的猎物。直接写 shadow 字段而不是再调一次 setTarget，
		// 免得在 HEAD 里递归。
		if (DuoXinPo.isPuppetEntity(newTarget)) {
			this.target = null;
			ci.cancel();
			return;
		}
		if (!(newTarget instanceof ServerPlayer player)) {
			return;
		}
		if (!MorphStates.isHostileMorph(player.getUUID())) {
			return;
		}
		Mob self = (Mob) (Object) this;
		if (!MorphStates.isHostileType(self.getType())) {
			return;
		}
		this.target = null;
		ci.cancel();
	}
}
