package com.shirizhongyan.client;

import com.shirizhongyan.network.ReverbActionPayload;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * C 键「技能轮盘」：所有主动技能收进一个环形面板。
 *
 * <p>交互（参考愚者整合包 AbilityWheel，按本项目规则改造）：</p>
 * <ul>
 *   <li>C 按一下呼出、再按或 ESC 收起（toggle，不是按住显示）；</li>
 *   <li>鼠标<b>悬浮</b>在哪个扇区，哪个技能就是当前选中项；点击扇区＝选中并确认；</li>
 *   <li>按 Z（或回车）<b>确认释放并自动收起轮盘</b>；释放失败（尚无回响）时轮盘保留并显示提示；</li>
 *   <li>轮盘收起后按 Z 会重复释放上次确认的技能。</li>
 * </ul>
 *
 * <p>v2.9.25：<b>扇区按当前生效的回响动态显示</b>——平时只有「通用·攫取」，
 * 开启哪个回响才出现哪个回响的专属技能（爆燃生效才有燃印 / 引爆 / 断指，
 * 生生不息生效才有息种，以此类推）。多回响同时生效时各自的技能并排铺开。</p>
 *
 * <p>唯一例外是通用的「攫取眼球」：始终显示，既保留 L 直触，也在轮盘里按 Z 释放。
 * 全部回响专属主动技能没有直触键，只能在这里确认释放。视觉沿用 {@link UiTheme}。</p>
 *
 * <p>文字排版按轮盘实际半径等比缩放，小窗口 / 高 GUI 缩放下也不会与扇区文字相互重叠。</p>
 */
public class SkillWheelScreen extends Screen {
	/** 一项可释放的技能；owner = 归属回响 id，null 表示通用技能 */
	private record Skill(String group, String name, int action, String owner, String desc) {
	}

	private static final List<Skill> SKILLS = List.of(
			new Skill("爆燃", "燃印", 6, "bao_ran",
					"点燃引信：仅下一次攻击命中的生物会被烙上「爆燃」；5 秒内未命中则反噬己身。仅技能轮盘可释放。"),
			new Skill("爆燃", "引爆", 7, "bao_ran",
					"引爆 32 格内所有带「爆燃」烙印的目标（TNT 爆炸 + 秒杀，含玩家）。仅技能轮盘可释放。"),
			new Skill("爆燃", "断指", 8, "bao_ran",
					"爆燃专属：扣两颗心换一根「手指」投掷物，掷出落地即 TNT 爆炸。"),
			new Skill("离析", "崩解", 5, "li_xi",
					"崩解准星指向的方块（无掉落物）。仅技能轮盘可释放。"),
			new Skill("巧物", "工作台", 3, "qiao_wu",
					"打开巧物折纸工作台（纸剑 / 纸皇冠）。"),
			new Skill("巧物", "造钟", 23, "qiao_wu",
					"消耗一批铜块、深色橡木与石砖，在准星所指的空地上立起一座完整的残响之钟。\n"
							+ "材料不齐时这一项不会出现；造好的钟不占「一座世界四座」的名额。"),
			new Skill("生生不息", "息种", 9, "sheng_sheng",
					"花 25 理智点燃窗口，下一次攻击的生物上「不息」层数。仅技能轮盘可释放。"),
			new Skill("挪移", "标记", 10, "nuo_yi",
					"标记准星所指的一只生物：它会持续被牵引到准星所指处并与你保持固定 6 格；再次使用松开。"),
			new Skill("夺心魄", "夺魂", 21, "duo_hun",
					"入窍：锁定准星所指的一只生物（24 格内），视角立刻住进它体内：WASD 走、空格跳、左键撕咬；肉身留在原地不受伤害。要回来用「离魂·归体」。"),
			new Skill("夺心魄", "离魂", 22, "duo_hun",
					"归体：把在外的半截心魄抽回来，镜头与本体一起回到施展夺魂之前站的那一点。心魄本就在体内时无效、也不扣理智。"),
			new Skill("贮能", "释放", 11, "zhu_neng",
					"把已蓄能量的 50% 装进下一次攻击；只有吸收过 TNT / 爆燃爆炸，这次攻击才会附带 TNT 效果（不破坏方块）。"),
			new Skill("跃迁", "刻点", 12, "yue_qian",
					"记下当前位置为一个刻点（最多 6 个），记完可自定义名字；已满时选一处覆盖。"),
			new Skill("跃迁", "传送", 13, "yue_qian",
					"打开刻点界面，选中后传送过去；每次扣 15 点理智，3 秒冷却，可跨维度。"),
			new Skill("跃迁", "送离", 15, "yue_qian",
					"选中准星所指的生物并打开刻点界面，点一处刻点把它传送过去。"),
			new Skill("化形", "拟态", 18, "hua_xing",
					"取准星所指生物的外形与身体（体型、碰撞箱、视线高度），持续 60 秒；只拿身体不拿能力。"),
			new Skill("双生花", "复制", 19, "shuang_sheng_hua",
					"与准星生物完全同频：血量、属性、外形体型、全部技能与身上的状态效果整套照搬，但不复制回响；永久有效，换目标整套归还。"),
			new Skill("通用", "攫取", 1, null,
					"攫取眼球：平时从自己的轮盘里挖一只眼睛（扣血、推进失明）；"
							+ "夺魂期间改为掏被控生物的眼睛，必得一只且不伤自己。")
	);

