package com.shirizhongyan.reverbs;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 全部 34 个回响的注册表（当前全部为持续型；{@code ins()} 助手仅保留给将来可能新增的瞬时回响）。
 * 数值与描述严格对应"完整总规则"。
 *
 * <p>v2.9.22 理智消耗定档基准（后续 V1.2 新回响照此定档）：</p>
 * <ul>
 *   <li>低档（辅助 / 资源 / 弱控制）：基础 19~30，每秒 3~4；</li>
 *   <li>中档（强增益 / 强控制 / 多目标）：基础 34~45，每秒 4~5；</li>
 *   <li>高档（免死 / 免伤 / 封印 / 体型压制）：基础 49~68，每秒 6~8；</li>
 *   <li>零消耗只给招灾这类「不受玩家开关、带长冷却」的被动回响。</li>
 * </ul>
 * <p>凡「每命中一只 / 每清除一个」按目标数累加的额外消耗，统一走
 * {@code SanityManager.spendExtra}，每秒封顶 15 点，效果不打折。脱战时开着回响
 * 每 2 秒仍回 2 点（净耗 ≈ 每秒消耗 − 1），完全平息则每 2 秒回 8 点。</p>
 */
public final class Reverbs {
	public static final Map<String, Reverb> ALL = new LinkedHashMap<>();

	// ============ 全部回响已持续化（瞬时回响已全部改为持续回响） ============

	// ============ V1.2 改订新增 ============
	public static final Reverb YUAN_WU = sus("yuan_wu", "原物", 24, 3,
			"开启后快捷栏第 1 格固定凝出一组原石，可无限放置；每放置 1 个方块额外消耗 1 点理智（原石不减少）；第 1 格原有的物品会被收进保管栏，回响结束时归还——优先放回背包空格，没位置才丢在脚下；回响结束、被破除、死亡或离开世界时，那组原石与已经放下的方块一同消散");
	public static final Reverb WANG_YOU = sus("wang_you", "忘忧", 52, 6,
			"回响期间完全免疫一切伤害；被免去的伤害逐笔记账，累计达 50 点时忘忧散去、死亡立刻兑现；未满 50 点而平息回响时，一次性承受账上的 50%（无视护甲与抗性，可致死）；可与「不灭」同时开启，两者同持时永远不死——旧债封顶在 50 点，人却不会倒下");
	public static final Reverb ZHI_FU = sus("zhi_fu", "致富", 36, 4,
			"持续期间每秒在周围 3 格内凝出 1 份矿物，稀有度按权重递进（煤炭→下界合金锭）；越稀有的矿物额外扣除越多理智（2~20 点），与每秒基础消耗叠加");
	public static final Reverb NUO_YI = sus("nuo_yi", "挪移", 40, 5,
			"用技能轮盘标记准星所指的一只生物，此后它每刻都被牵引到准星所指处并与你保持固定 6 格；再次使用松开，目标死亡、超距或回响结束自动松开");
	public static final Reverb DUO_HUN = sus("duo_hun", "夺心魄", 46, 6,
			"一个回响、两个技能：「夺魂」用技能轮盘锁定准星所指的一只生物（24 格内），视角立刻住进它体内——WASD 迈它的腿、空格跳、左键撕咬、鼠标转头，完全是你在走路；你的肉身留在原地、无重力、看得见，但像一块石头——周围的东西不会主动来动它，除非你先动手，被惹的那只才会顺着仇恨找上那具不会躲的身体；被夺的身体连原版 AI 都被抹掉，不会自己动一下；期间按 L「攫取」掏的是它的眼睛（必得一只回响之眼，不伤你自己）。「离魂」抽回心魄，镜头与本体一起回到施展夺魂之前站的那一点。那具身体被打死、走进传送门或被带到别的维度、离开本体超过 128 格、超过 90 秒、回响结束或你死亡时也会自动收回并回位");
	public static final Reverb ZHU_NENG = sus("zhu_neng", "贮能", 40, 5,
			"回响期间受到的伤害有 50% 被吸收蓄入「储能」，其余照常承受；单次伤害达到 40 点时吸不住——这一击不蓄能、也不额外处决，原原本本打在你身上（护甲、抗性、不灭等减伤照旧生效）。以自身为中心 5×5×5 内的 TNT / 爆燃爆炸会被整场吸收，不伤实体、不破坏方块并折算储能。用技能轮盘「释放」把储能的一半装进下一次攻击；只有吸收过爆炸，这次攻击才附带不破坏方块的 TNT 效果");
	public static final Reverb YUE_QIAN = sus("yue_qian", "跃迁", 38, 4,
			"用技能轮盘「刻点」记下当前位置（最多 6 个，记完可自定义名字），「传送」打开刻点界面选一处传自己，「送离」选中准星生物后把它传到选中的刻点；刻点满了再记会打开替换界面，由你挑一处覆盖。真正发生位移才扣 15 理智、3 秒冷却，可跨维度，本就在该刻点上不扣理智。回响结束或死亡时刻点消散");
	public static final Reverb ZHI_KONG = sus("zhi_kong", "滞空", 42, 4,
			"回响期间像创造模式一样悬停飞行，空中任意停留；结束、破除或死亡后收回飞行。不把飞行借给他人");
	public static final Reverb HUA_XING = sus("hua_xing", "化形", 36, 5,
			"用技能轮盘「拟态」取准星所指生物的外形与身体：体型、碰撞箱、视线高度随目标变化，持续 60 秒；只拿身体不拿能力，不复制它的血量与攻击。回响结束或死亡立即复原");
	public static final Reverb CHI_YAN = sus("chi_yan", "赤炎", 34, 4,
			"回响期间自身持续燃烧并每秒自伤 1 点；周围 6 格内的生物不断被点燃，脚下空地也会窜起火苗。结束时只停「继续点火」与「自伤」，已燃的火不熄");

