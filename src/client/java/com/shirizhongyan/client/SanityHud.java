package com.shirizhongyan.client;

import com.shirizhongyan.reverbs.Reverb;
import com.shirizhongyan.reverbs.Reverbs;

import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

/**
 * HUD：理智条实时显示 + 完整侵蚀画面特效 + 生效回响列表 + 半盲/永夜遮罩 + 红字抖动提示。
 *
 * 侵蚀分档（按理智）：
 *  701~1000 正常
 *  401~700 中度侵蚀：画面晃动 + 边缘黑影
 *  101~400  重度侵蚀：剧烈晃动 + 红色边缘 + 随机短暂失明
 *  0~100 疯狂·绝境（合并）：红黑闪烁更快 + 失明更频繁 + 乱码铺满 + 丢手持物品
 *  ≤-50    强制死亡（清空回响）
 *
 * 特效渲染（renderEffects）同时挂在 HUD 与任意打开的界面（含游戏菜单/回响轮盘/设置等）上，
 * 理智低时即使暂停/开菜单，侵蚀特效（遮罩、飘字、触手、巨眼、半盲黑幕）也会照常叠加显示。
 */
public final class SanityHud {
	/** 克苏鲁元素贴图：触手（低理智屏幕边缘）+ 巨眼（疯狂·绝境屏幕中央） */
	private static final ResourceLocation TENT_TEX = ResourceLocation.fromNamespaceAndPath("shirizhongyan", "textures/gui/tentacle.png");
	private static final ResourceLocation EYE_TEX = ResourceLocation.fromNamespaceAndPath("shirizhongyan", "textures/gui/mad_eye.png");

	/** 理智侵蚀癫狂语句（共 30 条，理智 <700 起从屏幕任意位置飘出，红色渐隐） */
	private static final String[] SANITY_MAD = {
			"……它们在我的骨头里低语……", "……眼睛……到处都是眼睛……", "……母神在啃食我的名字……",
			"……嗬……嗬嗬……血肉在发芽……", "……我听见理智碎裂的声音……", "……别信它们……也别信我……",
			"……皮肤下面有什么在爬……", "……回响……回响……回响……", "……影子比我更像我自己……",
			"……吃了它……快吃了它……", "……墙在呼吸……地板在蠕动……", "……我已经分不清自己是人还是回响了……",
			"……它们答应给我一双新眼睛……", "……我的舌头尝到了黑暗……", "……醒着是梦……梦里才是醒着……",
			"……为什么我的影子在尖叫……", "……把骨头还给它们……把心留下……", "……星星在坠落……我在上升……",
			"……不要数我的手指……它们会变……", "……一切都会好的……只要吃掉自己……",
			"……它们在数我的骨头……", "……血……到处都是血……", "……母神……母神在等我……",
			"……我已经不饿了……只想要眼睛……", "……影子学会了笑……", "……我的名字在腐烂……",
			"……让它们进来……快让它们进来……", "……地上长出了手指……", "……我不是我……我是回响……",
			"……天黑了……永远……永远天黑了……",
			"……它们在我脑后说话……", "……我数不清自己有几只手……", "……黑暗里有上千只眼睛在眨……",
			"……血肉……到处都是血肉……", "……母神把月亮吃了一半……", "……我的影子在啃食我的脚……",
			"……别让它们看见你在害怕……", "……骨头缝里长出了耳朵……", "……它们说我的灵魂很好吃……",
			"……我听见了不该听见的钟声……", "……地上有血在往上游……", "……我把自己弄丢了……",
			"……它们要我把眼睛献出去……", "……舌头底下藏着什么东西……", "……血是温的……我好冷……",
			"……它们在模仿我的声音……", "……天花板上有人在走……", "……我的心跳声越来越像鼓……",
			"……快把理智还给我……", "……谁在叫我……那不是我……", "……墙壁渗出了红色……",
			"……我数到七就会疯……", "……它们想让我笑……", "……我的牙齿在松动……",
			"……黑暗在咀嚼我的影子……", "……母神说只剩三天了……", "……我看见自己在腐烂……",
			"……别照镜子……镜子在笑……", "……我的血在唱歌……", "……有什么东西顺着墙爬下来了……",
			"……它们给我织了一张皮……", "……我快忘了自己叫什么……", "……身后的脚步永远差一步……",
			"……眼睛……献上眼睛……", "……天怎么一直不亮……", "……我在吃自己的影子……",
			"……那不是呼吸声……是咀嚼声……", "……它们在我的头顶盘旋……", "……把耳朵贴在地上……它们在回应……",
			"……我已经数到九百九十九……", "……别停下……一停就会消失……", "……我的影子在数我的睫毛……",
			"……血滴在理智上会冒烟……", "……它们在等我发疯……", "……妈妈……她们不是我妈妈……",
			"……钟声……又是钟声……", "……我手上全是别人的血……", "……黑暗里有人递给我一把钥匙……",
			"……那把钥匙是骨头做的……", "……它们在教我说它们的语言……", "……我的名字被它们念了千遍……",
			"……屋檐上挂着风干的舌头……", "……我再也想不起家的样子……", "……地窖里有东西在搬我的家具……",
			"……它们约好了今晚动手……", "……我吞下的不是水……是低语……", "……它们在我的脉搏里跳动……",
			"……影子已经比我快了……", "……它们把月亮换成了红色……", "……我听见母神在敲我的头盖骨……",
			"……别睡了……睡下去就醒不来了……", "……它们在数我的眼白……", "……我的手指在纸上写陌生的字……",
			"……那是我的字……但我没写过……", "……黑暗是活的……它在舔我的脸……", "……它们要我把心放进盘子……",
			"……我已经分不清血和水的味道……", "……屋顶的裂缝里挤满了目光……", "……我快要变成它们的一员了……",
			"……一切都要结束了……或者刚刚开始……"
	};

