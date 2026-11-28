package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Mob;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 夺魂期间，落在<strong>留在原地那具肉身</strong>上的伤害，改由<strong>被夺的身体</strong>承受。
 *
 * <p>为什么必须转：心魄出体之后，你的意识在生物体内，肉身穿在原地不动、看得见、也会挨打。
 * 可它其实是一具"空壳"——真正在活动的、会疼的、会流血的是那副借来的手脚。所以现在
 * 任何人砍那具肉身，掉的是<strong>生物的血</strong>：生物被砍死，你就被弹回原地（
 * {@code DuoXinPo#tick} 里"那具身体碎了"那条）；生物还活着，本体就一点血都不掉。</p>
 *
 * <p>注入点是 {@code ServerPlayer#hurt} 而不是 {@code Player#hurt}：后者被前者覆写了
 * （还要过 PvP、出生保护这些检查），方法体注入对子类是无效的——真正跑的是
 * {@code ServerPlayer} 那一份。这也是之前"以为拦住了、其实没拦"的常见坑。</p>
 *
 * <p>几种<strong>不转</strong>的情况，都是刻意的：</p>
 * <ul>
 *   <li>创造 / 旁观：本来就不该掉血，也不该让自己的手脚替自己挨打；</li>
 *   <li>{@code BYPASSES_INVULNERABILITY}（{@code /kill}、掉出世界）：这是世界规则层面的抹除，
 *       不是"有人在打你"，生物没理由替你扛；</li>
 *   <li>生物已经死了 / 实体没了：没地方可转，让原版逻辑照常落到本体上——
 *       本体因此死掉时，{@code tick} 里会立刻把心魄收回来。</li>
 * </ul>
 */
@Mixin(ServerPlayer.class)
public abstract class PuppetDamageTransferMixin {

	@Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$bodyHurtGoesToPuppet(DamageSource source, float amount,
			CallbackInfoReturnable<Boolean> cir) {
		ServerPlayer self = (ServerPlayer) (Object) this;
		if (source == null || amount <= 0.0F) {
			return;
		}
		// 只有"被留在原地的那具肉身"才转；平时（没在夺魂）这个方法什么都不做
		if (!DuoXinPo.isLeftBehindBody(self)) {
			return;
		}
		if (self.isCreative() || self.isSpectator()) {
			return;
		}
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return;
		}
		Mob puppet = DuoXinPo.possessedEntity(self);
		if (puppet == null || puppet.isRemoved() || puppet.isDeadOrDying()) {
			// 转不出去就让原版照常处理：本体这一刀是真的，可能会死——
			// 死后 tick 会把心魄收回体内，玩家看到的是自己的死亡界面，不是生物的视角。
			return;
		}
		// 用同一个 DamageSource 打过去：伤害类型（火焰、摔落、箭、魔法）全部保留，
		// 生物的抗性、护甲、火焰免疫也照常生效，不是凭空扣血。
		if (puppet.hurt(source, amount)) {
			DuoXinPo.onBodyHurt(self, amount);
			// 本体视为"挨了这一下"，但不掉血：返回 true 让攻击方（怪、玩家）得到正常反馈，
			// 不会因为"打空了"而反复挥空。
			cir.setReturnValue(true);
		}
	}
}
