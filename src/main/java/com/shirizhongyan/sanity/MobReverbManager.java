package com.shirizhongyan.sanity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.chat.Component;

import java.util.*;

/**
 * 生物回响系统 v3：<b>冷却制</b>。
 *
 * <p>旧版是「次数制」——每响一次扣一次，次数用完这只怪就彻底没响了。
 * 现在改成冷却制：回响<strong>永不消失</strong>，每种回响各自带一个冷却，
 * 挨打或主动出手时，<strong>所有不在冷却里的回响一起发动</strong>（全量齐发），
 * 然后各自进自己的 CD。弱的（疯长/蛮力/巨化）5 秒就能再响，强的（嫁祸/不灭/
 * 忘忧/贮能）要等 28 秒——一场仗里它是「越打越薄」的牌序，不再是一次性抖光。</p>
 *
 * <p>获得途径有三条：</p>
 * <ul>
 *   <li><b>天生</b>：生成时掷一次骰，10% 随机一种（环境里带响生物越多、离巨钟越近，
 *       这个概率越高，最高 45%）。标记为<b>未嫁接</b>。</li>
 *   <li><b>嫁接</b>：用回响之眼右键生物，把它身上没有的一种回响按进去。标记为<b>嫁接</b>。
 *       没有「层数」——一只怪每种回响只有一份，已经有的再喂无效。</li>
 *   <li><b>击杀继承</b>：看的是凶手的<b>嫁接能力</b>。没能力的生物咬死带响生物，只能「开窍」
 *       获得能力、拿不走回响；已有能力的生物咬死任何生物，继承对方的<b>全部</b>回响。
 *       这是回响在怪物之间唯一会「扩散」的路径。</li>
 * </ul>
 *
 * <p>生物没有理智、没有轮盘、没有快捷栏，所以这里的效果都是「纯实体效果」：
 * 挨打那一刻放一次状态/属性/范围伤害（{@link #applyReverb}），
 * 需要「一边烧一边治」的光环型（赤炎/治愈/无垢）再由
 * {@link #tickActiveEffects} 每秒续一次；
 * 需要看血量和结算的（忘忧/贮能）走伤害入口，见 {@link #absorbWangYou} / {@link #absorbZhuNeng}。</p>
 */
public class MobReverbManager {
	public static final List<String> MOB_REVERBS = List.of(
			"jia_huo", "bao_shan", "feng_zhang", "li_xi", "ru_meng",
			"han_bing", "tian_xing_jian", "ju_hua", "bu_mie", "ying_hua",
			"man_li", "jing_lei", "bao_ran", "chi_yan", "zhi_yu",
			"wu_gou", "wang_you", "zhu_neng"
	);

	private static final Map<String, String> NAMES = new HashMap<>();
	static {
		NAMES.put("jia_huo", "嫁祸"); NAMES.put("bao_shan", "爆闪"); NAMES.put("feng_zhang", "疯长");
		NAMES.put("li_xi", "离析"); NAMES.put("ru_meng", "入梦"); NAMES.put("han_bing", "寒冰");
		NAMES.put("tian_xing_jian", "天行健"); NAMES.put("ju_hua", "巨化"); NAMES.put("bu_mie", "不灭");
		NAMES.put("ying_hua", "硬化"); NAMES.put("man_li", "蛮力"); NAMES.put("jing_lei", "惊雷");
		NAMES.put("bao_ran", "爆燃");
		NAMES.put("chi_yan", "赤炎"); NAMES.put("zhi_yu", "治愈"); NAMES.put("wu_gou", "无垢");
		NAMES.put("wang_you", "忘忧"); NAMES.put("zhu_neng", "贮能");
	}

	/**
	 * 强度档：决定冷却与效果持续。
	 *
	 * <p>弱档 5 秒就能再响，骚扰型；中档十余秒一次，是交火中的主力；
	 * 强档近半分钟才响一次，但每次都是「打不动 / 打不死 / 反伤」级别的事件，
	 * 玩家要做的就是撑过那 12 秒然后趁空窗期下死手。</p>
	 */
	public enum Tier {
		WEAK(100, 100),
		MID(240, 160),
		STRONG(560, 240);

		/** 冷却（tick） */
		public final int cooldown;
		/** 效果持续（tick） */
		public final int duration;

		Tier(int cooldown, int duration) {
			this.cooldown = cooldown;
			this.duration = duration;
		}
	}

	private static final Map<String, Tier> TIERS = new HashMap<>();
	static {
		for (String id : List.of("feng_zhang", "man_li", "ju_hua")) {
			TIERS.put(id, Tier.WEAK);
		}
		for (String id : List.of("ying_hua", "wu_gou", "bao_shan", "ru_meng", "han_bing",
				"tian_xing_jian", "jing_lei", "chi_yan", "zhi_yu", "li_xi", "bao_ran")) {
			TIERS.put(id, Tier.MID);
		}
		for (String id : List.of("jia_huo", "bu_mie", "wang_you", "zhu_neng")) {
			TIERS.put(id, Tier.STRONG);
		}
	}

	public static Tier tierOf(String id) {
		return TIERS.getOrDefault(id, Tier.MID);
	}

	/** 每个生物拥有的回响集合：UUID -> Set<回响id> */
	private static final Map<UUID, Set<String>> REVERBS = new HashMap<>();
	/**
	 * 具备「嫁接能力」的生物。
	 *
	 * <p>这是一只生物自己的属性，不是某一种回响的属性。身上有回响的生物天生就具备；
	 * 本来没有的生物，只要杀死一只具备能力的生物，也会获得它（但拿不走对方的回响）；
	 * 具备能力的生物杀死任何生物，都会继承对方的<b>全部</b>回响。</p>
	 */
	private static final Set<UUID> GRAFT_CAPABLE = new HashSet<>();
	/** 每种回响的冷却结束时刻：UUID -> Map<回响id, 世界 tick> */
	private static final Map<UUID, Map<String, Integer>> READY_AT = new HashMap<>();
	/** 每种回响的效果结束时刻：UUID -> Map<回响id, 世界 tick> */
	private static final Map<UUID, Map<String, Integer>> ACTIVE_UNTIL = new HashMap<>();
	/** 已经从实体上读过一次 NBT tag 的生物（含确认「没有回响」的） */
	private static final Set<UUID> CHECKED = new HashSet<>();