	/** 上次确认 / 选中的技能 action；轮盘关闭后按 Z 重复释放它（-1 = 尚未选过）。
	 *  存 action 而不是扇区下标：扇区数量会随生效回响变化，下标会串位。 */
	public static int lastAction = -1;

	/** 本帧实际显示的扇区（通用攫取 + 当前生效回响的专属技能） */
	private List<Skill> view = List.of();
	/** 当前选中的技能 action（-1 = 还没选） */
	private int selectedAction = -1;
	private int flashTicks = 0;
	private String flashText = "";

	/** 只显示通用技能与「当前生效回响」的专属技能；其它一律不进轮盘 */
	private static List<Skill> visibleSkills() {
		List<Skill> out = new ArrayList<>();
		for (Skill s : SKILLS) {
			// 「造钟」还要求背包里材料齐备：巧物亮着但两手空空时，这一项根本不该出现
			if (s.action() == com.shirizhongyan.structure.BellBuild.ACTION
					&& !com.shirizhongyan.structure.BellBuild.hasMaterials(Minecraft.getInstance().player)) {
				continue;
			}
			if (s.owner == null || ClientState.active.contains(s.owner)) {
				out.add(s);
			}
		}
		return out;
	}

	/** 轮盘关闭时按 Z 用：上次技能此刻仍可见且可用才返回它的 action，否则 -1。
	 *  这样切换 / 关闭回响之后，不会误放到已经不该存在的技能。 */
	public static int lastActionIfVisible() {
		if (lastAction < 0) {
			return -1;
		}
		for (Skill s : visibleSkills()) {
			if (s.action == lastAction) {
				return available(s) ? s.action : -1;
			}
		}
		return -1;
	}

