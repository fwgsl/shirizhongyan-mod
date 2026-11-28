package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.ZhuNeng;
import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 贮能：在爆炸结算层吸收 TNT 爆炸与爆燃爆炸。
 *
 * <p>1.21.1 的 {@code Level#explode} 有 6 个重载，最终实现分散在 Level 的
 * 13 参数重载与 ServerLevel 的 12 参数重载两条链上；因此不拦入口方法，
 * 而是在 {@code Explosion#explode()} / {@code finalizeExplosion()} 两层取消，
 * 覆盖所有调用路径。</p>
 *
 * <p>只认两类爆炸：原版 TNT / TNT 矿车、以及爆燃造成的爆炸
 * （弹射物主人开爆燃、或来源生物带 {@code srz_baoran} 烙印）。
 * 苦力怕、末影水晶、床、火焰弹等其它爆炸不受影响。</p>
 *
 * <p>命中后取消爆炸的两个结算阶段：无实体伤害 / 击退 / 火 / 粒子 / 音效，
 * <b>也不破坏任何方块</b>。</p>
 */
@Mixin(Explosion.class)
public class ExplosionMixin {

	@Shadow
	private Level level;
	@Shadow
	private Entity source;

	/** 本场爆炸已被贮能吸收，finalizeExplosion 也要一起跳过 */
	private boolean shirizhongyanAbsorbed = false;

	@Inject(method = "explode()V", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$absorbExplosion(CallbackInfo ci) {
		if (ZhuNeng.SELF_BLAST || !(this.level instanceof ServerLevel serverLevel)) {
			return;
		}
		if (!shirizhongyan$isTntOrBaoRan()) {
			return;
		}
		Explosion self = (Explosion) (Object) this;
		Vec3 center = self.center();
		float radius = self.radius();
		boolean absorbed = false;
		for (ServerPlayer player : serverLevel.players()) {
			if (!player.isAlive()) {
				continue;
			}
			if (Math.abs(center.x - player.getX()) > ZhuNeng.ABSORB_RANGE
					|| Math.abs(center.y - player.getY()) > ZhuNeng.ABSORB_RANGE
					|| Math.abs(center.z - player.getZ()) > ZhuNeng.ABSORB_RANGE) {
				continue;
			}
			ReverbPlayerData data = SanityManager.getData(player);
			if (!data.activeReverbs.contains("zhu_neng")) {
				continue;
			}
			ZhuNeng.absorbExplosion(player, data, radius);
			absorbed = true;
		}
		if (absorbed) {
			this.shirizhongyanAbsorbed = true;
			ci.cancel();
		}
	}

	@Inject(method = "finalizeExplosion(Z)V", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$skipFinalize(boolean spawnParticles, CallbackInfo ci) {
		if (this.shirizhongyanAbsorbed) {
			ci.cancel();
		}
	}

	/** 是否为 TNT 爆炸或爆燃爆炸 */
	private boolean shirizhongyan$isTntOrBaoRan() {
		Entity s = this.source;
		if (s instanceof PrimedTnt || s instanceof MinecartTNT) {
			return true;
		}
		if (s == null) {
			return false;
		}
		// 爆燃「引爆」与带烙印的目标死亡：来源生物带爆燃烙印
		if (s.getTags().contains("srz_baoran")) {
			return true;
		}
		// 爆燃弹射物落地：弹射物主人正开着爆燃
		if (s instanceof Projectile projectile
				&& projectile.getOwner() instanceof ServerPlayer owner
				&& SanityManager.getData(owner).activeReverbs.contains("bao_ran")) {
			return true;
		}
		return false;
	}
}
