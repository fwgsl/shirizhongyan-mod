package com.shirizhongyan.sanity;

import com.shirizhongyan.ShirizhongyanMod;
import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.item.ModItems;
import com.shirizhongyan.network.ReverbActionPayload;
import com.shirizhongyan.network.ReverbStatePayload;
import com.shirizhongyan.reverbs.Reverb;
import com.shirizhongyan.reverbs.Reverbs;
import com.shirizhongyan.reverbs.ReverbEffects;
import com.shirizhongyan.reverbs.NuoYi;
import com.shirizhongyan.reverbs.DuoXinPo;
import com.shirizhongyan.reverbs.WangYou;
import com.shirizhongyan.reverbs.RuMeng;
import com.shirizhongyan.reverbs.HuaXing;
import com.shirizhongyan.reverbs.MorphManager;
import com.shirizhongyan.reverbs.MorphStates;
import com.shirizhongyan.reverbs.ShuangShengHua;
import com.shirizhongyan.reverbs.YuanWu;
import com.shirizhongyan.reverbs.ZhiKong;
import com.shirizhongyan.reverbs.YueQian;
import com.shirizhongyan.reverbs.ZhuNeng;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import com.shirizhongyan.network.OpenPaperScreenPayload;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 回响系统服务端核心：
 *  - 理智数值管理（0~500，恢复/战斗暂停/归零清空）
 *  - 全局 Tick 循环（每秒理智扣除、招灾冷却、侵蚀状态、效果驱动）
 *  - O 键开关 / L 键攫取 / 吃眼球解锁叠加
 *  - 击杀敌对生物概率掉落回响之眼
 *  - 锁血（不灭）、共享伤害（双生花）、禁锢解除（入梦）等事件联动
 */
public final class SanityManager {
	/** 理智归零/疯魔等本 mod 发起的强制死亡标记：置 true 时 ALLOW_DAMAGE/ALLOW_DEATH 放行，避免不灭锁血挡住强制死亡 */
	public static boolean forceKill = false;

	/**
	 * 嫁祸转移伤害时的重入锁。
	 *
	 * <p>伤害被转给的那个生物如果也带嫁祸，它会再转一手；两个带嫁祸的挨着站，
	 * 就能「A 转给 B、B 转给 A」无限递归到爆栈。锁一上，一次伤害最多只转一手。</p>
	 */
	private static boolean JIA_HUO_TRANSFERRING = false;

	public static final int MAX_SANITY = 1000;
	public static final int REGEN_AMOUNT = 8;         // 完全平息时，每 2 秒恢复
	public static final int REGEN_AMOUNT_ACTIVE = 2;  // 仍开着回响时，每 2 秒恢复（低速维持）
	public static final int REGEN_INTERVAL = 40;      // 40 tick = 2 秒
	public static final int COMBAT_FORGIVE = 60;      // 3 秒不受伤脱离战斗
	public static final int DROP_CHANCE_PERCENT = 10; // 击杀敌对/中立生物掉落回响之眼概率（%，最多掉 2 个）

	/** 每秒「每命中一只 / 每清除一个」类额外理智的累计上限，防止怪多时一秒内理智崩塌 */
	public static final int EXTRA_COST_CAP = 15;

	/**
	 * 离析吞掉整座残响之钟的代价：理智上限的 30%（下限 120）。
	 * 一座钟近九百块，按方块硬度算只要 1 点理智——那不是价钱，是笑话。
	 * 现在把它定成一次仪式级的大出血：默认上限 1000 时要 300 点，堆满激发之眼（1500）则要 450 点。
	 */
	public static final float BELL_COST_RATIO = 0.30f;
	/** 整座钟的代价下限（理智上限被压得极低时的兜底） */
	public static final int BELL_MIN_COST = 120;

	/**
	 * 不灭的「疼」的账本上限：本轮开启期间累计承受 1000 点伤害后就再也扛不住，
	 * 当场疼死（哪怕血一直锁在 1 点）。这是不灭唯一的破口——它不是无敌，
	 * 只是「死不了」，而不是「感觉不到」。
	 */
	public static final float BU_MIE_PAIN_LIMIT = 1000.0f;

	private static final Map<UUID, ReverbPlayerData> DATA = new HashMap<>();

	/** 额外理智消耗记账：玩家 -> [秒编号, 本秒已扣]；跨秒自动清零 */
	private static final Map<UUID, long[]> EXTRA_SPEND = new HashMap<>();

	/** 招灾冷却（玩家 -> 下次可触发 tick） */
	private static final Map<UUID, Long> ZHAOZAI_COOLDOWN = new HashMap<>();
	/** 瞬时回响冷却（玩家+回响 -> 下次可触发 tick） */
	private static final Map<UUID, Map<String, Long>> INSTANT_COOLDOWN = new HashMap<>();
	/** 招灾持续刷怪截止 tick */
	private static final Map<UUID, Long> ZHAOZAI_ACTIVE_UNTIL = new HashMap<>();
	/** 双生花绑定（玩家 -> 绑定实体 id） */
	private static final Map<UUID, Integer> BOUND_ENTITY = new HashMap<>();
	/** 共享伤害/增伤防递归标记 */
	private static boolean processingSharedDamage = false;
	/** 惊雷增伤 debuff（玩家 -> 截止 tick） */
	private static final Map<UUID, Long> JINGLEI_DEBUFF_UNTIL = new HashMap<>();
	/** 红字抖动提示剩余 tick（玩家 -> 剩余 tick，>0 时客户端显示抖动红字） */
	private static final Map<UUID, Integer> SHAKE_TICKS = new HashMap<>();
	/** 普通模式承载失败：上次被拒的回响 id（避免重复按同一个反复扣 50 理智） */
	private static final Map<UUID, String> LAST_REJECTED = new HashMap<>();
	/** 玩家身处黑暗（亮度<5）的起始 tick（玩家 -> 起始 tick；用于招灾黑暗 10 秒自动触发） */
	private static final Map<UUID, Long> DARK_SINCE = new HashMap<>();
	/** 破万法回响封印：被破万法击中的玩家 -> 封印解除 tick（期间无法开启任何回响） */
	private static final Map<UUID, Long> REVERB_LOCK_UNTIL = new HashMap<>();
	/** 玩家死亡代际：finalMadness 延迟击杀用，死亡+1，防止误杀重生后的玩家 */
	private static final Map<UUID, Integer> DEATH_GEN = new HashMap<>();

	private SanityManager() {
	}

