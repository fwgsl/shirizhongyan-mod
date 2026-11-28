package com.shirizhongyan.sanity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 单个玩家的回响状态数据（服务端持有，第一版不持久化存档）。
 */
public class ReverbPlayerData {
	/** 当前理智，0~1000（激发之眼可提升上限），死亡重置回满 */
	public int sanity = 1000;

	/** 理智上限（基础 1000；激发之眼每次 +50，本世最多 10 次，即最多 1500，死亡重置回 1000） */
	public int sanityMax = 1000;

	/** 激发之眼使用次数（每世最多 10 次，死亡重置） */
	public int inspireUses = 0;

	/** 已解锁的回响 ID 集合 */
	public final Set<String> unlocked = new HashSet<>();

	/** 当前生效的持续回响 ID 列表 */
	public final List<String> activeReverbs = new ArrayList<>();

	/** 癫人叠加池：吃专属眼球加入，可被 O 键开启的回响 ID 列表 */
	public final List<String> stackPool = new ArrayList<>();

	/** 癫人期间临时获得的回响 ID（吃眼解锁但仅在癫人回响期间有效，癫人关闭/死亡时移除） */
	public final List<String> tempReverbs = new ArrayList<>();

	/** 嫁接枝桠：嫁接生效期间吃专属眼球嫁接进轮盘的回响 ID（最多 4 个，含嫁接共 5 个；满后吃眼流入癫人叠加池） */
	public final List<String> graftPool = new ArrayList<>();

	/** 疯魔越界获得的回响（突破极限后第 7 个）：死亡后自轮盘消散 */
	public final List<String> madnessReverbs = new ArrayList<>();

	/**
	 * 回响「入栏时刻」：回响 id → 首次获得/开启的服务器 tick。
	 * 互斥对（化形↔双生花）万一在存档里撞上，靠它分辨谁是<b>后到的</b>，
	 * 让后到的那个退去（没有记录的按 0 处理，同刻时用固定兜底）。
	 * 忘忧↔不灭已解除互斥，两者同持时永不死亡。
	 */
	public final Map<String, Long> reverbStamp = new HashMap<>();

	/** 可攫取次数：默认可攫取 2 次；天行健每恢复一边失明 +1；死亡重置为 2 */
	public int sacCharges = 2;

	/** 本世累计攫取次数（死亡重置为 0）；嫁接生效时可攫取上限 = sacCharges + 已嫁接回响数 */
	public int totalSac = 0;
	/** 嫁接池为空后，"最后一眼"（嫁接之眼）已被攫取的次数（每人最多 2 次：第一次半盲、第二次全盲） */
	public int graftSacCount = 0;

	/** 半盲标记（L 攫取阶段 1 后为 true） */
	public boolean halfBlind = false;

	/** 永夜标记（L 攫取阶段 2 后为 true，永久黑暗 10） */
	public boolean eternalNight = false;

	/** 失明状态：0=无 1=左眼黑 2=右眼黑 3=双眼黑（半盲→双盲，一般无法恢复，天行健可逐渐恢复） */
	public int blindSide = 0;

	/** 最近一次受伤的服务端 tick */
	public long lastDamageTick = 0;

	/** 战斗状态：受击进入，连续 3 秒不受伤退出 */
	public boolean inCombat = false;

	/** 爆燃：R 键点燃引信的窗口结束 tick（0 = 无引信；>now 且 armed 时，下一次攻击命中烙印） */
	public long baoRanWindowUntil = 0;
	/** 爆燃：引信是否已上膛。命中第一个实体后立即退膛，窗口一并结束（仅下一次攻击） */
	public boolean baoRanArmed = false;

	/** 生生不息：息种作废时刻（press 后 10 秒内不打出即失效） */
	public long shengWindowUntil = 0;
	/** 生生不息：手里是否握着息种。命中一个实体播撒一层后立即退膛（一次一颗，需重新按下） */
	public boolean shengArmed = false;

	/** 忘忧：本轮开启期间被免去的伤害累计（达到 50 点即死） */
	public float wangYouDebt = 0;
	/** 忘忧：债务已满，等待下一个服务器刻兑现死亡 */
	public boolean wangYouKillPending = false;

	/** 不灭：本轮开启期间累计承受的伤害（含被锁下的一击），满 1000 点「疼死」 */
	public float buMieDamage = 0;
	/** 不灭：疼已满额，等待下一个服务器刻兑现死亡 */
	public boolean buMieKillPending = false;

	// ===== V1.2 第 5 条「贮能」=====
	/** 已蓄能量（吸收到的伤害累计，上限 200） */
	public float zhuNengStored = 0;
	/** 已装填到下一次攻击的释放量（储能的 50%） */
	public float zhuNengLoaded = 0;
	/** 装填窗口截止 tick（0 = 未装填；超时作废） */
	public long zhuNengLoadedUntil = 0;
	/** 等待下一个服务器刻兑现的「未被吸收的半伤致死」 */
	public boolean zhuNengKillPending = false;
	/** 是否吸收过一次 TNT / 爆燃爆炸（只有它为 true，释放攻击才能带出 TNT 效果） */
	public boolean zhuNengBlastCharged = false;
	/** 已装填到下一次攻击的「TNT 效果」资格（装填窗口内有效） */
	public boolean zhuNengBlastLoaded = false;

	// ===== V1.2 第 6 条「跃迁」=====
	/** 刻点：维度 id + 坐标 + 朝向，按记录顺序排列（最多 6 个，内存保存，不写存档） */
	public final List<String> yueQianPoints = new ArrayList<>();
	/** 上次成功传送的 tick，用于 3 秒冷却 */
	public long yueQianLastTeleport = -1000;
	/** 送离模式：准星选中的待传送生物（实体网络 id，-1 = 无） */
	public int yueQianPendingEntity = -1;
	/** 送离挂起截止 tick（30 秒后自动作废） */
	public long yueQianPendingUntil = 0;
	/** 刻点已满 6 个时，暂存等待玩家选择覆盖哪一处的新刻点（空串 = 无） */
	public String yueQianPendingPoint = "";

	// ===== V1.2 第 11 条「化形」/ 第 12 条「双生花」复制 =====
	/** 当前拟态成的生物类型 id（空串 = 未拟态），仅用于展示与清理 */
	public String huaXingType = "";
	/** 拟态到期 tick（0 = 无） */
	public long huaXingUntil = 0;
	/** 双生花复制到期 tick（0 = 无） */
	public long shuangCopyUntil = 0;

	// ===== v2.9.31 真实变形（化形 / 双生花共用，参考 Identity 的「替身实体」思路）=====
	/** 当前变形目标生物类型 id（空串 = 未变形） */
	public String morphType = "";
	/** 变形到期 tick（0 = 无） */
	public long morphUntil = 0;
	/** 变形来源回响 id（"hua_xing" / "shuang_sheng_hua"），用于各层独立撤销 */
	public String morphSource = "";

	// ===== v2.9.37 双生花「完全复制」：效果 / 回响都整套抄下来，换目标时整体归还 =====
	/** 复制来的状态效果（effect 注册名，清理时逐个移除） */
	public final List<String> shuangEffects = new ArrayList<>();
	/** 复制来的回响 id（目标是玩家时，对方生效中的回响） */
	public final List<String> shuangReverbs = new ArrayList<>();
	/** 为复制回响而临时解锁的 id（清理时一并从轮盘移除，避免白送回响） */
	public final List<String> shuangTempUnlocked = new ArrayList<>();
}
