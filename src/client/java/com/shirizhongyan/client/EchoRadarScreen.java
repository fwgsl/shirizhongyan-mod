package com.shirizhongyan.client;

import com.shirizhongyan.network.EchoRadarDataPayload;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 「残响显示屏」的扫描结果：半径 128 格内<b>此刻正在回响</b>的生物与玩家。
 *
 * <p>一行一位，玩家排在生物前面。回响那一列念的是整句话——「我听到了「嫁祸」的回响」，
 * 不是「嫁祸×1」；玩家身上的回响跟生物一样要念，靠名字的颜色区分（青蓝＝玩家）。</p>
 *
 * <p>屏上只出现「正在响」的：玩家＝开着回响，生物＝回响处在激荡窗口里。
 * 带响但没在响的不上屏——那是花名册，不是这块屏要报的东西。标题里仍然给出
 * 「在册 N 只」，那是本次扫描到的活物总数，只用来交代扫了多大一片。</p>
 */
public class EchoRadarScreen extends Screen {
	private static final int ROW_H = 13;
	private static final int PANEL_MAX_W = 580;
	private static final int PANEL_MAX_H = 320;
	/** 名字列宽（像素） */
	private static final int NAME_W = 128;

	/** 一行：名字、距离、相对坐标、是不是玩家、念的那句话 */
	private record Row(String name, int dist, int dx, int dy, int dz, boolean player, String phrase) {
		boolean hasReverb() {
			return !phrase.isEmpty();
		}
	}

	private final List<Row> rows = new ArrayList<>();
	private final int total;
	private final int withReverb;
	private final int players;
	private final int radius;
	private int scroll;

	public EchoRadarScreen(EchoRadarDataPayload payload) {
		super(Component.literal("残响显示屏"));
		this.total = payload.total();
		this.withReverb = payload.withReverb();
		this.players = payload.players();
		this.radius = payload.radius();
		String data = payload.data();
		if (data != null && !data.isEmpty()) {
			for (String line : data.split("\n")) {
				String[] f = line.split("\t", -1);
				if (f.length < 7) {
					continue;
				}
				try {
					rows.add(new Row(f[0], Integer.parseInt(f[1]), Integer.parseInt(f[2]),
							Integer.parseInt(f[3]), Integer.parseInt(f[4]),
							"p".equals(f[5]), f[6]));
				} catch (NumberFormatException ignored) {
					// 单行坏了就跳过，不影响整页
				}
			}
		}
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private int panelW() {
		return Math.min(PANEL_MAX_W, Math.max(260, this.width - 40));
	}

	private int panelH() {
		return Math.min(PANEL_MAX_H, Math.max(150, this.height - 40));
	}

	private int listTop() {
		return (this.height - panelH()) / 2 + 44;
	}

	private int listH() {
		int bottom = (this.height + panelH()) / 2 - 16;
		return Math.max(ROW_H, bottom - listTop());
	}

	/** 一屏能放几行 */
	private int visibleRows() {
		return listH() / ROW_H;
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		UiTheme.backdrop(g, this.width, this.height, 0xC8);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		this.renderBackground(g, mouseX, mouseY, delta);

		int pw = panelW();
		int ph = panelH();
		int px = (this.width - pw) / 2;
		int py = (this.height - ph) / 2;
		UiTheme.panel(g, px, py, pw, ph, true);

		UiTheme.title(g, this.font, "残 响 · 显 示 屏", this.width / 2, py + 12);
		String sub = "半径 " + radius + " 格 ｜ 在册 " + total + " 只（玩家 " + players + "）"
				+ " ｜ 正在回响 " + withReverb + " 只";
		UiTheme.subtitle(g, this.font, sub, this.width / 2, py + 26);

		int top = listTop();
		int bottom = top + listH();
		int nameX = px + 52;
		int phraseX = nameX + NAME_W + 8;
		g.fill(px + 8, top, px + pw - 8, top + 1, 0x40D6A82C);

		if (rows.isEmpty()) {
			g.drawCenteredString(this.font, "此刻四下无声——没有谁正在回响", this.width / 2, top + 20, UiTheme.TEXT_DIM);
		} else {
			g.enableScissor(px + 8, top + 1, px + pw - 8, bottom);
			int view = visibleRows();
			int last = Math.min(rows.size(), scroll + view);
			for (int i = scroll; i < last; i++) {
				Row r = rows.get(i);
				int y = top + 2 + (i - scroll) * ROW_H;
				if (i % 2 == 1) {
					g.fill(px + 8, y, px + pw - 8, y + ROW_H, 0x18140E1C);
				}
				// 距离：右对齐到名字列左侧
				String d = r.dist() + "m";
				g.drawString(this.font, d, px + 44 - this.font.width(d), y + 2,
						r.hasReverb() ? UiTheme.GOLD : UiTheme.TEXT_DIM, false);
				// 名字：玩家用青蓝，一眼分得出来
				String name = this.font.plainSubstrByWidth(r.name(), NAME_W);
				int nameColor = r.player() ? 0xFF9BD8FF : (r.hasReverb() ? UiTheme.TEXT : UiTheme.TEXT_DIM);
				g.drawString(this.font, name, nameX, y + 2, nameColor, false);
				// 回响：一句人话
				if (r.hasReverb()) {
					g.drawString(this.font,
							this.font.plainSubstrByWidth(r.phrase(), pw - (phraseX - px) - 12),
							phraseX, y + 2, r.player() ? 0xFF9ADFFF : 0xFF6FE0D0, false);
				}
			}
			g.disableScissor();
		}

		// 滚动指示：右侧一条细轨
		int view = visibleRows();
		if (rows.size() > view) {
			int trackH = listH() - 2;
			int thumbH = Math.max(10, trackH * view / rows.size());
			int maxScroll = Math.max(1, rows.size() - view);
			int thumbY = top + 1 + (trackH - thumbH) * scroll / maxScroll;
			g.fill(px + pw - 6, top + 1, px + pw - 5, top + 1 + trackH, 0x20D6A82C);
			g.fill(px + pw - 7, thumbY, px + pw - 4, thumbY + thumbH, 0x80D6A82C);
		}

		g.drawCenteredString(this.font, "右键屏幕刷新 · 滚轮翻页 · ESC 关闭",
				this.width / 2, py + ph - 12, UiTheme.TEXT_DIM);

		super.render(g, mouseX, mouseY, delta);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int max = Math.max(0, rows.size() - visibleRows());
		if (scrollY > 0) {
			scroll = Math.max(0, scroll - 1);
			return true;
		}
		if (scrollY < 0) {
			scroll = Math.min(max, scroll + 1);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		int max = Math.max(0, rows.size() - visibleRows());
		if (keyCode == GLFW.GLFW_KEY_DOWN) {
			scroll = Math.min(max, scroll + 1);
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_UP) {
			scroll = Math.max(0, scroll - 1);
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.onClose();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	public static void open(EchoRadarDataPayload payload) {
		Minecraft.getInstance().setScreen(new EchoRadarScreen(payload));
	}
}
