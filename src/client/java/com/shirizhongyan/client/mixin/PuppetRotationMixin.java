package com.shirizhongyan.client.mixin;

import com.shirizhongyan.client.PuppetClient;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦住服务端下发的<strong>旋转</strong>插值目标——不是拦包，是拦「插值往哪儿追」。
 *
 * <p>夺魂期间朝向的唯一真相源是鼠标。但服务端那边也在按我们上报的朝向设
 * {@code setYRot} 并广播 {@code ClientboundMoveEntityPacket.Rot} /
 * {@code ClientboundRotateHeadPacket}；客户端收到后走 {@code LivingEntity#lerpTo}，
 * 把 {@code lerpYRot / lerpXRot} 记成<strong>服务端的值</strong>，随后
 * {@code lerpPositionAndRotationStep} 每刻把实体朝那个值插值一段（默认 3 步，
 * 也就是每刻吃掉 1/3 的差距）。</p>
 *
 * <p>关键在于这个服务端值是<strong>落后一到两刻的</strong>：你往右甩，鼠标已经到 90°，
 * 包里的值还停在 60°。于是每刻插值都把你往<strong>左后方</strong>拽 1/3——
 * 轻轻转没事，一快转就是明显的"拽回来"，慢转时则是那种"怎么转都转不快"的沉重感。
 * 这正是之前那版"极难旋转视角"的来头。</p>
 *
 * <p>所以这里把<strong>插值目标直接钉成玩家此刻的朝向</strong>（不是钉成这具身体自己的
 * {@code getYRot()}——那是旧值，钉它等于把往回拽的量固定下来）。钉成玩家值之后，
 * 插值方向永远是"向前追鼠标"，不可能再往后。
 * 头部的 {@code lerpHeadTo} 直接取消：头也只听鼠标的。</p>
 */
@Mixin(LivingEntity.class)
public abstract class PuppetRotationMixin {

	@Shadow
	protected double lerpYRot;

	@Shadow
	protected double lerpXRot;

	@Inject(method = "lerpTo", at = @At("TAIL"))
	private void shirizhongyan$pinRotationToLocal(double x, double y, double z,
			float yRot, float xRot, int steps, CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!PuppetClient.isPuppet(self)) {
			return;
		}
		LocalPlayer owner = Minecraft.getInstance().player;
		this.lerpYRot = owner != null ? owner.getYRot() : self.getYRot();
		this.lerpXRot = owner != null ? owner.getXRot() : self.getXRot();
	}

	@Inject(method = "lerpHeadTo", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$pinHeadToLocal(float yRot, int steps, CallbackInfo ci) {
		if (PuppetClient.isPuppet((LivingEntity) (Object) this)) {
			ci.cancel();
		}
	}
}