	/** 忘忧（生物版）：这一轮已免去的伤害累计，满 {@link #WANG_YOU_LIMIT} 点破功 */
	private static final Map<UUID, Float> WANG_YOU_DEBT = new HashMap<>();
	/** 贮能（生物版）：已蓄进体内的能量，满 {@link #ZHU_NENG_CAP} 点后下一次攻击放出 */
	private static final Map<UUID, Float> ZHU_NENG_ENERGY = new HashMap<>();

	/** 忘忧（生物版）的破功阈值：与原版玩家回响同一条线 */
	public static final float WANG_YOU_LIMIT = 50.0f;
	/** 贮能（生物版）的蓄满阈值 */
	public static final float ZHU_NENG_CAP = 40.0f;
	/** 贮能（生物版）单次伤害达到这个值就吸不住，照常全额承受 */
	public static final float ZHU_NENG_MAX_HIT = 40.0f;

	/** 巨化 / 硬化的临时属性修改器 id（窗口结束后要收回，否则会无限叠加） */
	private static final ResourceLocation GIANT_ID = ResourceLocation.fromNamespaceAndPath("shz", "giant");
	private static final ResourceLocation HARD_ID = ResourceLocation.fromNamespaceAndPath("shz", "hard");

	/** 正在一次触发的传播过程中：防止惊雷/嫁祸打出的二次伤害引起连锁触发 */
	private static boolean TRIGGERING = false;

	/**
	 * 已掷过「是否天生带回响」的标记。
	 *
	 * <p>以前这个判断只活在内存里（靠 {@link #CHECKED}），服务器一重启就归零，
	 * 同一只生物会被反复掷骰。改成写进实体自己的 tag 之后，每只生物<strong>一生只掷一次</strong>。
	 */
	public static final String ROLLED_TAG = "shz_mob_reverb_rolled";
	/** 嫁接能力的标记：写进实体 tag，重启之后这只怪还算不算「有嫁接的」全靠它 */
	private static final String GRAFT_TAG = "shz_mob_graft";

	/**
	 * 从实体自己的 tag 里把回响捞回内存。
	 *
	 * <p>{@link #REVERBS} 是纯内存表，服务器一重启就空。回响种类与嫁接标记都写在实体 NBT tag 里，
	 * 所以第一次碰到某个实体时按 tag 还原一次，重启之后头顶那行名字和「能不能被继承」都还在。
	 * 冷却与效果窗口不落盘，还原时视为「已就绪、未生效」。</p>
	 */
	private static void ensureLoaded(LivingEntity mob) {
		UUID id = mob.getUUID();
		if (CHECKED.contains(id)) {
			return;
		}
		CHECKED.add(id);
		if (REVERBS.containsKey(id)) {
			return;
		}
		if (mob.getTags().contains(GRAFT_TAG)) {
			GRAFT_CAPABLE.add(id);
		}
		for (String t : mob.getTags()) {
			if (t.startsWith("shz_mob_reverb_") && !t.equals("shz_mob_reverb")) {
				String oldId = t.substring("shz_mob_reverb_".length());
				if (MOB_REVERBS.contains(oldId)) {
					REVERBS.computeIfAbsent(id, k -> new HashSet<>()).add(oldId);
					// 注意：有回响 ≠ 有嫁接能力。天生带响的野兽只是「身上有响」，
					// 它不会夺响；只有被喂过眼（或杀掉带嫁接的生物）才拿到能力。
				}
			}
		}
	}

	/**
	 * 把一种回响按进生物体内（回响之眼右键用）。
	 *
	 * <p>没有「层数」——一只怪每种回响只有一份，已经有的再喂无效。</p>
	 *
	 * <p><b>只给回响，不给嫁接</b>：身上有响 ≠ 会夺响。想让一只野兽学会嫁接，
	 * 只有两条路——喂它「嫁接之眼」，或者让它咬死一只已经会嫁接的生物。
	 * 早先这里顺手 {@code grantGraftAbility}，结果玩家只是喂了一枚回响之眼，
	 * 满草原的野兽全变成了会抢回响的猎手。</p>
	 *
	 * @return true 表示这次按入真的生效了（原来没有这种回响）
	 */
	public static boolean assignReverb(LivingEntity mob, String reverbId) {
		ensureLoaded(mob);
		if (hasReverb(mob, reverbId)) {
			return false;
		}
		if (atReverbCap(mob)) {
			return false;
		}
		attach(mob, reverbId);
		return true;
	}

	/**
	 * 一只生物能装几个回响：<b>含嫁接在内最多 5 个</b>。
	 *
	 * <p>嫁接能力本身占一个名额——会抢的野兽已经比普通野兽多一层得天独厚，
	 * 再让它塞满 5 种回响就太厚了。所以有嫁接的生物最多 4 种回响，
	 * 天生带响但没有嫁接的野兽可以有 5 种。</p>
	 */
	public static boolean atReverbCap(LivingEntity mob) {
		int n = getReverbs(mob).size();
		if (isGraftCapable(mob)) {
			n++;
		}
		return n >= MAX_REVERBS_TOTAL;
	}

	/** 回响名额上限（含嫁接能力这一个） */
	public static final int MAX_REVERBS_TOTAL = 5;

	/**
	 * 天生携带：随机一种，立刻可用。
	 *
	 * <p><b>不给嫁接能力</b>——天生带响的野兽只是「身上有响」，它不会夺响。
	 * 想让它会抢，得喂「嫁接之眼」或让它咬死一只带嫁接的生物。</p>
	 */
	private static void assignInnate(LivingEntity mob, String reverbId) {
		attach(mob, reverbId);
	}

	private static void attach(LivingEntity mob, String reverbId) {
		UUID id = mob.getUUID();
		ensureLoaded(mob);
		REVERBS.computeIfAbsent(id, k -> new HashSet<>()).add(reverbId);
		// 回响种类落进实体 NBT：服务器重启后靠它把内存表还原回来
		mob.addTag("shz_mob_reverb_" + reverbId);
		updateName(mob);
		// 「开启回响的那一刻响一次」：远处那口钟只在它真正获得回响时响，
		// 之后挨打触发效果不再反复敲钟（旧版每响一次就敲一下，场上一片钟声）
		chimeAt(mob);
		// 刚获得的这一刻就要让附近会咬人的东西「看见」它，别等 5 秒一轮的巡检
		GraftHostility.wake(mob, 48.0);
	}

	/** 远处那口钟的回声：谁获得了回响，半径 128 格内的人都听得见 */
	private static void chimeAt(LivingEntity mob) {
		if (mob.level() instanceof ServerLevel level) {
			com.shirizhongyan.reverbs.EchoBell.chime(level, mob.getX(), mob.getY() + 0.5, mob.getZ());
		}
	}

