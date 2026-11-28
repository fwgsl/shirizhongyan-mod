package com.shirizhongyan.client;

import com.shirizhongyan.item.ModItems;
import com.shirizhongyan.network.ReverbActionPayload;
import com.shirizhongyan.reverbs.Reverb;
import com.shirizhongyan.reverbs.Reverbs;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.Objects;

/**
 * I 键回响选择界面（环形轮盘版）。
 *  - 已解锁回响沿圆环均匀分布，每个显示专属眼球图标
 *  - 滚轮 / 方向键 / 点击 / 鼠标按住拖拽旋转选中，回车确认
 *  - I 键或 ESC 关闭
 */
public class ReverbSelectionScreen extends Screen {
	private int selected = 0;
	private boolean dragging = false;

	public ReverbSelectionScreen() {
		super(Component.literal("回响轮盘"));
	}

	@Override
	public void init() {
		super.init();
		List<Reverb> defList = list();
		if (!defList.isEmpty()) {
			boolean selOk = ClientState.currentSelection != null
					&& defList.stream().anyMatch(r -> r.id.equals(ClientState.currentSelection));
			if (!selOk) {
				ClientState.currentSelection = defList.get(0).id;
			}
		}
		this.addRenderableWidget(Button.builder(Component.literal("设置"),
				b -> Minecraft.getInstance().setScreen(new SettingsScreen()))
				.bounds(this.width - 62, 8, 54, 20).build());
		this.addRenderableWidget(Button.builder(Component.literal("删除全部回响"),
				b -> {
					List<Reverb> list = list();
					if (!list.isEmpty()) {
						ClientPlayNetworking.send(new ReverbActionPayload(2, ""));
						Minecraft.getInstance().setScreen(null);
					}
				})
				.bounds(this.width - 110, 32, 100, 20).build());
	}

	private List<Reverb> list() {
		return ClientState.unlocked.stream()
				.map(Reverbs::get)
				.filter(Objects::nonNull)
				.toList();
	}

	/** 化形与双生花共用同一副躯壳，互为互斥项；其它回响返回 null */
	private static String exclusiveOther(String id) {
		if ("hua_xing".equals(id)) {
			return "shuang_sheng_hua";
		}
		if ("shuang_sheng_hua".equals(id)) {
			return "hua_xing";
		}
		return null;
	}

	private int cx() { return this.width / 2; }
	private int cy() { return this.height / 2 - 22; }
	private int radius() { return Math.min(Math.min(this.width, this.height) / 6, 85); }