	public SkillWheelScreen() {
		super(Component.literal("技能轮盘"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** 该技能此刻是否可释放（可见性已在 visibleSkills 里过滤） */
	private static boolean available(Skill s) {
		if (s.owner == null) {
			return !ClientState.unlocked.isEmpty();
		}
		return ClientState.active.contains(s.owner);
	}

	/** 状态短句 */
	private static String status(Skill s) {
		if (s.owner == null) {
			return ClientState.unlocked.isEmpty() ? "尚无回响" : "可用";
		}
		return "生效中";
	}

	/** 顶部第三行：当前生效的回响（显示中文名） */
	private static String activeNames() {
		if (ClientState.active.isEmpty()) {
			return "当前：无";
		}
		StringBuilder sb = new StringBuilder("当前：");
		for (int i = 0; i < ClientState.active.size() && i < 3; i++) {
			if (i > 0) {
				sb.append("、");
			}
			String id = ClientState.active.get(i);
			com.shirizhongyan.reverbs.Reverb rv = com.shirizhongyan.reverbs.Reverbs.get(id);
			sb.append(rv == null ? id : rv.name);
		}
		if (ClientState.active.size() > 3) {
			sb.append(" 等");
		}
		return sb.toString();
	}

	private int cx() { return this.width / 2; }
	private int cy() { return this.height / 2 - 6; }

	private int outer() {
		// 给顶部标题与底部说明面板留出空间，小窗口下自动缩小轮盘
		int room = (this.height - 140) / 2;
		return Math.max(64, Math.min(Math.min(Math.min(this.width, this.height) / 3, 112), room));
	}

	private int inner() {
		return (int) (outer() * 0.46);
	}

	/** 每帧刷新可见扇区，并让选中项始终指向一个真实存在的技能 */
	private void refreshView() {
		this.view = visibleSkills();
		boolean stillThere = false;
		for (Skill s : this.view) {
			if (s.action == this.selectedAction) {
				stillThere = true;
				break;
			}
		}
		if (!stillThere) {
			// 优先沿用上次确认的技能，其次落到第一格
			this.selectedAction = -1;
			if (lastAction >= 0) {
				for (Skill s : this.view) {
					if (s.action == lastAction) {
						this.selectedAction = lastAction;
						break;
					}
				}
			}
			if (this.selectedAction < 0 && !this.view.isEmpty()) {
				this.selectedAction = this.view.get(0).action;
			}
		}
	}

	private Skill current() {
		for (Skill s : this.view) {
			if (s.action == this.selectedAction) {
				return s;
			}
		}
		return this.view.isEmpty() ? null : this.view.get(0);
	}

	private int indexOfSelected() {
		for (int i = 0; i < this.view.size(); i++) {
			if (this.view.get(i).action == this.selectedAction) {
				return i;
			}
		}
		return this.view.isEmpty() ? -1 : 0;
	}

	@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
		UiTheme.backdrop(g, this.width, this.height, 0xB4);
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
		this.renderBackground(g, mouseX, mouseY, delta);
		super.render(g, mouseX, mouseY, delta);

		refreshView();
		int cx = cx(), cy = cy(), outer = outer(), inner = inner();
		int n = this.view.size();
		if (n == 0) {
			return;
		}

		UiTheme.title(g, this.font, "技 能 轮 盘", cx, 12);
		drawScaled(g, activeNames(), cx, 30, 0.9F, UiTheme.GOLD_DIM);

		// 鼠标悬浮命中：落在圆环内就切换选中；移到中心圆或环外保留上一次选择
		double dx = mouseX - cx, dy = mouseY - cy;
		double r = Math.hypot(dx, dy);
		if (r >= inner && r <= outer + 10) {
			double ang = Math.toDegrees(Math.atan2(dy, dx));
			double rel = (ang + 90 + 360) % 360;
			int slot = (int) (rel / (360.0 / n)) % n;
			this.selectedAction = this.view.get(slot).action;
		}

		fillSectors(g, cx, cy, inner, outer);
		drawRings(g, cx, cy, inner, outer);
		drawBoundaries(g, cx, cy, inner, outer);
		drawLabels(g, cx, cy, inner, outer);
		drawCenter(g, cx, cy, inner);

		if (flashTicks > 0) {
			flashTicks--;
		}
		drawBottomPanel(g, cx);
	}

	/** 居中绘制并按比例缩放一行字，保证不越出给定区域 */
	private void drawScaled(GuiGraphics g, String text, int x, int y, float scale, int color) {
		g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(scale, scale, 1.0F);
		g.drawCenteredString(this.font, text, 0, -4, color);
		g.pose().popPose();
	}

	/** 逐行扫描填出环形扇区（2px 网格 + 行程合并，避免成千上万次 draw call） */
	private void fillSectors(GuiGraphics g, int cx, int cy, int inner, int outer) {
		int n = this.view.size();
		if (n == 0) {
			return;
		}
		int step = 2;
		for (int dy = -outer; dy <= outer; dy += step) {
			int runStart = -outer - step;
			int runSlot = -1;
			for (int dx = -outer; dx <= outer; dx += step) {
				int slot = -1;
				int rr = dx * dx + dy * dy;
				if (rr >= inner * inner && rr <= outer * outer) {
					double rel = (Math.toDegrees(Math.atan2(dy, dx)) + 90 + 360) % 360;
					slot = (int) (rel / (360.0 / n)) % n;
				}
				if (slot != runSlot) {
					if (runSlot >= 0 && dx > runStart) {
						g.fill(cx + runStart, cy + dy, cx + dx, cy + dy + step, colorOf(runSlot));
					}
					runStart = dx;
					runSlot = slot;
				}
			}
			if (runSlot >= 0 && outer + step > runStart) {
				g.fill(cx + runStart, cy + dy, cx + outer + step, cy + dy + step, colorOf(runSlot));
			}
		}
	}

	private int colorOf(int i) {
		Skill s = this.view.get(i);
		boolean avail = available(s);
		if (i == indexOfSelected()) {
			return avail ? 0xD08A1A22 : 0xA0403040;
		}
		return avail ? 0x982A1E3C : 0x78150F1C;
	}

	/** 内外两圈点阵，外圈带缓慢流转的金色火星 */
	private void drawRings(GuiGraphics g, int cx, int cy, int inner, int outer) {
		long t = System.currentTimeMillis();
		int phase = (int) ((t / 70) % 60);
		for (int deg = 0; deg < 360; deg += 3) {
			double a = Math.toRadians(deg);
			int ox = cx + (int) Math.round(Math.cos(a) * outer);
			int oy = cy + (int) Math.round(Math.sin(a) * outer);
			boolean spark = ((deg / 3 + phase) % 15) == 0;
			g.fill(ox, oy, ox + 2, oy + 2, spark ? 0xC0FFD966 : 0x605E4A18);
			int ix = cx + (int) Math.round(Math.cos(a) * inner);
			int iy = cy + (int) Math.round(Math.sin(a) * inner);
			g.fill(ix, iy, ix + 1, iy + 1, 0x90C9A227);
		}
	}

	/** 扇区边界线：同回响内部细暗线，跨回响粗金线 */
	private void drawBoundaries(GuiGraphics g, int cx, int cy, int inner, int outer) {
		int n = this.view.size();
		for (int i = 0; i < n; i++) {
			boolean groupEdge = !this.view.get(i).group.equals(this.view.get((i - 1 + n) % n).group);
			double a = Math.toRadians(-90 + i * 360.0 / n);
			int color = groupEdge ? 0xC0D6A82C : 0x505E4A18;
			int thick = groupEdge ? 2 : 1;
			for (int rad = inner; rad <= outer; rad += 2) {
				int x = cx + (int) Math.round(Math.cos(a) * rad);
				int y = cy + (int) Math.round(Math.sin(a) * rad);
				g.fill(x, y, x + thick, y + thick, color);
			}
		}
	}

	/**
	 * 扇区文字：每格只画技能短名一行，归属回响与状态交给中心圆和底部面板。
	 * 字号随扇区弦长、环宽、窗口尺寸自适应缩放，从根上避免相邻格 / 中心圆文字重叠。
	 */
	private void drawLabels(GuiGraphics g, int cx, int cy, int inner, int outer) {
		int n = this.view.size();
		int labelR = inner + (int) ((outer - inner) * 0.62);
		double chord = n <= 1 ? 2.0 * labelR : 2.0 * labelR * Math.sin(Math.PI / n);
		int selected = indexOfSelected();
		for (int i = 0; i < n; i++) {
			Skill s = this.view.get(i);
			double a = n == 1 ? -Math.PI / 2 : Math.toRadians(-90 + (i + 0.5) * 360.0 / n);
			int x = cx + (int) Math.round(Math.cos(a) * labelR);
			int y = cy + (int) Math.round(Math.sin(a) * labelR);
			boolean avail = available(s);
			int color = !avail ? 0xFF6A6070
					: (i == selected ? 0xFFFFE9A0 : UiTheme.TEXT);
			int w = this.font.width(s.name);
			float scale = (float) Math.min(1.0, Math.min((outer - inner) / 34.0, (chord - 8) / Math.max(1, w)));
			scale = Math.max(0.6F, scale);
			drawScaled(g, s.name, x, y, scale, color);
			if (i == selected) {
				// 选中格用一个小金点标记，不再额外加文字行
				g.fill(x - 1, y + (int) (7 * scale), x + 1, y + (int) (7 * scale) + 2, UiTheme.GOLD_BRIGHT);
			}
		}
	}

	/** 中心圆：归属回响 + 技能名 + 确认键，整体按 inner 缩放，不会溢出圆外 */
	private void drawCenter(GuiGraphics g, int cx, int cy, int inner) {
		for (int dy = -inner; dy <= inner; dy += 2) {
			int half = (int) Math.sqrt(Math.max(0, inner * inner - dy * dy));
			g.fill(cx - half, cy + dy, cx + half, cy + dy + 2, 0xEE140E1C);
		}
		Skill s = current();
		if (s == null) {
			return;
		}
		boolean avail = available(s);
		float scale = Math.max(0.62F, Math.min(1.0F, inner / 46.0F));
		int line = Math.max(11, Math.round(13 * scale));
		int base = avail ? -line / 2 : -line;
		UiTheme.divider(g, cx, cy - inner + 6, inner - 10);
		drawScaled(g, "「" + s.group + "」", cx, cy + base, scale,
				avail ? UiTheme.GOLD : 0xFF6A6070);
		drawScaled(g, s.name, cx, cy + base + line, scale,
				avail ? UiTheme.GOLD_BRIGHT : 0xFF8A8090);
		// 只在不可用时补一行状态；正常情况下中心仅两行，保持简洁
		if (!avail) {
			drawScaled(g, status(s), cx, cy + base + 2 * line, scale * 0.9F, 0xFF886070);
		}
		UiTheme.divider(g, cx, cy + inner - 8, inner - 10);
	}

	/** 底部说明面板：完整技能描述 + 操作提示 + 释放反馈 */
	private void drawBottomPanel(GuiGraphics g, int cx) {
		Skill s = current();
		if (s == null) {
			return;
		}
		int boxW = Math.min(this.width - 60, 470);
		int boxX = cx - boxW / 2;
		int boxY = this.height - 56;
		UiTheme.panel(g, boxX, boxY, boxW, 46, true);
		String head = flashTicks > 0 ? flashText : "「" + s.group + "」· " + s.name + "　[" + status(s) + "]";
		g.drawCenteredString(this.font, head, cx, boxY + 6,
				flashTicks > 0 ? 0xFF88FF88 : UiTheme.GOLD_BRIGHT);
		List<FormattedCharSequence> lines = this.font.split(Component.literal(s.desc), boxW - 24);
		for (int i = 0; i < lines.size() && i < 2; i++) {
			g.drawCenteredString(this.font, lines.get(i), cx, boxY + 20 + i * 11, UiTheme.TEXT);
		}
	}

	/** 确认释放当前选中技能：成功后自动收起轮盘；失败则留在轮盘里给出提示 */
	private void fire() {
		// 吞掉这一次 Z 的物理按下，避免同一 tick 轮盘关闭后被 KeyBindings 再判一次「刚按下」而重复发包
		KeyBindings.suppressSkillUseOnce();
		Skill s = current();
		if (s == null) {
			return;
		}
		if (!available(s)) {
			flashText = "尚不可用：" + s.name + "（" + status(s) + "）";
			flashTicks = 30;
			return;
		}
		lastAction = s.action;
		ClientPlayNetworking.send(new ReverbActionPayload(s.action, ""));
		this.onClose();
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		// C 的开关统一由 KeyBindings 处理，这里不能再关一次，
		// 否则同一次按键会「界面先关、tick 末尾又开」，轮盘永远收不起来。
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.onClose();
			return true;
		}
		if (keyCode == KeyConfig.keySkillUse
				|| keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			fire();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	/** 点击扇区＝选中并确认释放；点击中心＝释放当前选中项 */
	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (button != 0) {
			return super.mouseClicked(mouseX, mouseY, button);
		}
		refreshView();
		int cx = cx(), cy = cy(), inner = inner(), outer = outer();
		double dx = mouseX - cx, dy = mouseY - cy;
		double r = Math.hypot(dx, dy);
		if (r > outer + 12) {
			return super.mouseClicked(mouseX, mouseY, button);
		}
		int n = this.view.size();
		if (r >= inner && n > 0) {
			double rel = (Math.toDegrees(Math.atan2(dy, dx)) + 90 + 360) % 360;
			int slot = (int) (rel / (360.0 / n)) % n;
			this.selectedAction = this.view.get(slot).action;
		}
		fire();
		return true;
	}
}