	/** 黑暗恐惧字幕（共 20 条，身处黑暗时随机从屏幕各处飘出） */
	private static final String[] DARK_FEAR = {
			"不要继续在黑暗的地方……", "我好害怕……", "黑暗里有东西在动……", "别回头……",
			"它在看着你……", "为什么这么黑……", "我想回家……", "这里不该这么安静……",
			"有什么在靠近……", "我的影子在说话……", "别闭眼……", "黑暗在吞噬我……",
			"谁在低语……", "脚步声……越来越近……", "我好冷……", "这不是我的记忆……",
			"快跑……", "母神在哭泣……", "我不敢动了……", "天……什么时候亮……"
	};

	/** 飘字（屏幕各处随机生成、随机方向飘动、渐隐消失） */
	private static final java.util.List<DarkWhisper> DARK_WHISPERS = new java.util.ArrayList<>();
	private static int darkWhisperTimer = 0;

	/** 理智侵蚀飘字（红色癫狂语句，理智 <700 起按阶段频率飘出） */
	private static final java.util.List<DarkWhisper> SANITY_WHISPERS = new java.util.ArrayList<>();
	private static int sanityWhisperTimer = 0;

	private record DarkWhisper(String text, double x, double y, double vx, double vy, int age, int maxAge) {
	}

	private SanityHud() {
	}

