package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 让被「夺魂」接管的身体重新拥有物理。
 *
 * <p>问题出在原版的一个短路：{@code LivingEntity#travel(Vec3)} 整段都包在</p>
 * <pre>{@code
 * if (this.isControlledByLocalInstance()) {
 *     ...重力、摩擦、move(MoverType.SELF, ...) 全在这里
 * }
 * }</pre>
 * <p>而 {@code Entity#isControlledByLocalInstance()} 在没有玩家乘客时直接返回
 * {@code isEffectiveAi()}，{@code Mob} 又把它改写成 {@code super && !isNoAi()}。</p>
 *
 * <p>于是「夺魂」为了让它的意志停下而设的 {@code setNoAi(true)}，顺手把
 * <strong>位移本身</strong>也关掉了：{@code zza} / {@code xxa} 写得再准也没人消费，
 * 连重力都不作用，那只生物会像被钉在地上一样一动不动。</p>
 *
 * <p>这里只对「正被夺的生物」把该方法强制为 true：AI 依旧关着（它没有自己的念头，
 * 不会自己找目标、自己寻路），但 {@code travel} 会照常跑，位移、重力、台阶、游泳
 * 全部交回原版。收回心魄后标记消失，一切恢复原样。</p>
 */
@Mixin(Entity.class)
public abstract class PuppetControlMixin {

	@Inject(method = "isControlledByLocalInstance", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$puppetKeepsItsPhysics(CallbackInfoReturnable<Boolean> cir) {
		if (DuoXinPo.isPuppetEntity((Entity) (Object) this)) {
			cir.setReturnValue(true);
		}
	}
}
