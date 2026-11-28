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
 * 刻点命名界面：一个输入框 + 确认 / 取消。
 * 记录新刻点后自动弹出（回车直接用默认名，ESC 跳过），也可在刻点列表点「改」打开。
 * 确认后发 action 17 给服务端；若来自列表，服务端会原样把列表送回来，断开后能接着选。
 */
public class YueQianNameScreen extends Screen {
	private final String raw;
	private final int index;
	private final String current;
	private final boolean fromList;
	private final boolean entityMode;
	private EditBox box;

	public YueQianNameScreen(String data, int index, String current, boolean fromList,
			boolean entityMode) {
		super(Component.literal("刻点命名"));
		this.raw = data == null ? "" : data;
		this.index = index;
		this.current = current == null ? "" : current;
		this.fromList = fromList;
		this.entityMode = entityMode;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	protected void init() {
		super.init();
		int cx = this.width / 2;
		int cy = this.height / 2;

		this.box = new EditBox(this.font, cx - 100, cy - 8, 200, 20, Component.literal("刻点名字"));
		this.box.setMaxLength(YueQian.NAME_MAX);
		this.box.setValue(current.isBlank() ? "刻点 " + (index + 1) : current);
		// 竖线与换行是刻点行的分隔符，直接挡在输入阶段
		this.box.setFilter(s -> s.indexOf('|') < 0 && s.indexOf('\n') < 0 && s.indexOf('\r') < 0);
		this.addRenderableWidget(this.box);
		this.setInitialFocus(this.box);

		this.addRenderableWidget(Button.builder(Component.literal("确认"), b -> this.confirm())
				.bounds(cx - 102, cy + 22, 100, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("取消"), b -> this.cancel())
				.bounds(cx + 2, cy + 22, 100, 20).build());
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		UiTheme.backdrop(g, this.width, this.height, 0xC8);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		this.renderBackground(g, mouseX, mouseY, delta);
		int cx = this.width / 2;
		int cy = this.height / 2;
		UiTheme.panel(g, cx - 120, cy - 46, 240, 112, true);
		UiTheme.title(g, this.font, "刻 点 命 名", cx, cy - 36);
		super.render(g, mouseX, mouseY, delta);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			this.confirm();
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.cancel();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	private void confirm() {
		String name = YueQian.sanitize(this.box.getValue());
		ClientPlayNetworking.send(new ReverbActionPayload(17, index
				+ "\u0001" + (fromList ? "1" : "0") + (entityMode ? "1" : "0")
				+ "\u0001" + name));
		// 来自列表时服务端改完会把列表送回；这里先关掉，避免和自动重开打架
		Minecraft.getInstance().setScreen(null);
	}

	private void cancel() {
		if (fromList) {
			YueQianScreen.open(raw, entityMode, false);
		} else {
			Minecraft.getInstance().setScreen(null);
		}
	}

	/** 供网络回调直接打开 */
	public static void open(String data, int index, String current, boolean fromList,
			boolean entityMode) {
		Minecraft.getInstance().setScreen(
				new YueQianNameScreen(data, index, current, fromList, entityMode));
	}
}