	public static void register() {
		HudRenderCallback.EVENT.register((guiGraphics, delta) -> {
			Minecraft mc = Minecraft.getInstance();
			if (mc.player == null) {
				return;
			}
			// 侵蚀特效（HUD 与任意界面共用）：先画
			renderEffects(guiGraphics);
			// 打开任何界面（轮盘/设置/工作台等）时隐藏自定义 HUD 元素，避免文字与界面重叠（特效仍保留）
			if (mc.screen != null) {
				return;
			}
			int w = mc.getWindow().getGuiScaledWidth();
			int h = mc.getWindow().getGuiScaledHeight();
			long t = mc.level != null ? mc.level.getGameTime() : 0;
			RandomSource r = mc.level != null ? mc.level.random : RandomSource.create();
			int sanity = ClientState.sanity;
			int stage = sanity > 700 ? 0 : sanity > 400 ? 1 : sanity > 100 ? 2 : sanity >= 0 ? 3 : 4;

			// ===== 理智条（暗金金属框 + 分段刻度 + 内高光；重度侵蚀起轻微晃动） =====
			// hy 是条的顶边。上方还要画 8px 高的「理智 / 数值」，所以条顶不能高于 14，
			// 否则文字会顶到 y=0 被屏幕上沿切掉（原先是 10，文字正好画在 y=-2）。
			int hx = 8, hy = 16;
			if (stage >= 2) {
				hx += (int) (r.nextDouble() * 4) - 2;
				hy = Math.max(14, hy + (int) (r.nextDouble() * 4) - 2);
			}
			int barWidth = 120;
			int barHeight = 9;
			// 外框：暗底 + 金边（腐蚀越深边框越红）
			guiGraphics.fill(hx - 3, hy - 3, hx + barWidth + 3, hy + barHeight + 3, 0xD00E0812);
			int frameCol = stage >= 3 ? ((t % 8 < 4) ? 0xFFE03028 : 0xFF7E5F14)
					: stage >= 2 ? 0xFFA84828 : 0xFF7E5F14;
			UiTheme.frame(guiGraphics, hx - 3, hy - 3, barWidth + 6, barHeight + 6, frameCol);
			guiGraphics.fill(hx - 3, hy - 3, hx + barWidth + 3, hy - 2, 0x50C9A227);

			int color;
			int fill;
			if (stage == 4) {
				// 负理智：理智条满格红色闪烁
				color = (t % 4 < 2) ? 0xFFFF2222 : 0xFF880000;
				fill = barWidth;
			} else {
				color = switch (stage) {
					case 1 -> 0xFFFF8800;  // 中度侵蚀：橙
					case 2 -> 0xFFFF0000;  // 重度侵蚀：红
					case 3 -> 0xFFFF00AA;  // 疯狂·绝境：紫红
					default -> 0xFF00AAFF; // 正常：蓝
				};
				fill = (int) (barWidth * Math.min(ClientState.sanityMax, Math.max(0, sanity)) / Math.max(1, ClientState.sanityMax));
			}
			// 槽底
			guiGraphics.fill(hx, hy, hx + barWidth, hy + barHeight, 0xFF1A1220);
			if (fill > 0) {
				guiGraphics.fill(hx, hy, hx + fill, hy + barHeight, color);
				// 顶部高光 + 底部阴影，做出金属圆柱感
				guiGraphics.fill(hx, hy, hx + fill, hy + 2, 0x55FFFFFF);
				guiGraphics.fill(hx, hy + barHeight - 2, hx + fill, hy + barHeight, 0x55000000);
			}
			// 刻度：每 10% 一道
			for (int i = 1; i < 10; i++) {
				int tx = hx + barWidth * i / 10;
				guiGraphics.fill(tx, hy, tx + 1, hy + barHeight, 0x50000000);
			}
			// 文字：左侧「理智」，右侧数值
			guiGraphics.drawString(mc.font, "理智", hx, hy - 12, 0xFF9A8F7C);
			String val = sanity + " / " + ClientState.sanityMax;
			guiGraphics.drawString(mc.font, val, hx + barWidth - mc.font.width(val), hy - 12,
					stage >= 3 ? 0xFFFF6060 : (stage >= 2 ? 0xFFFFB060 : 0xFFC9A227));

			// 快捷键提示：v2.9.24 起回响专属技能一律走 C 技能轮盘，
			// 这里只列通用系统键，末尾提示当前有几个回响技能可用。
			StringBuilder hint = new StringBuilder();
			hint.append(keyName(KeyConfig.keyOpen)).append("轮盘  ");
			hint.append(keyName(KeyConfig.keyToggle)).append("开关  ");
			hint.append(keyName(KeyConfig.keySkillWheel)).append("技能  ");
			hint.append(keyName(KeyConfig.keySkillUse)).append("释放  ");
			hint.append(keyName(KeyConfig.keySacrifice)).append("攫取");
			int skillOwners = 0;
			for (String id : ClientState.active) {
				if (id.equals("bao_ran") || id.equals("li_xi") || id.equals("qiao_wu")
						|| id.equals("sheng_sheng") || id.equals("nuo_yi")
						|| id.equals("duo_hun")) {
					skillOwners++;
				}
			}
			if (skillOwners > 0) {
				hint.append("  (").append(keyName(KeyConfig.keySkillWheel))
						.append(" 内 ").append(skillOwners).append(" 类回响技能)");
			}
			guiGraphics.drawString(mc.font, hint.toString(), hx, hy + barHeight + 6, 0xFF8A8070);

			// ===== 生效回响列表（暗底 + 绿色指示灯） =====
			int yy = hy + barHeight + 22;
			for (String id : ClientState.active) {
				Reverb rr = Reverbs.get(id);
				String nm = (rr != null ? rr.name : id);
				int w2 = mc.font.width(nm);
				guiGraphics.fill(hx - 3, yy - 1, hx + w2 + 16, yy + 10, 0x70140C1A);
				guiGraphics.fill(hx - 3, yy - 1, hx - 1, yy + 10, 0xFF3E6B26);
				guiGraphics.fill(hx, yy + 3, hx + 3, yy + 6, 0xFF7CFF7C);
				guiGraphics.drawString(mc.font, nm, hx + 6, yy, 0xFFD8F0D0);
				yy += 12;
			}

			// ===== 爆燃烙印：自己身上带「爆燃」标签时，屏幕左侧居中显示醒目火标 =====
			if (mc.player != null && mc.player.getTags().contains("srz_baoran")) {
				int pulse = (t % 20 < 10) ? 0xFFFF6600 : 0xFFAA2200;
				guiGraphics.drawString(mc.font, "§6§l[爆燃烙印]", 6, h / 2 - 10, pulse);
				guiGraphics.drawString(mc.font, "§8按引爆键引爆", 6, h / 2 + 2, 0xFF888888);
			}

		});

		// 打开任何界面（含游戏菜单/回响轮盘/设置/工作台等）时，低理智侵蚀特效照常叠加显示
		// 先监听每个 Screen 的初始化，再为该 Screen 实例挂载渲染后特效钩子
		ScreenEvents.AFTER_INIT.register((client, screen, scaledWidth, scaledHeight) -> {
			ScreenEvents.afterRender(screen).register((s, guiGraphics, mouseX, mouseY, tickDelta) -> {
				Minecraft mc = Minecraft.getInstance();
				if (mc.player == null) {
					return;
				}
				renderEffects(guiGraphics);
			});
		});
	}

