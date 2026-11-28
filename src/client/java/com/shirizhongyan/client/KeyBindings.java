package com.shirizhongyan.client;

import com.shirizhongyan.network.ReverbActionPayload;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.Minecraft;

import org.lwjgl.glfw.GLFW;

/**
 * 快捷键处理：键位可在轮盘界面的「设置」里修改，保存到配置文件。
 * 默认 I=回响轮盘，C=技能轮盘，Z=释放技能轮盘中选中的技能，
 * O=开关当前选中的回响，L=攫取眼球。
 *
 * <p>v2.9.24 起所有回响专属主动技能（爆燃燃印/引爆/断指、离析崩解、
 * 巧物工作台、生生不息息种、挪移标记）一律只走 C 技能轮盘，不再有直触键；
 * 攫取眼球是唯一保留直触的通用技能（也可在轮盘里选）。</p>
 *
 * <p>v2.9.25：轮盘只显示当前生效回响的专属技能 + 通用攫取；在轮盘里按 Z
 * （或点击扇区）确认后轮盘自动收起。收起后再按 Z 仍可重复上次技能，但会
 * 先校验该技能此刻是否依然可见可用，避免切换回响后误放旧技能。</p>
 */
public final class KeyBindings {
	/** 记录上一 tick 按键状态，实现"按下瞬间触发一次"的边沿检测 */
	private static final boolean[] PREV_DOWN = new boolean[512];

	static {
		KeyConfig.load();
	}

	private KeyBindings() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.player == null) {
				return;
			}
			// I（可改）：打开 / 关闭回响轮盘
			if (wasPressed(KeyConfig.keyOpen)) {
				if (client.screen == null) {
					client.setScreen(new ReverbSelectionScreen());
				} else if (client.screen instanceof ReverbSelectionScreen) {
					client.setScreen(null);
				}
				return;
			}
			// 轮盘打开期间 Z 由 SkillWheelScreen.keyPressed 处理；这里同步它的物理按下状态，
			// 否则收起轮盘那一 tick 会把「仍按着的 Z」误判成一次新的按下而重复发包。
			if (client.screen instanceof SkillWheelScreen) {
				syncKey(KeyConfig.keySkillUse);
			}
			// C（可改）：按一下呼出 / 再按收起技能轮盘（toggle，不是按住显示）
			if (wasPressed(KeyConfig.keySkillWheel)) {
				if (client.screen == null) {
					client.setScreen(new SkillWheelScreen());
				} else if (client.screen instanceof SkillWheelScreen) {
					client.setScreen(null);
				}
				return;
			}
			// 界面打开时 O / L 等直触键不生效；轮盘打开时 Z 由 SkillWheelScreen 处理
			if (client.screen != null) {
				return;
			}
			// O（可改）：开关当前选中的回响
			if (wasPressed(KeyConfig.keyToggle)) {
				if (ClientState.currentSelection != null) {
					ClientPlayNetworking.send(new ReverbActionPayload(0, ClientState.currentSelection));
				}
			}
			// L（可改）：攫取眼球
			if (wasPressed(KeyConfig.keySacrifice)) {
				ClientPlayNetworking.send(new ReverbActionPayload(1, ""));
			}
			// 爆燃燃印 / 引爆 / 断指、离析崩解、巧物工作台、生生不息息种、挪移标记
			// 均不再有直触键：统一由 C 技能轮盘悬浮选中后按 Z 发出（见 SkillWheelScreen）。
			// Z（可改）：轮盘关闭时重复释放「上次确认的技能」。
			// 这是轮盘之外的唯一快速通道——选过一次之后就能收起轮盘自由转动准星，
			// 挪移这类技能尤其需要。尚未确认过、或该技能已随回响关闭而不可见时，Z 不做任何事；
			// 服务端各技能自身还有生效条件兜底。
			if (wasPressed(KeyConfig.keySkillUse)) {
				int action = SkillWheelScreen.lastActionIfVisible();
				if (action >= 0) {
					ClientPlayNetworking.send(new ReverbActionPayload(action, ""));
				}
			}
			// 攫取眼球（L）是唯一保留直触的技能，也可在技能轮盘「通用」扇区里选中后按 Z。
		});
	}

	/** 轮盘里刚确认过一次技能：把该键标记为「已按下」，避免同 tick 收起轮盘后重复触发 */
	public static void suppressSkillUseOnce() {
		int key = KeyConfig.keySkillUse;
		if (key >= 0 && key < PREV_DOWN.length) {
			PREV_DOWN[key] = true;
		}
	}

	/** 只同步物理按下状态，不产生「刚按下」事件 */
	private static void syncKey(int key) {
		if (key < 0 || key >= PREV_DOWN.length) {
			return;
		}
		long win = Minecraft.getInstance().getWindow().getWindow();
		PREV_DOWN[key] = GLFW.glfwGetKey(win, key) == GLFW.GLFW_PRESS;
	}

	/** GLFW 键码边沿检测：按键从松开变为按下时返回 true（每 tick 只触发一次） */
	private static boolean wasPressed(int key) {
		if (key < 0 || key >= PREV_DOWN.length) {
			return false;
		}
		long win = Minecraft.getInstance().getWindow().getWindow();
		boolean down = GLFW.glfwGetKey(win, key) == GLFW.GLFW_PRESS;
		boolean was = PREV_DOWN[key];
		PREV_DOWN[key] = down;
		return down && !was;
	}
}