	// ============ 原有持续回响（22 个，含招灾；招灾不消耗每秒理智） ============
	public static final Reverb ZHAO_ZAI = sus("zhao_zai", "招灾", 0, 0,
			"开启后自动感应灾厄：周围仇恨生物≥10 或身处黑暗（亮度≤2）≥10 秒时，自动刷出大量怪物（持续 30 秒）；触发后立刻进入 60 秒冷却；不消耗理智");
	public static final Reverb JIA_HUO = sus("jia_huo", "嫁祸", 34, 4,
			"持续期间每秒对周围仇恨你的生物 1/4 概率把仇恨转给附近血量最高的实体（每只 5 点理智）；"
					+ "挨打时另有 50% 概率把这一击整个转给 12 格内的随机生物（每次 4 点理智）。"
					+ "转出去的那一击不扣你的血，也不记进忘忧的债与不灭的疼账");
	public static final Reverb BAO_SHAN = sus("bao_shan", "爆闪", 30, 4,
			"回响期间每 2 秒自动闪一次：半径 12 格内生物失明 3 秒、正在做的事被打断（喝药 / 拉弓 / 举盾）、目标清零并僵直 1 秒；每次闪光额外消耗 6 点理智。它是「打断」，不是持续减速");
	public static final Reverb FENG_ZHANG = sus("feng_zhang", "疯长", 19, 3,
			"回响期间每秒在周围最多 10 只生物脚下（由近到远）长出矮草、蕨、甜浆果丛或藤蔓；站在植株上的生物每秒受 2 点伤害并减速；每长一棵额外消耗 1 点理智；另对脚下 3×3×3 的作物施加骨粉。它是「改造地形」，不是减速光环");
	public static final Reverb LI_XI = sus("li_xi", "离析", 30, 4,
			"持续期间准星对准的生物立即被抹除；每抹除一只额外消耗理智");
	public static final Reverb RU_MENG = sus("ru_meng", "入梦", 49, 5,
			"回响期间每秒把半径 20 格内最近的、还醒着的生物哄睡（最多同时 5 只，每只额外消耗 5 点理智）；睡着期间原版 AI 完全停摆，持续 20 秒或被攻击时醒来，醒来后仇恨直指动手者。它是「先摘掉几个」，不是范围减速");
	public static final Reverb WU_GOU = sus("wu_gou", "无垢", 38, 3,
			"持续期间每秒清除自身 1 个负面效果（4 点理智）；同时替周围 8 格内不把你当作攻击目标的生物各清 1 个负面"
					+ "（每只 2 点理智，每秒最多 3 只）。没有负面可清时不消耗、不广播");
	public static final Reverb HAN_BING = sus("han_bing", "寒冰", 26, 4,
			"回响期间每秒对半径 16 格内生物 1/4 概率施加冻结（原版冻结：冻实后移速大减、周期性受冻结伤害）；冻实的目标受到你自己的近战伤害 +25%；每只额外消耗 2 点理智。它是「真冻上」，不是减速");
	public static final Reverb QIAO_WU = sus("qiao_wu", "巧物", 19, 3,
			"手持工具时效率大幅提升、力量 III 增伤、保护耐久；周围铁傀儡回满血、损坏铁砧自动修复；背包内未满耐久的物品每秒恢复 2 点耐久。"
					+ "技能轮盘里另有「工作台」与「造钟」：前者摊开 3×3 折纸台，后者在材料齐备时消耗一批铜、深色橡木与石砖，"
					+ "于准星所指的空地立起一座完整的残响之钟（手工造的钟不占世界四座的名额）");
	public static final Reverb TIAN_XING_JIAN = sus("tian_xing_jian", "天行健", 34, 4,
			"不消耗饥饿值，每秒回 40% 血量+力量 V+生命恢复 V+速度 III+急迫 III+抗性 III；可逐渐驱散半盲/全盲阴翳（每恢复一边失明，攫取次数 +1）");
	public static final Reverb SHUANG_SHENG_HUA = sus("shuang_sheng_hua", "双生花", 34, 5,
			"开启时与 20 格内生命上限最高的生物缔结共生，同生共死：它死你死、你死它死；轮盘「双生·复制」可改绑准星所指的生物。复制永久有效：最大生命变成对方的生命（当前血量按比例落位），攻击、护甲、移速、抗击退、外形体型、对方的全部技能（飞行 / 攀墙 / 瞬移 / 附火 / 挑飞 / 自爆 / 抗火 / 水下呼吸）与身上所有状态效果整套照搬，但不复制任何回响；换目标时整套归还再套新的。基础扣 8 点理智、每多抄一类 +3。与「化形」互斥：栏里有一方时另一方拿不到，先到者占位、后到的不获得");
	public static final Reverb JU_HUA = sus("ju_hua", "巨化", 49, 7,
			"体型巨大化：攻击范围 +5 格、伤害、移速大幅提升，受到的伤害降低");
	public static final Reverb BU_MIE = sus("bu_mie", "不灭", 68, 8,
			"血扣空也不会死，而且一句提示都不弹；但每一笔伤害都记进「疼」的账本，累计 1000 点便再也扛不住、当场疼死；可与「忘忧」同时开启，两者同持时永远不死；理智归零效果消失");
	public static final Reverb DIAN_REN = sus("dian_ren", "癫人", 56, 7,
			"开启后可吃眼球叠加回响（最多叠到 7 个，第 7 个会当场疯魔而死；身上同时开着嫁接时不会）；自身成为怪物最高仇恨目标；关闭或死亡后，期间获得的临时回响全部从轮盘消散");
	public static final Reverb YING_HUA = sus("ying_hua", "硬化", 26, 4,
			"回响期间获得额外 10 点护甲值（半条护甲）；抗性提升 III，理智越低抗性越高（最高 V）");
	public static final Reverb MAN_LI = sus("man_li", "蛮力", 30, 4,
			"力量 VII 增伤、击退大幅提升");
	public static final Reverb JIA_JIE = sus("jia_jie", "嫁接", 45, 5,
			"开启后吃下其它回响之眼，可将回响嫁接进回响轮盘（最多嫁接 4 个，含嫁接共 5 个）；被嫁接的回响不会自动触发，需按 I 选中后按 O 开启/结束；嫁接总数 ≥3（含嫁接本身）起，每多嫁接一个，癫狂侵蚀便深一分；嫁接的回响将永久烙入轮盘，关闭嫁接也不会消散");
	public static final Reverb JING_LEI = sus("jing_lei", "惊雷", 49, 4,
			"持续期间每秒对周围生物造成雷击（每只 1/4 概率），理智越低伤害越高；每命中一只额外消耗理智");
	public static final Reverb PO_WAN_FA = sus("po_wan_fa", "破万法", 50, 6,
			"攻击命中时强制停止目标的所有回响，并将其回响封印 30~60 秒（封印期间目标无法开启任何回响）；连举起的盾牌也一并劈开——这一击无视格挡，且目标 5 秒内无法再举盾");
	public static final Reverb BAO_RAN = sus("bao_ran", "爆燃", 40, 5,
			"回响期间扔出的弹射物（喷溅/滞留药水除外）落地即 TNT 爆炸；在技能轮盘选「燃印」按 Z 点燃引信，仅下一次攻击命中的生物被烙上「爆燃」，5 秒内未命中则反噬己身；选「引爆」按 Z 引爆所有带烙印的目标；「断指」同为爆燃专属扇区。带烙印的生物死亡、以及你在回响期间死亡，都会立刻炸开（不破坏方块，烙印目标按最大生命决定威力）");
	public static final Reverb SHENG_SHENG = sus("sheng_sheng", "生生不息", 45, 4,
			"死亡花50理智复活并得金苹果效果+生命恢复V；轮盘「息种」花25理智握一颗息种，只有下一次攻击命中生物才给它一层「不息」（每层免死一次），播完即失效需重按；驯服的生物死亡后自动复活");
	public static final Reverb TI_ZUI = sus("ti_zui", "替罪", 30, 4,
			"回响期间每秒将周围16格内所有敌对生物的仇恨强制拉到自己身上（包括其他玩家/生物被怪追时，怪会改来追你）");
	public static final Reverb ZHI_YU = sus("zhi_yu", "治愈", 34, 4,
			"回响期间，你自己、周围 8 格内的玩家，以及不把你当作攻击目标的生物持续获得生命恢复 II；每秒净化一格自身阴翳（双盲→单盲→重见光明），眼睛复原后改为每秒回退一次已用的攫取次数");
	public static final Reverb LING_SHI = sus("ling_shi", "灵视", 26, 3,
			"回响期间视野清明：半径 32 格内的生物全部浮出冷青色的轮廓，隔着方块也能看见——这一层光只糊在你自己的眼里，身边同行的人照旧什么也看不见；"
					+ "同时获得夜视，暗处也看得清；身上带着回响的生物头顶会显出它们的回响，别人身上的回响也会在你眼里浮出一行——"
					+ "这份信息平时对所有人隐藏，只有灵视者读得到（巨钟的残响显示屏不受此限，谁点都读得到）");
	private static Reverb inst(String id, String name, int baseCost, String description) {
		Reverb r = new Reverb(id, name, Reverb.Type.INSTANT, baseCost, 0, 0, description);
		ALL.put(id, r);
		return r;
	}

	/** 带冷却的瞬时回响（冷却秒数） */
	private static Reverb instCd(String id, String name, int baseCost, int cooldownSeconds, String description) {
		Reverb r = new Reverb(id, name, Reverb.Type.INSTANT, baseCost, 0, cooldownSeconds * 20, description);
		ALL.put(id, r);
		return r;
	}

	private static Reverb sus(String id, String name, int baseCost, int perSecondCost, String description) {
		Reverb r = new Reverb(id, name, Reverb.Type.SUSTAINED, baseCost, perSecondCost, description);
		ALL.put(id, r);
		return r;
	}

	public static Reverb get(String id) {
		return ALL.get(id);
	}
}