	/**
	 * 侵蚀特效（与 HUD / 任意界面共用）：飘字生成与渲染、侵蚀遮罩、天空染红、半盲/双盲黑幕、
	 * 克苏鲁触手与巨眼、红字抖动提示。
	 */
	public static void renderEffects(GuiGraphics guiGraphics) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		long t = mc.level != null ? mc.level.getGameTime() : 0;
		RandomSource r = mc.level != null ? mc.level.random : RandomSource.create();
		int sanity = ClientState.sanity;
		int stage = sanity > 700 ? 0 : sanity > 400 ? 1 : sanity > 100 ? 2 : sanity >= 0 ? 3 : 4;

		// ===== 黑暗恐惧字幕：仅招灾回响生效期间、身处黑暗时随机生成飘字 =====
		boolean inDark = mc.level != null && mc.player != null
				&& mc.level.getLightEngine().getRawBrightness(mc.player.blockPosition(), 0) <= 2
				&& ClientState.unlocked.contains("zhao_zai");
		if (inDark) {
			darkWhisperTimer++;
			if (darkWhisperTimer >= 60 && DARK_WHISPERS.size() < 5) {
				darkWhisperTimer = 0;
				String line = DARK_FEAR[r.nextInt(DARK_FEAR.length)];
				double x = r.nextDouble() * w * 0.75 + w * 0.12;
				double y = r.nextDouble() * h * 0.7 + h * 0.15;
				double vx = (r.nextDouble() - 0.5) * 0.8;
				double vy = (r.nextDouble() - 0.5) * 0.6;
				if (DARK_WHISPERS.size() > 30) {
					DARK_WHISPERS.remove(0);
				}
				DARK_WHISPERS.add(new DarkWhisper(line, x, y, vx, vy, 0, 70 + r.nextInt(30)));
			}
		} else {
			darkWhisperTimer = 0;
		}

