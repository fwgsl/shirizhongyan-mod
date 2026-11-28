package com.shirizhongyan.client;

import com.shirizhongyan.item.ModItems;
import com.shirizhongyan.network.ReverbActionPayload;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import org.lwjgl.glfw.GLFW;

/**
 * 巧物折纸选择界面：左纸皇冠、右纸剑；下方左取消、右确认。
 * 确认后删除手中一整组纸并给予所选物品。
 */
public class PaperCraftScreen extends Screen {
	private static final int LEFT = 0;   // 纸皇冠
	private static final int RIGHT = 1;  // 纸剑
	private int selected = LEFT;

	public PaperCraftScreen() {
		super(Component.literal("巧物折纸"));
	}

	@Override
	public void init() {
		super.init();
		int w = this.width;
		int h = this.height;

		this.addRenderableWidget(Button.builder(Component.literal("取消"),
				b -> this.onClose())
				.bounds(w / 2 - 130, h / 2 + 70, 120, 24).build());
		this.addRenderableWidget(Button.builder(Component.literal("确认"),
				b -> confirm())
				.bounds(w / 2 + 10, h / 2 + 70, 120, 24).build());
	}

	/** 确认：发送选择（action=4），服务端验证并消耗 64 张纸后给物品 */
	private void confirm() {
		String choice = selected == LEFT ? "paper_crown" : "paper_sword";
		ClientPlayNetworking.send(new ReverbActionPayload(4, choice));
		this.onClose();
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		UiTheme.backdrop(g, this.width, this.height, 0xC8);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		this.renderBackground(g, mouseX, mouseY, partialTick);
		int cx = this.width / 2;
		int cy = this.height / 2;
		UiTheme.title(g, this.font, "巧 物 折 纸", cx, cy - 84);
		UiTheme.subtitle(g, this.font, "将一整组纸折成……", cx, cy - 66);

		// 左：纸皇冠
		int lx = cx - 110;
		renderOption(g, lx, cy - 20, new ItemStack(ModItems.PAPER_CROWN),
				"纸皇冠", "村庄英雄 II  ·  防御 1", selected == LEFT);
		// 右：纸剑
		int rx = cx + 30;
		renderOption(g, rx, cy - 20, new ItemStack(ModItems.PAPER_SWORD),
				"纸剑", "攻击 7  ·  攻速 1.6  ·  耐久 50", selected == RIGHT);

		UiTheme.divider(g, cx, cy + 96, 120);
		g.drawCenteredString(this.font, "← → 选择　·　回车确认　·　ESC 取消", cx, cy + 104, UiTheme.TEXT_DIM);
	}

	private void renderOption(GuiGraphics g, int x, int y, ItemStack stack, String name, String desc, boolean sel) {
		int boxW = 80;
		int boxH = 80;
		UiTheme.panel(g, x, y, boxW, boxH, false);
		if (sel) {
			UiTheme.highlight(g, x - 5, y - 5, boxW + 10, 0xFFD6A82C);
			UiTheme.frame(g, x, y, boxW, boxH, 0x80C9A227);
		} else {
			UiTheme.frame(g, x, y, boxW, boxH, 0x40C9A227);
		}
		g.renderItem(stack, x + boxW / 2 - 8, y + 10);
		g.drawCenteredString(this.font, name, x + boxW / 2, y + 34,
				sel ? UiTheme.GOLD_BRIGHT : UiTheme.TEXT);
		// 描述可能超宽，拆两行
		var lines = this.font.split(Component.literal(desc), boxW - 8);
		for (int i = 0; i < lines.size() && i < 2; i++) {
			g.drawCenteredString(this.font, lines.get(i), x + boxW / 2, y + 48 + i * 11, UiTheme.TEXT_DIM);
		}
		if (sel) {
			g.drawCenteredString(this.font, "▾ 已选", x + boxW / 2, y + boxH - 14, UiTheme.GOLD);
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_A) {
			selected = LEFT;
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_RIGHT || keyCode == GLFW.GLFW_KEY_D) {
			selected = RIGHT;
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			confirm();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		int cx = this.width / 2;
		int cy = this.height / 2;
		int lx = cx - 110;
		int rx = cx + 30;
		int y = cy - 20;
		if (mouseX >= lx - 4 && mouseX <= lx + 84 && mouseY >= y - 4 && mouseY <= y + 84) {
			selected = LEFT;
			return true;
		}
		if (mouseX >= rx - 4 && mouseX <= rx + 84 && mouseY >= y - 4 && mouseY <= y + 84) {
			selected = RIGHT;
			return true;
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	/** 直接打开（服务端已确认条件） */
	public static void open() {
		Minecraft.getInstance().setScreen(new PaperCraftScreen());
	}
}