	/** 授予嫁接能力（幂等；写进实体 tag，重启后仍在） */
	public static void grantGraftAbility(LivingEntity mob) {
		ensureLoaded(mob);
		// 已经咽气的（同一 tick 里互相击杀、爆炸连带）不再授予：往尸体上贴标记没有意义
		if (!mob.isAlive()) {
			return;
		}
		if (GRAFT_CAPABLE.add(mob.getUUID())) {
			mob.addTag(GRAFT_TAG);
			// 身上还没有回响时，头顶会挂一行 §b[嫁接]——这是「它会继承」的唯一可见凭证
			MobName.refresh(mob);
			// 刚从「猎物」翻成「猎手」：立刻唤醒周围的索敌，别让它继续傻站着
			GraftHostility.wake(mob, 48.0);
		}
	}

	/** 这只生物是否具备嫁接能力（决定它击杀生物之后能不能继承对方的回响） */
	public static boolean isGraftCapable(LivingEntity mob) {
		ensureLoaded(mob);
		return GRAFT_CAPABLE.contains(mob.getUUID());
	}

	/** 这只生物是否「带嫁接」：有嫁接能力，或身上有回响（有回响的东西都值得被惦记） */
	public static boolean carriesGraft(LivingEntity mob) {
		return isGraftCapable(mob) || hasReverb(mob);
	}

	public static boolean hasReverb(LivingEntity mob) {
		ensureLoaded(mob);
		Set<String> set = REVERBS.get(mob.getUUID());
		return set != null && !set.isEmpty();
	}

	public static boolean hasReverb(LivingEntity mob, String id) {
		ensureLoaded(mob);
		Set<String> set = REVERBS.get(mob.getUUID());
		return set != null && set.contains(id);
	}

	/**
	 * 供「残响显示屏」用的回响摘要：按固定顺序拼成「嫁祸 爆闪」，生效中的补一个 ✦。
	 * 没有任何回响时返回空串。
	 */
	public static String describe(LivingEntity mob) {
		Set<String> set = getReverbs(mob);
		if (set.isEmpty()) {
			return "";
		}
		StringBuilder sb = new StringBuilder();
		for (String id : MOB_REVERBS) {
			if (!set.contains(id)) {
				continue;
			}
			if (sb.length() > 0) {
				sb.append(' ');
			}
			sb.append(name(id));
		}
		if (isActive(mob)) {
			sb.append(" ✦");
		}
		return sb.toString();
	}

	public static Set<String> getReverbs(LivingEntity mob) {
		ensureLoaded(mob);
		return REVERBS.getOrDefault(mob.getUUID(), Collections.emptySet());
	}

	/**
	 * 回响 id → 中文名。
	 *
	 * <p>先查生物回响那 18 个；查不到再回落到 {@link Reverbs#get}——玩家专属的
	 * 「招灾 / 灵视 / 双生花」之类也就能念出名字，而不是把 {@code zhao_zai} 这种 id
	 * 直接糊到聊天栏里。</p>
	 */
	public static String name(String id) {
		String n = NAMES.get(id);
		if (n != null) {
			return n;
		}
		com.shirizhongyan.reverbs.Reverb r = com.shirizhongyan.reverbs.Reverbs.get(id);
		return r != null ? r.name : id;
	}

	/**
	 * 这只生物身上的回响，按 {@link #MOB_REVERBS} 的固定顺序排好。
	 * 固定顺序是为了显示屏上念出来时次序稳定——同一只怪每次看到的都是同一句。
	 */
	public static List<String> orderedReverbs(LivingEntity mob) {
		Set<String> set = getReverbs(mob);
		if (set.isEmpty()) {
			return List.of();
		}
		List<String> out = new ArrayList<>();
		for (String id : MOB_REVERBS) {
			if (set.contains(id)) {
				out.add(id);
			}
		}
		return out;
	}

	// ==================== 窗口 ====================

	/**
	 * 这种回响此刻是否在自己的效果窗口内（冷却制下所有战斗判定都改用这个，
	 * 而不是旧的「全局激活期 + 身上有没有」两段式判断）。
	 */
	public static boolean isReverbActive(LivingEntity mob, String id) {
		Map<String, Integer> act = ACTIVE_UNTIL.get(mob.getUUID());
		if (act == null) {
			return false;
		}
		Integer until = act.get(id);
		if (until == null) {
			return false;
		}
		if (mob.level().getGameTime() > until) {
			expireWindows(mob);
			return false;
		}
		return true;
	}

	/** 身上是否有任意一种回响正在生效 */
	public static boolean isActive(LivingEntity mob) {
		expireWindows(mob);
		Map<String, Integer> act = ACTIVE_UNTIL.get(mob.getUUID());
		return act != null && !act.isEmpty();
	}

	/** 生效中的最长剩余秒数（头顶显示用） */
	public static int getActiveRemaining(LivingEntity mob) {
		Map<String, Integer> act = ACTIVE_UNTIL.get(mob.getUUID());
		if (act == null || act.isEmpty()) {
			return 0;
		}
		int now = (int) mob.level().getGameTime();
		int best = 0;
		for (int until : act.values()) {
			best = Math.max(best, until - now);
		}
		return Math.max(0, best / 20);
	}

