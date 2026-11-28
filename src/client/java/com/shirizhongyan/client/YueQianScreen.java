package com.shirizhongyan.client;

import com.shirizhongyan.network.ReverbActionPayload;
import com.shirizhongyan.reverbs.YueQian;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import org.lwjgl.glfw.GLFW;

/**
 * 「跃迁」刻点列表：一列刻点 + 每行一个「改」按钮用于改名字，点中主体即传送并关闭。
 * 数据由服务端 YueQianScreenPayload 下发；entityMode = true 时点选的刻点用于「送离」
 * 准星选中的生物，否则传送玩家自己。
 *
 * <p>v2.9.29：修掉标题与第一条刻点重叠（标题位置由列表顶端反推，不再用固定偏移），
 * 并支持自定义命名。</p>
 */
public class YueQianScreen extends Screen {
	private static final int ROW_H = 26;
	private static final int BTN_W = 236;
	private static final int BTN_H = 20;
	private static final int REN_W = 28;

	private final String raw;
	private final boolean entityMode;
	private final boolean replace;

	public YueQianScreen(String data, boolean entityMode, boolean replace) {
		super(Component.literal("跃迁"));
		this.raw = data == null ? "" : data;
		this.entityMode = entityMode;
		this.replace = replace;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		super.init();
		java.util.List<String> lines = YueQian.displayLines(raw);
		int cx = this.width / 2;
		int top = listTop(lines.size());
		for (int i = 0; i < lines.size(); i++) {
			final int index = i;
			this.addRenderableWidget(Button.builder(Component.literal(lines.get(i)),
					b -> {
						// 替换模式下点哪一处，就用暂存的新刻点覆盖哪一处
						ClientPlayNetworking.send(new ReverbActionPayload(
								replace ? 20 : 14, (entityMode ? "e" : "") + index));
						this.onClose();
					}).bounds(cx - (BTN_W + 4 + REN_W) / 2, top + i * ROW_H, BTN_W, BTN_H).build());
			// 「改」：就地打开命名界面，不打断列表（取消可原样退回）
			this.addRenderableWidget(Button.builder(Component.literal("改"),
					b -> Minecraft.getInstance().setScreen(new YueQianNameScreen(
							raw, index, YueQian.nameAt(raw, index), true, entityMode)))
					.bounds(cx - (BTN_W + 4 + REN_W) / 2 + BTN_W + 4, top + i * ROW_H, REN_W, BTN_H)
					.build());
		}
	}

	/** 列表顶端：按行数居中，并保证标题（top - 30）不会落到屏幕上方之外 */
	private int listTop(int count) {
		int listH = Math.max(1, count) * ROW_H;
		return Math.max(46, (this.height - listH) / 2 + 12);
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		UiTheme.backdrop(g, this.width, this.height, 0xC8);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		this.renderBackground(g, mouseX, mouseY, delta);
		java.util.List<String> lines = YueQian.displayLines(raw);
		int top = listTop(lines.size());
		String head = replace ? "跃 迁 · 替 换" : (entityMode ? "跃 迁 · 送 离" : "跃 迁");
		UiTheme.title(g, this.font, head, this.width / 2, top - 30);
		if (lines.isEmpty()) {
			g.drawCenteredString(this.font, "尚无刻点", this.width / 2, top + 4, UiTheme.TEXT_DIM);
		}
		super.render(g, mouseX, mouseY, delta);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.onClose();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	/** 供网络回调直接打开（替换模式由服务端在下发数据时置位） */
	public static void open(String data, boolean entityMode, boolean replace) {
		Minecraft.getInstance().setScreen(new YueQianScreen(data, entityMode, replace));
	}
}
