package com.shirizhongyan.client;

import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * 夺魂期间，屏幕左侧那块「肉身」面板。
 *
 * <p>视角被搬到别人身体里之后，最先丢掉的是方位感：你完全看不到自己那具壳子，
 * 不知道它在哪、还剩多少血、离得多远。等到心魄被拽回来时，往往已经站在
 * 一个自己都没预料到的地方。所以这里常驻三样东西：</p>
 *
 * <ul>
 *   <li><strong>距离</strong>——被控身体与肉身之间多少格，超过脱离上限会变红；</li>
 *   <li><strong>方向指针</strong>——一枚小点绕圈，指向肉身所在方位（以你当前朝向为上方）；</li>
 *   <li><strong>血量</strong>——肉身的生命。它就站在出体的那一点上，看得见也打得着，
 *       而且不再刀枪不入：被丢在哪儿，那儿的僵尸就会上来啃。这块血条是你唯一的警报。</li>
 * </ul>
 *
 * <p>位置刻意贴在理智条下面（x=8 对齐、y=46），既不挡准星，也不碰底部物品栏。</p>
 */
public final class PuppetHud {
	/** 与 DuoXinPo.LEASH_RANGE 同值：超过就快断了 */
	private static final float WARN_DISTANCE = 128.0F;
	private static final float DANGER_DISTANCE = 100.0F;

	private PuppetHud() {
	}

	public static void register() {
		HudRenderCallback.EVENT.register((g, delta) -> render(g));
	}

	private static void render(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer self = mc.player;
		if (self == null || mc.level == null || mc.screen != null) {
			return;
		}
		if (!PuppetClient.active()) {
			return;
		}
		Entity cam = mc.getCameraEntity();
		if (cam == null || cam == self) {
			return;
		}

		float dist = (float) Math.sqrt(self.distanceToSqr(cam));
		float hpRatio = self.getMaxHealth() <= 0.0F ? 0.0F
				: Mth.clamp(self.getHealth() / self.getMaxHealth(), 0.0F, 1.0F);
		boolean danger = dist >= DANGER_DISTANCE;

		int x = 8;
		int y = 46;
		int w = 120;
		int h = 22;

		// 底与边框：与理智条同一套暗金风格
		g.fill(x - 3, y - 3, x + w + 3, y + h + 3, 0xB00E0812);
		g.fill(x - 3, y - 3, x + w + 3, y - 2, 0x50C9A227);
		g.fill(x - 3, y + h + 2, x + w + 3, y + h + 3, 0x30C9A227);

		// 标题（受击时变色——你的眼睛在别人脑袋里，只能靠这一行知道壳子在挨啃）
		boolean hurt = self.hurtTime > 0;
		String title = hurt ? "肉身 · 受击" : "肉身";
		g.drawString(mc.font, title, x, y, hurt ? 0xFFE05555 : 0xFF9A8F7C, false);

		// 距离（右对齐到指针左侧）
		String distText = Math.round(dist) + " 格";
		int distColor = danger ? 0xFFC94A4A : 0xFF8A8070;
		g.drawString(mc.font, distText,
				x + w - 22 - mc.font.width(distText), y, distColor, false);

		// 方向指针：以当前朝向为上方，一枚小点绕圈指向肉身
		int cx = x + w - 8;
		int cy = y + 3;
		double bearing = Math.toDegrees(Mth.atan2(self.getZ() - cam.getZ(),
				self.getX() - cam.getX())) - 90.0;
		float rel = Mth.wrapDegrees((float) bearing - cam.getYRot());
		double rad = Math.toRadians(-90.0 + rel);
		for (int k = 2; k <= 6; k++) {
			int px = cx + (int) Math.round(Math.cos(rad) * k);
			int py = cy + (int) Math.round(Math.sin(rad) * k);
			g.fill(px, py, px + 2, py + 2, danger ? 0xFFD85C5C : 0xFFD86BE0);
		}
		// 圈心：代表你自己（镜头里的这具身体）
		g.fill(cx, cy, cx + 1, cy + 1, 0x60FFFFFF);

		// 血条
		int by = y + h - 6;
		int bx = x;
		int bw = w - 2;
		g.fill(bx, by, bx + bw, by + 4, 0xFF1A1220);
		int fill = Math.round(bw * hpRatio);
		if (fill > 0) {
			int col = hpRatio > 0.5F ? 0xFFB33A3A : hpRatio > 0.25F ? 0xFFC9772E : 0xFFE0453B;
			g.fill(bx, by, bx + fill, by + 4, col);
			g.fill(bx, by, bx + fill, by + 1, 0x40FFFFFF);
		}
		// 20 点血一格的小刻度（每 1/10 一条），方便估读
		for (int i = 1; i < 10; i++) {
			int tx = bx + bw * i / 10;
			g.fill(tx, by, tx + 1, by + 4, 0x40000000);
		}
	}
}
