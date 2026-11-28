package com.shirizhongyan.reverbs;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 头顶名牌那串字的「文本层」工具：拼装与剥离。
 *
 * <p>为什么不放在 {@code MobReverbManager} 里：客户端也要用（灵视决定这行字画不画），
 * 而那个类带着一堆服务端类型。这个类只碰 {@link String}，两边都能安全引用。</p>
 *
 * <p>名字的形态是「原名 + 尾巴」：</p>
 * <pre>{@code
 * 僵尸                    §b[嫁祸 不灭] §c爆燃 §a不息×2
 * └── 原本的名字 ──┘      └──────── 本模组写上去的标签 ────────┘
 * }</pre>
 *
 * <p>所以「显示屏该显示什么名字」＝剥掉尾巴；「这行字是不是回响名牌」＝剥完是否变短。
 * 判定「是不是我们的标签」不能只看方括号——玩家完全可能给自己的狗起名叫 {@code [旺财]}。
 * 这里要求括号里每一个词都是已知回响名（或 {@code 12s} 这种倒计时）才认。</p>
 */
public final class ReverbLabel {
	/** 全部回响的中文名（含玩家回响，例如「灵视」） */
	private static final Set<String> NAMES = new HashSet<>();

	static {
		for (Reverb r : Reverbs.ALL.values()) {
			NAMES.add(r.name);
		}
	}

	/** 尾巴上的回响标签：{@code §b[嫁祸 爆闪]}，可跟一个 {@code §a12s} 倒计时；也兼容无颜色码的旧格式 */
	private static final Pattern REVERB_TAIL =
			Pattern.compile("(?:\\s*§b)?\\s*\\[([^\\]]*)\\](?:\\s*§a\\d+s)?\\s*$");

	/** 爆燃烙印 */
	private static final Pattern BAORAN_TAIL = Pattern.compile("\\s*§c爆燃\\s*$");

	/** 生生不息层数 */
	private static final Pattern BUXI_TAIL = Pattern.compile("\\s*§a不息×\\d+\\s*$");

	private ReverbLabel() {
	}

	/** 这个词是不是某个回响的名字（{@code ×2} 这种旧计数后缀按名字处理） */
	public static boolean isKnown(String token) {
		if (token == null || token.isEmpty()) {
			return false;
		}
		if (token.matches("\\d+s")) {
			return true;
		}
		String t = token.endsWith("×1") || token.contains("×")
				? token.substring(0, token.indexOf('×'))
				: token;
		return NAMES.contains(t);
	}

	/** 方括号里的每一个词都是回响名 → 这是我们写上去的标签，不是玩家起的名字 */
	private static boolean allKnown(String inner) {
		String s = inner.trim();
		if (s.isEmpty()) {
			return true;
		}
		for (String tok : s.split("\\s+")) {
			if (!isKnown(tok)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * 剥掉尾部的全部模组标签，返回生物（或玩家）原本的名字。
	 *
	 * <p>没有标签时原样返回（去首尾空白），所以可以安全地对任何名字调用。</p>
	 */
	public static String strip(String raw) {
		if (raw == null) {
			return "";
		}
		String s = raw;
		boolean changed = true;
		while (changed) {
			changed = false;

			Matcher m = REVERB_TAIL.matcher(s);
			if (m.find() && allKnown(m.group(1))) {
				s = s.substring(0, m.start());
				changed = true;
				continue;
			}

			String t = BAORAN_TAIL.matcher(s).replaceFirst("");
			if (!t.equals(s)) {
				s = t;
				changed = true;
				continue;
			}

			t = BUXI_TAIL.matcher(s).replaceFirst("");
			if (!t.equals(s)) {
				s = t;
				changed = true;
			}
		}
		return s.trim();
	}

	/** 这串名字里是否挂着本模组的标签（回响 / 爆燃 / 不息） */
	public static boolean isTagged(String raw) {
		if (raw == null) {
			return false;
		}
		return !strip(raw).equals(raw.trim());
	}

	/** 方括号里只有「嫁接」一个词——那是能力标记，不是一串回响 */
	private static boolean onlyGraft(String inner) {
		String s = inner.trim();
		if (s.isEmpty()) {
			return false;
		}
		for (String tok : s.split("\\s+")) {
			if (!"嫁接".equals(tok)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * 剥掉「只有灵视才该看见」的那部分，<strong>保留嫁接标记</strong>。
	 *
	 * <p>回响是读来的信息，没灵视就不该看见；而「这只会继承」是身体上的天赋——
	 * 它本来就会主动扑人、杀了人就抢回响，藏起来只会让人莫名其妙挨打。
	 * 所以客户端裁剪时走这一份：回响、爆燃、不息照剥，{@code §b[嫁接]} 留着。</p>
	 */
	public static String stripHidden(String raw) {
		if (raw == null) {
			return "";
		}
		String s = raw;
		boolean graft = false;
		boolean changed = true;
		while (changed) {
			changed = false;

			Matcher m = REVERB_TAIL.matcher(s);
			if (m.find() && allKnown(m.group(1))) {
				if (onlyGraft(m.group(1))) {
					graft = true;
				}
				s = s.substring(0, m.start());
				changed = true;
				continue;
			}

			String t = BAORAN_TAIL.matcher(s).replaceFirst("");
			if (!t.equals(s)) {
				s = t;
				changed = true;
				continue;
			}

			t = BUXI_TAIL.matcher(s).replaceFirst("");
			if (!t.equals(s)) {
				s = t;
				changed = true;
			}
		}
		s = s.trim();
		// 先整体剥完，再把嫁接标记单独补回末尾——这样它夹在中间也会被留下
		if (graft) {
			s = s.isEmpty() ? "§b[嫁接]" : s + " §b[嫁接]";
		}
		return s;
	}

	/**
	 * 拼一段回响标签：{@code §b[嫁祸 不灭]}。
	 *
	 * @param ordered 按固定顺序排好的回响中文名
	 */
	public static String reverbTag(Iterable<String> ordered) {
		StringBuilder sb = new StringBuilder("§b[");
		boolean first = true;
		for (String n : ordered) {
			if (n == null || n.isEmpty()) {
				continue;
			}
			if (!first) {
				sb.append(' ');
			}
			sb.append(n);
			first = false;
		}
		sb.append(']');
		return sb.toString();
	}
}