	// ==================== 注册 ====================

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SanityManager::onServerTick);
		// 关服前把「原物」临时放置的方块抹掉、「挪移」标记清空，不留在存档里
		// 巨钟名额：启动时读档（老存档会先数一遍已存在的钟）
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTED
				.register(com.shirizhongyan.structure.BellLimit::init);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING
				.register(server -> {
					YuanWu.vanishAll(server);
					NuoYi.vanishAll();
					DuoXinPo.vanishAll();
					// 生物爆燃的引信表里存着 ServerLevel 引用，关服要清掉
					MobBaoRan.clearAll();
				});

		// 成就：进世界即点亮根节点与「欢迎来到新世界……」
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> Adv.onJoin(handler.player));
		// 变形：把当前所有变形中的玩家状态补发给刚进服的人（否则他看不到别人的变形）
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> MorphManager.syncTo(handler.player));
		// 成就：断线清理内存标记（理智负数/离析/注入记录/不息归属），避免重连时误发「理智尚存」
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Adv.onDisconnect(handler.player));

		// 击杀掉落：敌对/中立生物被玩家击杀 → 概率掉落通用「回响之眼」（最多 2 个）
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof LivingEntity le && !(entity instanceof ServerPlayer)) {
				// 有爆燃标签的生物死亡：引爆（标签名必须与 baoRanMark / baoRanDetonate 里的 srz_baoran 一致）
				if (le.getTags().contains("srz_baoran")) {
					// 威力随目标最大生命上涨：2.5 起步，每 20 点生命 +1，封顶 7.0（约 1.75 倍 TNT）
					float power = Math.min(7.0f, 2.5f + le.getMaxHealth() * 0.05f);
					le.level().explode(le, le.getX(), le.getY(), le.getZ(), power,
							Level.ExplosionInteraction.NONE);
				}
				// 带爆燃的生物死亡：在尸体上炸一次，并把它烙下的引信一并点着
				// （玩家侧对应「回响期间死亡也会炸开」；必须放在 onMobDeath 之前，
				//  那里会把 ACTIVE_UNTIL 清空）
				if (MobReverbManager.hasReverb(le, "bao_ran")) {
					MobBaoRan.explodeSelf(le);
				}
				// 有回响的生物死亡：50% 概率掉落其回响之眼
				MobReverbManager.onMobDeath(le, source.getEntity());
				// 击杀归因：只看最后一下打出去的那个生物。烧死/摔死/毒死一律归空——
				// 先被打了一下、后来被火烧死的，不该算到最初那个攻击者头上。
				LivingEntity slayer = MobReverbManager.killerOf(le, source.getEntity());
				// 玩家不继承：玩家的回响只能靠右键回响之眼获得，杀怪拿不到
				if (slayer != null && !(slayer instanceof ServerPlayer)) {
					// 被其他生物杀死：凶手若有嫁接能力，继承死者的全部回响（含嫁接最多 5 个）；
					// 没有能力但咬死了带嫁接的，只「开窍」（获得能力）
					int inherited = MobReverbManager.inheritReverbs(le, slayer);
					if (inherited > 0) {
						// 成就「继承」：死者 32 格内的玩家（目击者）+ 凶手主人
						Adv.onInherit(le, slayer);
					}
				}
				if (slayer instanceof ServerPlayer killer) {
					ServerLevel level = killer.serverLevel();
					for (int i = 0; i < 2; i++) {
						if (killer.getRandom().nextInt(100) < DROP_CHANCE_PERCENT) {
							ItemStack stack = new ItemStack(ModItems.REVERB_EYE);
							ItemEntity drop = new ItemEntity(level, le.getX(), le.getY() + 0.5, le.getZ(), stack);
							level.addFreshEntity(drop);
							killer.displayClientMessage(Component.literal("§e「回响之眼」自" + le.getName().getString() + "的残躯上滚落……"), false);
						}
					}
				}
			}
		});

		// 生物回响：自然生成时 10% 概率随机获得一个回响
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof net.minecraft.world.entity.Mob mob) {
				// 入梦兜底：带着沉睡标记被重载回来的，先把 AI 还给它
				RuMeng.wakeOnLoad(mob);
				MobReverbManager.onMobSpawned(mob);
			}
		});

		// 生物回响：被攻击时触发回响；嫁祸转移伤害、不灭锁血、离析抹物抹命在此处理
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			// 破万法：连举起的盾牌一并劈开。
			// 这个事件注入在 hurt() 的「格挡判定」之前——在这里把盾拆掉，
			// 紧接着的 isDamageSourceBlocked 就会返回 false，这一击便全额落在身上。
			// 不用 Player#disableShield 之外的写法，是因为它已经把「冷却 5 秒 + 停止使用 + 破盾动画」做全了。
			if (source.getEntity() instanceof ServerPlayer attacker && attacker != entity
					&& entity instanceof ServerPlayer victim
					&& victim.isBlocking()
					&& getData(attacker).activeReverbs.contains("po_wan_fa")) {
				victim.disableShield();
				send(victim, "§c破万法撞碎了你的盾牌——这一击全额落下，5 秒内无法再举盾。");
				send(attacker, "§b破万法劈开了 " + victim.getName().getString() + " 的盾牌。");
			}
			if (entity instanceof LivingEntity le && !(entity instanceof ServerPlayer)) {
				// 入梦：睡着的一打就醒，醒来的仇恨挂到动手的人身上
				LivingEntity waker = null;
				if (source.getEntity() instanceof LivingEntity by && by != le) {
					waker = by;
				}
				RuMeng.wake(le, waker);
				// 忘忧（生物版）：免伤但记账，累计满 50 点当场破功暴毙
				if (MobReverbManager.absorbWangYou(le, amount, source.getEntity())) {
					return false;
				}
				// 贮能（生物版）：一半伤害蓄进体内，一半照常扣
				if (MobReverbManager.absorbZhuNeng(le, amount)) {
					return false;
				}
				// 不灭：回响窗口内不死（锁血到 1）
				if (MobReverbManager.isReverbActive(le, "bu_mie") && le.getHealth() - amount <= 1.0f) {
					le.setHealth(1.0f);
					return false;
				}
				// 嫁祸：50% 概率将伤害转移给附近随机生物
				if (MobReverbManager.isReverbActive(le, "jia_huo") && le.getRandom().nextFloat() < 0.5f) {
					var nearby = le.level().getEntitiesOfClass(LivingEntity.class,
							le.getBoundingBox().inflate(12), e -> e != le && e.isAlive());
					if (!nearby.isEmpty()) {
						LivingEntity target = nearby.get(le.getRandom().nextInt(nearby.size()));
						target.hurt(source, amount);
						return false;
					}
				}
				// 触发回响（挨打时：所有不在冷却里的回响一起发动）
				MobReverbManager.onMobAttacked(le, source.getEntity());
			}
			// 生物攻击时的特殊效果：离析抹物/秒杀、爆燃标签
			if (source.getEntity() instanceof LivingEntity attacker && !(attacker instanceof ServerPlayer)
					&& entity instanceof LivingEntity target) {
				// 主动出手同样会启动回响（全量齐发，与挨打同一套）
				MobReverbManager.onMobAttack(attacker);
				// 贮能（生物版）：蓄满后这一击连本带利打出去。
				// 必须先把无敌帧清零，否则同一 tick 内的追加伤害会被原版判为重复命中
				float burst = MobReverbManager.releaseZhuNeng(attacker);
				if (burst > 0.0f && target.isAlive()) {
					target.invulnerableTime = 0;
					target.hurt(attacker.damageSources().mobAttack(attacker), burst);
				}
				// 离析（生物版）：2% 直接抹杀目标，10% 抹去对方一件装备或手持物。
				// 只对生物生效——玩家的命和装备不吃这套。
				if (target instanceof Mob victim && MobReverbManager.isReverbActive(attacker, "li_xi")) {
					// 先抹物再抹命：秒杀成功的话，尸体上也不会留着那件已经被抹掉的东西
					if (attacker.getRandom().nextFloat() < 0.10f) {
						MobReverbManager.eraseOneItem(victim, attacker.getRandom());
					}
					if (victim.isAlive() && attacker.getRandom().nextFloat() < 0.02f) {
						// genericKill 不带攻击者实体：击杀归因为空，
						// 所以死者身上的回响不会被任何人继承，凶手也不会因此开窍——
						// 抹掉就是抹掉，不是「杀死」。
						victim.hurt(victim.damageSources().genericKill(), Float.MAX_VALUE);
					}
				}
				// 爆燃：给目标叠爆燃标签（生物没有轮盘，引信由回响结束 / 持有者死亡来点，
				// 见 MobBaoRan）
				if (MobReverbManager.isReverbActive(attacker, "bao_ran")) {
					MobBaoRan.brand(target, attacker);
				}
			}
			return true;
		});

		// 巧物折纸：巧物回响期间，手持 16 张纸右键 → 弹出选择界面
		UseItemCallback.EVENT.register((player, world, hand) -> {
			net.minecraft.world.item.ItemStack stack = player.getItemInHand(hand);
			if (stack.is(Items.PAPER) && stack.getCount() >= 16 && player instanceof ServerPlayer sp
					&& getData(sp).activeReverbs.contains("qiao_wu")) {
				ServerPlayNetworking.send(sp, new OpenPaperScreenPayload());
			}
			return InteractionResultHolder.pass(stack);
		});

		// 受击 → 进入战斗；不灭锁血（伤害层面拦截，防超高单次伤害）
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer p) {
				ReverbPlayerData data = getData(p);
				data.lastDamageTick = p.server.getTickCount();
				data.inCombat = true;
				// 嫁祸（玩家版）：与生物版同一条规则——50% 把这一击整个转给附近的随机生物。
				// 放在忘忧 / 贮能 / 不灭之前：嫁出去的那一击压根没落到你身上，
				// 也就不该记进忘忧的债、更不该算进不灭的疼账。
				if (!forceKill && !JIA_HUO_TRANSFERRING
						&& data.activeReverbs.contains("jia_huo")
						&& p.getRandom().nextFloat() < 0.5f) {
					List<LivingEntity> nearby = p.level().getEntitiesOfClass(LivingEntity.class,
							p.getBoundingBox().inflate(12),
							e -> e != p && e.isAlive());
					if (!nearby.isEmpty()) {
						JIA_HUO_TRANSFERRING = true;
						try {
							LivingEntity scapegoat = nearby.get(p.getRandom().nextInt(nearby.size()));
							// 替受的那一下必须真落下：否则抽到一只刚挨过打的，伤害会凭空蒸发
							scapegoat.invulnerableTime = 0;
							scapegoat.hurt(source, amount);
							spendExtra(p, 4);
						} finally {
							JIA_HUO_TRANSFERRING = false;
						}
						return false;
					}
				}
				// 忘忧：完全免伤，但被免去的伤害要记账（累计 50 点在下一刻兑现死亡）
				if (!forceKill && data.activeReverbs.contains("wang_you") && WangYou.absorb(p, data, amount)) {
					return false;
				}
				// 贮能：一半伤害被蓄入能量槽，另一半照常承受；单次 ≥40 点不吸收，伤害照常结算
				if (!forceKill && data.activeReverbs.contains("zhu_neng")
						&& ZhuNeng.absorb(p, data, amount)) {
					return false;
				}
				// 不灭：血照扣、人照活，只是死不掉——而且一句提示都不弹。
				// 每一笔伤害都记进「疼」的账本，疼满 1000 点便再也扛不住（下一刻兑现）。
				if (!forceKill && data.activeReverbs.contains("bu_mie")) {
					addBuMiePain(p, data, amount);
					if (amount >= entity.getHealth()) {
						entity.setHealth(1.0f);
						return false;
					}
				}
			}
			return true;
		});

		// 不灭锁血（死亡层面兜底）：寰宇支配之剑等武器直接 kill()/秒杀会绕过伤害事件，
		// 此处在死亡判定前拦截；本 mod 自己的强制死亡（理智归零/疯魔）通过 forceKill 放行
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer p) {
				ReverbPlayerData data = getData(p);
				// 不灭 / 忘忧：不论伤害怎么来的（hurt、直接 setHealth(0)、外部 kill()），
				// 一律把死亡按回去、血锁 1 点，而且一句提示都不弹。
				// 两者同持时连本 mod 自己的强制死亡（理智归零、千点疼死、忘忧旧债）也一起拦下。
				if (hasDeathWard(data) && (!forceKill || isUndyingPair(data))) {
					org.slf4j.LoggerFactory.getLogger("shirizhongyan")
							.info("ALLOW_DEATH 拦截 {} 的死亡 (source={})，{}", p.getName().getString(), source,
									isUndyingPair(data) ? "忘忧+不灭同持" : "锁死回响");
					p.setHealth(1.0f);
					return false;
				}
				// 生生不息：玩家死亡且理智 >= 50，扣 50 理智复活
				if (!forceKill && data.activeReverbs.contains("sheng_sheng") && data.sanity >= 50) {
					data.sanity -= 50;
					p.setHealth(p.getMaxHealth());
					applyGoldenAppleEffects(p);
					// 清除死亡标志，避免客户端死亡红屏/鬼畜抽搐
					((com.shirizhongyan.mixin.LivingEntityAccessor) p).shirizhongyan$setDead(false);
					p.displayClientMessage(Component.literal("§a生生不息：花费 50 理智自死亡中归来（剩余理智 "
							+ data.sanity + "）"), false);
					Adv.onShengRevive(p);
					return false;
				}
			}
			// 不息层数：生物被上了「不息」层数时，每层免死一次
			if (entity instanceof net.minecraft.world.entity.LivingEntity le && !forceKill) {
				int stack = BUXI_STACK.getOrDefault(le.getId(), 0);
				if (stack > 0) {
					BUXI_STACK.put(le.getId(), stack - 1);
					le.setHealth(le.getMaxHealth());
					applyGoldenAppleEffects(le);
					((com.shirizhongyan.mixin.LivingEntityAccessor) le).shirizhongyan$setDead(false);
					updateBuxiName(le);
					// 成就：带「不息」层数的生物死亡又站起（抽搐）→ 施加者点亮「抽搐之谜」
					Adv.onBuxiRevive(le.level().getServer(), le.getId());
					// ALLOW_DEATH 是对 isDeadOrDying() 的 Redirect：必须返回 false 才会真正取消本次死亡，
					// 返回 true 会继续调用 die()，生物照样被移除（旧代码的 bug）
					return false;
				}
				// 生生不息：玩家驯服的宠物在主人有 sheng_sheng 回响时死亡自动复活
				if (le instanceof net.minecraft.world.entity.TamableAnimal tameable
						&& tameable.getOwner() instanceof ServerPlayer owner) {
					ReverbPlayerData odata = getData(owner);
					if (odata.activeReverbs.contains("sheng_sheng")) {
						le.setHealth(le.getMaxHealth());
						applyGoldenAppleEffects(le);
						// 与不息路径保持一致：清死亡标志，避免客户端出现尸体姿势/鬼畜动画
						((com.shirizhongyan.mixin.LivingEntityAccessor) le).shirizhongyan$setDead(false);
						// 成就「抽搐之谜」：两条复活路径都算（文案是「生生不息复活的生物」）
						Adv.onPetRevive(owner);
						owner.displayClientMessage(Component.literal("§a生生不息：你的伙伴 "
								+ le.getName().getString() + " 自死亡中归来！"), false);
						return false;
					}
				}
			}
			return true;
		});

		// 不灭终极兜底：AFTER_DEATH 在 die() 执行中被触发（比 mixin 更早绑定）。
		// 若玩家因任何原因已进入死亡状态但仍未被移除，立即复活并锁血
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				ReverbPlayerData data = getData(p);
				org.slf4j.LoggerFactory.getLogger("shirizhongyan")
						.info("AFTER_DEATH 触发：{} 死亡 (source={}, 不灭={})",
								p.getName().getString(), source,
								data.activeReverbs.contains("bu_mie"));
				if (hasDeathWard(data) && (!forceKill || isUndyingPair(data)) && !p.isRemoved()) {
					p.setHealth(1.0f);
					((com.shirizhongyan.mixin.LivingEntityAccessor) p).shirizhongyan$setDead(false);
				}
			}
		});

		// 伤害结算后：惊雷增伤 / 入梦禁锢受击解除
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (entity instanceof ServerPlayer p) {
				ReverbPlayerData data = getData(p);
				// 惊雷：使用后自身受伤+20%
				if (hasJingLeiDebuff(p) && !processingSharedDamage && damageTaken > 0) {
					processingSharedDamage = true;
					try {
						p.hurt(p.damageSources().magic(), damageTaken * 0.2f);
					} finally {
						processingSharedDamage = false;
					}
				}
			}
			// 入梦：禁锢生物受击解除 + 仇恨暴涨
			if (entity instanceof Mob mob && mob.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)
					&& mob.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getAmplifier() >= 9
					&& mob.hasEffect(MobEffects.BLINDNESS)
					&& source.getEntity() instanceof ServerPlayer attacker) {
				mob.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
				mob.removeEffect(MobEffects.BLINDNESS);
				mob.setTarget(attacker);
			}
			// 爆燃：R 键点燃引信后，仅「下一次攻击命中的实体」会被烙印，命中即退膛
			if (source.getEntity() instanceof ServerPlayer baoAttacker && entity != baoAttacker) {
				ReverbPlayerData bad = getData(baoAttacker);
				long now = baoAttacker.server.getTickCount();
				// 贮能：装填后的下一次攻击命中即释放额外伤害（不给目标附加任何状态效果）
				ZhuNeng.onAttack(baoAttacker, entity);
				if (bad.baoRanArmed && bad.baoRanWindowUntil > now) {
					bad.baoRanArmed = false;
					bad.baoRanWindowUntil = 0;
					applyBaoRanBrand(entity);
					baoAttacker.displayClientMessage(Component.literal("§6「爆燃」烙印已烙入 "
							+ entity.getName().getString() + "，按引爆键引爆！"), false);
				}
				// 生生不息：息种一次只用一层——命中即播撒并退膛，要下一层需重新按技能
				if (bad.shengArmed && bad.shengWindowUntil > now
						&& entity instanceof net.minecraft.world.entity.LivingEntity le) {
					bad.shengArmed = false;
					bad.shengWindowUntil = 0;
					int stack = BUXI_STACK.getOrDefault(le.getId(), 0) + 1;
					BUXI_STACK.put(le.getId(), stack);
					Adv.bindBuxi(le.getId(), baoAttacker);
					updateBuxiName(le);
					baoAttacker.displayClientMessage(Component.literal("§a「不息×" + stack + "」已播撒给 "
							+ le.getName().getString() + "§a（息种已用尽，要再来一层需重新按下）"), false);
				}
			}
		});

		// 死亡重置：理智回满、清空生效/叠加、重置半盲/永夜/攫取计数；双生花绑定生物陪葬
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				ReverbPlayerData data = getData(p);
				// 双生花同生共死：玩家死亡时，绑定生物一同凋零
				Integer boundId = BOUND_ENTITY.get(p.getUUID());
				if (boundId != null) {
					Entity bound = p.serverLevel().getEntity(boundId);
					if (bound instanceof LivingEntity le && le.isAlive()) {
						le.hurt(le.damageSources().magic(), Float.MAX_VALUE);
						p.displayClientMessage(Component.literal("§c双生花随你一同凋零，契约以血终结……"), false);
					}
				}
				// 爆燃：回响期间死亡也会炸开（不破坏方块）
				if (data.activeReverbs.contains("bao_ran")) {
					p.serverLevel().explode(p, p.getX(), p.getY(), p.getZ(), 5.0f,
							Level.ExplosionInteraction.NONE);
					p.displayClientMessage(Component.literal("§c爆燃在你尸身上炸开，余烬四散。"), false);
				}
				DEATH_GEN.merge(p.getUUID(), 1, Integer::sum);
			data.sanity = MAX_SANITY;
				data.sanityMax = MAX_SANITY;
				data.inspireUses = 0;
				data.activeReverbs.clear();
				// 原物：死亡掉落前把临时方块与库存一并收走
				YuanWu.onDisable(p);
				// 滞空 / 化形 / 双生花：收回飞行、摘掉体型与复制来的属性
				ZhiKong.onDisable(p);
				HuaXing.clear(p, data);
				ShuangShengHua.clear(p, data);
			// 忘忧：账本随死亡作废；不灭：疼账一并归零；致富：清掉本轮掉落计数
			data.wangYouDebt = 0;
			data.wangYouKillPending = false;
			data.buMieDamage = 0;
			data.buMieKillPending = false;
			ZhuNeng.clear(data);
			YueQian.clear(data);
			ReverbEffects.onLogout(p.getUUID());
			data.stackPool.clear();
				// 癫人临时回响随死亡消散（从轮盘移除）；永久解锁与嫁接枝桠保留
				for (String id : new ArrayList<>(data.tempReverbs)) {
					data.unlocked.remove(id);
				}
				data.tempReverbs.clear();
				// 疯魔越界获得的回响（突破极限后第 7 个）随死亡消散
				for (String id : new ArrayList<>(data.madnessReverbs)) {
					data.unlocked.remove(id);
					data.graftPool.remove(id);
					data.stackPool.remove(id);
					data.tempReverbs.remove(id);
					data.activeReverbs.remove(id);
				}
				data.madnessReverbs.clear();
				data.totalSac = 0;
				// 死亡保留已拥有的（已解锁的）回响；只平息生效中的回响效果
				p.displayClientMessage(Component.literal("§7死亡使回响沉寂，但母神的烙印依旧铭刻于你——已获得的回响得以留存。"), false);
				data.halfBlind = false;
				data.eternalNight = false;
				data.blindSide = 0;
				data.graftSacCount = 0;
				// 死亡保留已嫁接的回响（永久印记），攫取次数随之保留：2 + 已嫁接数
				data.sacCharges = 2 + data.graftPool.size();
				data.inCombat = false;
				BOUND_ENTITY.remove(p.getUUID());
				LAST_REJECTED.remove(p.getUUID());
				// 死亡后全部回响冷却清零
				INSTANT_COOLDOWN.remove(p.getUUID());
				ZHAOZAI_ACTIVE_UNTIL.remove(p.getUUID());
				zhaoZaiCooldown().remove(p.getUUID());
				DARK_SINCE.remove(p.getUUID());
				REVERB_LOCK_UNTIL.remove(p.getUUID());
				p.removeEffect(MobEffects.INVISIBILITY);
				p.displayClientMessage(Component.literal("§e自死亡中醒来，你重获清明：理智回满，生效回响沉寂，一切冷却归于零。"), false);
				syncState(p, data);
			}
		});

		// 重生兜底：复活后强制清除半盲/全盲/永夜并恢复默认攫取次数，再同步一次状态
		// （彻底杜绝"死亡后黑幕残留"——部分情况下复活后客户端未收到清盲包，这里做二次兜底）
		// 玩家登出：强制结束所有生效回响（移除药水效果/标记/窗口），但保留轮盘已解锁回响、嫁接池、理智、盲侧等永久进度
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ServerPlayer sp = handler.getPlayer();
			java.util.UUID uid = sp.getUUID();
			ReverbPlayerData d = DATA.get(uid);
			if (d != null) {
				// 强制结束每个生效回响，移除力量/抗性/急迫等状态效果
				for (String id : new java.util.ArrayList<>(d.activeReverbs)) {
					try {
						ReverbEffects.onDisable(sp, d, id);
					} catch (Throwable ignored) {}
				}
				d.activeReverbs.clear();
				// 癫人临时回响退出时消散
				for (String id : new java.util.ArrayList<>(d.tempReverbs)) {
					d.unlocked.remove(id);
				}
				d.tempReverbs.clear();
				// 清窗口字段（下次进游戏不会带着半截窗口）
				d.shengWindowUntil = 0;
				d.shengArmed = false;
				d.baoRanWindowUntil = 0;
				d.baoRanArmed = false;
				d.wangYouDebt = 0;
				d.wangYouKillPending = false;
				ZhuNeng.clear(d);
				YueQian.clear(d);
			}
			// 变形：登出即复原（服务端状态表也要清，否则重连时碰撞箱还按生物算）
			MorphStates.clear(uid);
			// 离线玩家留下的临时方块也一并清掉
			YuanWu.vanishPlaced(sp);
			// 不清 DATA：unlocked（轮盘已解锁）、graftPool（嫁接池）、sanity、blindSide 等永久进度保留到下次进游戏
			ZHAOZAI_COOLDOWN.remove(uid);
			INSTANT_COOLDOWN.remove(uid);
			ZHAOZAI_ACTIVE_UNTIL.remove(uid);
			BOUND_ENTITY.remove(uid);
			JINGLEI_DEBUFF_UNTIL.remove(uid);
			SHAKE_TICKS.remove(uid);
			LAST_REJECTED.remove(uid);
			DARK_SINCE.remove(uid);
			REVERB_LOCK_UNTIL.remove(uid);
			DEATH_GEN.remove(uid);
			EXTRA_SPEND.remove(uid);
			NuoYi.onLogout(uid);
			ReverbEffects.onLogout(uid);
		});

		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			ReverbPlayerData d = getData(newPlayer);
			d.halfBlind = false;
			d.eternalNight = false;
			d.blindSide = 0;
			d.graftSacCount = 0;
			d.sacCharges = 2 + d.graftPool.size();
			syncState(newPlayer, d);
		});

		// 攻击事件：巧物/蛮力/破万法/隐匿 破隐联动
		AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
			if (world.isClientSide) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer p && entity instanceof LivingEntity le) {
				ReverbPlayerData data = getData(p);
				// 蛮力：击退联动（增伤由力量 VII 效果提供，攻击后不再附加虚弱）
				if (data.activeReverbs.contains("man_li")) {
					double dx = le.getX() - p.getX();
					double dz = le.getZ() - p.getZ();
					le.knockback(1.8, dx, dz);
				}
				// 破万法：攻击命中时强制停止目标的所有回响，并将其回响封印 30~60 秒（无法开启任何回响）
				if (data.activeReverbs.contains("po_wan_fa") && le instanceof ServerPlayer target) {
					ReverbPlayerData td = getData(target);
					long now = p.server.getTickCount();
					boolean had = !td.activeReverbs.isEmpty();
					if (had) {
						stripAllReverbs(target, td);
						syncState(target, td);
						send(target, "§c破万法击碎了你的回响！所有回响已戛然而止。");
						send(p, "§b破万法奏效——" + target.getGameProfile().getName() + " 的回响已被尽数破除！");
					}
					long lockSec = 30 + target.getRandom().nextInt(31);
					REVERB_LOCK_UNTIL.put(target.getUUID(), now + lockSec * 20);
					send(target, "§c你的回响被「破万法」封印，§e" + lockSec + "§c 秒内无法开启任何回响！");
					if (!had) {
						send(p, "§7对方并无回响在身，但封印已悄然落下。");
					}
				}
			}
			return InteractionResult.PASS;
		});
	}

	/**
	 * 离析崩解：准星面前的方块被直接崩解（无掉落物），按方块硬度消耗理智
	 * （每 2 点硬度扣 1 理智，至少 1 点）。基岩等硬度为负的方块无法崩解；
	 * 理智不足时不崩解、不扣理智。
	 *
	 * <p>唯一的例外是残响之钟：钟是一座建筑，崩它一格等于崩它全身，所以按
	 * {@link #BELL_COST_RATIO}（理智上限的 30%，下限 {@link #BELL_MIN_COST}）整座计价，
	 * 而且付不起就一格都不动——不然用一块木头的价钱换掉一座八百多块的建筑，
	 * 这技能就成了全 mod 最划算的买卖。</p>
	 *
	 * @return 是否成功崩解
	 */
	public static boolean liXiBreakBlock(ServerPlayer player, ReverbPlayerData data) {
		// 离析崩解：必须离析回响生效中才可施展
		if (!data.activeReverbs.contains("li_xi")) {
			send(player, "\u00a77唯有离析在身，方能崩解万物。");
			return false;
		}
		net.minecraft.world.phys.HitResult hit = player.pick(6.0, 1.0f, false);
		if (hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
			send(player, "§7离析凝视着虚空，无可崩解之物。");
			return false;
		}
		net.minecraft.core.BlockPos pos = ((net.minecraft.world.phys.BlockHitResult) hit).getBlockPos();
		ServerLevel level = player.serverLevel();
		net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
		if (state.isAir() || !state.getFluidState().isEmpty()) {
			send(player, "§7离析凝视着虚空，无可崩解之物。");
			return false;
		}
		float hardness = state.getDestroySpeed(level, pos);
		if (hardness < 0) {
			send(player, "§c这块顽石坚不可摧，离析也无法将其崩解。");
			return false;
		}
		int cost;
		// 残响之钟是一整座建筑：崩掉它身上任何一格，牵动的都是一千块一起塌。
		// 这种事的价钱不能按「一块木头」算——所以先问清楚这是不是钟，再按整座钟计价。
		net.minecraft.world.level.levelgen.structure.BoundingBox bellBox =
				com.shirizhongyan.structure.EchoBellRegion.boundsOf(level, pos);
		boolean isBell = bellBox != null;
		if (isBell) {
			// 理智上限的 30%（下限 120）：上限堆得越高，吞钟越贵，永远是一次大出血
			cost = Math.max(BELL_MIN_COST, Math.round(data.sanityMax * BELL_COST_RATIO));
		} else {
			cost = Math.max(1, (int) Math.ceil(hardness / 2.0));
		}
		if (data.sanity < cost) {
			if (isBell) {
				send(player, "§c吞下一整座残响之钟要 " + cost + " 点理智，而你手上只有 " + data.sanity + "。"
						+ "§7离析在钟前停住了——它饿，但还不够饿。");
			} else {
				send(player, "§c理智不足，无法崩解眼前的方块（需 " + cost + " 理智）。");
			}
			return false;
		}
		data.sanity -= cost;
		if (isBell) {
			int bell = com.shirizhongyan.structure.EchoBellRegion.erase(level, bellBox);
			if (bell > 0) {
				send(player, "§4离析顺着这一格爬了进去——整座残响之钟随之崩解（" + bell + " 块），理智 -" + cost + "。");
				Adv.onLiXiBlock(player);
				return true;
			}
			// 认出了钟、却清不出东西（多半已被人手工拆成残骸）：按单格重新计价，退掉差价
			data.sanity += cost - 1;
			cost = 1;
		}
		level.destroyBlock(pos, false);
		level.playSound(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
				net.minecraft.sounds.SoundEvents.STONE_BREAK,
				net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.0f);
		send(player, "§4离析崩解了面前的方块（无掉落物），理智 -" + cost + "。");
		Adv.onLiXiBlock(player);
		return true;
	}

	// ==================== 爆燃 ====================

	/** 生生不息：被上「不息」层数的实体（实体网络ID → 剩余层数） */
	private static final java.util.Map<Integer, Integer> BUXI_STACK = new java.util.HashMap<>();

	/** 给实体上"附魔金苹果"全套效果 + 生命恢复 V */
	private static void applyGoldenAppleEffects(net.minecraft.world.entity.LivingEntity le) {
		le.addEffect(new net.minecraft.world.effect.MobEffectInstance(
				net.minecraft.world.effect.MobEffects.REGENERATION, 200, 4)); // 生命恢复 V ×10秒
		le.addEffect(new net.minecraft.world.effect.MobEffectInstance(
				net.minecraft.world.effect.MobEffects.DAMAGE_RESISTANCE, 4800, 0)); // 抗性提升 I ×4分钟
		le.addEffect(new net.minecraft.world.effect.MobEffectInstance(
				net.minecraft.world.effect.MobEffects.ABSORPTION, 4800, 3)); // 伤害吸收 IV ×4分钟
		le.addEffect(new net.minecraft.world.effect.MobEffectInstance(
				net.minecraft.world.effect.MobEffects.SATURATION, 600, 0)); // 饱和 ×30秒
	}

	/** 根据 BUXI_STACK 更新实体头顶显示（合并爆燃标签） */
	private static void updateBuxiName(net.minecraft.world.entity.LivingEntity le) {
		refreshCombinedName(le);
	}

	/** 给实体烙上「爆燃」烙印：打 tag + 头顶红字（原版名称标签渲染，自动距离渐隐） */
	public static void applyBaoRanBrand(net.minecraft.world.entity.Entity entity) {
		if (!entity.getTags().contains("srz_baoran")) {
			entity.addTag("srz_baoran");
		}
		if (entity instanceof net.minecraft.world.entity.LivingEntity le) {
			refreshCombinedName(le);
		}
	}

	/** 移除「爆燃」烙印：去 tag + 重算头顶字 */
	public static void removeBaoRanBrand(net.minecraft.world.entity.Entity entity) {
		entity.removeTag("srz_baoran");
		if (entity instanceof net.minecraft.world.entity.LivingEntity le) {
			refreshCombinedName(le);
		}
	}

	/**
	 * 重算头顶名字：交给 {@link MobName} 统一拼装。
	 *
	 * <p>这里原本自己拼「爆燃 + 不息」，和回响标签抢同一个 {@code customName}，
	 * 结果两拨代码互相覆盖（症状：名字闪烁、显示屏把「爆燃」当成生物名）。
	 * 现在回响、爆燃、不息三段由 {@code MobName.refresh} 一次拼好，谁要刷新都走它。</p>
	 */
	private static void refreshCombinedName(net.minecraft.world.entity.LivingEntity le) {
		MobName.refresh(le);
	}

	/** 这只生物身上还压着几层「不息」（0 = 没有） */
	public static int buxiStack(net.minecraft.world.entity.LivingEntity le) {
		return BUXI_STACK.getOrDefault(le.getId(), 0);
	}

	/** 技能轮盘「燃印」(action=6)：点燃爆燃引信，仅下一次攻击命中的实体被烙印；5 秒内未命中则反噬己身 */
	public static void baoRanMark(ServerPlayer player) {
		ReverbPlayerData data = getData(player);
		if (!data.activeReverbs.contains("bao_ran")) {
			send(player, "\u00a77唯有爆燃在身，方能点燃引信。");
			return;
		}
		long now = player.server.getTickCount();
		if (data.baoRanArmed && data.baoRanWindowUntil > now) {
			send(player, "\u00a77引信已经在燃烧了。");
			return;
		}
		data.baoRanArmed = true;
		data.baoRanWindowUntil = now + 100;
		player.displayClientMessage(Component.literal("§6引信已点燃：仅下一次攻击命中的生物会被烙上「爆燃」；5 秒内未命中，火焰将反噬己身……"), false);
	}

	/** 技能轮盘「引爆」(action=7)：引爆半径 32 格内所有带「爆燃」烙印的目标（TNT 爆炸） */
	public static void baoRanDetonate(ServerPlayer player) {
		ReverbPlayerData data = getData(player);
		if (!data.activeReverbs.contains("bao_ran")) {
			send(player, "\u00a77唯有爆燃在身，方能引爆炸药。");
			return;
		}
		ServerLevel level = player.serverLevel();
		List<LivingEntity> targets = level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(player.position(), 32, 32, 32),
				e -> e.isAlive() && e.getTags().contains("srz_baoran"));
		int hit = 0;
		int mobs = 0;
		for (LivingEntity e : targets) {
			double ex = e.getX(), ey = e.getY(), ez = e.getZ();
			int stack = BUXI_STACK.getOrDefault(e.getId(), 0);
			level.explode(e, ex, ey, ez, 4.0f,
					net.minecraft.world.level.Level.ExplosionInteraction.TNT);
			if (stack > 0) {
				// 有不息层数：扣一层不息，不秒杀，仅引燃
				BUXI_STACK.put(e.getId(), stack - 1);
				e.igniteForSeconds(10);
				player.displayClientMessage(net.minecraft.network.chat.Component.literal(
						"§a不息×" + stack + " 挡下了爆燃致命冲击，剩 " + (stack - 1) + " 层"), false);
			} else {
				// 无不息：秒杀（含玩家）
				e.hurt(e.damageSources().explosion(e, player), Float.MAX_VALUE);
				e.igniteForSeconds(10);
			}
			removeBaoRanBrand(e);
			hit++;
			// 成就只统计「生物」，玩家自身被烙印后自爆不计入（文案是「3 个以上生物」）
			if (!(e instanceof ServerPlayer)) {
				mobs++;
			}
		}
		Adv.onDetonate(player, mobs);
		if (hit == 0) {
			send(player, "§c四周没有被烙上「爆燃」的目标。");
		}
	}

	/** 技能轮盘「息种」(action=9)：生生不息——花 25 理智把一颗生息之种握在手里，
	 *  只有**下一次**攻击命中生物时播撒一层「不息」；播完即失效，再来一层需重新按下。 */
	public static void shengMark(ServerPlayer player) {
		ReverbPlayerData data = getData(player);
		if (!data.activeReverbs.contains("sheng_sheng")) {
			send(player, "§7唯有生生不息在身，方能点燃生息。");
			return;
		}
		long now = player.server.getTickCount();
		if (data.shengArmed && data.shengWindowUntil > now) {
			send(player, "§7息种还握在手里——先打出这一击。");
			return;
		}
		if (data.sanity < 25) {
			send(player, "§c理智不足 25，无法播撒生息。");
			return;
		}
		data.sanity -= 25;
		data.shengArmed = true;
		data.shengWindowUntil = now + 200; // 10 秒内不打出就作废
		player.displayClientMessage(Component.literal(
				"§a息种已在手中：下一次攻击命中生物，播撒一层「不息」（每层免死一次）。"), false);
	}

	/** 爆燃专属技能「断指」：扣除两颗心（4 点伤害），获得一根「手指」投掷物。
	 *  v2.9.23 起不再是通用 C 键，而是技能轮盘中爆燃扇区的一项，需爆燃生效。 */
	public static void giveFinger(ServerPlayer player) {
		if (!getData(player).activeReverbs.contains("bao_ran")) {
			send(player, "§7唯有爆燃在身，方能断指。");
			return;
		}
		if (player.getHealth() <= 4.0f) {
			send(player, "§c生命值不足两颗心，无法断指。");
			return;
		}
		player.hurt(player.damageSources().magic(), 4.0f);
		net.minecraft.world.item.ItemStack finger = new net.minecraft.world.item.ItemStack(ModItems.FINGER);
		if (!player.getInventory().add(finger)) {
			player.drop(finger, false);
		}
		player.displayClientMessage(Component.literal("§c你咬断了一根手指，掷向敌方……"), false);
	}

	// ==================== Tick 循环 ====================

	private static void onServerTick(MinecraftServer server) {
		long now = server.getTickCount();

		// 灵视：把附近别人（玩家 / 生物）身上的回响推给开着灵视的人。
		// 服务端每 10 tick 推一次；没开灵视的人收不到任何数据。
		ReverbNameSync.tick(server);

		// 巨钟名额：计数变了就落盘（每 5 秒检查一次）
		com.shirizhongyan.structure.BellLimit.tick(server);

		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ReverbPlayerData data = getData(player);

			// 成就：理智跌破负数后回到 100、解锁/嫁接数量等状态类判定
			Adv.tick(player, data, now);

			// 变形：到点复原；变形为敌对生物期间强制敌对生物忘掉玩家
			MorphManager.tick(player, data, now);

			// 互斥兜底：万一存档里两者并存，只留「先到的」那个，后到的当场平息
			if (now % 10 == 0) {
				ShuangShengHua.guardExclusive(player, data);
			}
			// 双生花·蜘蛛形态：贴墙即上爬（每刻，不能走每秒循环）
			ShuangShengHua.tickFast(player, data);

			// 生生不息：息种 10 秒内没打出去就作废，要重新按下才能再给一层
			if (data.shengArmed && data.shengWindowUntil <= now) {
				data.shengArmed = false;
			}
			// 忘忧：欠满 50 点，本刻兑现死亡（不在 hurt() 回调里重入 kill）
			if (WangYou.tick(player, data)) {
				continue;
			}
			// 贮能：兑现剩余半伤致死、清理过期装填
			if (ZhuNeng.tick(player, data)) {
				continue;
			}

			// 挪移：牵引必须每刻驱动才跟得上看视角，不能塞进每秒循环
			if (data.activeReverbs.contains("nuo_yi")) {
				NuoYi.tick(player, data);
			}

			// 夺魂：接管期间身体的动作全靠每刻的输入驱动，一秒一次会走出幻灯片
			if (data.activeReverbs.contains("duo_hun")) {
				DuoXinPo.tick(player, data);
			}

			// 战斗状态：连续 3 秒不受伤 → 脱离战斗
			if (data.lastDamageTick + COMBAT_FORGIVE < now) {
				data.inCombat = false;
			}

			// 理智恢复：脱战后每 2 秒恢复。完全平息 +8，仍开着回响 +2（低速维持）。
			// 低速档让低耗回响可以长时间维持而不必然走向崩塌，平息休整依然是回理智最快的办法。
			if (!data.inCombat && now % REGEN_INTERVAL == 0) {
				int regen = data.activeReverbs.isEmpty() ? REGEN_AMOUNT : REGEN_AMOUNT_ACTIVE;
				data.sanity = Math.min(data.sanityMax, data.sanity + regen);
			}

			// 纸皇冠：装备在头部时持续获得村庄英雄 II
			if (now % 20 == 0 && player.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.PAPER_CROWN)) {
				MobEffectInstance cur = player.getEffect(MobEffects.HERO_OF_THE_VILLAGE);
				if (cur == null || cur.getAmplifier() < 1) {
					player.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 160, 1, false, false));
				}
			}

			// 原物：每刻维持快捷栏第 1 格的一组原物之石（被换走 / 被拖到别处都立刻摆回来）
			if (data.activeReverbs.contains("yuan_wu")) {
				YuanWu.enforce(player);
			} else if (now % 100 == 0) {
				// 没开原物时兜底：清掉上一次残留的原物之石
				YuanWu.cleanup(player);
			}

			// 千点之疼：疼账满了就在本刻兑现。这是不灭唯一的破口，
			// 而且必须走 forceKill——否则下一刻就会被下面的锁血兜底重新按回去。
			// 忘忧与不灭同持时不兑现：死亡彻底无从下手。
			if (data.buMieKillPending && player.isAlive() && !player.isRemoved()) {
				data.buMieKillPending = false;
				if (!isUndyingPair(data)) {
					player.displayClientMessage(Component.literal("§4千点剧痛堆成一渊，不灭也压不住了——你被活活疼死。"), false);
					forceKill = true;
					try {
						player.kill();
					} finally {
						forceKill = false;
					}
					continue;
				}
			}

			// 不灭 / 忘忧死亡兜底（与 SanityDeathMixin 互为备份）：
			// 寰宇支配之剑等走 setHealth(0) + 直接 die() 的击杀即使绕过了伤害事件，
			// 只要玩家尚未被移除/重生，就解除死亡状态并锁血 1 点。两者同持时连 forceKill 也拦。
			if (hasDeathWard(data) && (!forceKill || isUndyingPair(data)) && !player.isRemoved()) {
				if (player.isDeadOrDying()) {
					player.setHealth(1.0f);
					((com.shirizhongyan.mixin.LivingEntityAccessor) player).shirizhongyan$setDead(false);
				} else if (player.getHealth() < 1.0f) {
					player.setHealth(1.0f);
				}
			}

			// 每秒理智消耗（持续回响叠加；理智可以降到负数）
			if (now % 20 == 0 && !data.activeReverbs.isEmpty()) {
				int cost = 0;
				for (String id : data.activeReverbs) {
					Reverb r = Reverbs.get(id);
					if (r != null) {
						cost += r.perSecondCost;
					}
				}
				data.sanity -= cost;
			}

			// 替罪：每秒把周围16格内所有敌对生物的仇恨强制拉到自己身上
			if (now % 20 == 0 && data.activeReverbs.contains("ti_zui")) {
				var mobs = player.serverLevel().getEntitiesOfClass(
						net.minecraft.world.entity.monster.Monster.class,
						net.minecraft.world.phys.AABB.ofSize(player.position(), 32, 16, 32));
				for (var m : mobs) {
					m.setTarget(player);
				}
			}

			// 理智 ≤ -50：疯狂吞噬意识——强制死亡；所有生效回响效果被剥夺，但已拥有的回响（轮盘中）保留。
			// 例外：忘忧与不灭同持时死亡无从兑现，于是这一段整段跳过——回响不剥、人也不死，
			// 理智会一直往下沉，直到玩家自己平息其中一个，那一刻疯狂才会真正追上来。
			if (data.sanity <= -50 && player.isAlive() && !isUndyingPair(data)) {
				for (String id : new ArrayList<>(data.activeReverbs)) {
					data.activeReverbs.remove(id);
					ReverbEffects.onDisable(player, data, id);
				}
				data.stackPool.clear();
				// 癫人临时回响在强制死亡时一并从轮盘消散
				for (String id : new ArrayList<>(data.tempReverbs)) {
					data.unlocked.remove(id);
				}
				data.tempReverbs.clear();
				LAST_REJECTED.remove(player.getUUID());
				INSTANT_COOLDOWN.remove(player.getUUID());
				ZHAOZAI_ACTIVE_UNTIL.remove(player.getUUID());
				zhaoZaiCooldown().remove(player.getUUID());
				BOUND_ENTITY.remove(player.getUUID());
				data.blindSide = 0;
				Adv.onCollapse(player);
				forceKill = true;
				try {
					player.kill();
				} finally {
					forceKill = false;
				}
				player.displayClientMessage(Component.literal("§4理智彻底崩塌，疯狂撕碎你的意识，你坠入永夜……"), false);
			}

			// 永夜：纯屏幕黑幕特效由客户端 SanityHud 绘制（不再施加黑暗状态效果）

			// 招灾持续刷怪（触发后 30 秒内每 5 秒一波）
			Long activeUntil = ZHAOZAI_ACTIVE_UNTIL.get(player.getUUID());
			if (activeUntil != null) {
				if (now >= activeUntil) {
					// 刷怪期结束：全服提醒（钟声）；60 秒冷却已在触发瞬间开始计算
					ZHAOZAI_ACTIVE_UNTIL.remove(player.getUUID());
					announceReverbEnd(player, Reverbs.get("zhao_zai"));
				} else if (now % 100 == 0) {
					spawnWave(player, 5);
				}
				// 招灾回响生效期间：周围所有敌对 / 攻击性中立生物优先攻击玩家
				if (now % 40 == 0) {
					List<Mob> mobs = player.serverLevel().getEntitiesOfClass(Mob.class,
							AABB.ofSize(player.position(), 48, 32, 48),
							m -> m.isAlive() && m.getTarget() != player
									&& (m instanceof Monster
											|| m.getType() == EntityType.ENDERMAN
											|| m.getType() == EntityType.ZOMBIFIED_PIGLIN
											|| m.getType() == EntityType.PIGLIN
											|| m.getType() == EntityType.PIGLIN_BRUTE
											|| m.getType() == EntityType.ENDERMITE
											|| m.getType() == EntityType.IRON_GOLEM));
					for (Mob m : mobs) {
						m.setTarget(player);
					}
				}
			}

			// 疯狂·绝境（理智 ≤ 100，含 0~100 与负值）：每秒 1/20 概率把手持物品丢出
			if (now % 20 == 0 && data.sanity <= 100 && player.getRandom().nextFloat() < 0.05f) {
				ItemStack held = player.getMainHandItem();
				if (!held.isEmpty()) {
					player.getInventory().setItem(player.getInventory().selected, ItemStack.EMPTY);
					player.drop(held, false, false);
					send(player, "§c你的手不受控制，手中的东西滑落……");
				}
			}

			// 招灾被动自动触发（招灾开启期间每时每刻检测，每秒一次）：
			// 条件 A：周围 32 格内仇恨生物 ≥ 10；条件 B：身处亮度 ≤ 2 的黑暗 ≥ 10 秒
			if (now % 20 == 0 && data.unlocked.contains("zhao_zai")) {
				ServerLevel slevel = player.serverLevel();
				boolean triggered = false;
				List<Mob> haters = slevel.getEntitiesOfClass(Mob.class,
						AABB.ofSize(player.position(), 32, 16, 32),
						m -> m.isAlive() && m.getTarget() == player);
				if (haters.size() >= 10) {
					triggered = ReverbEffects.zhaoZaiAuto(player, slevel);
					if (triggered) {
						announceReverb(player, Reverbs.get("zhao_zai"));
					}
					DARK_SINCE.remove(player.getUUID());
				} else {
					BlockPos pos = player.blockPosition();
					int light = slevel.getLightEngine().getRawBrightness(pos, 0);
					// 黑暗阈值：亮度 ≤ 2
					if (light <= 2) {
						Long since = DARK_SINCE.computeIfAbsent(player.getUUID(), u -> now);
						if (now - since >= 200) {
							triggered = ReverbEffects.zhaoZaiAuto(player, slevel);
							if (triggered) {
								announceReverb(player, Reverbs.get("zhao_zai"));
							}
							DARK_SINCE.remove(player.getUUID());
						}
					} else {
						DARK_SINCE.remove(player.getUUID());
					}
				}
			}

			// 招灾刷出怪物的自动清理：生成 40 秒后自动消散，避免玩家挂机时怪物无限堆积
			if (now % 40 == 0) {
				ServerLevel slevel2 = player.serverLevel();
				for (Mob zm : slevel2.getEntitiesOfClass(Mob.class,
						new net.minecraft.world.phys.AABB(player.getX() - 128, player.getY() - 128, player.getZ() - 128,
							player.getX() + 128, player.getY() + 128, player.getZ() + 128),
						m -> m.isAlive() && m.getTags().contains("srz_zhaozai"))) {
					Long st = ReverbEffects.zhaoZaiSpawnTick(zm.getId());
					if (st != null && now - st > 800) {
						zm.discard();
						ReverbEffects.zhaoZaiSpawnRemove(zm.getId());
					}
				}
			}

			// 巧物专属：世界损坏铁砧替换（每 2 秒）+ 背包铁砧替换与耐久恢复（每 20 tick）
			// 放在服务器 tick 循环里，用服务器 now 判断，确保稳定触发（qiaoWu 每秒调用一次无法精确按 5/20 整除）
			// 频率不能太高：fixAnvilsAround 一次要扫 65×33×65 ≈ 14 万格，曾经每 5 tick（0.25 秒）跑一次，
			// 多人同时开巧物就是每秒上百万次 getBlockState。铁砧又不会自己长回来，2 秒一扫完全够用。
			if (data.activeReverbs.contains("qiao_wu")) {
				if (now % 40 == 0) {
					ReverbEffects.fixAnvilsAround(player);
				}
				if (now % 20 == 0) {
					ReverbEffects.repairBackpack(player);
				}
			}

			// 爆燃①：R 键引信烧尽仍未命中（armed 未退膛）→ 烙印反噬己身
			if (data.baoRanArmed && data.baoRanWindowUntil > 0 && now >= data.baoRanWindowUntil) {
				data.baoRanWindowUntil = 0;
				data.baoRanArmed = false;
				if (player.isAlive()) {
					applyBaoRanBrand(player);
					player.displayClientMessage(Component.literal("§c引信烧尽，「爆燃」烙印反噬己身——按引爆键引爆！"), false);
				}
			}

			// 爆燃②：弹射物落地/击中实体爆炸已由 ProjectileMixin.onHit 接管（雪球/末影珍珠/箭等落地即炸）

			// 持续回响效果驱动（每秒）
			if (now % 20 == 0) {
				for (String id : new ArrayList<>(data.activeReverbs)) {
					ReverbEffects.tick(player, data, id);
				}
			}

			// 灵视面板：每 0.5 秒刷一次。
			// 不能挂在上面那个「每秒一次」的循环里——那会把刷新率压到两秒一格，看起来像没更新。
			if (now % 10 == 0 && data.activeReverbs.contains("ling_shi")) {
				ReverbEffects.lingShiHud(player);
			}

			// 同步客户端状态（每 20 tick = 1 秒，近似实时；列表变更点在操作处即时同步）
			if (now % 20 == 0) {
				syncState(player, data);
			}
		}
		// 全局：红字抖动提示递减
		if (now % 2 == 0) {
			SHAKE_TICKS.entrySet().removeIf(e -> {
				int v = e.getValue() - 2;
				if (v <= 0) {
					return true;
				}
				e.setValue(v);
				return false;
			});
		}

		// 生物爆燃：清掉已经失效的引信（目标死了 / 标签被摘了 / 实体卸载了）
		if (now % 20 == 0) {
			MobBaoRan.tick();
		}

		// 生物回响：每 20 tick 更新附近有回响生物的头顶显示
		if (now % 20 == 0) {
			for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
				ServerLevel sl = sp.serverLevel();
				for (Mob m : sl.getEntitiesOfClass(Mob.class,
						new net.minecraft.world.phys.AABB(sp.getX() - 64, sp.getY() - 64, sp.getZ() - 64,
								sp.getX() + 64, sp.getY() + 64, sp.getZ() + 64),
						mob -> MobReverbManager.hasReverb(mob) || MobReverbManager.isGraftCapable(mob))) {
					MobReverbManager.tickDisplay(m);
					// 光环型回响（赤炎/治愈/无垢）要每秒续一次，否则只有第一秒有效
					MobReverbManager.tickActiveEffects(m);
				}
			}
		}

		// 嫁接索敌：每 5 秒给附近生物补装「狩猎 / 被狩猎」的目标选择。
		// 只装 goal，不直接写 target——写进去的目标会被原版 goal 的 stop() 清掉。
		if (now % 100 == 0) {
			for (ServerPlayer sp : server.getPlayerList().getPlayers()) {
				ServerLevel sl = sp.serverLevel();
				GraftHostility.sweep(sl, new net.minecraft.world.phys.AABB(
						sp.getX() - 64, sp.getY() - 64, sp.getZ() - 64,
						sp.getX() + 64, sp.getY() + 64, sp.getZ() + 64));
			}
		}
	}

	// ==================== O 键开关 ====================

	public static void toggleReverb(ServerPlayer player, String reverbId) {
		Reverb reverb = Reverbs.get(reverbId);
		if (reverb == null) {
			send(player, "§c请先按下 I 键，在轮盘中选定要施展的回响。");
			return;
		}
		ReverbPlayerData data = getData(player);

		// 破万法封印：被封印期间无法开启任何回响（关闭不受限制）
		Long lockUntil = REVERB_LOCK_UNTIL.get(player.getUUID());
		if (lockUntil != null && lockUntil > player.server.getTickCount()) {
			int sec = (int) ((lockUntil - player.server.getTickCount() + 19) / 20);
			send(player, "§c「破万法」的封印尚未消散，还需 " + sec + " 秒方能重新开启回响。");
			return;
		}

		// 未解锁的回响无法触发（如灵魂被粉碎清除后）：提示母神尚未庇佑
		if (!data.unlocked.contains(reverbId)) {
			send(player, "§c你尚未得到母神的庇佑，无可施展之物。");
			return;
		}

		// 颠人开启期间：O 键判定开关「颠人」本身（叠加回响随颠人一并关闭，
		// 避免选中招灾等特殊回响时无法关闭）
		if (data.activeReverbs.contains("dian_ren") && !reverbId.equals("dian_ren") && !reverbId.equals("jia_jie")) {
			reverbId = "dian_ren";
			reverb = Reverbs.get("dian_ren");
		}

		// 招灾不可由玩家手动开启/关闭：灾厄自行应召，无需 O 键
		if (reverbId.equals("zhao_zai")) {
			send(player, "§7招灾无需开启——灾厄自会应召而来。");
			return;
		}

		if (reverb.type == Reverb.Type.INSTANT) {
			// 瞬时回响：一次性触发，只扣基础理智；带冷却（招灾走自身 30 秒机制）
			long now = player.server.getTickCount();
			if (reverb.cooldownTicks > 0) {
				Map<String, Long> cd = INSTANT_COOLDOWN.get(player.getUUID());
				Long until = cd != null ? cd.get(reverbId) : null;
				if (until != null && now < until) {
					send(player, "§c母神的恩泽尚未平复，「" + reverb.name + "」仍在沉睡（还需 " + ((until - now + 19) / 20) + " 秒方能再次降临）。");
					return;
				}
			}
			if (data.sanity < reverb.baseCost) {
				send(player, "§c理智不足，无法唤起「" + reverb.name + "」（需 " + reverb.baseCost + " 理智）。");
				return;
			}
			boolean ok = ReverbEffects.trigger(player, data, reverbId);
			// 实施成功才扣理智、广播与进入冷却；失败不消耗理智、不冷却
			if (ok) {
				data.sanity -= reverb.baseCost;
				announceReverb(player, reverb);
				if (reverb.cooldownTicks > 0) {
					INSTANT_COOLDOWN.computeIfAbsent(player.getUUID(), u -> new HashMap<>())
							.put(reverbId, now + reverb.cooldownTicks);
				}
			} else {
				send(player, "§7「" + reverb.name + "」未能成型——不消耗理智，也不坠入冷却。");
			}
			return;
		}

		// ===== 持续回响：切换开/关 =====
		if (data.activeReverbs.contains(reverbId)) {
			// 已在生效列表：关闭（不受理智限制，随时可关）
			disableReverb(player, data, reverbId);
			LAST_REJECTED.remove(player.getUUID());
			return;
		}
		// 开启
		// 互斥回响：只剩化形↔双生花（共用一副躯壳）。
		// 先到者占住回响栏，后到的这个不生效——不论它是靠吃眼、嫁接、癫人叠加池来的。
		// 忘忧↔不灭已解禁，两者可同时开启（同持时永不死亡）。
		String blockedOpen = exclusiveRivalInPanel(data, reverbId);
		if (blockedOpen != null) {
			Reverb br = Reverbs.get(blockedOpen);
			String bn = br != null ? br.name : blockedOpen;
			String why = "两者共用同一副躯壳，无法并存";
			triggerShake(player);
			if (rivalIsActive(data, blockedOpen)) {
				send(player, "§c「" + reverb.name + "」与「" + bn + "」" + why + "——请先平息「" + bn + "」。");
			} else {
				send(player, "§c回响栏里已经躺着「" + bn + "」——" + why + "，母神不允「" + reverb.name + "」入内。");
			}
			return;
		}
		if (data.sanity <= 100) {
			// 招灾是 0 理智消耗的被动回响：不受理智过低限制，随时可开启（也随时可关）
			if (!reverbId.equals("zhao_zai")) {
				// 理智过低（含负数）：按 O 优先用于关闭正在生效的回响，保证随时能关掉
				if (!data.activeReverbs.isEmpty()) {
					String first = data.activeReverbs.iterator().next();
					disableReverb(player, data, first);
					return;
				}
				send(player, "§c理智已近枯竭（≤100），无法再唤醒新的回响。" + activeHint(player, data));
				return;
			}
		}
		if (reverb.baseCost > 0 && data.sanity < reverb.baseCost) {
			send(player, "§c理智不足，无法开启「" + reverb.name + "」（需 " + reverb.baseCost + " 理智）。" + activeHint(player, data));
			return;
		}
		// 双生花：周围没有可缔结共生的生物时无法开启（不耗理智、不广播）
		if (reverbId.equals("shuang_sheng_hua")) {
			boolean hasTarget = !player.serverLevel().getEntitiesOfClass(LivingEntity.class,
					AABB.ofSize(player.position(), 40, 20, 40),
					e -> e.isAlive() && e != player).isEmpty();
			if (!hasTarget) {
				send(player, "§c方圆之内没有可缔结共生的生灵，双生花沉默不语。");
				return;
			}
		}

		if (reverbId.equals("dian_ren")) {
			data.sanity -= reverb.baseCost;
			data.activeReverbs.add(reverbId);
			LAST_REJECTED.remove(player.getUUID());
			ReverbEffects.onEnable(player, data, reverbId);
			send(player, "§4癫人开启！你的气息陷入癫狂，世间回响皆可吞纳——吃下眼球即可叠加。");
			announceReverb(player, reverb);
			return;
		}
		if (data.activeReverbs.contains("dian_ren") && !reverbId.equals("jia_jie")) {
			// 癫人已开：只能开启叠加池内的回响（嫁接可独立开关，两者可并存）
			if (!data.stackPool.contains(reverbId)) {
				send(player, "§c癫人之下，须先吃下对应的回响之眼将其纳入叠加池，方可唤醒它。");
				return;
			}
			if (data.activeReverbs.size() >= 5) {
				triggerShake(player);
				send(player, "§c你已承载至极限（5 个回响同鸣，含癫人），再多一分便要崩裂。");
				return;
			}
			data.sanity -= reverb.baseCost;
			data.activeReverbs.add(reverbId);
			LAST_REJECTED.remove(player.getUUID());
			ReverbEffects.onEnable(player, data, reverbId);
			send(player, "§e「" + reverb.name + "」轰鸣而起（叠加生效）。");
			announceReverb(player, reverb);
			return;
		}
		// 普通模式：拥有嫁接（轮盘中有嫁接回响）可同时开启多个，上限 5 个；未拥有嫁接只能同时开 1 个
		boolean hasGraft = data.unlocked.contains("jia_jie");
		if (hasGraft && data.activeReverbs.size() >= 5) {
			triggerShake(player);
			send(player, "§c你已承载至极限（5 个回响同鸣），再多一分便要崩裂。");
			return;
		}
		if (!hasGraft && !data.activeReverbs.isEmpty()) {
			// 重复按同一个未生效回响：不再扣理智，只提示
			String last = LAST_REJECTED.get(player.getUUID());
			if (last != null && last.equals(reverbId)) {
				triggerShake(player);
				send(player, "§c你无法承载更多回响。§e请打开轮盘，选中生效中的回响（" + activeNames(data) + "）后按开关键平息其一。");
				return;
			}
			LAST_REJECTED.put(player.getUUID(), reverbId);
			data.sanity -= 50;
			triggerShake(player);
			send(player, "§c你无法承载更多回响（理智濒临 -50，当前 " + data.sanity + "）。§e生效中：" + activeNames(data) + "，请打开轮盘选中后按开关键平息。");
			return;
		}
		data.sanity -= reverb.baseCost;
		data.activeReverbs.add(reverbId);
		LAST_REJECTED.remove(player.getUUID());
		ReverbEffects.onEnable(player, data, reverbId);
		send(player, "§e" + reverb.name + "已开启。");
		announceReverb(player, reverb);
	}

	/**
	 * 破万法：一次性剥掉目标身上全部回响。
	 * 每个回响都走 {@code onDisable(..., dispelled = true)}，与主动平息走同一套收尾
	 * （原物收回、飞行收回、化形/双生花复原、挪移松开、贮能清空、跃迁刻点消散……），
	 * 区别只有忘忧要一次偿还账上全部伤害。
	 * 「癫人」还要额外清叠加池与临时回响，否则会留下开不了的残响。
	 */
	private static void stripAllReverbs(ServerPlayer target, ReverbPlayerData td) {
		boolean hadDianRen = td.activeReverbs.contains("dian_ren");
		for (String rid : new ArrayList<>(td.activeReverbs)) {
			// 先摘掉再结算：忘忧结算时不再被自己免掉，双生花也不会把已清的回响再套回去
			if (!td.activeReverbs.remove(rid)) {
				// 已被双生花的连带收尾清掉，不再重复关一次
				continue;
			}
			ReverbEffects.onDisable(target, td, rid, true);
			Reverb r = Reverbs.get(rid);
			send(target, "§7「" + (r != null ? r.name : rid) + "」被强行平息。");
		}
		if (hadDianRen) {
			td.stackPool.clear();
			for (String id : new ArrayList<>(td.tempReverbs)) {
				td.unlocked.remove(id);
			}
			td.tempReverbs.clear();
			send(target, "§7癫人落幕，叠加池与临时回响尽数消散。");
		}
		td.activeReverbs.clear();
	}

	private static void disableReverb(ServerPlayer player, ReverbPlayerData data, String reverbId) {
		Reverb reverb = Reverbs.get(reverbId);
		String name = reverb != null ? reverb.name : reverbId;
		data.activeReverbs.remove(reverbId);
		ReverbEffects.onDisable(player, data, reverbId);
		Adv.onReverbDisable(player);
		LAST_REJECTED.remove(player.getUUID());
		send(player, "§7「" + name + "」已平息。");
		// 回响结束：全服提示 + 钟声（瞬时回响只响一次，持续回响结束同样响钟声）
		announceReverbEnd(player, reverb);
		if (reverbId.equals("dian_ren")) {
			// 癫人关闭：清空叠加池，叠加的回响全部关闭；临时获得的回响（癫人期间吃眼解锁的）全部消散
			data.stackPool.clear();
			for (String id : new ArrayList<>(data.tempReverbs)) {
				data.unlocked.remove(id);
				send(player, "§7癫人落幕，临时回响「" + (Reverbs.get(id) != null ? Reverbs.get(id).name : id) + "」随之消散。");
			}
			data.tempReverbs.clear();
			// 注意：graftPool 不清空——嫁接上去的眼睛即使在癫人结束后仍保持"嫁接"属性，
			// 后续按 L 攫取这些眼睛时走嫁接反噬分支（不扣血、不盲、从轮盘消失）
			for (String id : new ArrayList<>(data.activeReverbs)) {
				data.activeReverbs.remove(id);
				ReverbEffects.onDisable(player, data, id);
				Reverb r = Reverbs.get(id);
				send(player, "§7叠加回响「" + (r != null ? r.name : id) + "」已平息。");
			}
		}
		if (reverbId.equals("jia_jie")) {
			// 嫁接关闭：被嫁接的回响永久保留在轮盘（嫁接即烙下印记，不会消散），仅停止自动轰鸣
			Reverb rr = Reverbs.get(reverbId);
			if (rr != null) {
				send(player, "§7「" + rr.name + "」已平息，但嫁接的枝桠已烙入轮盘，永不消散。");
			}
		}
	}

	/** 供 ReverbEffects 使用：强制关闭单个回响（如天行健饥饿耗尽） */
	public static void forceDisable(ServerPlayer player, String reverbId, String msg) {
		ReverbPlayerData data = getData(player);
		data.activeReverbs.remove(reverbId);
		ReverbEffects.onDisable(player, data, reverbId);
		send(player, msg);
		Reverb reverb = Reverbs.get(reverbId);
		announceReverbEnd(player, reverb);
	}

	/** 强制关闭玩家全部生效回响（破万法命中玩家时抹除其回响） */
	public static void forceDisableAll(ServerPlayer player, String msg) {
		ReverbPlayerData data = getData(player);
		for (String id : new ArrayList<>(data.activeReverbs)) {
			data.activeReverbs.remove(id);
			ReverbEffects.onDisable(player, data, id);
		}
		data.stackPool.clear();
		LAST_REJECTED.remove(player.getUUID());
		send(player, msg);
	}

	/** 回响界面删除按钮：消耗 1 个不死图腾，删除轮盘内全部回响（解锁/临时/叠加/生效一并移除） */
	public static void deleteReverb(ServerPlayer player, String reverbId) {
		ReverbPlayerData data = getData(player);
		if (data.unlocked.isEmpty()) {
			send(player, "§c你的回响轮盘空空如也，无可抹除。");
			return;
		}
		// 消耗 1 个不死图腾（创造模式不消耗）
		if (!player.getAbilities().instabuild) {
			ItemStack totem = null;
			for (ItemStack stack : player.getInventory().items) {
				if (stack.is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING)) {
					totem = stack;
					break;
				}
			}
			if (totem == null) {
				send(player, "§c抹除回响需献上 1 个不死图腾作为代价。");
				return;
			}
			totem.shrink(1);
		}
		// 关闭全部生效中的回响（含癫人叠加、嫁接枝桠等）
		for (String id : new ArrayList<>(data.activeReverbs)) {
			data.activeReverbs.remove(id);
			ReverbEffects.onDisable(player, data, id);
		}
		// 删除轮盘内所有回响：永久解锁、癫人临时、嫁接枝桠、叠加池全部清空
		data.unlocked.clear();
		data.stackPool.clear();
		data.tempReverbs.clear();
		data.graftPool.clear();
		LAST_REJECTED.remove(player.getUUID());
		INSTANT_COOLDOWN.remove(player.getUUID());
		ZHAOZAI_ACTIVE_UNTIL.remove(player.getUUID());
		zhaoZaiCooldown().remove(player.getUUID());
		REVERB_LOCK_UNTIL.remove(player.getUUID());
		// 不死图腾式特效：金色粒子升腾 + 图腾音效
		ServerLevel lvl = player.serverLevel();
		lvl.sendParticles(ParticleTypes.TOTEM_OF_UNDYING,
				player.getX(), player.getY() + 1.0, player.getZ(),
				64, 0.5, 1.0, 0.5, 0.02);
		lvl.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 1.0f, 1.0f);
		// 屏幕中间大字提示（标题动画 + 文本）
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(10, 70, 10));
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(
				Component.literal("§e你已获得新生……")));
		send(player, "§d所有回响的烙印被抹去，不死图腾燃成灰烬——你自灰烬中重获新生。");
	}

	// ==================== 激发之眼（理智上限） ====================

	/**
	 * 右键激发之眼：理智上限 +50（每世最多 10 次，即最多 1500），同时理智 +50；
	 * 死亡重置使用次数并恢复理智为 500。
	 * @return 是否消耗物品
	 */
	public static boolean useInspireEye(ServerPlayer player) {
		ReverbPlayerData data = getData(player);
		if (data.inspireUses >= 10) {
			send(player, "§7母神的恩泽已枯竭（本世最多 10 次，死亡后重置）。");
			return false;
		}
		data.inspireUses++;
		Adv.onInspireUse(player, data.inspireUses);
		data.sanityMax = Math.min(1500, data.sanityMax + 50);
		data.sanity = Math.min(data.sanityMax, data.sanity + 50);
		send(player, "§b母神的恩泽注入灵魂，理智的边界被拓至 " + data.sanityMax
				+ "（当前理智 " + data.sanity + "，本世剩余 " + (10 - data.inspireUses) + " 次）");
		Adv.onInspire(player);
		return true;
	}

	// ==================== L 键攫取眼球 ====================

	public static void sacrifice(ServerPlayer player) {
		ReverbPlayerData data = getData(player);
		// 无回响不可攫取（回响轮盘空无一物，双目再无可夺）
		if (data.unlocked.isEmpty()) {
			send(player, "§7若无回响在侧，双目再无可夺之物……");
			return;
		}
		// 拥有嫁接：轮盘中烙有嫁接印记（解锁过嫁接），或已嫁接其它回响（嫁接池非空）——二者任一即视为嫁接模式
		boolean graft = data.unlocked.contains("jia_jie") || !data.graftPool.isEmpty();
		// 先随机决定夺获哪只眼睛（仅限回响轮盘中的回响；癫人临时获得的回响不可被攫取），再按规则分支
		List<String> pool = new ArrayList<>(data.unlocked);
		// 临时回响（癫人期间吃眼获得）不可被攫取——从随机池排除
		pool.removeAll(data.tempReverbs);
		// 已嫁接的回响若全部被攫取消散（嫁接池为空）：嫁接之眼成为"最后一眼"，每人仅可再攫取一次；
		// 攫过这一次后，随机池不再出现嫁接之眼
		if (data.graftPool.isEmpty() && data.unlocked.contains("jia_jie")) {
			if (data.graftSacCount >= 2) {
				pool.remove("jia_jie");
			}
		}
		if (pool.isEmpty()) {
			if (data.unlocked.contains("jia_jie")) {
				send(player, "§7你的……眼眶……已经什么……也不剩了……");
			} else {
				send(player, "§7轮盘空无一物，黑暗无可攫取。");
			}
			return;
		}
		String id = pool.get(player.getRandom().nextInt(pool.size()));
		Reverb r = Reverbs.get(id);
		String eyeName = (r != null ? r.name : id) + "之眼";

		// ===== 嫁接反噬：攫取嫁接池里的眼睛——不扣血、不失明、不消耗次数，回响自轮盘消散 =====
		// 只有 graftPool 里的眼睛走此分支；普通永久回响走下方正常分支（扣血、推进失明）
		if (data.graftPool.contains(id)) {
			giveEyeItem(player, id);
			send(player, "§7你夺获「" + eyeName + "」，嫁接的枝桠替你分担了黑暗——双目无恙。");
			if (data.unlocked.remove(id)) {
				data.graftPool.remove(id);
				data.tempReverbs.remove(id);
				data.madnessReverbs.remove(id);
				if (data.activeReverbs.contains(id)) {
					data.activeReverbs.remove(id);
					ReverbEffects.onDisable(player, data, id);
				}
				// 若攫取的是癫人：癫人结束——清空叠加池，所有临时回响自轮盘消散，叠加回响一并关闭
				if (id.equals("dian_ren")) {
					data.stackPool.clear();
					for (String t : new ArrayList<>(data.tempReverbs)) {
						data.unlocked.remove(t);
					}
					data.tempReverbs.clear();
					for (String a : new ArrayList<>(data.activeReverbs)) {
						data.activeReverbs.remove(a);
						ReverbEffects.onDisable(player, data, a);
					}
					send(player, "§7癫人被攫取，癫狂随之退去——所有临时回响自轮盘消散。");
				}
				Reverb rr = Reverbs.get(id);
				send(player, "§c黑暗自枝桠间伸出，攫走了「" + (rr != null ? rr.name : id) + "」的烙印——它自轮盘中消散了。");
			}
			syncState(player, data);
			return;
		}

		// ===== 嫁接之眼（拥有嫁接时）或普通状态攫取：扣血、消耗次数、推进失明 =====
		// 双盲后无法再攫取会失明的眼睛（双目尽毁，无可再失）
		if (data.blindSide == 3) {
			send(player, "§c双目已尽毁，再无黑暗可攫取。");
			return;
		}
		// 可攫取次数：常态为 sacCharges（默认 2，天行健每恢复一边失明 +1，死亡重置 2 + 已嫁接数）；
		// 拥有嫁接时 = sacCharges + 已嫁接回响数（即 2 + 嫁接数）
		int maxSac = data.sacCharges + (graft ? data.graftPool.size() : 0);
		if (data.totalSac >= maxSac) {
			send(player, "§c你的攫取之力已耗尽（可攫取次数用尽）。");
			return;
		}
		// 攫取反噬：扣除 6 点生命（3 颗心），但不致死——至少保留 1 血
		player.setHealth(Math.max(1.0f, player.getHealth() - 6.0f));
		giveEyeItem(player, id);
		// 普通永久回响被攫取后不从轮盘删除（特性：同一回响可攫两次——第一次半盲、第二次全盲）
		// 只有嫁接池里的眼睛被攫取后才从轮盘消散（见上方嫁接反噬分支）
		if (data.blindSide == 0) {
			data.blindSide = player.getRandom().nextBoolean() ? 1 : 2;
			send(player, (data.blindSide == 1 ? "§6左眼" : "§6右眼") + "沉入黑暗（半盲）……你夺获「" + eyeName + "」。");
		} else {
			data.blindSide = 3;
			send(player, "§4另一只眼也沉入黑暗，双瞳尽毁……你夺获「" + eyeName + "」。");
		}
		// 嫁接池为空时攫到嫁接之眼：这就是"最后一眼"，此后不可再攫取嫁接之眼
		if (data.graftPool.isEmpty() && id.equals("jia_jie")) {
			data.graftSacCount++;
		}
		data.totalSac++;
		syncState(player, data);
	}

	private static void giveEyeItem(ServerPlayer player, String id) {
		Adv.onSacrifice(player);
		ItemStack eye = new ItemStack(ModItems.getEyeItem(id));
		if (!player.getInventory().add(eye)) {
			player.drop(eye, false);
		}
	}

	private static String giveRandomEye(ServerPlayer player, ReverbPlayerData data) {
		List<String> pool = new ArrayList<>(data.unlocked);
		if (pool.isEmpty()) {
			return null;
		}
		String id = pool.get(player.getRandom().nextInt(pool.size()));
		ItemStack eye = new ItemStack(ModItems.getEyeItem(id));
		if (!player.getInventory().add(eye)) {
			player.drop(eye, false);
		}
		return id;
	}

	// ==================== 吃眼球 ====================

	/**
	 * 癫人期间吃眼已获得的回响总数（叠加池与临时池去重）。
	 */
	private static int dianGainedCount(ReverbPlayerData data) {
		Set<String> all = new HashSet<>(data.stackPool);
		all.addAll(data.tempReverbs);
		return all.size();
	}

	// ==================== 不灭 / 忘忧：不死的判定与账本 ====================

	/** 不灭与忘忧是否同时生效——两者同持时，死亡彻底无从下手 */
	public static boolean isUndyingPair(ReverbPlayerData data) {
		return data.activeReverbs.contains("bu_mie") && data.activeReverbs.contains("wang_you");
	}

	/** 身上是否至少有一件挡死的回响（不灭或忘忧） */
	public static boolean hasDeathWard(ReverbPlayerData data) {
		return data.activeReverbs.contains("bu_mie") || data.activeReverbs.contains("wang_you");
	}

	/**
	 * 往不灭的「疼」账本里记一笔。满 {@link #BU_MIE_PAIN_LIMIT} 就标记待死，
	 * 由服务器刻统一兑现（不在 hurt() 回调里重入 kill）。
	 * 忘忧同持时照记但不标记——那一层「永远不死」压在这条规则之上。
	 */
	public static void addBuMiePain(ServerPlayer player, ReverbPlayerData data, float amount) {
		if (amount <= 0) {
			return;
		}
		data.buMieDamage = Math.min(BU_MIE_PAIN_LIMIT, data.buMieDamage + amount);
		if (data.buMieDamage >= BU_MIE_PAIN_LIMIT && !isUndyingPair(data)) {
			data.buMieKillPending = true;
		}
	}

	/**
	 * 互斥配对：只有化形↔双生花（共用一副躯壳）。
	 *
	 * <p>忘忧↔不灭原本也互斥，现已解禁：忘忧替你挡伤害、不灭替你挡死亡，
	 * 两者同持时死亡彻底无从下手（见 {@link #isUndyingPair}）。</p>
	 */
	public static String exclusiveRival(String reverbId) {
		return switch (reverbId) {
			case "hua_xing" -> "shuang_sheng_hua";
			case "shuang_sheng_hua" -> "hua_xing";
			default -> null;
		};
	}

	/**
	 * 回响栏（轮盘）里是否已经躺着与指定回响互斥的那一个。
	 * 已解锁 / 嫁接池 / 癫人叠加池 / 临时回响 / 越界回响 / 正在生效，六处任一一处算「占位」。
	 */
	private static String exclusiveRivalInPanel(ReverbPlayerData data, String reverbId) {
		String rival = exclusiveRival(reverbId);
		if (rival == null) {
			return null;
		}
		boolean present = data.unlocked.contains(rival)
				|| data.graftPool.contains(rival)
				|| data.stackPool.contains(rival)
				|| data.tempReverbs.contains(rival)
				|| data.madnessReverbs.contains(rival)
				|| data.activeReverbs.contains(rival);
		return present ? rival : null;
	}

	/** 互斥对方此刻是否已真正生效（不只是躺在栏里）——提示文案用 */
	private static boolean rivalIsActive(ReverbPlayerData data, String rival) {
		return data.activeReverbs.contains(rival);
	}

	/**
	 * 给回响记下「入栏时刻」。只记第一次：先到者的时间戳不被后来重复吃眼/重开覆盖，
	 * 互斥兜底才能稳定地让后到的那个退。
	 */
	public static void stampReverb(ServerPlayer player, ReverbPlayerData data, String reverbId) {
		if (player == null || data == null || reverbId == null) {
			return;
		}
		data.reverbStamp.putIfAbsent(reverbId, (long) player.server.getTickCount());
	}

	/** 取入栏时刻（无记录按 0，视作最早） */
	private static long reverbStamp(ReverbPlayerData data, String reverbId) {
		Long t = data.reverbStamp.get(reverbId);
		return t != null ? t : 0L;
	}

	/**
	 * 两个回响里谁是后到的（入栏更晚的那个）。
	 * 两者都没有时刻记录（老存档）或同刻时返回 {@code fallback}。
	 */
	public static String laterReverb(ReverbPlayerData data, String a, String b, String fallback) {
		long ta = reverbStamp(data, a);
		long tb = reverbStamp(data, b);
		if (ta == tb) {
			return fallback;
		}
		return ta > tb ? a : b;
	}

	/**
	 * 突破极限（池内第 5 个，总第 6 个）：瞬间缓慢10+黑暗10 + 母神低语警告（不再立即死亡）。
	 */
	private static void madnessBreak(ServerPlayer player) {
		player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 1200, 9, false, false, true));
		player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 1200, 9, false, false, true));
		showMadnessTitle(player, "§4母神低语", "§c再向前一步，你将坠入疯魔而亡");
	}

	/**
	 * 越界警告二（池内第 6 个，总第 7 个）：再按一次的类似警告（不死亡）。
	 */
	private static void madnessWarnAgain(ServerPlayer player) {
		// 第二次提醒同样给予负面效果：缓慢 X + 黑暗 X 持续 60 秒（与第一次同级，警示更浓）
		player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 1200, 9, false, false, true));
		player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 1200, 9, false, false, true));
		showMadnessTitle(player, "§4疯魔已缠上咽喉", "§c这是最后的回头之机");
	}

	/**
	 * 最终疯魔（池内第 7 个，总第 8 个）：屏幕中心大字 + 延迟 3 秒死亡；
	 * 该回响烙入「疯魔」印记，死亡后自轮盘消散。
	 */
	private static void finalMadness(ServerPlayer player, ReverbPlayerData data, String reverbId) {
		if (!data.madnessReverbs.contains(reverbId)) {
			data.madnessReverbs.add(reverbId);
		}
		showMadnessTitle(player, "§4你已彻底陷入疯魔", "§c母神收回最后的仁慈——三秒后疯魔将吞噬你");
		int deathGen = DEATH_GEN.getOrDefault(player.getUUID(), 0);
		player.server.tell(new net.minecraft.server.TickTask(60, () -> {
			if (player.isAlive() && DEATH_GEN.getOrDefault(player.getUUID(), 0) == deathGen) {
				forceKill = true;
				try {
					player.kill();
				} finally {
					forceKill = false;
				}
			}
		}));
	}

	/** 屏幕中心大字（主标题 + 副标题，文本均保持简短避免溢出屏幕） */
	private static void showMadnessTitle(ServerPlayer player, String title, String subtitle) {
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket(10, 70, 30));
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(Component.literal(title)));
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(Component.literal(subtitle)));
	}

	/**
	 * 吃下回响之眼。
	 * reverbId 为 null 表示通用回响之眼（随机解锁一个未解锁回响）；
	 * 否则为专属眼球。
	 * @return 是否消耗物品
	 */
	public static boolean eatEye(ServerPlayer player, String reverbId) {
		ReverbPlayerData data = getData(player);
		if (reverbId == null) {
			// 右键通用回响之眼抽奖：1/2（50%）失败什么也不获得；成功则随机获得一枚专属回响之眼（招灾之眼除外）
			if (player.getRandom().nextBoolean()) {
				send(player, "§7你凝望回响之眼，母神沉默——什么也没有发生。");
				return true;
			}
			List<String> ids = new ArrayList<>();
			for (Reverb rr : Reverbs.ALL.values()) {
				if (!rr.id.equals("zhao_zai")) {
					ids.add(rr.id);
				}
			}
			ids.add("ji_fa"); // 激发之眼：与其他专属眼同概率
			String rid = ids.get(player.getRandom().nextInt(ids.size()));
			Item eye = ModItems.getEyeItem(rid);
			ItemStack eyeStack = new ItemStack(eye);
			boolean added = player.getInventory().add(eyeStack);
			if (!added) {
				player.drop(eyeStack, false);
			}
			if (rid.equals("ji_fa")) {
				send(player, "§d回响之眼绽开，你获得了「激发之眼」！食之可拓宽理智的边界。");
			} else {
				Reverb r = Reverbs.get(rid);
				send(player, "§d回响之眼绽开，你获得了「" + eye.getName(eyeStack).getString() + "」！食之可唤醒回响「" + r.name + "」。");
			}
			return true;
		}
		Reverb reverb = Reverbs.get(reverbId);
		if (reverb == null) {
			return false;
		}
		// 破万法封印：封印期间无法唤起任何回响（吃眼解锁、叠加、立即触发一律拒绝）
		Long lockUntil = REVERB_LOCK_UNTIL.get(player.getUUID());
		if (lockUntil != null && lockUntil > player.server.getTickCount()) {
			int sec = (int) ((lockUntil - player.server.getTickCount() + 19) / 20);
			send(player, "\u00a7c「破万法」的封印尚未消散，还需 " + sec + " 秒，你无法唤起新的回响。");
			return false;
		}
		// 互斥回响：回响栏（轮盘）里已有其一时，另一枚眼球不会被母神接纳——
		// 眼球不消耗、不入栏，同时落下黑暗 X 与缓慢 X 各 5 秒
		String blockedRival = exclusiveRivalInPanel(data, reverbId);
		if (blockedRival != null) {
			Reverb other = Reverbs.get(blockedRival);
			player.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100, 9, false, false, true));
			player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 9, false, false, true));
			triggerShake(player);
			send(player, "§4母神阻止你这么做。§c「" + (other != null ? other.name : blockedRival)
					+ "」已在你的回响栏里，后到的「" + reverb.name + "」不会被接纳。");
			return false;
		}
		// ===== 嫁接生效：吃下专属眼球 → 回响被嫁接进轮盘（最多嫁接 4 个，含嫁接共 5 个）。
		//      嫁接优先级高于癫人：嫁接与癫人同时开启时，吃眼归嫁接；嫁接池满（≥5）后，
		//      吃眼流入后续分支（癫人开启时归癫人叠加池） =====
		if (data.activeReverbs.contains("jia_jie") && !"ji_fa".equals(reverbId)) {
			if (data.graftPool.contains(reverbId)) {
				send(player, "§7「" + reverb.name + "」早已嫁接于此，枝桠相连，无需重复。");
				return false;
			}
			if (data.graftPool.size() < 4) {
				if (data.unlocked.contains(reverbId)) {
					send(player, "§7你已掌握「" + reverb.name + "」，母神的枝桠无需重复嫁接。");
					return false;
				}
				data.unlocked.add(reverbId);
				data.graftPool.add(reverbId);
				stampReverb(player, data, reverbId);
				// 嫁接仅解锁进轮盘：不自动轰鸣、不同时触发；需按 P 选中后按 O 开启（再按 O 结束）
				send(player, "§b枝桠相接——回响「" + reverb.name + "」被嫁接进轮盘并烙下印记。");
				Adv.onUnlock(player, data, reverbId);
				Adv.onGraft(player);
				return true;
			}
			// 嫁接池满（≥4）：不再接管，吃眼流入后续分支（癫人开启时归癫人叠加池/临时池）
		}
		if (data.unlocked.contains(reverbId)) {
			// 瞬时回响：常态重复吃无效果（不消耗）；仅癫人生效时重复吃立即触发（O 键留给癫人开关）
			if (reverb.type == Reverb.Type.INSTANT) {
				if (data.activeReverbs.contains("dian_ren")) {
					instantFromEye(player, data, reverb);
					return true;
				}
				send(player, "§7你已掌握「" + reverb.name + "」，其烙印早已铭刻，再食无益。");
				return false;
			}
			// 持续回响：癫人生效 → 加入叠加池；否则无效果（不消耗、不扣理智）
			if (!data.activeReverbs.contains("dian_ren")) {
				send(player, "§7你已掌握「" + reverb.name + "」，其烙印早已铭刻，再食无益。");
				return false;
			}
			if (data.stackPool.contains(reverbId)) {
				send(player, "§7烙印早已铭刻，无需重复。");
				return false;
			}
			int dianCountAfter = dianGainedCount(data) + 1;
			if (dianCountAfter >= 8) {
				// 越界已达极限（第 8 个叠加及以上）：母神沉默，无法继续叠加
				send(player, "§4母神已不再回应——你无法再承载更多回响。");
				return false;
			}
			data.stackPool.add(reverbId);
			stampReverb(player, data, reverbId);
			// 疯魔流程已移除：不再在第 5/6 个叠加时弹出"母神低语"警告；第 7 个仍触发延迟死亡
			if (!data.activeReverbs.contains("jia_jie")) {
				if (dianCountAfter == 7) {
					finalMadness(player, data, reverbId);
				}
			}
			// 癫人模式下：吃下持续回响眼球即自动开启（理智充足且未满 5 个时）；吃眼不广播钟声
			Reverb rr = Reverbs.get(reverbId);
			if (rr != null && !data.activeReverbs.contains(reverbId)
					&& data.activeReverbs.size() < 5 && data.sanity > 100 && data.sanity >= rr.baseCost) {
				data.sanity -= rr.baseCost;
				data.activeReverbs.add(reverbId);
				ReverbEffects.onEnable(player, data, reverbId);
				send(player, "§b回响「" + rr.name + "」已纳入叠加池并自动开启！");
			} else {
				send(player, "§b" + reverb.name + "已加入叠加池！可用 O 键开启。");
			}
			return true;
		}
		// 未解锁：首次吃专属眼球 → 解锁
		// 常态（癫人未生效）下玩家最多只能拥有 1 个回响；已拥有任意回响时再吃别的眼球 → 拒绝（眼球不消耗）
		// 癫人生效期间是唯一例外：可解锁新回响并加入叠加池
		if (!data.activeReverbs.contains("dian_ren") && !data.unlocked.isEmpty()) {
			send(player, "§c你只能拥有这么多回响。");
			return false;
		}
		// 招灾觉醒：使用专属眼睛（招灾之眼除外）时，有 1% 概率不获得该回响，而是「招灾」烙入回响轮盘
		if (!"zhao_zai".equals(reverbId) && player.getRandom().nextInt(100) == 0) {
			data.unlocked.add("zhao_zai");
			if (data.activeReverbs.contains("dian_ren")) {
				// 颠人期间替换获得的招灾为临时回响：癫人结束后随叠加消散
				data.tempReverbs.add("zhao_zai");
				send(player, "§c黑暗深处传来低沉的咆哮——「招灾」借癫人之力烙入轮盘，癫人结束后将随叠加消散！");
			} else {
				send(player, "§c你听见黑暗深处传来低沉的咆哮——「招灾」挣脱了束缚，烙入回响轮盘！");
			}
			Adv.onUnlock(player, data, "zhao_zai");
			return true;
		}
		data.unlocked.add(reverbId);
		stampReverb(player, data, reverbId);
		Adv.onUnlock(player, data, reverbId);
		Item eyeItem = ModItems.getEyeItem(reverbId);
		String eyeName = eyeItem.getName(new ItemStack(eyeItem)).getString();
		// 癫人生效（例外）：吃下的回响之眼仅临时获得（不永久解锁），癫人结束后消散
		if (data.activeReverbs.contains("dian_ren")) {
			if (!data.tempReverbs.contains(reverbId)) {
				int dianCountAfter2 = dianGainedCount(data) + 1;
				if (dianCountAfter2 >= 8) {
					// 越界已达极限（第 8 个叠加及以上）：母神沉默，无法继续吞纳
					send(player, "§4母神已不再回应——你无法再承载更多回响。");
					return false;
				}
				data.tempReverbs.add(reverbId);
				stampReverb(player, data, reverbId);
				// 疯魔流程已移除警告；第 7 个仍触发延迟死亡
				if (!data.activeReverbs.contains("jia_jie")) {
					if (dianCountAfter2 == 7) {
						finalMadness(player, data, reverbId);
					}
				}
			}
			// 瞬时回响：吃下眼球立即触发（不进叠加池、不自动开启）
			if (reverb.type == Reverb.Type.INSTANT) {
				send(player, "§b你吞下" + eyeName + "，在癫人的癫狂中吞纳了回响：§e" + reverb.name + "§b（立即轰鸣，癫人结束后消散）！");
				instantFromEye(player, data, reverb);
				return true;
			}
			if (!data.stackPool.contains(reverbId) && data.stackPool.size() < 7) {
				data.stackPool.add(reverbId);
			}
			if (!data.activeReverbs.contains(reverbId)
					&& data.activeReverbs.size() < 5 && data.sanity > 100 && data.sanity >= reverb.baseCost) {
				data.sanity -= reverb.baseCost;
				data.activeReverbs.add(reverbId);
				ReverbEffects.onEnable(player, data, reverbId);
				send(player, "§b你吞下" + eyeName + "，癫人的癫狂将它纳为己用——回响「" + reverb.name + "§b」轰鸣而起（已自动开启，癫人结束后消散）！");
				announceReverb(player, reverb);
			} else {
				// 已纳入叠加池（不提示，避免文字与界面重叠）
			}
			return true;
		}
		if (reverb.type == Reverb.Type.INSTANT) {
			send(player, "§b你吞下" + eyeName + "，解锁了瞬时回响：§e" + reverb.name + "§b（立即轰鸣）！");
			instantFromEye(player, data, reverb);
		} else {
			// 解锁后默认直接开启（没有其它生效回响且理智足够时）
			if (data.activeReverbs.isEmpty() && data.sanity > 100 && data.sanity >= reverb.baseCost) {
				data.sanity -= reverb.baseCost;
				data.activeReverbs.add(reverbId);
				ReverbEffects.onEnable(player, data, reverbId);
				send(player, "§b你吞下" + eyeName + "，解锁并开启了回响：§e" + reverb.name + "§b！");
				announceReverb(player, reverb);
			} else {
				send(player, "§b你吞下" + eyeName + "，解锁了回响：§e" + reverb.name + "§b！");
			}
		}
		return true;
	}

	/**
	 * 吃下瞬时回响的眼球后立即触发该回响（O 键保留给癫人开关，避免冲突）。
	 * 与 O 键触发共用判断：冷却中提示、理智不足提示、实施失败不耗理智不冷却不广播。
	 */
	private static void instantFromEye(ServerPlayer player, ReverbPlayerData data, Reverb reverb) {
		long now = player.server.getTickCount();
		if (reverb.cooldownTicks > 0) {
			Map<String, Long> cd = INSTANT_COOLDOWN.get(player.getUUID());
			Long until = cd != null ? cd.get(reverb.id) : null;
			if (until != null && now < until) {
				send(player, "§c母神的恩泽尚未平复，「" + reverb.name + "」仍在沉睡（还需 " + ((until - now + 19) / 20) + " 秒方能再次降临）。");
				return;
			}
		}
		if (data.sanity < reverb.baseCost) {
			send(player, "§c理智不足，无法唤起「" + reverb.name + "」（需 " + reverb.baseCost + " 理智）。");
			return;
		}
		boolean ok = ReverbEffects.trigger(player, data, reverb.id);
		if (ok) {
			data.sanity -= reverb.baseCost;
			announceReverb(player, reverb);
			if (reverb.cooldownTicks > 0) {
				INSTANT_COOLDOWN.computeIfAbsent(player.getUUID(), u -> new HashMap<>())
						.put(reverb.id, now + reverb.cooldownTicks);
			}
		} else {
			send(player, "§7「" + reverb.name + "」未能成型——不消耗理智，也不坠入冷却。");
		}
	}

	// ==================== 工具方法 ====================

	public static ReverbPlayerData getData(ServerPlayer player) {
		return DATA.computeIfAbsent(player.getUUID(), u -> new ReverbPlayerData());
	}

	/**
	 * 只读地看一位玩家「此刻身上开着哪些回响」——残响显示屏要用它念别人的回响。
	 *
	 * <p>刻意不调 {@link #getData}：那会给从未进过本模组流程的玩家凭空造一份数据，
	 * 越权改别人的状态。没有数据就是没有回响，返回空。</p>
	 */
	public static List<String> peekActiveReverbs(ServerPlayer player) {
		ReverbPlayerData d = DATA.get(player.getUUID());
		return d == null ? List.of() : d.activeReverbs;
	}

	public static boolean isActive(ServerPlayer player, String reverbId) {
		return getData(player).activeReverbs.contains(reverbId);
	}

	private static void send(ServerPlayer player, String msg) {
		player.displayClientMessage(Component.literal(msg), false);
	}

	/** 触发客户端红字抖动提示（持续约 3 秒，随状态包同步） */
	public static void triggerShake(ServerPlayer player) {
		SHAKE_TICKS.put(player.getUUID(), 60);
	}

	/** 巧物折纸确认：验证条件后消耗 16 张纸，给予纸剑 / 纸皇冠 */
	public static void givePaperItem(ServerPlayer player, String choice) {
		ReverbPlayerData data = getData(player);
		if (!data.activeReverbs.contains("qiao_wu")) {
			send(player, "§7巧物尚未回响，纸张毫无反应。");
			return;
		}
		net.minecraft.world.item.ItemStack paper = player.getMainHandItem();
		if (!paper.is(Items.PAPER) || paper.getCount() < 16) {
			send(player, "§c手中必须握着 16 张纸才能折纸。");
			return;
		}
		boolean crown = "paper_crown".equals(choice);
		net.minecraft.world.item.Item result = crown ? ModItems.PAPER_CROWN : ModItems.PAPER_SWORD;
		paper.shrink(16);
		player.getInventory().placeItemBackInInventory(new net.minecraft.world.item.ItemStack(result));
		if (!crown) {
			Adv.onPaperSword(player);
		}
		send(player, "§b巧物将 16 张纸折叠成" + (crown ? "§6纸皇冠" : "§6纸剑") + "。");
	}

	/** Z 键：巧物回响期间凝聚工作台（消耗 10 理智；理智不足或巧物未回响则无效） */
	public static void openWorkbench(ServerPlayer player) {
		ReverbPlayerData data = getData(player);
		// 回响轮盘（含癫人临时获得、嫁接枝桠）中没有巧物 → 仿佛什么也没有发生
		if (!data.unlocked.contains("qiao_wu") && !data.tempReverbs.contains("qiao_wu")) {
			send(player, "§7你虚握手掌，什么也没有发生——仿佛母神从未眷顾于此，四周寂静如初。");
			return;
		}
		if (!data.activeReverbs.contains("qiao_wu")) {
			send(player, "§7巧物尚未回响，工作台纹丝不动——先让巧物轰鸣起来吧。");
			return;
		}
		if (data.sanity < 10) {
			send(player, "§c理智不足，无法凝聚出工作台（需要 10 点理智）。");
			return;
		}
		data.sanity -= 10;
		player.openMenu(new net.minecraft.world.SimpleMenuProvider(
				(containerId, inv, p) -> new CraftMenu(containerId, inv),
				Component.literal("工作台（巧物）")));
		send(player, "§b工作台（巧物）已在眼前摊开（理智 -10）。");
	}

	/**
	 * 巧物工作台菜单：3×3 合成，不要求脚下有工作台方块（stillValid 恒真，不会被瞬间关闭）。
	 * ContainerLevelAccess 指向玩家所在世界与脚下位置：这样合成结果槽能正常按真实世界配方刷新，
	 * 不再因为 NULL access（execute 不执行配方计算）导致"放进材料却无法合成/吞物品"。
	 */
	public static class CraftMenu extends net.minecraft.world.inventory.CraftingMenu {
		public CraftMenu(int containerId, net.minecraft.world.entity.player.Inventory inv) {
			super(containerId, inv, new net.minecraft.world.inventory.ContainerLevelAccess() {
				@Override
				public <T> java.util.Optional<T> evaluate(
						java.util.function.BiFunction<net.minecraft.world.level.Level, net.minecraft.core.BlockPos, T> f) {
					return java.util.Optional.of(f.apply(inv.player.level(), inv.player.blockPosition()));
				}
			});
		}

		@Override
		public boolean stillValid(net.minecraft.world.entity.player.Player player) {
			return true;
		}
	}

	/** 全服广播：所有玩家屏幕显示"我听到了「XX」的回响"，并播放钟声 */
	private static void announceReverb(ServerPlayer user, Reverb reverb) {
		Component msg = Component.literal("§d我听到了「" + reverb.name + "」的回响……");
		for (ServerPlayer p : user.server.getPlayerList().getPlayers()) {
			p.displayClientMessage(msg, false);
			// 钟声持续 3 秒：立即敲响 + 每隔 1 秒再敲，共 4 次（0s / 1s / 2s / 3s）
			long base = p.server.getTickCount();
			for (int i = 0; i < 4; i++) {
				long at = base + i * 20L;
				p.server.tell(new net.minecraft.server.TickTask((int) at, () -> {
					if (p.isAlive()) {
						p.level().playSound(null, p.getX(), p.getY(), p.getZ(),
								net.minecraft.sounds.SoundEvents.BELL_BLOCK,
								net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.0f);
					}
				}));
			}
		}
	}

	/** 全服广播：回响结束提示 + 钟声 */
	private static void announceReverbEnd(ServerPlayer user, Reverb reverb) {
		if (reverb == null) {
			return;
		}
		Component msg = Component.literal("§7「" + reverb.name + "」的回响渐渐平息，天地重归寂静……");
		for (ServerPlayer p : user.server.getPlayerList().getPlayers()) {
			p.displayClientMessage(msg, false);
			long base = p.server.getTickCount();
			for (int i = 0; i < 4; i++) {
				long at = base + i * 20L;
				p.server.tell(new net.minecraft.server.TickTask((int) at, () -> {
					if (p.isAlive()) {
						p.level().playSound(null, p.getX(), p.getY(), p.getZ(),
								net.minecraft.sounds.SoundEvents.BELL_BLOCK,
								net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 1.0f);
					}
				}));
			}
		}
	}

	/**
	 * 统一登记「每命中一只 / 每清除一个」这类按目标数量累加的额外理智消耗。
	 * 每秒累计封顶 {@link #EXTRA_COST_CAP} 点；超出部分不再扣，但效果照常生效——
	 * 周围怪物越多，代价不会无上限地滚雪球，玩家也能预期自己还能撑多久。
	 * 离析抹除、生生不息复活、方块崩解等主动技能的一次性大额消耗不走这里。
	 *
	 * @return 本次实际扣除的理智值
	 */
	public static int spendExtra(ServerPlayer player, int cost) {
		if (cost <= 0) {
			return 0;
		}
		long sec = player.serverLevel().getServer().getTickCount() / 20L;
		long[] state = EXTRA_SPEND.computeIfAbsent(player.getUUID(), u -> new long[]{sec, 0});
		if (state[0] != sec) {
			state[0] = sec;
			state[1] = 0;
		}
		int real = Math.max(0, Math.min(cost, EXTRA_COST_CAP - (int) state[1]));
		if (real > 0) {
			getData(player).sanity -= real;
			state[1] += real;
		}
		return real;
	}

	/** 增加理智（封顶 sanityMax），返回实际增加量；供花环等使用 */
	public static int addSanity(ServerPlayer player, int amount) {
		ReverbPlayerData data = getData(player);
		if (data.sanity >= data.sanityMax) {
			return 0;
		}
		int before = data.sanity;
		data.sanity = Math.min(data.sanityMax, data.sanity + amount);
		return data.sanity - before;
	}

	/** 立即把玩家当前理智/回响/半盲状态同步给客户端（供外部在字段变化后即时调用） */
	public static void syncState(ServerPlayer player, ReverbPlayerData data) {
		Integer shake = SHAKE_TICKS.get(player.getUUID());
		ServerPlayNetworking.send(player, new ReverbStatePayload(data.sanity, data.sanityMax,
				new ArrayList<>(data.unlocked), new ArrayList<>(data.activeReverbs),
				data.halfBlind, data.eternalNight, shake != null ? shake : 0, data.blindSide,
				data.graftPool.size()));
	}

	/** 当前生效回响名称列表（用于提示用户怎么关闭） */
	private static String activeNames(ReverbPlayerData data) {
		if (data.activeReverbs.isEmpty()) {
			return "无";
		}
		StringBuilder sb = new StringBuilder();
		for (String id : data.activeReverbs) {
			Reverb r = Reverbs.get(id);
			sb.append(r != null ? r.name : id).append('、');
		}
		sb.setLength(sb.length() - 1);
		return sb.toString();
	}

	/** 理智不足时的附加提示：告知当前生效回响与关闭方式 */
	private static String activeHint(ServerPlayer player, ReverbPlayerData data) {
		if (data.activeReverbs.isEmpty()) {
			return "";
		}
		return " §e生效中：" + activeNames(data) + "（按 I 打开轮盘，选中后按 O 可平息）。";
	}

	private static void spawnWave(ServerPlayer player, int count) {
		ServerLevel level = player.serverLevel();
		boolean nether = level.dimension() == Level.NETHER;
		boolean end = level.dimension() == Level.END;
		for (int i = 0; i < count; i++) {
			Mob mob;
			if (nether) {
				// 地狱：僵尸猪灵 / 猪灵蛮兵 / 猪灵 / 末影人（均对玩家有仇恨）
				mob = switch (player.getRandom().nextInt(4)) {
					case 0 -> EntityType.ZOMBIFIED_PIGLIN.create(level);
					case 1 -> EntityType.PIGLIN_BRUTE.create(level);
					case 2 -> EntityType.PIGLIN.create(level);
					default -> EntityType.ENDERMAN.create(level);
				};
			} else if (end) {
				// 末地：末影螨 / 末影人（对玩家有仇恨）
				mob = switch (player.getRandom().nextInt(2)) {
					case 0 -> EntityType.ENDERMITE.create(level);
					default -> EntityType.ENDERMAN.create(level);
				};
			} else {
				mob = switch (player.getRandom().nextInt(3)) {
					case 0 -> EntityType.ZOMBIE.create(level);
					case 1 -> EntityType.SKELETON.create(level);
					default -> EntityType.SPIDER.create(level);
				};
			}
			if (mob == null) {
				continue;
			}
			equipWaveMob(mob);
			double x = player.getX() + (player.getRandom().nextDouble() - 0.5) * 16;
			double z = player.getZ() + (player.getRandom().nextDouble() - 0.5) * 16;
			// 下界 / 末地：从玩家所在高度向下找最近地面（避免刷在基岩层顶）
			double y;
			if (nether || end) {
				int sx = (int) x;
				int sz = (int) z;
				int startY = (int) player.getY();
				y = startY;
				for (int yy = startY; yy > startY - 32 && yy > level.getMinBuildHeight(); yy--) {
					net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(sx, yy, sz);
					if (!level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()) {
						y = yy + 1;
						break;
					}
				}
			} else {
				y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) x, (int) z);
			}
			mob.moveTo(x, y, z, player.getRandom().nextFloat() * 360, 0);
			mob.setTarget(player);
			level.addFreshEntity(mob);
		}
	}

	/** 招灾刷出的怪物按类型装备武器（猪灵金剑/弩、猪灵蛮兵金斧、骷髅弓、僵尸猪灵金剑） */
	private static void equipWaveMob(Mob mob) {
		if (mob.getType() == EntityType.SKELETON) {
			mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
					new ItemStack(net.minecraft.world.item.Items.BOW));
		} else if (mob.getType() == EntityType.PIGLIN) {
			mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
					new ItemStack(mob.getRandom().nextBoolean()
							? net.minecraft.world.item.Items.GOLDEN_SWORD : net.minecraft.world.item.Items.CROSSBOW));
		} else if (mob.getType() == EntityType.PIGLIN_BRUTE) {
			mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
					new ItemStack(net.minecraft.world.item.Items.GOLDEN_AXE));
		} else if (mob.getType() == EntityType.ZOMBIFIED_PIGLIN) {
			mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
					new ItemStack(net.minecraft.world.item.Items.GOLDEN_SWORD));
		}
	}

	// 供 ReverbEffects 访问的冷却与绑定状态
	public static Map<UUID, Long> zhaoZaiCooldown() {
		return ZHAOZAI_COOLDOWN;
	}

	public static Map<UUID, Long> zhaoZaiActiveUntil() {
		return ZHAOZAI_ACTIVE_UNTIL;
	}

	public static Map<UUID, Integer> boundEntity() {
		return BOUND_ENTITY;
	}

	public static void setJingLeiDebuff(ServerPlayer player, long untilTick) {
		JINGLEI_DEBUFF_UNTIL.put(player.getUUID(), untilTick);
	}

	private static boolean hasJingLeiDebuff(ServerPlayer player) {
		Long until = JINGLEI_DEBUFF_UNTIL.get(player.getUUID());
		return until != null && until > player.server.getTickCount();
	}
}