	/** 收回所有已经过期的窗口（巨化/硬化的临时属性、忘忧债务、贮能能量、爆燃引信都在这里退场） */
	private static void expireWindows(LivingEntity mob) {
		Map<String, Integer> act = ACTIVE_UNTIL.get(mob.getUUID());
		if (act == null || act.isEmpty()) {
			return;
		}
		int now = (int) mob.level().getGameTime();
		List<String> ended = null;
		Iterator<Map.Entry<String, Integer>> it = act.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<String, Integer> e = it.next();
			if (now > e.getValue()) {
				it.remove();
				if (ended == null) {
					ended = new ArrayList<>();
				}
				ended.add(e.getKey());
			}
		}
		if (act.isEmpty()) {
			ACTIVE_UNTIL.remove(mob.getUUID());
		}
		// 收尾放到遍历之后：爆燃的收尾会去炸别的生物，被炸死的生物会反过来刷新
		// 这只生物的名字（grantGraftAbility / updateName → isActive → 回到这里），
		// 边遍历边回调会直接 ConcurrentModificationException
		if (ended != null) {
			for (String id : ended) {
				onWindowEnd(mob, id);
			}
		}
	}

	/** 一种回响的窗口结束时要做的事 */
	private static void onWindowEnd(LivingEntity mob, String id) {
		switch (id) {
			case "ju_hua" -> removeModifier(mob, Attributes.SCALE, GIANT_ID);
			case "ying_hua" -> removeModifier(mob, Attributes.ARMOR, HARD_ID);
			case "wang_you" -> WANG_YOU_DEBT.remove(mob.getUUID());
			case "zhu_neng" -> ZHU_NENG_ENERGY.remove(mob.getUUID());
			// 入梦：窗口一结束，它哄睡的全部醒来（不然那几只睡满 20 秒，
			// 而施法者早就换了别的回响，语义上说不通）
			case "ru_meng" -> com.shirizhongyan.reverbs.RuMeng.wakeAll(mob.getUUID());
			// 爆燃：窗口一结束，它烙下的引信全部点着（生物没有轮盘「引爆」键，
			// 只能用「回响结束」代替；不然烙印会永远挂在目标头顶）
			case "bao_ran" -> MobBaoRan.detonateOwnedBy(mob);
			default -> { }
		}
	}

	// ==================== 显示 ====================

	private static void updateName(LivingEntity mob) {
		MobName.refresh(mob);
	}

	/** 每秒 tick 更新头顶显示（回响窗口剩余秒数会变，所以要重刷） */
	public static void tickDisplay(LivingEntity mob) {
		// 只有「嫁接能力、身上还没回响」的也得刷：它头顶要挂 §b[嫁接]
		if (!hasReverb(mob) && !isGraftCapable(mob) && !mob.getTags().contains("srz_baoran")) return;
		MobName.refresh(mob);
	}

	/**
	 * 这串名字是不是回响系统写上去的标签（形如 {@code [嫁祸]}、{@code §b[寒冰 爆闪] 12s}）。
	 *
	 * <p>以前靠名字里有没有「×」来认——层数取消之后 × 没了，改成看方括号里
	 * 每一个词是不是已知回响名（外加一个可选的「12s」倒计时）。</p>
	 */
	public static boolean isReverbLabel(String raw) {
		return com.shirizhongyan.reverbs.ReverbLabel.isTagged(raw);
	}

	// ==================== 触发 ====================

	/** 被攻击时：所有不在冷却里的回响一起发动 */
	public static void onMobAttacked(LivingEntity mob, Entity attacker) {
		trigger(mob);
	}

	/** 主动攻击其他生物时：同样全量齐发（它出手那一刻，身上的回响一起亮起来） */
	public static void onMobAttack(LivingEntity attacker) {
		trigger(attacker);
	}

	/**
	 * 触发一次：把所有「冷却已好」的回响一起发动，各自进各自的冷却。
	 *
	 * <p>冷却制下没有「激活期」这个全局概念了——每次触发只关心各回响自己的
	 * {@link #READY_AT}。弱的 5 秒后又是新的一张牌，强的要等近半分钟。</p>
	 */
	public static void trigger(LivingEntity mob) {
		if (TRIGGERING) {
			return; // 惊雷/嫁祸打出的二次伤害不该引发连锁触发
		}
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		Set<String> set = getReverbs(mob);
		if (set.isEmpty()) {
			return;
		}
		int now = (int) level.getGameTime();
		UUID uid = mob.getUUID();
		Map<String, Integer> ready = READY_AT.computeIfAbsent(uid, k -> new HashMap<>());

		List<String> fire = new ArrayList<>();
		for (String rid : MOB_REVERBS) {
			if (!set.contains(rid)) continue;
			if (now >= ready.getOrDefault(rid, Integer.MIN_VALUE)) {
				fire.add(rid);
			}
		}
		if (fire.isEmpty()) {
			return; // 全在冷却里，这一击不响
		}

		TRIGGERING = true;
		try {
			for (String rid : fire) {
				Tier t = tierOf(rid);
				ready.put(rid, now + t.cooldown);
				ACTIVE_UNTIL.computeIfAbsent(uid, k -> new HashMap<>()).put(rid, now + t.duration);
				applyReverb(level, mob, rid, t.duration);
			}
		} finally {
			TRIGGERING = false;
		}
	}

	private static void applyReverb(ServerLevel level, LivingEntity mob, String id, int duration) {
		switch (id) {
			case "bao_shan" -> {
				AABB box = mob.getBoundingBox().inflate(8);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != mob && e.isAlive())) {
					e.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, duration, 0));
					e.addEffect(new MobEffectInstance(MobEffects.GLOWING, duration, 0));
				}
			}
			case "feng_zhang" -> {
				mob.addEffect(new MobEffectInstance(MobEffects.REGENERATION, duration, 1));
				// 生物版同样会「长」：以自己为中心，在附近生物脚下铺出植株（不扣理智）
				com.shirizhongyan.reverbs.FengZhang.tickMob(mob, level);
			}
			case "ru_meng" -> {
				// 与玩家版同一套：不是「飘起来」，是哄睡——原版 AI 停摆 20 秒，一打就醒。
				// 触发瞬间先哄一批，之后由 tickActiveEffects 每秒补位。
				com.shirizhongyan.reverbs.RuMeng.tickMob(mob, level);
			}
			case "han_bing" -> freezeAround(mob, 6.0, duration);
			case "tian_xing_jian" -> {
				mob.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration, 2));
				mob.addEffect(new MobEffectInstance(MobEffects.REGENERATION, duration, 2));
			}
			case "ju_hua" -> {
				// 限时修改器：窗口一结束就收回，否则冷却制下每 5 秒叠一次会无限变大
				addModifierOnce(mob, Attributes.SCALE, GIANT_ID, 0.5,
						AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
				mob.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration, 1));
				mob.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, duration, 1));
			}
			case "ying_hua" -> addModifierOnce(mob, Attributes.ARMOR, HARD_ID, 10,
					AttributeModifier.Operation.ADD_VALUE);
			case "man_li" -> mob.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, duration, 2));
			case "jing_lei" -> {
				AABB box = mob.getBoundingBox().inflate(6);
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != mob && e.isAlive())) {
					int dmg = 5 + mob.getRandom().nextInt(11);
					e.hurt(mob.damageSources().mobAttack(mob), dmg);
				}
			}
			case "chi_yan" -> {
				// 自身浴火。抗火只是「别把自己先烧死」，外在依旧是浑身是火
				mob.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, duration, 0));
				mob.igniteForSeconds(duration / 20.0f);
				igniteAround(level, mob, 6.0);
			}
			case "zhi_yu" -> {
				mob.addEffect(new MobEffectInstance(MobEffects.REGENERATION, duration, 1));
				healAround(level, mob, 8.0);
			}
			case "wu_gou" -> cleanseOne(mob);
		}
	}

	private static void addModifierOnce(LivingEntity mob, Holder<Attribute> attr, ResourceLocation id,
									   double amount, AttributeModifier.Operation op) {
		AttributeInstance inst = mob.getAttribute(attr);
		if (inst == null || inst.hasModifier(id)) {
			return;
		}
		inst.addTransientModifier(new AttributeModifier(id, amount, op));
	}

	private static void removeModifier(LivingEntity mob, Holder<Attribute> attr, ResourceLocation id) {
		AttributeInstance inst = mob.getAttribute(attr);
		if (inst != null && inst.hasModifier(id)) {
			inst.removeModifier(id);
		}
	}

	/**
	 * 寒冰（生物版）：用原版冻结，而不是缓慢。
	 *
	 * <p>冻结是独立于药水效果的另一条链：冻实后移速大减、周期性受冻结伤害，
	 * 也不会和别的操作抢同一个 {@code MOVEMENT_SLOWDOWN}。</p>
	 */
	private static void freezeAround(LivingEntity mob, double radius, int ticks) {
		for (LivingEntity e : mob.level().getEntitiesOfClass(LivingEntity.class,
				mob.getBoundingBox().inflate(radius), e -> e != mob && e.isAlive() && e.canFreeze())) {
			int target = e.getTicksRequiredToFreeze() + ticks;
			if (e.getTicksFrozen() < target) {
				e.setTicksFrozen(target);
			}
			if (mob.level() instanceof ServerLevel level) {
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.SNOWFLAKE,
						e.getX(), e.getY() + e.getBbHeight() * 0.6, e.getZ(), 4, 0.25, 0.25, 0.25, 0.01);
			}
		}
	}

	/** 赤炎（生物版）：把周围点着 */
	private static void igniteAround(ServerLevel level, LivingEntity mob, double radius) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
				mob.getBoundingBox().inflate(radius), e -> e != mob && e.isAlive())) {
			e.igniteForSeconds(4.0f);
		}
	}

	/**
	 * 治愈（生物版）：<b>只照看野兽，不照看人</b>。
	 *
	 * <p>8 格内、玩家以外、且没有把自己当猎物的生物，一律生命恢复 II。
	 * 玩家一口都吃不到——野兽身上那份回响，是它自己长出来的血肉本能，
	 * 认的是「不咬我的活物」，不是「站在旁边的人」。玩家要回血，开自己的治愈。</p>
	 */
	private static void healAround(ServerLevel level, LivingEntity mob, double radius) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
				mob.getBoundingBox().inflate(radius),
				e -> e.isAlive() && e != mob
						&& !(e instanceof Player)
						&& !(e instanceof Mob m && m.getTarget() == mob))) {
			e.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 60, 1));
		}
	}

	/**
	 * 离析（生物版）：从目标身上<b>抹去一件东西</b>——护甲四格、主手、副手里随机挑一件，
	 * 直接清空，<b>地上不会留下任何东西</b>。
	 *
	 * <p>和「卸下」是两回事：卸下是掉在地上还能捡回来，抹去是这件东西从此不存在。
	 * 先把槽位清空再算数，所以不会出现「地上多一份、身上还穿着」的复制。</p>
	 *
	 * @return true 表示这次真的抹掉了一件（目标身上本来什么都没有就返回 false）
	 */
	public static boolean eraseOneItem(Mob mob, RandomSource random) {
		EquipmentSlot[] pool = new EquipmentSlot[6];
		int n = 0;
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			boolean wanted = slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND
					|| slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR;
			if (wanted && !mob.getItemBySlot(slot).isEmpty()) {
				pool[n++] = slot;
			}
		}
		if (n == 0) {
			return false;
		}
		mob.setItemSlot(pool[random.nextInt(n)], ItemStack.EMPTY);
		return true;
	}

	/** 无垢（生物版）：清掉一个负面效果 */
	private static boolean cleanseOne(LivingEntity mob) {
		for (MobEffectInstance inst : mob.getActiveEffects()) {
			if (inst.getEffect().value().getCategory() == net.minecraft.world.effect.MobEffectCategory.HARMFUL) {
				mob.removeEffect(inst.getEffect());
				return true;
			}
		}
		return false;
	}

	/**
	 * 生效窗口内的持续光环，由 {@code SanityManager} 的每 20 tick 扫描调用一次。
	 *
	 * <p>{@link #applyReverb} 只在触发那一刻放一次，赤炎/治愈/无垢这类
	 * 「一边烧一边治」的效果必须每秒续，否则十来秒的窗口只有第一秒有效。
	 * 顺带在这里收掉过期窗口（巨化/硬化的临时属性、忘忧债务、贮能能量）。</p>
	 */
	public static void tickActiveEffects(LivingEntity mob) {
		expireWindows(mob);
		if (!isActive(mob)) {
			return;
		}
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		if (isReverbActive(mob, "chi_yan")) {
			mob.igniteForSeconds(3.0f);
			igniteAround(level, mob, 6.0);
		}
		if (isReverbActive(mob, "zhi_yu")) {
			mob.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 60, 1));
			healAround(level, mob, 8.0);
		}
		if (isReverbActive(mob, "wu_gou")) {
			cleanseOne(mob);
		}
		if (isReverbActive(mob, "feng_zhang")) {
			com.shirizhongyan.reverbs.FengZhang.tickMob(mob, level);
		}
		if (isReverbActive(mob, "ru_meng")) {
			// 睡着的会自己醒（20 秒 / 挨打），醒一只就补一只
			com.shirizhongyan.reverbs.RuMeng.tickMob(mob, level);
		}
		if (isReverbActive(mob, "han_bing")) {
			// 冻结会自然衰减，每秒补一次才「冻得住」
			freezeAround(mob, 6.0, 100);
		}
	}

	/**
	 * 干脆处决：<b>不经过 {@code hurt()}，也就不经过 ALLOW_DAMAGE</b>。
	 *
	 * <p>忘忧满债、贮能扣空时若调 {@code mob.kill()}，它内部是
	 * {@code hurt(genericKill, MAX_VALUE)}，会再一次回到 ALLOW_DAMAGE 里重新算一遍忘忧：
	 * 满债判定再次命中 → 再 kill → 再 hurt……递归几千层后
	 * {@link StackOverflowError} 直接把服务器 tick 打崩。</p>
	 *
	 * <p>这里先清零血量、再走一遍正常死亡流程：掉落、成就、回响清理、爆燃引信都照常，
	 * 只是不再回头问一句「这一下要不要免掉」。</p>
	 */
	private static void execute(LivingEntity mob) {
		mob.setHealth(0.0f);
		mob.die(mob.damageSources().genericKill());
	}

	/**
	 * 忘忧（生物版）：这一击不扣血，只记进债务；累计满 50 点当场破功暴毙。
	 *
	 * <p>与玩家版是同一条线——玩家的忘忧是「免伤但 50 点就死」，
	 * 生物也一样：打它不掉血，但只要累计打够 50 点，它自己就倒了。
	 * 这条设计的意义在于给玩家一个明确的解法，而不是「这只怪打不动」。</p>
	 *
	 * @return true 表示这一击已被忘忧吃下（调用方应取消伤害）
	 */
	public static boolean absorbWangYou(LivingEntity mob, float amount, Entity attacker) {
		if (!isReverbActive(mob, "wang_you")) {
			return false;
		}
		UUID id = mob.getUUID();
		float debt = WANG_YOU_DEBT.getOrDefault(id, 0.0f) + Math.max(0.0f, amount);
		if (debt >= WANG_YOU_LIMIT) {
			WANG_YOU_DEBT.remove(id);
			if (mob.level() instanceof ServerLevel level) {
				level.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL,
						mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(),
						18, 0.4, 0.5, 0.4, 0.02);
			}
			if (attacker instanceof net.minecraft.server.level.ServerPlayer sp) {
				sp.displayClientMessage(Component.literal(
						"§7忘忧的债满了 §f50§7/50——它替你挡下的每一击，此刻一并讨还。"), true);
			}
			// 与不灭同持：旧债再重也压不垮，锁在 1 点血（与玩家版「同持永不死」同一条规则）
			if (isReverbActive(mob, "bu_mie")) {
				mob.setHealth(1.0f);
				return true;
			}
			execute(mob);
			return true;
		}
		WANG_YOU_DEBT.put(id, debt);
		if (attacker instanceof net.minecraft.server.level.ServerPlayer sp) {
			sp.displayClientMessage(Component.literal(
					"§7忘忧：已挡下 §f" + String.format("%.0f", debt) + "§7 / 50"), true);
		}
		return true;
	}

	/**
	 * 贮能（生物版）：一半伤害蓄进体内，一半照常扣。
	 * 单次伤害达到 {@link #ZHU_NENG_MAX_HIT} 就吸不住，照常全额承受。
	 *
	 * @return true 表示这一击已被减半处理（调用方应取消原伤害）
	 */
	public static boolean absorbZhuNeng(LivingEntity mob, float amount) {
		if (!isReverbActive(mob, "zhu_neng")) {
			return false;
		}
		if (amount >= ZHU_NENG_MAX_HIT) {
			return false;
		}
		float half = amount * 0.5f;
		UUID id = mob.getUUID();
		ZHU_NENG_ENERGY.put(id, Math.min(ZHU_NENG_CAP, ZHU_NENG_ENERGY.getOrDefault(id, 0.0f) + half));
		mob.setHealth(Math.max(0.0f, mob.getHealth() - half));
		// 手动扣血不经过 hurt()，得自己补一个受击反馈，否则玩家会觉得「打了没反应」
		mob.level().broadcastEntityEvent(mob, (byte) 2);
		if (mob.getHealth() <= 0.0f) {
			// 同样不能 kill()：那一击会重新进入伤害事件，可能被嫁祸转走、被打个空
			execute(mob);
		}
		return true;
	}

	/**
	 * 贮能（生物版）：蓄满则放，把整槽能量交出去（调用方拿去做一次额外伤害）。
	 * 没蓄满不放，也不清空。
	 *
	 * @return 放出的能量；未蓄满返回 0
	 */
	public static float releaseZhuNeng(LivingEntity mob) {
		if (!isReverbActive(mob, "zhu_neng")) {
			return 0.0f;
		}
		UUID id = mob.getUUID();
		float energy = ZHU_NENG_ENERGY.getOrDefault(id, 0.0f);
		if (energy < ZHU_NENG_CAP) {
			return 0.0f;
		}
		ZHU_NENG_ENERGY.put(id, 0.0f);
		return energy;
	}

	/**
	 * 从生物身上<strong>活摘</strong>一种回响（夺魂期间「攫取」用它）。
	 *
	 * <p>与 {@link #onMobDeath} 的区别有两点：一是必得，不看 50% 概率；
	 * 二是摘完要从它身上摘掉，不能让它接着用。随机挑一种，是为了让「多眼生物」
	 * 值得反复掏，也不至于一次把整只生物掏空。</p>
	 *
	 * @return 被摘走的回响 id；这只生物身上没有回响时返回 {@code null}
	 */
	public static String takeOneReverb(LivingEntity mob) {
		Set<String> set = getReverbs(mob);
		if (set.isEmpty()) return null;
		List<String> list = new ArrayList<>(set);
		String id = list.get(mob.getRandom().nextInt(list.size()));
		takeReverb(mob, id);
		return id;
	}

	/** 从生物身上摘掉一种回响：冷却、窗口、头顶名字、旧 tag 一并清掉 */
	public static void takeReverb(LivingEntity mob, String id) {
		UUID uid = mob.getUUID();
		Set<String> set = REVERBS.get(uid);
		if (set != null) {
			set.remove(id);
			if (set.isEmpty()) REVERBS.remove(uid);
		}
		Map<String, Integer> ready = READY_AT.get(uid);
		if (ready != null) {
			ready.remove(id);
			if (ready.isEmpty()) READY_AT.remove(uid);
		}
		Map<String, Integer> act = ACTIVE_UNTIL.get(uid);
		if (act != null && act.containsKey(id)) {
			onWindowEnd(mob, id);
			act.remove(id);
			if (act.isEmpty()) ACTIVE_UNTIL.remove(uid);
		}
		// 老版本的 tag 迁移数据也要一起抹掉，否则区块重载时它又长回来
		mob.removeTag("shz_mob_reverb_" + id);
		// 嫁接能力不随回响被摘走而消失：那是这只怪自己的属性
		if (!hasReverb(mob)) {
			READY_AT.remove(uid);
			ACTIVE_UNTIL.remove(uid);
			WANG_YOU_DEBT.remove(uid);
			ZHU_NENG_ENERGY.remove(uid);
			// 不能直接 setCustomName(null)：被命名牌起过名的生物会连原名一起丢掉。
			// 交给 MobName 重算——它会把模组尾巴剥掉、只留原名，没有原名才清空。
			updateName(mob);
		} else {
			updateName(mob);
		}
	}

	/** 生物死亡：50% 概率掉落它拥有的随机一种回响之眼 */
	public static void onMobDeath(LivingEntity mob, Entity attacker) {
		// 冷却/窗口/债务这些运行态没必要跟着尸体留在内存里（回响本身还要留给「继承」读）
		UUID uid = mob.getUUID();
		ACTIVE_UNTIL.remove(uid);
		READY_AT.remove(uid);
		WANG_YOU_DEBT.remove(uid);
		ZHU_NENG_ENERGY.remove(uid);
		// 施法者死了，它哄睡的那些必须立刻醒——否则会留下几具「不动」的活尸
		com.shirizhongyan.reverbs.RuMeng.wakeAll(uid);
		// 它长出来的植株也要收回：尸体旁边留一片浆果丛，看起来像是「这些本来就在」
		com.shirizhongyan.reverbs.FengZhang.cleanup(uid);
		if (!hasReverb(mob)) return;
		if (mob.level().isClientSide) return;
		if (mob.getRandom().nextFloat() >= 0.50f) return;

		Set<String> set = getReverbs(mob);
		List<String> list = new ArrayList<>(set);
		String id = list.get(mob.getRandom().nextInt(list.size()));
		Item eye = com.shirizhongyan.item.ModItems.getEyeItem(id);
		ItemStack eyeStack = new ItemStack(eye);
		if (eyeStack.isEmpty()) return;
		ServerLevel level = (ServerLevel) mob.level();
		ItemEntity drop = new ItemEntity(level, mob.getX(), mob.getY() + 0.5, mob.getZ(), eyeStack);
		level.addFreshEntity(drop);
	}

	/**
	 * 把一次死亡<strong>归因到真正的击杀者</strong>。
	 *
	 * <p>直接用 {@code source.getEntity()} 会漏掉一大类击杀：僵尸在白天被晒死、
	 * 被毒/凋零跳死、被打到血皮后摔死、被点燃的余烬烧死——这些伤害的
	 * {@link net.minecraft.world.damagesource.DamageSource} 里<b>没有</b>实体，
	 * {@code getEntity()} 返回 {@code null}，于是「击杀继承」整段被跳过，
	 * 玩家看到的就是「它明明是被我/被某只怪打死的，却什么都没发生」。</p>
	 *
	 * <p>顺序：直接凶手 → 原版战斗记录 {@link LivingEntity#getKillCredit()}
	 * （最近一次有效攻击者，含玩家与生物，有时间窗）→ {@link LivingEntity#getLastHurtByMob()}。
	 * 自己打死自己（惊雷反噬、爆燃自爆）不算击杀，一律返回 {@code null}。</p>
	 */
	/**
	 * 击杀归因：<b>只看最后一下打出去的那个生物</b>。
	 *
	 * <p>不做 {@code getKillCredit()} / {@code getLastHurtByMob()} 回退。那两级会
	 * 把「先被打了一下、后来被火烧死」的死因算到最初那个攻击者头上——按规则，
	 * 那种死亡没有最后攻击者，谁都不该继承。烧死、摔死、毒死一律归空。</p>
	 *
	 * <p>投掷物（箭、三叉戟、雪球）要往主人身上归一层，否则玩家射死的怪
	 * {@code getEntity()} 拿到的是箭本身。</p>
	 */
	public static LivingEntity killerOf(LivingEntity dead, Entity sourceEntity) {
		Entity src = sourceEntity;
		if (src instanceof net.minecraft.world.entity.projectile.Projectile proj
				&& proj.getOwner() instanceof LivingEntity owner) {
			src = owner;
		}
		if (src instanceof LivingEntity direct && direct != dead) {
			return direct;
		}
		return null;
	}

	/**
	 * 生物被其他生物杀死时，回响在两具身体之间怎么流动。
	 *
	 * <p>判定的是<strong>凶手有没有「嫁接能力」</strong>，而不是死者身上哪一种回响
	 * 「是嫁接来的」：</p>
	 *
	 * <table border="1">
	 *   <tr><th>凶手</th><th>死者</th><th>结果</th></tr>
	 *   <tr><td>没有嫁接能力</td><td>普通生物（无回响）</td><td>什么也没有</td></tr>
	 *   <tr><td>没有嫁接能力</td><td><b>有嫁接</b>（身上有回响 / 具备能力）</td>
	 *       <td><b>只获得嫁接能力</b>，不继承对方的回响</td></tr>
	 *   <tr><td>有嫁接能力</td><td>任意生物</td>
	 *       <td><b>继承对方的全部回响</b>（不管那些回响是天生的还是嫁接的）</td></tr>
	 * </table>
	 *
	 * <p>换句话说：回响不能凭空传给一只毫无关系的野兽——它得先「咬死一个带响的同类」
	 * 才开窍，开窍之后才开始吞噬别人身上的所有回响。这是回响在怪物之间唯一会扩散的路径，
	 * 也是玩家把一只怪养熟之后要留意的隐患：它会传染。</p>
	 *
	 * <p>继承来的回响冷却从零开始算（刚接过来就得等一个完整 CD），不能立刻接着响。</p>
	 *
	 * @return 这次真正继承到的回响数量（0 表示只是「开窍」或者什么也没发生）
	 */
	public static int inheritReverbs(LivingEntity dead, LivingEntity killer) {
		if (dead == null || killer == null || dead == killer) {
			return 0;
		}
		boolean killerHasGraft = isGraftCapable(killer);

		if (!killerHasGraft) {
			// 自己没开窍：只有咬死一只「真正带嫁接」的，才学到这份能力，回响拿不走。
			// 注意判的是 isGraftCapable 而不是 carriesGraft——咬死一只天生带响、
			// 但自己不会抢的野兽，学不到任何东西。
			if (isGraftCapable(dead)) {
				grantGraftAbility(killer);
			}
			return 0;
		}

		Set<String> deadSet = getReverbs(dead);
		if (deadSet.isEmpty()) {
			return 0;
		}
		UUID kid = killer.getUUID();
		int now = (int) killer.level().getGameTime();
		int taken = 0;
		for (String rid : MOB_REVERBS) {
			if (!deadSet.contains(rid) || hasReverb(killer, rid)) {
				continue;
			}
			// 含嫁接在内最多 5 个：继承到满了就停手，剩下的留在尸体里
			if (atReverbCap(killer)) {
				break;
			}
			REVERBS.computeIfAbsent(kid, k -> new HashSet<>()).add(rid);
			killer.addTag("shz_mob_reverb_" + rid);
			READY_AT.computeIfAbsent(kid, k -> new HashMap<>())
					.put(rid, now + tierOf(rid).cooldown);
			taken++;
		}
		if (taken > 0) {
			updateName(killer);
			// 它现在身上有响了：周围的猎手该立刻闻到
			GraftHostility.wake(killer, 48.0);
		}
		return taken;
	}

	public static void onMobSpawned(Mob mob) {
		rollIfNeeded(mob);
	}

	/**
	 * 给这只生物掷一次「是否天生带残响」，每只生物只掷一次。
	 *
	 * <p>用实体 tag {@link #ROLLED_TAG} 记账，而不是内存集合：内存态在服务器重启、
	 * 区块卸载重载之后都会失真，同一只生物会被反复掷骰。tag 跟着实体走，掷过就是掷过。</p>
	 *
	 * <p>基准 10%，再叠加环境浓度（见 {@link #envBonus}）：附近带响生物越多、
	 * 越靠近巨钟，新长出来的东西越容易带响——回响会「传染」到新生的生物身上。</p>
	 */
	public static void rollIfNeeded(LivingEntity mob) {
		if (mob == null || mob.level().isClientSide) {
			return;
		}
		if (mob.getTags().contains(ROLLED_TAG)) {
			return;
		}
		mob.addTag(ROLLED_TAG);
		// 已经有回响的（吃眼、继承来的）就不要再抽一次
		if (hasReverb(mob)) {
			return;
		}
		float p = BASE_SPAWN_CHANCE + envBonus(mob);
		if (mob.getRandom().nextFloat() < p) {
			String id = MOB_REVERBS.get(mob.getRandom().nextInt(MOB_REVERBS.size()));
			assignInnate(mob, id);
		}
	}

	// ==================== 环境浓度 ====================

	/** 基准天生概率 */
	private static final float BASE_SPAWN_CHANCE = 0.04f;
	/** 环境加成上限（4% + 11% = 15%） */
	private static final float ENV_BONUS_CAP = 0.11f;
	/** 每只附近带响生物贡献的概率 */
	private static final float PER_NEIGHBOR = 0.01f;
	/** 带响生物浓度上限 */
	private static final float NEIGHBOR_CAP = 0.06f;
	/** 巨钟共振加成 */
	private static final float BELL_BONUS = 0.05f;
	/** 环境浓度扫描半径（格） */
	private static final double ENV_RADIUS = 128.0;
	/** 带响生物位置快照的刷新间隔（tick） */
	private static final int POS_REFRESH = 100;
	/** 巨钟位置缓存的刷新间隔（tick） */
	private static final int BELL_REFRESH = 1200;

	private static final TagKey<Structure> BELL_TAG =
			TagKey.create(Registries.STRUCTURE, ResourceLocation.fromNamespaceAndPath("shirizhongyan", "echo_bell"));

	/** 每世界一份「带响生物位置」快照，避免每次生成都全场扫一遍 */
	private static final Map<ServerLevel, List<Vec3>> REVERB_POS = new WeakHashMap<>();
	private static final Map<ServerLevel, Long> POS_STAMP = new WeakHashMap<>();
	/** 每世界一份最近巨钟位置缓存（找不到时存 null 也得存，表示「这一带没有」） */
	private static final Map<ServerLevel, BlockPos> BELL_POS = new WeakHashMap<>();
	private static final Map<ServerLevel, Long> BELL_STAMP = new WeakHashMap<>();

	/**
	 * 环境影响加成。
	 *
	 * <p>两件事：一是邻近带响生物的密度（每只 +3%，封顶 +20%），
	 * 二是巨钟共振（128 格内存在巨钟再 +15%）。上限 35%，加上基准 10% 即 45%。</p>
	 *
	 * <p>两项都做了缓存：位置快照每 5 秒刷一次，巨钟位置每 60 秒找一次。
	 * 找巨钟用 {@code findNearestMapStructure(..., skipExistingChunks = true)}，
	 * 只在已生成的区块里找，不会因为一次生成把半个世界的地形挖出来。</p>
	 */
	private static float envBonus(LivingEntity mob) {
		if (!(mob.level() instanceof ServerLevel level)) {
			return 0f;
		}
		Vec3 at = mob.position();
		double r2 = ENV_RADIUS * ENV_RADIUS;

		int neighbors = 0;
		for (Vec3 p : reverbPositions(level)) {
			if (p.distanceToSqr(at) <= r2) {
				neighbors++;
			}
		}
		float bonus = Math.min(NEIGHBOR_CAP, neighbors * PER_NEIGHBOR);

		BlockPos bell = bellPos(level, mob.blockPosition());
		if (bell != null && Vec3.atCenterOf(bell).distanceToSqr(at) <= r2) {
			bonus += BELL_BONUS;
		}
		return Math.min(ENV_BONUS_CAP, bonus);
	}

	private static List<Vec3> reverbPositions(ServerLevel level) {
		long now = level.getGameTime();
		Long stamp = POS_STAMP.get(level);
		if (stamp != null && now - stamp < POS_REFRESH && now >= stamp) {
			return REVERB_POS.getOrDefault(level, List.of());
		}
		POS_STAMP.put(level, now);
		List<Vec3> list = new ArrayList<>();
		for (Entity e : level.getAllEntities()) {
			if (e instanceof LivingEntity le && !(le instanceof net.minecraft.world.entity.player.Player)
					&& hasReverb(le)) {
				list.add(le.position());
			}
		}
		REVERB_POS.put(level, list);
		return list;
	}

	private static BlockPos bellPos(ServerLevel level, BlockPos near) {
		long now = level.getGameTime();
		Long stamp = BELL_STAMP.get(level);
		if (stamp != null && now - stamp < BELL_REFRESH && now >= stamp) {
			return BELL_POS.get(level);
		}
		BELL_STAMP.put(level, now);
		BlockPos found = null;
		try {
			// 8 区块 = 128 格；skipExistingChunks = true，只翻已经生成的地方
			found = level.findNearestMapStructure(BELL_TAG, near, 8, true);
		} catch (Exception ignored) {
			// 结构没注册、区块状态异常都不该让一次生成崩掉
		}
		BELL_POS.put(level, found);
		return found;
	}
}
