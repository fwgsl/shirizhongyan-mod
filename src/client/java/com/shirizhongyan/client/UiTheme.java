package com.shirizhongyan.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * 界面统一视觉主题（《十日终焉》）：暗紫羊皮纸底纹 + 暗金描边 + 血红点缀。
 *
 * 所有自定义界面（回响轮盘 / 快捷键设置 / 纸工工作台）共用本类，
 * 保证色调、标题、边框一致；底纹贴图取自 textures/gui/panel.png（16x16 可平铺）。
 */
public final class UiTheme {
	/** 暗紫羊皮纸底纹（16x16 可平铺） */
	public static final ResourceLocation PANEL =
			ResourceLocation.fromNamespaceAndPath("shirizhongyan", "textures/gui/panel.png");

	public static final int GOLD = 0xFFD6A82C;
	public static final int GOLD_BRIGHT = 0xFFFFD966;
	public static final int GOLD_DIM = 0xFF7E5F14;
	public static final int BLOOD = 0xFFB01B21;
	public static final int BLOOD_DIM = 0xFF5E0A0E;
	public static final int TEXT = 0xFFE8DFCB;
	public static final int TEXT_DIM = 0xFF9A8F7C;
	public static final int PANEL_DARK = 0xE0140E1C;

	private UiTheme() {
	}

	/** 全屏背幕：半透明暗紫 + 极淡的底纹（只在屏幕边缘撒几块，避免大量 draw call） */
	public static void backdrop(GuiGraphics g, int w, int h, int alpha) {
		g.fill(0, 0, w, h, (alpha << 24) | 0x0E0814);
		// 四周各铺一条底纹，形成"纸边"质感
		int step = 16;
		int band = 32;
		for (int x = 0; x < w; x += step) {
			for (int y = 0; y < band; y += step) {
				g.blit(PANEL, x, y, step, step, 0.0F, 0.0F, 16, 16, 16, 16);
				g.blit(PANEL, x, h - band + y, step, step, 0.0F, 0.0F, 16, 16, 16, 16);
			}
		}
	}

	/** 一块带底纹的矩形面板（先铺底纹，再压暗，最后描边） */
	public static void panel(GuiGraphics g, int x, int y, int w, int h, boolean border) {
		int step = 16;
		for (int ty = 0; ty < h; ty += step) {
			for (int tx = 0; tx < w; tx += step) {
				int cw = Math.min(step, w - tx);
				int ch = Math.min(step, h - ty);
				g.blit(PANEL, x + tx, y + ty, cw, ch, 0.0F, 0.0F, cw, ch, 16, 16);
			}
		}
		g.fill(x, y, x + w, y + h, PANEL_DARK);
		if (border) {
			frame(g, x - 1, y - 1, w + 2, h + 2, GOLD_DIM);
			frame(g, x, y, w, h, 0x60C9A227);
		}
	}

	/** 1px 矩形描边 */
	public static void frame(GuiGraphics g, int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + 1, color);
		g.fill(x, y + h - 1, x + w, y + h, color);
		g.fill(x, y + 1, x + 1, y + h - 1, color);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
	}

	/** 标题：金色文字 + 两侧渐隐装饰线 */
	public static void title(GuiGraphics g, Font font, String text, int cx, int y) {
		int tw = font.width(text);
		int lx = cx - tw / 2;
		int rx = cx + tw / 2;
		for (int i = 0; i < 30; i += 2) {
			int a = 0xFF - i * 7;
			int col = (Math.max(0x30, a) << 24) | 0xD6A82C;
			g.fill(lx - 12 - i, y + 4, lx - 12 - i + 2, y + 5, col);
			g.fill(rx + 12 + i, y + 4, rx + 12 + i + 2, y + 5, col);
		}
		g.drawCenteredString(font, text, cx, y, GOLD_BRIGHT);
	}

	/** 副标题 */
	public static void subtitle(GuiGraphics g, Font font, String text, int cx, int y) {
		g.drawCenteredString(font, text, cx, y, TEXT_DIM);
	}

	/** 选中高亮框：金色角标 + 半透明底 */
	public static void highlight(GuiGraphics g, int x, int y, int size, int color) {
		g.fill(x, y, x + size, y + size, (color & 0x00FFFFFF) | 0x40000000);
		int c = (color & 0x00FFFFFF) | 0xFF000000;
		// 四角 L 形，比整圈边框更轻盈
		int L = Math.max(3, size / 4);
		g.fill(x, y, x + L, y + 1, c);
		g.fill(x, y, x + 1, y + L, c);
		g.fill(x + size - L, y, x + size, y + 1, c);
		g.fill(x + size - 1, y, x + size, y + L, c);
		g.fill(x, y + size - 1, x + L, y + size, c);
		g.fill(x, y + size - L, x + 1, y + size, c);
		g.fill(x + size - L, y + size - 1, x + size, y + size, c);
		g.fill(x + size - 1, y + size - L, x + size, y + size, c);
	}

	/** 键码 → 显示名 */
	public static String keyName(int key) {
		String n = org.lwjgl.glfw.GLFW.glfwGetKeyName(key, 0);
		return n != null ? n.toUpperCase() : "键" + key;
	}

	/** 分隔线（中间金、两端渐隐） */
	public static void divider(GuiGraphics g, int cx, int y, int halfWidth) {
		for (int i = 0; i < halfWidth; i += 2) {
			int a = 0xB0 - (int) (0x90 * i / (float) Math.max(1, halfWidth));
			int col = (Math.max(0x20, a) << 24) | 0x7E5F14;
			g.fill(cx - i - 2, y, cx - i, y + 1, col);
			g.fill(cx + i, y, cx + i + 2, y + 1, col);
		}
	}
}
