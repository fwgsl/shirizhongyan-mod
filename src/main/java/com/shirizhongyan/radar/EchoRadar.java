package com.shirizhongyan.radar;

import com.shirizhongyan.network.EchoRadarDataPayload;
import com.shirizhongyan.reverbs.ReverbLabel;
import com.shirizhongyan.reverbs.ReverbPhrase;
import com.shirizhongyan.sanity.MobReverbManager;
import com.shirizhongyan.sanity.SanityManager;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 「残响显示屏」的扫描核心：以显示屏为中心，把半径 128 格内<b>此刻正在回响</b>的
 * 生灵（含所有玩家，含站在屏幕前的自己）连同它们念的那句话，一次性打包下发。
 *
 * <p>和灵视的区别：灵视是 32 格、只给当事人自己看、靠发光描边；显示屏是固定的
 * 地标，128 格、看得更远更全，但要站到屏幕前面点一下才刷新——一次快照，不会持续跟踪。</p>
 *
 * <p><b>只列「正在回响」的</b>：一块屏幕报的是当下谁在响，不是一本花名册。
 * 早先把所有「身上带残响」的活物都列出来，128 格内的鱼虾牛羊能把屏幕刷满，
 * 玩家反而找不到真正在激荡的那几只。现在：玩家＝此刻开着回响（任一持续回响在生效），
 * 生物＝回响正处在激荡窗口里（{@link MobReverbManager#isActive}）。</p>
 *
 * <p>回响不再是「嫁祸」这种名单，而是一句人话：
 * {@code 我听到了「嫁祸」的回响}；唯一例外是生生不息，那是被看见的，
 * 念作 {@code 我看到了「生生不息」的激荡}。玩家身上的回响同样要念——玩家的回响存在
 * {@link SanityManager} 里，生物的才归 {@link MobReverbManager} 管，两处都要查。</p>
 */
public final class EchoRadar {
	/** 扫描半径（格） */
	public static final int RADIUS = 128;
	/** 最多下发多少行（再多界面也装不下，而且包会变胖） */
	public static final int MAX_ROWS = 40;

	private static final double R2 = (double) RADIUS * RADIUS;

	private EchoRadar() {
	}

	/** 一行：谁、多远、念的是哪句、是人是兽 */
	private record Entry(LivingEntity entity, int dist, String phrase, boolean player) {
	}

	public static void scan(ServerPlayer player, BlockPos pos) {
		// 这块屏不设门槛：谁站到钟前面点亮，谁就看得到。
		// 灵视管的是「生物与玩家头顶那截字」，那块是随身的、可以藏；屏幕是地标，藏它没有意义。
		ServerLevel level = player.serverLevel();
		Vec3 center = Vec3.atCenterOf(pos);
		AABB area = new AABB(center, center).inflate(RADIUS);
		// 不再排除自己：玩家开着回响站在屏幕前，他也该出现在「正在回响」的名单上
		List<LivingEntity> found = level.getEntitiesOfClass(LivingEntity.class, area,
				e -> e.isAlive() && e.distanceToSqr(center) <= R2);

		// 「在册」统计的是范围内所有活物，用来告诉玩家这屏扫了多大一片；
		// 「正在回响」才是列出来的内容——两处不能混。
		int players = 0;
		for (LivingEntity e : found) {
			if (e instanceof ServerPlayer) {
				players++;
			}
		}

		List<Entry> rows = new ArrayList<>();
		for (LivingEntity e : found) {
			String phrase = phraseOf(e);
			if (phrase.isEmpty()) {
				continue; // 只是身上带响、此刻没在响的，不上屏
			}
			rows.add(new Entry(e, (int) Math.round(Math.sqrt(e.distanceToSqr(center))),
					phrase, e instanceof ServerPlayer));
		}

		// 排序：玩家在生物前面 → 再按远近。
		rows.sort(Comparator
				.comparingInt((Entry r) -> r.player() ? 0 : 1)
				.thenComparingInt(Entry::dist));

		StringBuilder sb = new StringBuilder();
		int n = 0;
		for (Entry r : rows) {
			if (n >= MAX_ROWS) {
				break;
			}
			if (n > 0) {
				sb.append('\n');
			}
			n++;
			LivingEntity e = r.entity();
			sb.append(clean(displayName(e))).append('\t')
					.append(r.dist()).append('\t')
					.append(e.getBlockX() - pos.getX()).append('\t')
					.append(e.getBlockY() - pos.getY()).append('\t')
					.append(e.getBlockZ() - pos.getZ()).append('\t')
					.append(r.player() ? 'p' : 'm').append('\t')
					.append(clean(r.phrase()));
		}

		ServerPlayNetworking.send(player,
				new EchoRadarDataPayload(sb.toString(), found.size(), rows.size(), players, RADIUS));
	}

	/** 这只生物（或这位玩家）此刻正在回响什么；没在响就是空串 */
	private static String phraseOf(LivingEntity e) {
		if (e instanceof ServerPlayer sp) {
			// 玩家的回响是「此刻正开着哪些」；不在任何回响里就是什么也听不到
			return ReverbPhrase.of(SanityManager.peekActiveReverbs(sp));
		}
		if (!MobReverbManager.isActive(e)) {
			return ""; // 带响 ≠ 正在响
		}
		String s = ReverbPhrase.of(MobReverbManager.orderedReverbs(e));
		return s.isEmpty() ? "" : s + " ✦";
	}

	/**
	 * 名字：玩家起过名的用自定义名，否则用生物本名。
	 *
	 * <p>坑在这里：回响系统会往 customName 里塞 {@code §b[嫁祸]}，把生物原本的名字整个顶掉。
	 * 早先的判定是「去掉 § 后是否以 [ 开头」——可 § 后面还跟着颜色码字母 b，
	 * 去完剩下 {@code b[嫁祸]}，不以 [ 开头，于是判定失败、把这串标签当名字画到屏上。
	 * 后来改成看「[……×数字]」的形态，层数取消之后 × 也没了，
	 * 现在直接问 {@link MobReverbManager#isReverbLabel}：方括号里每个词是不是已知回响名。</p>
	 */
	private static String displayName(LivingEntity e) {
		// 玩家没有「生物本名」，getType() 只会给出「玩家」，必须取账号名
		if (e instanceof ServerPlayer sp) {
			Component n = sp.getCustomName();
			return n != null ? ReverbLabel.strip(n.getString()) : sp.getGameProfile().getName();
		}
		Component cn = e.getCustomName();
		if (cn != null) {
			String orig = ReverbLabel.strip(cn.getString());
			if (!orig.isEmpty()) {
				return orig; // 玩家起过的名字（尾巴上的回响/爆燃已剥掉）
			}
		}
		return e.getType().getDescription().getString();
	}

	/** 行内字段用制表符分隔，名字里不能混进制表符/换行 */
	private static String clean(String s) {
		if (s == null) {
			return "";
		}
		return s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
	}
}
