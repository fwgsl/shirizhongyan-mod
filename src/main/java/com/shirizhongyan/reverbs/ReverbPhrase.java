package com.shirizhongyan.reverbs;

import java.util.Collection;

/**
 * 把一串回响 id 念成一句话——显示屏上「谁带走了什么回响」用的就是它。
 *
 * <p>语气统一第一人称：屏幕是在替这具身体说话，写的不是「嫁祸×1」这种账本，
 * 而是一句「我听到了「嫁祸」的回响」。唯一例外是「生生不息」：它不响，它是被看见的，
 * 所以念作「我看到了「生生不息」的激荡」。</p>
 */
public final class ReverbPhrase {
	/** 不靠听、靠看的那个 */
	public static final String SHENG_SHENG = "sheng_sheng";

	/** 一句话里最多念几种回响，再多屏幕就挤了 */
	public static final int MAX_CLAUSES = 3;

	private ReverbPhrase() {
	}

	/** 回响 id → 名字（认不出来的就直接念 id，不至于开天窗） */
	public static String name(String id) {
		Reverb r = Reverbs.get(id);
		return r != null ? r.name : id;
	}

	/** 单条：生生不息是「看到了…的激荡」，其余都是「听到了…的回响」 */
	private static String clause(String id) {
		if (SHENG_SHENG.equals(id)) {
			return "看到了「" + name(id) + "」的激荡";
		}
		return "听到了「" + name(id) + "」的回响";
	}

	/**
	 * 拼成整句：{@code 我听到了「嫁祸」的回响，也看到了「生生不息」的激荡}。
	 *
	 * @param ids 回响 id；顺序即念出来的顺序（调用方负责排好）
	 * @return 一句人话；没有任何回响时返回空串
	 */
	public static String of(Collection<String> ids) {
		if (ids == null || ids.isEmpty()) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		int n = 0;
		for (String id : ids) {
			if (id == null || id.isEmpty()) {
				continue;
			}
			sb.append(n == 0 ? "我" : "，也").append(clause(id));
			if (++n >= MAX_CLAUSES) {
				break;
			}
		}
		return sb.toString();
	}
}
