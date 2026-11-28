package com.shirizhongyan.sanity;

import com.shirizhongyan.reverbs.ReverbLabel;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 实体头顶名字的<strong>唯一</strong>写入口。
 *
 * <p>在这之前有三拨代码各自往 {@code customName} 里写东西：回响标签（每秒刷一次）、
 * 爆燃烙印、生生不息层数。它们互相覆盖，于是出现两个症状：</p>
 * <ul>
 *   <li>一只怪同时带「嫁祸」和爆燃烙印时，名字在 {@code §b[嫁祸]} 与 {@code §c爆燃} 之间闪烁；</li>
 *   <li>最后一次写入是谁算谁，显示屏那侧拿到的常常只剩 {@code §c爆燃}，
 *       {@link ReverbLabel#strip} 剥完是空，于是屏幕上把「爆燃」当成生物名字。</li>
 * </ul>
 *
 * <p>现在统一成「原名 + 尾巴」的一次性拼装：谁要刷新都调 {@link #refresh}，
 * 它先把当前名字里属于模组的尾巴剥掉还原出原名，再把该有的标签按固定顺序贴回去。
 * 这样反复调用是幂等的，也不会再把玩家给宠物起的名字弄丢。</p>
 */
public final class MobName {
	private MobName() {
	}

	/** 重算这只生物该显示什么名字（无标签时还原原名 / 清空） */
	public static void refresh(LivingEntity mob) {
		String orig = original(mob);
		Set<String> rev = MobReverbManager.getReverbs(mob);
		boolean baoran = mob.getTags().contains("srz_baoran");
		int buxi = SanityManager.buxiStack(mob);

		StringBuilder sb = new StringBuilder();
		if (!orig.isEmpty()) {
			sb.append(orig);
		}
		if (!rev.isEmpty()) {
			append(sb, reverbPart(mob));
		}
		// 嫁接能力单独标一段：它和「身上有几种回响」是两件事。
		// 一只怪可以天生带响却不会抢，也可以是后来才学会的——灵视者该分得出来。
		if (MobReverbManager.isGraftCapable(mob)) {
			append(sb, "§b[嫁接]");
		}
		if (baoran) {
			append(sb, "§c爆燃");
		}
		if (buxi > 0) {
			append(sb, "§a不息×" + buxi);
		}

		if (sb.length() == 0) {
			mob.setCustomName(null);
			mob.setCustomNameVisible(false);
			return;
		}
		mob.setCustomName(Component.literal(sb.toString()));
		mob.setCustomNameVisible(true);
	}

	/** 这只生物原本的名字（把模组标签剥掉之后的部分） */
	public static String original(LivingEntity mob) {
		Component cn = mob.getCustomName();
		return cn == null ? "" : ReverbLabel.strip(cn.getString());
	}

	/**
	 * 只拼回响那段，带上正在激荡时的剩余秒数。
	 *
	 * <p>计时是给人看的：「它现在正亮着，还剩几秒」。所以只在窗口内追加。</p>
	 */
	private static String reverbPart(LivingEntity mob) {
		List<String> names = new ArrayList<>();
		for (String id : MobReverbManager.orderedReverbs(mob)) {
			names.add(MobReverbManager.name(id));
		}
		String tag = ReverbLabel.reverbTag(names);
		if (MobReverbManager.isActive(mob)) {
			tag = tag + " §a" + MobReverbManager.getActiveRemaining(mob) + "s";
		}
		return tag;
	}

	private static void append(StringBuilder sb, String part) {
		if (sb.length() > 0) {
			sb.append(' ');
		}
		sb.append(part);
	}
}