	/** 根据鼠标相对圆心的角度，选中最靠近该角度的回响 */
	private void selectByAngle(double mouseX, double mouseY) {
		List<Reverb> list = list();
		int n = list.size();
		if (n == 0) return;
		double ang = Math.toDegrees(Math.atan2(mouseY - cy(), mouseX - cx()));
		double rel = (ang + 90 + 360) % 360;
		int idx = (int) Math.round(rel / (360.0 / n)) % n;
		selected = idx;
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		// 不用原版模糊背景，改用暗紫羊皮纸底纹
		UiTheme.backdrop(g, this.width, this.height, 0xC8);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		this.renderBackground(g, mouseX, mouseY, delta);
		super.render(g, mouseX, mouseY, delta);

		List<Reverb> list = list();
		int n = list.size();
		int cx = cx();
		int cy = cy();
		int radius = radius();

		UiTheme.title(g, this.font, "回 响 轮 盘", cx, 12);

		if (n == 0) {
			g.drawCenteredString(this.font, "尚未解锁任何回响", cx, cy - 6, UiTheme.TEXT_DIM);
			g.drawCenteredString(this.font, "击杀敌对生物以获得回响之眼", cx, cy + 8, UiTheme.TEXT_DIM);
			return;
		}

		// 轮盘外环（点阵圆，金色半透明，随时间缓慢流转）
		int steps = Math.max(96, n * 14);
		long t = System.currentTimeMillis();
		int phase = (int) ((t / 60) % steps);
		for (int i = 0; i < steps; i++) {
			double a = Math.PI * 2 * i / steps;
			int px = cx + (int) Math.round(Math.cos(a) * radius);
			int py = cy + (int) Math.round(Math.sin(a) * radius);
			boolean spark = ((i + phase) % 12) == 0;
			g.fill(px, py, px + 1, py + 1, spark ? 0x90FFD966 : 0x405E4A18);
		}

		// 中心到选中项的指针线
		{
			double ang = Math.toRadians(-90 + selected * 360.0 / n);
			int ex = cx + (int) (Math.cos(ang) * radius);
			int ey = cy + (int) (Math.sin(ang) * radius);
			for (int i = 0; i <= 18; i++) {
				int lx = cx + (ex - cx) * i / 18;
				int ly = cy + (ey - cy) * i / 18;
				g.fill(lx, ly, lx + 1, ly + 1, i > 14 ? 0xC0D6A82C : 0x50C9A227);
			}
		}

		for (int i = 0; i < n; i++) {
			Reverb r = list.get(i);
			double ang = Math.toRadians(-90 + i * 360.0 / n);
			int x = cx + (int) (Math.cos(ang) * radius);
			int y = cy + (int) (Math.sin(ang) * radius);
			boolean sel = i == selected;
			boolean active = ClientState.active.contains(r.id);
			if (sel) {
				UiTheme.highlight(g, x - 15, y - 15, 30, 0xFFD6A82C);
			} else if (active) {
				UiTheme.highlight(g, x - 12, y - 12, 24, 0x55FF88);
			}
			g.renderItem(new ItemStack(ModItems.getEyeItem(r.id)), x - 8, y - 8);
		}

		// 中心：当前回响名
		Reverb cur = list.get(selected);
		if (cur != null) {
			boolean on = ClientState.active.contains(cur.id);
			String nm = "「" + cur.name + "」";
			g.drawCenteredString(this.font, nm, cx, cy - 6, on ? 0xFF7CFF7C : UiTheme.TEXT);
			// 化形与双生花互斥：另一个正在生效时直接标出来，不能同时开
			String other = exclusiveOther(cur.id);
			boolean conflict = other != null && ClientState.active.contains(other);
			if (conflict) {
				Reverb or = Reverbs.get(other);
				g.drawCenteredString(this.font, "与「" + (or != null ? or.name : other) + "」互斥",
						cx, cy + 6, 0xFFFF6B6B);
			} else {
				g.drawCenteredString(this.font, on ? "生效中" : "未开启", cx, cy + 6,
						on ? 0xFF55AA55 : UiTheme.TEXT_DIM);
			}
			// 中心小眼装饰
			UiTheme.divider(g, cx, cy - 14, 34);
			UiTheme.divider(g, cx, cy + 18, 34);
		}

		// 底部描述面板
		if (cur != null) {
			String type = cur.type == Reverb.Type.INSTANT ? "瞬时回响" : "持续回响";
			String cost = cur.perSecondCost > 0 ? "基础 " + cur.baseCost + " / 每秒 " + cur.perSecondCost
					: "消耗 " + cur.baseCost;
			int boxW = Math.min(this.width - 60, 440);
			int boxX = cx - boxW / 2;
			int boxY = this.height - 84;
			UiTheme.panel(g, boxX, boxY, boxW, 64, true);
			g.drawCenteredString(this.font,
					"「" + cur.name + "」  " + type + "　·　" + cost, cx, boxY + 8, UiTheme.GOLD_BRIGHT);
			List<FormattedCharSequence> lines = this.font.split(Component.literal(cur.description), boxW - 24);
			for (int li = 0; li < lines.size() && li < 2; li++) {
				g.drawCenteredString(this.font, lines.get(li), cx, boxY + 24 + li * 12, UiTheme.TEXT);
			}
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		List<Reverb> list = list();
		int n = list.size();
		if (n == 0) {
			return super.keyPressed(keyCode, scanCode, modifiers);
		}
		if (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_LEFT) {
			selected = (selected - 1 + n) % n;
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_DOWN || keyCode == GLFW.GLFW_KEY_RIGHT) {
			selected = (selected + 1) % n;
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			ClientState.currentSelection = list.get(selected).id;
			this.onClose();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		List<Reverb> list = list();
		int n = list.size();
		if (n == 0) {
			return true;
		}
		if (verticalAmount > 0) {
			selected = (selected - 1 + n) % n;
		} else if (verticalAmount < 0) {
			selected = (selected + 1) % n;
		}
		return true;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button == 0) {
			List<Reverb> list = list();
			int n = list.size();
			if (n == 0) return super.mouseClicked(mouseX, mouseY, button);
			// 点中某个图标：直接选中并开始拖拽
			int cx = cx(), cy = cy(), radius = radius();
			for (int i = 0; i < n; i++) {
				double ang = Math.toRadians(-90 + i * 360.0 / n);
				int x = cx + (int) (Math.cos(ang) * radius);
				int y = cy + (int) (Math.sin(ang) * radius);
				if (mouseX >= x - 14 && mouseX <= x + 14 && mouseY >= y - 14 && mouseY <= y + 14) {
					selected = i;
					dragging = true;
					return true;
				}
			}
			// 点在轮盘范围内（圆环附近）：开始拖拽，按角度选中
			double dx = mouseX - cx, dy = mouseY - cy;
			double dist = Math.sqrt(dx * dx + dy * dy);
			if (dist < radius + 40) {
				dragging = true;
				selectByAngle(mouseX, mouseY);
				return true;
			}
		}
		return super.mouseClicked(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (dragging && button == 0) {
			selectByAngle(mouseX, mouseY);
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (button == 0) {
			dragging = false;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}
}
