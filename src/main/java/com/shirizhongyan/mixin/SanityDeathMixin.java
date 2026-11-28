package com.shirizhongyan.mixin;

import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 终焉回响：在 LivingEntity.die() 源头拦截死亡。
 *
 * 背景：Avaritia 寰宇支配之剑走 "setHealth(0) -> 直接调用 die()" 路径，
 * 而 Fabric 的 ServerLivingEntityEvents.ALLOW_DEATH 只注入在 damage() 方法内，
 * 因此直接调用 die() 的击杀方式（寰宇剑等）会绕过 ALLOW_DEATH。
 * 这里在 die() 方法头部注入：不灭或忘忧生效时取消死亡并锁血 1 点。
 *
 * <p>两者同持（忘忧 + 不灭）时永不死亡，连本 mod 自己的 forceKill
 * （理智归零、千点疼死、忘忧旧债）也一并拦下；单独持有时仍然尊重 forceKill，
 * 好让那些机制能正常收尾。</p>
 */
@Mixin(LivingEntity.class)
public class SanityDeathMixin {

	@Inject(method = "die", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$lockDeath(DamageSource source, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (self instanceof ServerPlayer sp) {
			ReverbPlayerData data = SanityManager.getData(sp);
			if (SanityManager.hasDeathWard(data)
					&& (!SanityManager.forceKill || SanityManager.isUndyingPair(data))) {
				org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("shirizhongyan");
				LOGGER.info("SanityDeathMixin: 拦截 {} 的死亡 (source={})，{}", sp.getName().getString(), source,
						SanityManager.isUndyingPair(data) ? "忘忧+不灭同持" : "锁死回响");
				sp.setHealth(1.0f);
				ci.cancel();
			}
		}
	}
}