		// ===== 理智侵蚀飘字：理智 <700 起，红色癫狂语句从屏幕任意位置飘出（越癫狂越密）；每嫁接 1 个回响癫狂加深一分 =====
		int graft = Math.min(ClientState.graftCount, 4);
		if (stage >= 1) {
			int maxWisps = switch (stage) {
				case 1 -> 4;
				case 2 -> 6;
				case 3 -> 8;
				default -> 10;
			} + graft;
			int wispGap = Math.max(12, switch (stage) {
				case 1 -> 100;
				case 2 -> 60;
				case 3 -> 34;
				default -> 20;
			} - graft * 10);
			sanityWhisperTimer++;
			if (sanityWhisperTimer >= wispGap && SANITY_WHISPERS.size() < maxWisps) {
				sanityWhisperTimer = 0;
				String line = SANITY_MAD[r.nextInt(SANITY_MAD.length)];
				double x = r.nextDouble() * (w * 0.7) + w * 0.1;
				double y = r.nextDouble() * (h * 0.72) + h * 0.1;
				double vx = (r.nextDouble() - 0.5) * 1.0;
				double vy = (r.nextDouble() - 0.5) * 0.8;
				if (SANITY_WHISPERS.size() > 120) {
					SANITY_WHISPERS.remove(0);
				}
				SANITY_WHISPERS.add(new DarkWhisper(line, x, y, vx, vy, 0, 80 + r.nextInt(40)));
			}
		} else {
			sanityWhisperTimer = 0;
		}

		// ===== 侵蚀画面特效（先画底层遮罩） =====
		if (stage == 1) {
			// 中度侵蚀（401~700）：画面晃动 + 边缘黑影（嫁接越多晃得越凶）
			int ox1 = (int) (r.nextDouble() * 5) - 2 + graft;
			drawEdgeVignette(guiGraphics, w, h, 0x55000000);
			guiGraphics.fill(0, 0, w, 4 + ox1, 0x66000000);
			guiGraphics.fill(0, h - 4 + ox1, w, h, 0x66000000);
		} else if (stage == 2) {
			// 重度侵蚀（101~400）：剧烈晃动 + 红色边缘 + 随机短暂失明
			drawEdgeVignette(guiGraphics, w, h, 0x88FF0000);
			int ox2 = (int) (r.nextDouble() * 10) - 5 + graft;
			int oy2 = (int) (r.nextDouble() * 10) - 5 + graft;
			guiGraphics.fill(0, 0, w, 6 + oy2, 0x99000000);
			guiGraphics.fill(0, h - 6 + oy2, w, h, 0x99000000);
			guiGraphics.fill(0, 0, 6 + ox2, h, 0x99000000);
			guiGraphics.fill(w - 6 + ox2, 0, w, h, 0x99000000);
			// 随机短暂失明：每 5 秒黑屏约 0.8 秒（嫁接越多失明越频繁）
			if (t % 100 < 16 + graft * 3) {
				guiGraphics.fill(0, 0, w, h, 0xF0000000);
			}
		} else if (stage >= 3) {
			// 疯狂·绝境（理智 ≤100，含 0~100 与负值）：红黑闪烁更快 + 失明更频繁 + 乱码铺满
			drawEdgeVignette(guiGraphics, w, h, 0xBBFF0000);
			if (t % 2 == 0) {
				guiGraphics.fill(0, 0, w, h, 0x38FF0000);
			} else {
				guiGraphics.fill(0, 0, w, h, 0x28000000);
			}
			int ox4 = (int) (r.nextDouble() * 18) - 9 + graft * 2;
			int oy4 = (int) (r.nextDouble() * 18) - 9 + graft * 2;
			guiGraphics.fill(0, 0, w, 10 + oy4, 0xE0000000);
			guiGraphics.fill(0, h - 10 + oy4, w, h, 0xE0000000);
			guiGraphics.fill(0, 0, 10 + ox4, h, 0xE0000000);
			guiGraphics.fill(w - 10 + ox4, 0, w, h, 0xE0000000);
			// 频繁失明：每 1.5 秒黑屏约 0.8 秒（嫁接越多失明越频繁）
			if (t % 30 < 16 + graft * 4) {
				guiGraphics.fill(0, 0, w, h, 0xF8000000);
			}
			// 绝境乱码文字：更大偏移 + 更多语句
			if (t % 6 < 3) {
				String[] mad = { "疯了……", "癫狂！", "它们在笑……", "理智已碎", "嗬……嗬嗬……", "母神来了……", "全是眼睛……", "末日……末日！" };
				guiGraphics.drawCenteredString(mc.font, mad[(int) ((t / 6) % mad.length)],
						w / 2 + (int) (r.nextDouble() * 30) - 15, h / 2 - 80, 0xFFFF4444);
			}
		}

