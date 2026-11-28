package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 夺魂期间的「两个你」各自怎么被看待。
 *
 * <p>心魄出体之后世界里有两个"你"：</p>
 * <ul>
 *   <li><strong>站在原地的那具肉身</strong>（真正的 {@code ServerPlayer}）：看得见、有碰撞、
 *       一步不挪。<strong>它默认不构成敌对目标</strong>——怪从旁边走过，当它是块石头。
 *       只有你先动了手（{@code DuoXinPo#markProvoked}）之后的 15 秒里，
 *       这层豁免才失效，被惹的那只才能顺着仇恨找上它。</li>
 *   <li><strong>被你借走的那只生物</strong>：只是你的手脚，必须对所有生物"中立"——
 *       没人追它、没人打它，否则你一动就有一群怪扑上来。</li>
 * </ul>
 *
 * <p>被夺的身体一共三道：</p>
 * <ol>
 *   <li>{@code canBeSeenAsEnemy()} → false。{@code LivingEntity#canAttack}、
 *       {@code TargetingConditions#test}（{@code NearestAttackableTargetGoal} 的筛子）
 *       都从这一个判据走，所以新索敌永远选不中它；</li>
 *   <li>{@code canAttack(target)} → false：万一有哪条路径绕开上面那层直接问"我能不能打它"，这里也挡住；</li>
 *   <li>{@code setLastHurtByMob} 收到被夺身体时直接丢弃：不记仇，就不会有"受击反击"追着它跑。</li>
 * </ol>
 *
 * <p><strong>这里刻意不再给它伤害免疫。</strong>2.9.65 之前有一道
 * {@code isInvulnerableTo} → true，本意是"别让人打你的手脚"，可副作用是这具身体
 * 永远满血：本体挨的刀被转嫁给它之后（见 {@code PuppetDamageTransferMixin}），
 * 因为它免疫，伤害就凭空蒸发了——血条一动不动。现在改成：<strong>谁打这具身体，
 * 就扣它自己的血</strong>。它照样不会主动被索敌（上面两道闸还在），但已经射出来的箭、
 * 炸开的苦力怕、别人挥的刀，都会实打实地落在它身上，血量与死亡都归它自己。</p>
 *
 * <p>另外顺手给<strong>留在原地的肉身</strong>关掉推力（{@code isPushable} → false）：
 * 它是一具雕像，谁撞都不该把它推离那一格。</p>
 */
@Mixin(LivingEntity.class)
public abstract class PuppetTargetMixin {

	@Inject(method = "canBeSeenAsEnemy", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$puppetIsNoEnemy(CallbackInfoReturnable<Boolean> cir) {
		Entity self = (Entity) (Object) this;
		if (DuoXinPo.isPuppetEntity(self)) {
			cir.setReturnValue(false);
			return;
		}
		// 留在原地的肉身：默认不构成敌对目标。这具身体不会躲、不会还手，
		// 要是还照常被索敌，夺魂就成了「把身体送给怪打」——现在谁都不会主动来找它，
		// 除非你先动手（markProvoked 打开的窗口期内照常判定）。
		if (DuoXinPo.isLeftBehindBody(self) && !DuoXinPo.isProvoked(self)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "canAttack(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$cannotAttackPuppet(LivingEntity target, CallbackInfoReturnable<Boolean> cir) {
		if (target != null && DuoXinPo.isPuppetEntity(target)) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "setLastHurtByMob", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$forgetPuppetGrudge(LivingEntity attacker, CallbackInfo ci) {
		if (attacker != null && DuoXinPo.isPuppetEntity(attacker)) {
			ci.cancel();
		}
	}

	@Inject(method = "isPushable", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$bodyStandsItsGround(CallbackInfoReturnable<Boolean> cir) {
		if (DuoXinPo.isLeftBehindBody((Entity) (Object) this)) {
			cir.setReturnValue(false);
		}
	}
}
