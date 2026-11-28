package com.shirizhongyan.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.fabricmc.loader.api.FabricLoader;

import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 客户端快捷键配置：存于 .minecraft/config/shirizhongyan-client.json。
 *
 * <p>v2.9.24：所有「回响专属主动技能」一律只走 C 技能轮盘（悬浮选中后按 Z 释放），
 * 不再提供独立直触键。因此爆燃燃印 / 引爆、离析崩解、生生不息息种四个直触键
 * 与其配置项一并移除；只保留系统级按键与「攫取眼球」这一通用直触键。</p>
 *
 * <p>保留的 5 个键：I 回响轮盘、O 开关回响、C 技能轮盘、Z 释放选中技能、
 * L 攫取眼球。Z 在轮盘关闭时会重复释放上次选中的技能。</p>
 *
 * <p>v2.9.68：回响轮盘默认键由 P 改为 I。<strong>P 在不少整合包里与已有键位冲突</strong>
 * （而且它在键盘上离左手太远，选回响时要挪开 WASD）。配置文件带 {@code ver} 字段做一次性迁移：
 * 老配置里存的是旧默认值 80（P），直接读会把「默认值」当成「用户的选择」，
 * 所以只有 {@code ver < 2} 且值仍是 P 时才改成 I，玩家自己改过的键位原样保留。</p>
 */
public final class KeyConfig {
	public static int keyOpen = GLFW.GLFW_KEY_I;
	public static int keyToggle = GLFW.GLFW_KEY_O;
	public static int keySacrifice = GLFW.GLFW_KEY_L;
	/** C：呼出 / 收起技能轮盘 */
	public static int keySkillWheel = GLFW.GLFW_KEY_C;
	/** Z：释放技能轮盘中当前悬浮选中的技能（轮盘关闭时重复上次选中项） */
	public static int keySkillUse = GLFW.GLFW_KEY_Z;

	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("shirizhongyan-client.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	/** 配置版本：2 起回响轮盘默认键为 I */
	private static final int CONFIG_VERSION = 2;

	private static class Data {
		int ver;
		int open = GLFW.GLFW_KEY_I;
		int toggle = GLFW.GLFW_KEY_O;
		int sacrifice = GLFW.GLFW_KEY_L;
		int skillWheel = GLFW.GLFW_KEY_C;
		int skillUse = GLFW.GLFW_KEY_Z;
	}

	private KeyConfig() {
	}

	/** 恢复默认按键 */
	public static void reset() {
		keyOpen = GLFW.GLFW_KEY_I;
		keyToggle = GLFW.GLFW_KEY_O;
		keySacrifice = GLFW.GLFW_KEY_L;
		keySkillWheel = GLFW.GLFW_KEY_C;
		keySkillUse = GLFW.GLFW_KEY_Z;
	}

	public static void load() {
		try {
			if (Files.exists(FILE)) {
				Data d = GSON.fromJson(Files.readString(FILE), Data.class);
				if (d != null) {
					keyOpen = d.open;
					keyToggle = d.toggle;
					keySacrifice = d.sacrifice;
					if (d.skillWheel != 0) {
						keySkillWheel = d.skillWheel;
					}
					if (d.skillUse != 0) {
						keySkillUse = d.skillUse;
					}
					// 旧配置里的 breakKey / baoRanR / baoRanH / shengM 由 Gson 忽略，
					// 那四个技能已改为只用技能轮盘，不再有独立键位。

					// v1 → v2：老默认键 P（80）在整合包里撞车，改成 I。只在「还是旧默认值」时迁移，
					// 玩家自己改过的键位不动。
					if (d.ver < CONFIG_VERSION && keyOpen == GLFW.GLFW_KEY_P) {
						keyOpen = GLFW.GLFW_KEY_I;
						save();
					}
				}
			}
		} catch (Exception ignored) {
		}
	}

	public static void save() {
		Data d = new Data();
		d.ver = CONFIG_VERSION;
		d.open = keyOpen;
		d.toggle = keyToggle;
		d.sacrifice = keySacrifice;
		d.skillWheel = keySkillWheel;
		d.skillUse = keySkillUse;
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(d));
		} catch (IOException ignored) {
		}
	}
}
