package com.shirizhongyan.client.mixin;

import com.shirizhongyan.client.PuppetClient;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 夺魂期间，别让位置校正包顺手把你的视角拧回去。
 *
 * <p>{@code ClientPacketListener#handleMovePlayer} 在处理服务端的
 * {@code ClientboundPlayerPositionPacket} 时，除了搬位置，还会做这么两件事：</p>
 * <pre>
 * player.setYRot(packet.getYRot());
 * player.yRotO = packet.getYRot();
 * </pre>
 * <p>正常游玩时这是对的——服务端权威。但夺魂时正在"转视角"的是你的鼠标，
 * 而服务端手里的那个 yaw 是<strong>上一刻</strong>从 {@code ServerboundMovePlayerPacket}
 * 收到的旧值。每来一次校正包，你刚转过去的角度就被拽回旧值，同时
 * {@code yRotO} 被强行写成同一个数——插值端点也没了。</p>
 *
 * <p>表现出来就是：<strong>视角极难旋转</strong>，慢慢转像在泥里推，快速甩一下会被
 * 弹回去一截。而校正包在夺魂时并不罕见：本体被锁在锚点上，只要位置同步有一点偏差，
 * 服务端就会补一次 {@code teleport}。</p>
 *
 * <p>位置校正必须留着（不然本体会漂走），所以这里只做一件事：进方法前记下玩家此刻的
 * 朝向，方法跑完再写回去。<strong>位置用服务端的，朝向用你自己的。</strong>
 * 归体之后（{@link PuppetClient#active()} 为 false）立刻恢复正常行为。</p>
 */
@Mixin(ClientPacketListener.class)
public abstract class PuppetLocalRotationMixin {

	@Unique
	private float shirizhongyan$savedYaw;

	@Unique
	private float shirizhongyan$savedPitch;

	@Inject(method = "handleMovePlayer", at = @At("HEAD"))
	private void shirizhongyan$rememberRotation(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
		LocalPlayer self = Minecraft.getInstance().player;
		if (self != null) {
			this.shirizhongyan$savedYaw = self.getYRot();
			this.shirizhongyan$savedPitch = self.getXRot();
		}
	}

	@Inject(method = "handleMovePlayer", at = @At("TAIL"))
	private void shirizhongyan$restoreRotation(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
		if (!PuppetClient.active()) {
			return;
		}
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null) {
			return;
		}
		// 三个朝向字段都要写：yRot 是"这一刻"，yRotO 是插值起点，yHeadRot 是镜头
		// 真正读的那个（LivingEntity#getViewYRot 走头部朝向）。漏掉任何一个，
		// 镜头都会在下一帧从旧值往回插一段，看起来还是抖。
		self.setYRot(this.shirizhongyan$savedYaw);
		self.setXRot(this.shirizhongyan$savedPitch);
		self.yRotO = this.shirizhongyan$savedYaw;
		self.xRotO = this.shirizhongyan$savedPitch;
		self.setYHeadRot(this.shirizhongyan$savedYaw);
		self.yHeadRotO = this.shirizhongyan$savedYaw;
	}
}
