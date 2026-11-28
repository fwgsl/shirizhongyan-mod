package com.shirizhongyan.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 快捷键设置界面：
 *  - 点击某行后按新键即可改键
 *  - 按住某行上下拖动可调整显示顺序（仅视觉顺序，不影响功能）
 *  - F9 恢复默认按键
 */
public class SettingsScreen extends Screen {
	// v2.9.24：四个回响专属直触键（离析崩解 / 爆燃燃印 / 爆燃引爆 / 生生息种）
	// 已全部并入技能轮盘，设置列表只保留 5 个系统键与通用「攫取眼球」。
	private static final String[] LABELS = {
			"打开回响轮盘", "开启 / 关闭回响", "攫取眼球", "打开技能轮盘", "使用选中技能"
	};
	private static final int COUNT = LABELS.length;
	// 行高 19：5 行共 95px，一屏装下，不再有被切掉的行。
	private static final int ROW_H = 19;
	private static final int ROW_START_Y = 44;
	private static final int VIEW_H = COUNT * ROW_H;

	/** 显示顺序：displayOrder.get(i) = 该行对应的逻辑索引 0~4 */
	private final List<Integer> displayOrder = new ArrayList<>();
	private int listening = -1;
	// 拖拽排序状态
	private int dragFrom = -1;
	private double dragStartY = 0;
	private boolean wasClick = false;
	// 滚动偏移
	private double scroll = 0;

	public SettingsScreen() {
		super(Component.literal("快捷键设置"));
		for (int i = 0; i < COUNT; i++) displayOrder.add(i);
	}

	@Override
	public void init() {
		// 返回按钮贴屏幕底部，并保证不会压到列表面板
		int btnY = Math.max(ROW_START_Y + VIEW_H + 8, this.height - 22);
		this.addRenderableWidget(Button.builder(Component.literal("返回回响轮盘"),
				b -> {
					this.onClose();
					Minecraft.getInstance().setScreen(new ReverbSelectionScreen());
				})
				.bounds(this.width / 2 - 60, btnY, 120, 15).build());
	}

	/** 特殊键的可读名（glfwGetKeyName 对功能键返回 null，会露出「键位 343」这种原始码）。 */
	private static String specialKeyName(int key) {
		String f = switch (key) {
			case GLFW.GLFW_KEY_SPACE -> "空格";
			case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> "回车";
			case GLFW.GLFW_KEY_TAB -> "Tab";
			case GLFW.GLFW_KEY_BACKSPACE -> "退格";
			case GLFW.GLFW_KEY_LEFT_SHIFT -> "左Shift";
			case GLFW.GLFW_KEY_RIGHT_SHIFT -> "右Shift";
			case GLFW.GLFW_KEY_LEFT_CONTROL -> "左Ctrl";
			case GLFW.GLFW_KEY_RIGHT_CONTROL -> "右Ctrl";
			case GLFW.GLFW_KEY_LEFT_ALT -> "左Alt";
			case GLFW.GLFW_KEY_RIGHT_ALT -> "右Alt";
			case GLFW.GLFW_KEY_LEFT_SUPER -> "左Win";
			case GLFW.GLFW_KEY_RIGHT_SUPER -> "右Win";
			case GLFW.GLFW_KEY_CAPS_LOCK -> "CapsLock";
			case GLFW.GLFW_KEY_UP -> "↑";
			case GLFW.GLFW_KEY_DOWN -> "↓";
			case GLFW.GLFW_KEY_LEFT -> "←";
			case GLFW.GLFW_KEY_RIGHT -> "→";
			case GLFW.GLFW_KEY_INSERT -> "Ins";
			case GLFW.GLFW_KEY_DELETE -> "Del";
			case GLFW.GLFW_KEY_HOME -> "Home";
			case GLFW.GLFW_KEY_END -> "End";
			case GLFW.GLFW_KEY_PAGE_UP -> "PgUp";
			case GLFW.GLFW_KEY_PAGE_DOWN -> "PgDn";
			case GLFW.GLFW_KEY_NUM_LOCK -> "NumLock";
			case GLFW.GLFW_KEY_MENU -> "菜单键";
			default -> null;
		};
		if (f != null) return f;
		if (key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F25) {
			return "F" + (key - GLFW.GLFW_KEY_F1 + 1);
		}
		return null;
	}