		// ===== 天空染红（重度侵蚀 101~400 起） =====
		if (stage >= 2) {
			drawSkyTint(guiGraphics, w, h, stage >= 3 ? 130 : 90);
		}

		// ===== 半盲/双盲：按失明侧渲染黑幕（左/右/全屏），一般无法恢复，天行健可逐渐恢复 =====
		if (ClientState.blindSide == 1 || ClientState.blindSide == 3) {
			guiGraphics.fill(0, 0, w / 2, h, 0xBB000000);
			for (int i = 0; i < 8; i++) {
				int x1 = w / 2 - i * (w / 16);
				guiGraphics.fill(x1, 0, x1 - w / 16, h, 0x40000000);
			}
		}
		if (ClientState.blindSide == 2 || ClientState.blindSide == 3) {
			guiGraphics.fill(w / 2, 0, w, h, 0xBB000000);
			for (int i = 0; i < 8; i++) {
				int x1 = w / 2 + i * (w / 16);
				guiGraphics.fill(x1, 0, Math.min(w, x1 + w / 16), h, 0x40000000);
			}
		}

		// ===== 克苏鲁元素：理智 <100 时触手从屏幕边缘爬入（越多越长，随时间摆动）；疯狂·绝境概率浮现巨眼 =====
		if (sanity < 100) {
			int tentSize = stage >= 4 ? 44 : stage == 3 ? 36 : 28;
			int sway = (int) (Math.sin(t / 8.0) * 3);
			guiGraphics.blit(TENT_TEX, 10 + sway, h - tentSize + 4, tentSize, tentSize, 0.0F, 0.0F, 64, 64, 64, 64);
			guiGraphics.blit(TENT_TEX, w - tentSize - 10 - sway, h - tentSize + 4, tentSize, tentSize, 0.0F, 0.0F, 64, 64, 64, 64);
			if (sanity < 50) {
				guiGraphics.blit(TENT_TEX, 42 + sway, h - tentSize + 8, tentSize, tentSize, 0.0F, 0.0F, 64, 64, 64, 64);
				guiGraphics.blit(TENT_TEX, w - tentSize - 42 - sway, h - tentSize + 8, tentSize, tentSize, 0.0F, 0.0F, 64, 64, 64, 64);
			}
			if (stage >= 3) {
				guiGraphics.blit(TENT_TEX, 74 + sway, h - tentSize + 12, tentSize, tentSize, 0.0F, 0.0F, 64, 64, 64, 64);
				guiGraphics.blit(TENT_TEX, w - tentSize - 74 - sway, h - tentSize + 12, tentSize, tentSize, 0.0F, 0.0F, 64, 64, 64, 64);
			}
			// 疯狂·绝境：屏幕中央克苏鲁巨眼概率浮现（约 1/3 帧出现，轻微脉动）
			if (stage >= 3 && r.nextFloat() < 0.3f) {
				int es = 72 + (int) (Math.sin(t / 3.0) * 6);
				int ex = w / 2 - es / 2;
				int ey = h / 2 - es / 2 - 40;
				guiGraphics.blit(EYE_TEX, ex, ey, es, es, 0.0F, 0.0F, 64, 64, 64, 64);
			}
		}

