package com.shirizhongyan.client;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 在被打上 "srz_baoran" 标签的生物头顶，用红色浮动字显示「爆燃」。
 * 距离超过 24 格自动隐藏；随世界空间正确投影，始终面向玩家。
 */
public final class BaoranTagRenderer {
	private BaoranTagRenderer() {
	}

	public static void register() {
		WorldRenderEvents.AFTER_TRANSLUCENT.register(ctx -> {
			Minecraft mc = Minecraft.getInstance();
			LocalPlayer player = mc.player;
			if (player == null || mc.level == null || mc.options.hideGui) {
				return;
			}
			Font font = mc.font;
			MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
			Matrix4f pose = ctx.matrixStack().last().pose();
			Vec3 cam = ctx.camera().getPosition();

			for (var e : mc.level.entitiesForRendering()) {
				if (!(e instanceof LivingEntity le)) continue;
				if (!ClientState.baoranIds.contains(le.getId())) continue;
				double dist = player.distanceTo(le);
				if (dist > 24.0) continue;

				Vec3 pos = new Vec3(le.getX(), le.getY() + le.getBbHeight() + 0.6, le.getZ());
				float sx = (float) (pos.x - cam.x);
				float sy = (float) (pos.y - cam.y);
				float sz = (float) (pos.z - cam.z);

				Matrix4f p = new Matrix4f(pose);
				p.translate(sx, sy, sz);
				p.scale(0.025f, -0.025f, 0.025f);
				float yaw = (float) (-Math.PI / 180.0 * player.getYRot());
				float pitch = (float) (Math.PI / 180.0 * player.getXRot());
				p.rotate(yaw, new Vector3f(0, 1, 0));
				p.rotate(pitch, new Vector3f(1, 0, 0));

				float alpha = dist > 16 ? (float) ((24.0 - dist) / 8.0) : 1.0f;
				int color = ((int) (alpha * 255) << 24) | 0xFFFF3030;
				font.drawInBatch("爆燃", -font.width("爆燃") / 2.0f, 0, color, false, p, buffers,
						net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH, 0, 0xF000F0);
			}
			buffers.endBatch();
		});
	}
}