	private static String keyName(int logicalIdx) {
		int key = switch (logicalIdx) {
			case 1 -> KeyConfig.keyToggle;
			case 2 -> KeyConfig.keySacrifice;
			case 3 -> KeyConfig.keySkillWheel;
			case 4 -> KeyConfig.keySkillUse;
			default -> KeyConfig.keyOpen;
		};
		String n = GLFW.glfwGetKeyName(key, 0);
		if (n != null) return n.toUpperCase();
		String s = specialKeyName(key);
		return s != null ? s : "未绑定";
	}

	/** 根据显示行号取逻辑索引 */
	private int logicalAt(int rowDisplayIdx) {
		return displayOrder.get(rowDisplayIdx);
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		UiTheme.backdrop(g, this.width, this.height, 0xC8);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		this.renderBackground(g, mouseX, mouseY, delta);
		super.render(g, mouseX, mouseY, delta);
		int cx = this.width / 2;
		UiTheme.title(g, this.font, "快 捷 键 设 置", cx, 10);
		// 副标题一行两用：平时是操作提示，改键时换成金色「请按下新的按键」——
		// 原先这条提示画在面板下方，窗口不高时会被屏幕下沿切掉。
		if (listening >= 0) {
			g.drawCenteredString(this.font, "请按下新的按键……（ESC 取消）", cx, 28,
					UiTheme.GOLD_BRIGHT);
		} else {
			UiTheme.subtitle(g, this.font, "点击改键　·　按住行拖动排序　·　F9 恢复默认", cx, 28);
		}

		int boxW = 260;
		int boxX = cx - boxW / 2;
		int totalH = COUNT * ROW_H;
		int maxScroll = Math.max(0, totalH - VIEW_H);
		scroll = Math.max(0, Math.min(scroll, maxScroll));
		// 面板（底纹 + 金边）
		UiTheme.panel(g, boxX - 6, ROW_START_Y - 6, boxW + 12, VIEW_H + 12, true);
		// 滚动条（金色滑块）
		if (maxScroll > 0) {
			int barH = (int) ((double) VIEW_H / totalH * VIEW_H);
			int barY = ROW_START_Y + (int) ((double) scroll / maxScroll * (VIEW_H - barH));
			int barX = boxX + boxW + 8;
			g.fill(barX - 1, ROW_START_Y - 1, barX + 7, ROW_START_Y + VIEW_H + 1, 0xC0201828);
			g.fill(barX, barY, barX + 6, barY + barH, UiTheme.GOLD);
			g.fill(barX, barY, barX + 6, barY + 1, UiTheme.GOLD_BRIGHT);
		}
		// 裁剪可视区
		g.enableScissor(boxX - 4, ROW_START_Y, boxX + boxW + 12, ROW_START_Y + VIEW_H);
		for (int row = 0; row < COUNT; row++) {
			int logicalIdx = logicalAt(row);
			int y = ROW_START_Y + row * ROW_H - (int) scroll;
			if (y + ROW_H < ROW_START_Y || y > ROW_START_Y + VIEW_H) continue;
			boolean draggingThis = (dragFrom == logicalIdx);
			boolean hovered = mouseX >= boxX && mouseX <= boxX + boxW
					&& mouseY >= y && mouseY <= y + ROW_H - 2;
			int bg;
			if (draggingThis) {
				bg = 0xC04A2340;
			} else if (hovered && listening < 0) {
				bg = 0xC02E1E3C;
			} else {
				bg = 0xB01A1226;
			}
			g.fill(boxX, y, boxX + boxW, y + ROW_H - 2, bg);
			// 左侧血液色竖条（hover/拖拽时亮起）
			g.fill(boxX, y, boxX + 2, y + ROW_H - 2,
					draggingThis ? UiTheme.GOLD_BRIGHT : (hovered ? UiTheme.GOLD : UiTheme.BLOOD_DIM));
			// 拖拽把手
			g.drawString(this.font, "⋮⋮", boxX + 6, y + 5, hovered ? 0xC8B08A : 0x6A5E52);
			String label;
			if (listening == logicalIdx) {
				label = LABELS[logicalIdx] + "： 按下新按键…";
			} else {
				label = LABELS[logicalIdx];
			}
			int color = listening == logicalIdx ? UiTheme.GOLD_BRIGHT
					: (draggingThis ? 0xFFFFFFFF : (hovered ? UiTheme.TEXT : 0xFFB8AE9C));
			g.drawString(this.font, label, boxX + 22, y + 5, color);
			// 右侧键名
			if (listening != logicalIdx) {
				String kn = keyName(logicalIdx);
				int kw = this.font.width(kn);
				g.fill(boxX + boxW - kw - 16, y + 3, boxX + boxW - 8, y + 15, 0x80201018);
				UiTheme.frame(g, boxX + boxW - kw - 16, y + 3, kw + 8, 12, 0x60C9A227);
				g.drawString(this.font, kn, boxX + boxW - kw - 12, y + 5, UiTheme.GOLD_BRIGHT);
			}
		}
		g.disableScissor();
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
		scroll -= dy * 16;
		return true;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0 && listening < 0) {
			int boxW = 260;
			int boxX = this.width / 2 - boxW / 2;
			for (int row = 0; row < COUNT; row++) {
				// 必须和 render() 一样减去 scroll —— 之前这里漏了，
				// 滚动后点最下面那行会被判成它上面的一行。
				int y = ROW_START_Y + row * ROW_H - (int) scroll;
				if (mouseX >= boxX && mouseX <= boxX + boxW && mouseY >= y && mouseY < y + ROW_H) {
					dragFrom = logicalAt(row);
					dragStartY = mouseY;
					wasClick = true;
					return true;
				}
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (dragFrom >= 0 && button == 0) {
			// 移动超过 5px 判定为拖拽（非点击）
			if (Math.abs(mouseY - dragStartY) > 5) {
				wasClick = false;
			}
			if (!wasClick) {
				int boxW = 260;
				int boxX = this.width / 2 - boxW / 2;
				// 根据鼠标 Y 找到目标显示行
				int targetRow = (int) ((mouseY + scroll - ROW_START_Y) / ROW_H);
				targetRow = Math.max(0, Math.min(COUNT - 1, targetRow));
				// 当前 dragFrom 在 displayOrder 中的位置
				int curIdx = displayOrder.indexOf(dragFrom);
				if (curIdx != targetRow) {
					displayOrder.remove(curIdx);
					displayOrder.add(targetRow, dragFrom);
				}
				return true;
			}
		}
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (button == 0 && dragFrom >= 0) {
			if (wasClick) {
				// 未拖动 = 点击 → 进入改键模式
				listening = dragFrom;
			}
			dragFrom = -1;
			wasClick = false;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_F9) {
			KeyConfig.reset();
			KeyConfig.save();
			listening = -1;
			return true;
		}
		if (listening >= 0 && keyCode != GLFW.GLFW_KEY_ESCAPE) {
			switch (listening) {
				case 0 -> KeyConfig.keyOpen = keyCode;
				case 1 -> KeyConfig.keyToggle = keyCode;
				case 2 -> KeyConfig.keySacrifice = keyCode;
				case 3 -> KeyConfig.keySkillWheel = keyCode;
				case 4 -> KeyConfig.keySkillUse = keyCode;
				default -> { }
			}
			KeyConfig.save();
			listening = -1;
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}
}