		// ===== 红字抖动：无法承载更多回响 =====
		if (ClientState.shakeTicks > 0) {
			ClientState.shakeTicks--;
			int sx = w / 2 + (int) (r.nextDouble() * 8) - 4;
			int sy = h / 2 + (int) (r.nextDouble() * 6) - 3;
			guiGraphics.fill(0, h / 2 - 42, w, h / 2 + 42, 0x55FF0000);
			guiGraphics.drawCenteredString(mc.font, "你无法承载更多回响", sx, sy, 0xFFFF3030);
			// 实时按键提示：改键后自动同步当前绑定（生效中的回响列表）
			if (!ClientState.active.isEmpty()) {
				StringBuilder sb = new StringBuilder();
				for (String id : ClientState.active) {
					Reverb rr2 = Reverbs.get(id);
					sb.append(rr2 != null ? rr2.name : id).append('、');
				}
				if (sb.length() > 0) {
					sb.setLength(sb.length() - 1);
				}
				guiGraphics.drawCenteredString(mc.font,
						"生效中：" + sb + "，请打开轮盘选中后按 " + keyName(KeyConfig.keyToggle) + " 平息其一",
						sx, sy + 14, 0xFFFFAA00);
			}
		}

		// ===== 理智侵蚀飘字渲染（红色渐隐，最上层） =====
		if (!SANITY_WHISPERS.isEmpty()) {
			for (int i = SANITY_WHISPERS.size() - 1; i >= 0; i--) {
				DarkWhisper dw = SANITY_WHISPERS.get(i);
				if (dw.age() >= dw.maxAge()) {
					SANITY_WHISPERS.remove(i);
					continue;
				}
				DarkWhisper nw = new DarkWhisper(dw.text(), dw.x() + dw.vx(), dw.y() + dw.vy(),
						dw.vx(), dw.vy(), dw.age() + 1, dw.maxAge());
				SANITY_WHISPERS.set(i, nw);
				int remain = nw.maxAge() - nw.age();
				int alpha = remain < 20 ? remain * 12 : 240;
				alpha = Math.min(240, Math.max(0, alpha));
				int wispColor = stage == 1 ? ((alpha << 24) | 0xB0B0B0) : ((alpha << 24) | 0xFF5050);
				guiGraphics.drawString(mc.font, nw.text(), (int) nw.x(), (int) nw.y(), wispColor);
			}
		}

		// ===== 黑暗恐惧飘字渲染（最上层） =====
		if (!DARK_WHISPERS.isEmpty()) {
			for (int i = DARK_WHISPERS.size() - 1; i >= 0; i--) {
				DarkWhisper dw = DARK_WHISPERS.get(i);
				if (dw.age() >= dw.maxAge()) {
					DARK_WHISPERS.remove(i);
					continue;
				}
				DarkWhisper nw = new DarkWhisper(dw.text(), dw.x() + dw.vx(), dw.y() + dw.vy(),
						dw.vx(), dw.vy(), dw.age() + 1, dw.maxAge());
				DARK_WHISPERS.set(i, nw);
				int remain = nw.maxAge() - nw.age();
				int alpha = remain < 20 ? remain * 12 : 240;
				alpha = Math.min(240, Math.max(0, alpha));
				int whisperColor = (alpha << 24) | 0xBBBBBB;
				guiGraphics.drawString(mc.font, nw.text(), (int) nw.x(), (int) nw.y(), whisperColor);
			}
		}
	}

	/** 天空染红：屏幕上部红色渐层（顶部最浓、向下渐淡），模拟天空变红 */
	private static void drawSkyTint(GuiGraphics g, int w, int h, int baseAlpha) {
		int bands = 24;
		for (int i = 0; i < bands; i++) {
			float tt = 1f - (float) i / bands;
			int a = (int) (baseAlpha * (0.35f + 0.65f * tt));
			g.fill(0, i * h / bands, w, (i + 1) * h / bands, (Math.min(255, a) << 24) | 0xFF0000);
		}
	}

	/** 屏幕四边暗角 */
	private static void drawEdgeVignette(GuiGraphics g, int w, int h, int baseColor) {
		int alpha = (baseColor >>> 24) & 0xFF;
		for (int i = 0; i < 12; i++) {
			int a = alpha * (i + 1) / 14;
			int col = (a << 24) | (baseColor & 0xFFFFFF);
			g.fill(0, 0, w, i, col);
			g.fill(0, h - i, w, h, col);
			g.fill(0, 0, i, h, col);
			g.fill(w - i, 0, w, h, col);
		}
	}

	/** 键码 → 键名（显示用） */
	private static String keyName(int key) {
		String n = org.lwjgl.glfw.GLFW.glfwGetKeyName(key, 0);
		return n != null ? n : "键" + key;
	}
}
