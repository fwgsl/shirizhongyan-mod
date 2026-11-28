package com.shirizhongyan.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.shirizhongyan.client.ClientState;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 灵视：在别人的名字下面再挂一行，写着他身上开着的回响。
 *
 * <p>数据来自服务端（{@code NearbyReverbPayload}），且只有本地玩家开着灵视时才会收到；
 * 关掉灵视服务器会推一个空包，这里查不到就什么都不画。所以「看不见」不靠这里判权限，
 * 而是根本拿不到数据。</p>
 *
 * <p>绘制方式照抄原版名牌：平移到头顶、转向相机、缩放 0.025、居中。y 用 10 而不是 0，
 * 是为了落在名字<strong>下面</strong>一行，而不是糊在名字上。</p>
 */
@Mixin(PlayerRenderer.class)
public class PlayerReverbNameMixin {
	@Inject(method = "renderNameTag", at = @At("TAIL"))
	private void shirizhongyan$drawReverbLine(AbstractClientPlayer player, Component displayName,
			PoseStack pose, MultiBufferSource buffer, int packedLight, float partialTick, CallbackInfo ci) {
		String text = ClientState.nearbyReverbs.get(player.getId());
		if (text == null || text.isEmpty()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		Component line = Component.literal(text);

		pose.pushPose();
		pose.translate(0.0, player.getBbHeight() + 0.5, 0.0);
		pose.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
		pose.scale(-0.025f, -0.025f, 0.025f);
		Matrix4f mat = pose.last().pose();
		float x = -font.width(line) / 2.0f;
		font.drawInBatch(line, x, 10.0f, 0xFFFFFFFF, false, mat, buffer,
				Font.DisplayMode.SEE_THROUGH, 0x40000000, packedLight);
		pose.popPose();
	}
}
