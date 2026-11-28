package com.shirizhongyan.reverbs;

import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.item.ModItems;
import com.shirizhongyan.network.PuppetInputPayload;
import com.shirizhongyan.network.PuppetStatePayload;
import com.shirizhongyan.sanity.MobReverbManager;
import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Optional;
import java.util.UUID;

/**
 * 「夺心魄」（{@code duo_hun}，仅持续型）：一个回响，两个技能——「夺魂」出去，「离魂」回来。
 *
 * <p><strong>夺魂（入窍，action 21）</strong>：把一只生物的心魄夺过来，你住进它的身体。
 * 与「挪移」「提线」都不同——那两个是把别人搬来搬去、或者遥控它替你去打；
 * 夺魂是<strong>把镜头搬进它体内</strong>：{@code Player#setCamera} 把视角挂到被夺生物身上，
 * 客户端每刻把键盘与鼠标抬给服务端（{@link PuppetInputPayload}），服务端照着拧它的头、
 * 迈它的腿、挥它的爪。你看到的、转向的、走过的，全是它的。</p>
 *
 * <p><strong>离魂（归体，action 22）</strong>：立刻抽回心魄，镜头、身体、位置一起回到
 * <strong>施展夺魂那一刻的原处</strong>。心魄本就在体内时按下去只会得到一句提示，不改任何状态。</p>
 *
 * <p>规则：</p>
 * <ul>
 *   <li>用技能轮盘的「入窍」（C 呼出 → 悬浮选夺魂 → Z）锁定准星所指的一只生物（{@link #LOCK_RANGE} 格内）；</li>
 *   <li>进入后视角切到它身上，鼠标/ WASD / 空格 / 左键全部转交给它；</li>
 *   <li>Shift 是急停（它自己不动，但你的视角照常可以转）；</li>
 *   <li>你的肉身留在原地、无重力且不受伤害——心魄不在，身体只是一具空壳；</li>
 *   <li>要回来，用同一个回响的「归体」（action 22）；</li>
 *   <li>目标死亡、离开本体超过 {@link #LEASH_RANGE} 格、跨维度、超过 {@link #MAX_TICKS} 刻、
 *       回响结束、你死亡或登出都会自动收回。</li>
 * </ul>
 *
 * <p><strong>为什么进出分成两个技能，而不是一个键来回切</strong>：进来和出去是两种意愿，
 * 塞进同一个键里，玩家在半途想「原地再确认一次」时只能靠记性——按下去到底是进还是出，
 * 取决于服务端记不记得他的状态。<strong>「夺魂」只管进，「离魂」只管出</strong>，
 * 两个技能都由这一个回响提供，语义各归一边，也不会出现「只开了一个回响就被锁在别人身体里」的死角。</p>
 *
 * <p><strong>回位是硬性的</strong>：{@link #anchor} 记的是<strong>施展夺魂前</strong>玩家脚下那一点
 * （连同当时的朝向）。不管是主动归体、被 128 格拉断、超时，还是<strong>那具身体被打死</strong>，
 * 收回时都会用 {@code ServerGamePacketListenerImpl#teleport} 把本体连同客户端一起送回这一点——
 * 只改服务端坐标是不够的，客户端仍按自己的预测走，几十刻后就会被原版的位置校正拽回去。</p>
 *
 * <p>被夺期间生物的 AI 会被 {@code setNoAi(true)} 关掉——它的意志已经被抽走了，
 * 剩下的动作全部来自你。收回时原样恢复。</p>
 *
 * <p><strong>注意 {@code setNoAi} 的副作用</strong>：它把 {@code Mob#isEffectiveAi()} 弄成 false，
 * 而 {@code Entity#isControlledByLocalInstance()} 会跟着返回 false，
 * 而 {@code LivingEntity#travel(Vec3)} 整段都包在 {@code if (isControlledByLocalInstance())} 里——
 * 于是连重力、摩擦、{@code move()} 都不再执行，生物会像被钉在地上一样纹丝不动，
 * 无论 {@code zza} / {@code xxa} 写得多准。{@code PuppetControlMixin} 专门给被夺的身体放行这个方法，
 * 把物理要回来，同时保持 AI 仍然关着。</p>
 */
public final class DuoXinPo {
	/** 锁定准星生物的最大距离 */
	public static final double LOCK_RANGE = 24.0;
	/** 夺魂期间，被控生物离你肉身的最远距离（超过即断） */
	public static final double LEASH_RANGE = 128.0;
	/** 单次接管的最长时长（tick）：90 秒，防止异常情况下卡在别人身体里 */
	public static final int MAX_TICKS = 20 * 90;
	/** 两次挥击之间的最小间隔（tick） */
	private static final int ATTACK_COOLDOWN = 12;
	/**
	 * 多久没收到客户端输入就判定「操作意图已过期」，改用零输入驱动。
	 *
	 * <p>客户端每刻一包，正常情况下永远不会触发。可一旦客户端那边停了（视角对不上自我复位、
	 * 玩家断线重连、丢包），服务端手里就只剩最后一包——那包里的 {@code forward=1} 会让它
	 * 一直朝前走，看起来活像「它还有自己的 AI」。过期即归零，比赌网络可靠。</p>
	 */
	private static final int STALE_INPUT_TICKS = 5;
	/**
	 * 疾跑时的速度倍率。
	 *
	 * <p>原版玩家疾跑就是 {@code ×1.3}（{@code Player#travel} 里对 {@code getSpeed()} 的加成），
	 * 这里照抄同一个数字，被控生物跑起来才和你自己跑起来一样快。</p>
	 */
	private static final float SPRINT_BONUS = 1.3F;
	/**
	 * 玩家默认行走速度（{@code Attributes.MOVEMENT_SPEED} 的基准值）。
	 *
	 * <p>生物自己的 {@code MOVEMENT_SPEED} 差别极大：僵尸 0.23、牛 0.2、蜘蛛 0.3，
	 * 而玩家是 0.1。直接拿生物属性当速度，夺魂一只僵尸就像踩了风火轮。
	 * 所以统一用<strong>玩家自己的属性值</strong>（含药水与装备加成）去驱动它。</p>
	 */
	private static final float PLAYER_WALK_SPEED = 0.1F;
	/**
	 * 写进被控生物持久数据里的标记。
	 * <p>{@code setNoAi} 会被 {@code addAdditionalSaveData} 存进存档：服务器要是直接崩掉，
	 * 那只生物下次加载时还是一具不会动的壳，玩家会以为是存档坏了。有了这个标记，
	 * 实体重新载入而它又没有主人时，就能自己把意志还回去。</p>
	 *
	 * <p>用实体自带的 {@code tags} 而不是 persistent data——1.21 已经没有
	 * {@code Entity#getPersistentData()} 了，而 tags 一样写进 NBT（{@code Tags} 字段）。</p>
	 */
	private static final String NO_AI_TAG = "shirizhongyan_duoxinpo";

	/** 玩家 UUID → 正在被接管的身体 */
	private static final Map<UUID, Possession> ACTIVE = new ConcurrentHashMap<>();
	/** 玩家 UUID → 客户端最近一次抬上来的输入 */
	private static final Map<UUID, PuppetInputPayload> INPUT = new ConcurrentHashMap<>();
	/**
	 * 夺魂期间「你先动了手」的豁免失效窗口：玩家 UUID → 失效的服务器刻。
	 *
	 * <p>心魄出体后留在原地的肉身默认<strong>不构成敌对目标</strong>（见
	 * {@code PuppetTargetMixin#canBeSeenAsEnemy}），周围的东西不会主动来啃它——
	 * 这具雕像站在那儿，谁路过都当它是块石头。可你先动手了就不一样：你借来的爪子
	 * 落在谁身上，谁就有理由顺着这条线找上那具不会躲的身体。窗口给 15 秒，
	 * 够它跑过来打你两下，也不至于你随手拍一掌就被追一整晚。</p>
	 */
	private static final Map<UUID, Long> PROVOKED = new ConcurrentHashMap<>();
	/** 「主动攻击」的豁免失效时长（tick）：15 秒 */
	private static final int PROVOKE_TICKS = 20 * 15;

	/**
	 * 「肉身挨打」提示的上次发送刻：玩家 UUID → 服务器刻。
	 *
	 * <p>伤害现在转嫁给被夺生物（见 {@code PuppetDamageTransferMixin}），本体血量不动，
	 * 于是「掉血就吭一声」那条提示（靠 {@code lastHealth} 下降触发）永远哑了。
	 * 可你人在别人身体里，看不到背后那具空壳正被谁砍——所以改成在转嫁的那一刻直接喊，
	 * 半秒最多一次，免得被连击刷屏。</p>
	 */
	private static final Map<UUID, Long> HURT_NOTICE = new ConcurrentHashMap<>();

	private static final class Possession {
		/** 施展夺魂时玩家所在的世界；回位也在这个世界里做 */
		final ServerLevel level;
		/** 住在这具身体里的玩家（{@link #ACTIVE} 的键，方便从实体反查主人） */
		final UUID ownerId;
		/** 最近一次解析到的网络 id（区块重载会重新分配，见 {@link #entityUuid}） */
		int entityId;
		/**
		 * 被夺身体的 UUID，<strong>身份的最终依据</strong>。
		 *
		 * <p>{@link #entityId} 只在「同一个实体实例存活期间」有效：区块卸载后重新加载，
		 * 实体是新建的，id 会重新分配。判断「这具身体是不是正被住着」必须用 UUID，
		 * 否则区块一跨，兜底逻辑就会把它当成一只普通的、被遗留了 noAi 的生物，
		 * 把 AI 还回去——玩家看到的就是「控制着控制着，它又开始自己动了」。</p>
		 */
		final UUID entityUuid;
		/** 施展夺魂之前，玩家本体脚下那一点——回位就回这里 */
		final Vec3 anchor;
		/** 施展夺魂之前的朝向，回位时一并还原 */
		final float anchorYaw;
		final float anchorPitch;
		final long startTime;
		final boolean hadInvulnerable;
		final boolean hadNoGravity;
		/**
		 * 心魄出体前玩家身上还剩多少火焰刻。
		 *
		 * <p>肉身留在原地，原版的火焰判定照常跑（无敌只挡伤害，不挡 {@code setRemainingFireTicks}），
		 * 站在火里或岩浆边上时它会一点点把火攒起来，等你回来才烧。所以出体期间每刻清零，
		 * 归体时再还原这个值——正常走路是 0，回体就绝不会莫名其妙带火。</p>
		 */
		final int fireTicksBefore;
		/** 最近一次收到客户端输入的服务器刻（见 {@link #STALE_INPUT_TICKS}） */
		int lastInputTick;
		int attackCooldown;
		/** 上一刻的本体血量，用来发现「肉身正在挨打」 */
		float lastHealth = -1.0F;

		Possession(ServerLevel level, UUID ownerId, int entityId, UUID entityUuid, Vec3 anchor,
				float anchorYaw, float anchorPitch, long startTime, boolean hadInvulnerable, boolean hadNoGravity,
				int fireTicksBefore) {
			this.level = level;
			this.ownerId = ownerId;
			this.entityId = entityId;
			this.entityUuid = entityUuid;
			this.anchor = anchor;
			this.anchorYaw = anchorYaw;
			this.anchorPitch = anchorPitch;
			this.startTime = startTime;
			this.hadInvulnerable = hadInvulnerable;
			this.hadNoGravity = hadNoGravity;
			this.fireTicksBefore = fireTicksBefore;
			this.lastInputTick = (int) startTime;
		}
	}

	private DuoXinPo() {
	}

	public static void onEnable(ServerPlayer player) {
		player.displayClientMessage(Component.literal(
				"§d夺心魄 §8»§f 两个技能都在轮盘里：「§f夺魂§7」入窍、「§f离魂§7」归体。"), false);
	}

	public static void onDisable(ServerPlayer player) {
		release(player, "§7心魄被抽回原处，你又只剩自己一具身子。");
	}

	public static void onLogout(UUID uid) {
		Possession p = ACTIVE.remove(uid);
		INPUT.remove(uid);
		// 玩家还在世界里的那只生物必须把意志还回去，否则它会一直是一具不动的壳
		if (p != null) {
			restorePuppet(p);
		}
	}

	public static void vanishAll() {
		for (Possession p : ACTIVE.values()) {
			restorePuppet(p);
		}
		ACTIVE.clear();
		INPUT.clear();
	}

	/**
	 * 注册必要的拦截：夺魂期间玩家左键只会转交给被控生物，
	 * 玩家本体绝不能再顺手揍一下镜头前的东西（原版 {@code Minecraft#startAttack} 不知道视角已经换人了）。
	 */
	public static void register() {
		AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) ->
				isPossessing(player) ? InteractionResult.FAIL : InteractionResult.PASS);

		// 崩服兜底：带着「被夺过」标记重新载入、却已经没有主人 → 把 AI 还给它
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (entity instanceof Mob mob && !mob.level().isClientSide
					&& mob.getTags().contains(NO_AI_TAG) && !isPuppetEntity(mob)) {
				mob.removeTag(NO_AI_TAG);
				mob.setNoAi(false);
			}
		});
	}

	/**
	 * 这个实体此刻是否正被某个人住着。
	 *
	 * <p>由 {@code PuppetControlMixin} 在 {@code Entity#isControlledByLocalInstance} 里调用，
	 * 用来让被夺的身体重新拿到物理（见那个 mixin 的注释）。所以它必须是 public，
	 * 比对的是「UUID + 所在世界」——单人游戏里客户端与服务端同处一个 JVM，
	 * 只比实体 id 会把客户端的同一只生物也误判成被夺，那会让它的客户端预测跟着乱跑；
	 * 而只比 UUID 会在跨维度时把另一个世界里的同 UUID 实体算进来。</p>
	 */
	public static boolean isPuppetEntity(Entity entity) {
		if (entity == null) {
			return false;
		}
		for (Possession p : ACTIVE.values()) {
			// UUID 认人，id 认位置——两者都要，缺一个就会在区块边界上认错
			if (p.level == entity.level() && p.entityUuid.equals(entity.getUUID())) {
				return true;
			}
		}
		return false;
	}

	/** 是否正住在别人身体里 */
	public static boolean isPossessing(Player player) {
		return player != null && ACTIVE.containsKey(player.getUUID());
	}

	/**
	 * 这个实体是不是某个人<strong>留在原地的那具肉身</strong>（也就是夺魂期间的玩家本体）。
	 *
	 * <p>它一直站在施展夺魂的那一点上，看得见、有碰撞，但<strong>不会主动被索敌</strong>——
	 * 除非你先动了手（见 {@link #markProvoked}）。</p>
	 */
	public static boolean isLeftBehindBody(Entity entity) {
		if (!(entity instanceof ServerPlayer player) || ACTIVE.isEmpty()) {
			return false;
		}
		Possession p = ACTIVE.get(player.getUUID());
		return p != null && p.level == player.level();
	}

	/**
	 * 把肉身立刻拉回锚点。<strong>由 {@code PuppetAnchorMixin} 在
	 * {@code ServerPlayer#tick} 里紧跟区块追踪之后调用</strong>。
	 *
	 * <p>原版为了「旁观视角也能收到区块」，会在每一刻把玩家 {@code absMoveTo} 到镜头实体脚下，
	 * 顺手 {@code chunkSource.move(this)}。我们借这一下让客户端看得见被夺生物周围的地形，
	 * 但绝不能让人真的留在那儿——那半刻里，滞留药水、信标、潮涌核心、凋灵玫瑰、
	 * 细雪、火焰全都按位置找实体，效果会实打实落到<strong>这具肉身</strong>上，
	 * 等你收回心魄就变成"莫名其妙多了那具生物那儿的药水效果"。</p>
	 *
	 * <p>这里不碰 {@code connection.teleport}：客户端本来就被 {@code PuppetClient} 钉在锚点上，
	 * 每刻发一次传送包只会制造抖动。只改服务端坐标，让这一刻剩下的代码看到的都是"它站在原地"。</p>
	 */
	public static void snapBodyBack(ServerPlayer player) {
		Possession p = player == null ? null : ACTIVE.get(player.getUUID());
		if (p == null || !player.isAlive()) {
			return;
		}
		if (player.position().distanceToSqr(p.anchor) < 4.0E-4D) {
			return;
		}
		player.setPos(p.anchor.x, p.anchor.y, p.anchor.z);
		player.setDeltaMovement(Vec3.ZERO);
	}

	/**
	 * 这个实体此刻是否处于「先动了手、可以被还击」的窗口里。
	 *
	 * <p>由 {@code PuppetTargetMixin} 在 {@code canBeSeenAsEnemy} 里问：夺魂期间留在原地的肉身
	 * 默认返回 false（谁都不来打它），只有这个窗口打开时才恢复正常判定。</p>
	 */
	public static boolean isProvoked(Entity entity) {
		if (!(entity instanceof ServerPlayer player) || PROVOKED.isEmpty()) {
			return false;
		}
		Long until = PROVOKED.get(player.getUUID());
		if (until == null) {
			return false;
		}
		if (player.level().getGameTime() >= until) {
			PROVOKED.remove(player.getUUID());
			return false;
		}
		return true;
	}

	/** 玩家主动攻击了一只敌对生物：打开 15 秒的「可以被还击」窗口 */
	public static void markProvoked(ServerPlayer player) {
		if (player != null) {
			PROVOKED.put(player.getUUID(), player.level().getGameTime() + PROVOKE_TICKS);
		}
	}

	/** 正在被该玩家接管的生物（没有则 null） */
	public static Mob possessedEntity(ServerPlayer player) {
		Possession p = player == null ? null : ACTIVE.get(player.getUUID());
		return p == null ? null : puppetOf(p);
	}

	/**
	 * 肉身替心魄挨了一刀：把这一下报给正住在生物体内的玩家。
	 *
	 * <p>伤害已经被 {@code PuppetDamageTransferMixin} 转给被夺生物，本体血量不变——
	 * 所以下面 tick 里那条「掉血就吭一声」不会再响。可你人在别人身体里，看不见背后那具
	 * 空壳正被谁啃；不喊一声，等你回来只会发现生物莫名其妙少了半管血。</p>
	 *
	 * <p>半秒（10 刻）最多一次：连击时不至于把行动栏刷成跑马灯。</p>
	 */
	public static void onBodyHurt(ServerPlayer player, float amount) {
		if (player == null) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = HURT_NOTICE.get(player.getUUID());
		if (last != null && now - last < 10L) {
			return;
		}
		HURT_NOTICE.put(player.getUUID(), now);
		player.displayClientMessage(Component.literal(
				"§c你的肉身挨了一下 §8| §f﹣" + Math.round(amount)
						+ " 点 §8| §7痛感落在你借来的这具身体上"), true);
	}

	/**
	 * 解析这具身体。先按 id 取（快，且同刻内一定准），取不到再按 UUID 找一遍——
	 * 区块卸载后重新加载，实体是新建的实例、id 会重排，只有 UUID 不变。
	 * 找到时顺手把 {@link Possession#entityId} 刷新成新的 id，后续 tick 又能走快路径。
	 */
	private static Mob puppetOf(Possession p) {
		Entity e = p.level.getEntity(p.entityId);
		// id 会被回收：区块重载后同一个 id 可能已经指向别的生物，所以必须用 UUID 复核
		if (e instanceof Mob mob && !mob.isRemoved() && mob.getUUID().equals(p.entityUuid)) {
			return mob;
		}
		Entity byUuid = p.level.getEntity(p.entityUuid);
		if (byUuid instanceof Mob mob) {
			p.entityId = mob.getId();
			return mob;
		}
		return null;
	}

	/**
	 * 在<strong>所有维度</strong>里找这具身体。
	 *
	 * <p>{@link #puppetOf} 只在施展夺魂时所在的那个世界找。生物一旦走进传送门，
	 * 它就已经在另一个 {@code ServerLevel} 里了——那边找得到，这边永远找不到。
	 * 用于两件事：判断「身体是死了还是跨维度了」（提示不一样），
	 * 以及收回心魄时把 {@code noAi} 与标记还给它（否则那只会永远站在下界里发呆）。</p>
	 */
	private static Mob puppetInAnyDimension(Possession p) {
		MinecraftServer server = p.level.getServer();
		if (server == null) {
			return null;
		}
		for (ServerLevel other : server.getAllLevels()) {
			Entity e = other.getEntity(p.entityUuid);
			if (e instanceof Mob mob && !mob.isRemoved()) {
				p.entityId = mob.getId();
				return mob;
			}
		}
		return null;
	}

	/**
	 * 镜头现在是不是正对着这具身体。
	 *
	 * <p>比 id 而不是比对象引用：区块卸载再加载之后，{@code puppetOf} 拿到的是新建的实例，
	 * 而 {@code player.camera} 里还留着旧的那个——用 {@code !=} 会每刻都判定成「镜头跑了」，
	 * 于是每刻都往 {@code reattachCamera} 里走一趟，而它带一次 {@code teleport}。
	 * 一秒钟二十次传送，屏幕上就是疯狂抖动。</p>
	 */
	private static boolean isCameraOn(ServerPlayer player, Mob mob) {
		Entity cam = player.getCamera();
		return cam != null && cam.getId() == mob.getId() && !cam.isRemoved() && cam.level() == mob.level();
	}

	/**
	 * 这具身体是不是正踩在传送门上（或已经在传送冷却里）。
	 *
	 * <p>心魄过不了门。与其等它被原版搬过去、再从「找不到实体」这种间接迹象里猜，
	 * 不如在它碰到门的这一 tick 就收手：这一 tick 收回心魄，身体留在原地（门还没把它送走），
	 * 也不会带着我们写上去的 {@code noAi} 标记掉进另一个维度。</p>
	 */
	private static boolean isTouchingPortal(Mob mob) {
		if (mob.getPortalCooldown() > 0) {
			return true;
		}
		Level level = mob.level();
		return isPortalBlock(level.getBlockState(mob.blockPosition()))
				|| isPortalBlock(level.getBlockState(BlockPos.containing(mob.getEyePosition())));
	}

	private static boolean isPortalBlock(BlockState state) {
		return state.is(Blocks.NETHER_PORTAL)
				|| state.is(Blocks.END_PORTAL)
				|| state.is(Blocks.END_GATEWAY);
	}

	/**
	 * 夺魂期间按「攫取」（默认 L）：掏的是<strong>它</strong>的眼眶，不是你的。
	 *
	 * <p>这套玩法里「眼睛」就是回响的载体。平时攫取是从自己的轮盘里挖一只出来，
	 * 代价是扣血、推进一步失明；可你现在住在一只生物的身体里，手就长在它的眼眶边上——
	 * 该被挖掉的是<strong>它的</strong>眼睛，代价也由它承担。所以这条路：</p>
	 * <ul>
	 *   <li>不扣你的血、不推进你的黑暗、不消耗你的攫取次数；</li>
	 *   <li>必得一只（不看死亡掉落的 50%），但只摘一种，摘完它身上就少一种；</li>
	 *   <li>它的回响被掏空后头顶的名字也一并消失——它重新变回一只普通生物。</li>
	 * </ul>
	 *
	 * @return 是否真的掏出了东西（交由调用方决定要不要走原本的「攫取自己」逻辑）
	 */
	public static boolean sacrificePuppetEye(ServerPlayer player) {
		Mob puppet = possessedEntity(player);
		if (puppet == null) {
			return false;
		}
		String id = MobReverbManager.takeOneReverb(puppet);
		if (id == null) {
			player.displayClientMessage(Component.literal(
					"§7你在它体内摸了一圈——空的。这具皮囊里没有眼睛。"), true);
			return true;
		}
		ItemStack eye = new ItemStack(ModItems.getEyeItem(id));
		if (!player.getInventory().add(eye)) {
			player.drop(eye, false);
		}
		Adv.onSacrifice(player);
		Reverb r = Reverbs.get(id);
		String eyeName = (r != null ? r.name : id) + "之眼";
		player.level().playSound(null, puppet.blockPosition(), SoundEvents.ITEM_PICKUP,
				SoundSource.PLAYERS, 1.0F, 0.65F);
		player.displayClientMessage(Component.literal(
				"§c你把手伸进「" + puppet.getName().getString() + "」的眼眶，掏出了「§f"
						+ eyeName + "§c」——它从此少了一只眼。"), false);
		return true;
	}

	/** 客户端每刻抬上来的输入；只认正在接管中的玩家，其它一律丢弃 */
	public static void onInput(ServerPlayer player, PuppetInputPayload input) {
		if (player == null || input == null) {
			return;
		}
		Possession p = ACTIVE.get(player.getUUID());
		if (p != null) {
			p.lastInputTick = (int) player.serverLevel().getGameTime();
			INPUT.put(player.getUUID(), input);
		}
	}

	/** 轮盘「夺魂」（action 21）：心魄出体，住进准星所指的那具躯壳。只进不出。 */
	public static void possess(ServerPlayer player) {
		ReverbPlayerData data = SanityManager.getData(player);
		if (!data.activeReverbs.contains("duo_hun")) {
			player.displayClientMessage(Component.literal("§7心魄还锁在自己胸口里。"), false);
			return;
		}
		if (ACTIVE.containsKey(player.getUUID())) {
			// 已经在别人体内。出去是「离魂」的职责，这里只提醒——两个技能同属这一个回响，
			// 不存在「没备着出口」的可能，所以绝不在这里偷偷把你拽出来。
			player.displayClientMessage(Component.literal(
					"§7心魄已经在外头了——要回来，用「离魂 · 归体」。"), true);
			return;
		}
		if (player.isPassenger()) {
			player.displayClientMessage(Component.literal("§7坐在别人车上，心魄走不远。"), true);
			return;
		}
		Mob target = findTarget(player);
		if (target == null) {
			player.displayClientMessage(Component.literal("§7准星所指没有可容你栖身的东西。"), true);
			return;
		}
		enter(player, target);
	}

	/** 轮盘「离魂」（action 22）：抽回心魄，回到自己的躯壳、回到夺魂之前站的那一点。只出不进。 */
	public static void recall(ServerPlayer player) {
		Possession p = ACTIVE.get(player.getUUID());
		if (p == null) {
			player.displayClientMessage(Component.literal(
					"§7你的心魄就在自己胸口里，无处可归。"), true);
			return;
		}
		Mob old = puppetOf(p);
		release(player, "§7你收回目光，"
				+ (old != null ? old.getName().getString() : "它") + "重新有了自己的念头——"
				+ "你也回到了心魄离体的那一寸地方。");
	}

	/**
	 * 沿视线找一个可接管的生物。用 AABB 求交而不是 {@code Entity#pick}，
	 * 这样体型差异很大的生物（比如蜘蛛、苦力怕）也不会被漏掉。
	 */
	private static Mob findTarget(ServerPlayer player) {
		ServerLevel level = player.serverLevel();
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		Vec3 end = eye.add(look.scale(LOCK_RANGE));
		AABB search = player.getBoundingBox().expandTowards(look.scale(LOCK_RANGE)).inflate(1.0D);

		Mob best = null;
		double bestDist = LOCK_RANGE * LOCK_RANGE;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, search,
				m -> m.isAlive() && !m.isRemoved() && !m.isSpectator())) {
			Optional<Vec3> hit = mob.getBoundingBox().inflate(0.3D).clip(eye, end);
			if (hit.isEmpty()) {
				continue;
			}
			double d = hit.get().distanceToSqr(eye);
			if (d < bestDist) {
				bestDist = d;
				best = mob;
			}
		}
		return best;
	}

	private static void enter(ServerPlayer player, Mob mob) {
		UUID uid = player.getUUID();
		ServerLevel level = player.serverLevel();
		// anchor 必须是「施展夺魂之前」的本体位置：setCamera 之后本体就已经被搬到别处了，
		// 所以这一行要写在 setCamera 前面。朝向同样存一份，回位时一起还原。
		Vec3 anchor = player.position();
		Possession p = new Possession(level, uid, mob.getId(), mob.getUUID(), anchor,
				player.getYRot(), player.getXRot(), level.getGameTime(),
				player.isInvulnerable(), player.isNoGravity(), player.getRemainingFireTicks());
		ACTIVE.put(uid, p);
		INPUT.remove(uid);

		// 它的意志到此为止：不再自己找目标、不再自己寻路
		mob.setTarget(null);
		mob.getNavigation().stop();
		mob.setNoAi(true);
		mob.addTag(NO_AI_TAG);
		mob.setDeltaMovement(Vec3.ZERO);
		mob.setJumping(false);
		mob.zza = 0.0F;
		mob.xxa = 0.0F;
		mob.setYRot(player.getYRot());
		mob.setYHeadRot(player.getYRot());
		mob.yBodyRot = player.getYRot();
		mob.setXRot(player.getXRot());
		mob.setLastHurtByMob(null);

		// 已经锁着它的那群怪，接管瞬间统一清一次仇恨。之后的新索敌由
		// PuppetTargetMixin（canBeSeenAsEnemy → false）与 MobTargetMixin（setTarget 拦截）
		// 两道闸门挡住——这具身体在原版眼里从此不是敌人。
		// 顺便把正追着你自己的那些也松口：心魄一出体，气息就断了，它们没理由再跟过来。
		// 这也是「默认不被索敌」的起点——之后谁都不会主动来找那具肉身，除非你先动手。
		for (Mob other : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(64.0D))) {
			if (other == mob) {
				continue;
			}
			if (other.getTarget() == mob || other.getTarget() == player) {
				other.setTarget(null);
				other.getNavigation().stop();
			}
		}

		// 肉身留在原地：无重力（免得掉进虚空的坑），<strong>看得见</strong>——就是你自己站在那儿，
		// 只是心魄不在里面。它不再刀枪不入，但也没谁会主动来找它：默认状态下
		// LivingEntity#canBeSeenAsEnemy() 对它返回 false，怪就把它当成一块石头。
		// 只有你先动了手（markProvoked），这层豁免才会短暂失效。
		player.setNoGravity(true);
		player.setInvulnerable(p.hadInvulnerable);
		// 隐身标记会随玩家存档留下来（2.9.59 那版设过）。升级之后代码不再设它，
		// 可 playerdata 里那个 Invisible 还是 1，本体就一直"看不见"——而第一人称又从里面看，
		// 根本发现不了。没喝隐身药水却隐着，就是我们的残渣，出体这一刻先清一次。
		if (player.isInvisible() && !player.hasEffect(MobEffects.INVISIBILITY)) {
			player.setInvisible(false);
		}
		player.setSprinting(false);
		p.lastHealth = player.getHealth();
		player.stopRiding();
		player.setCamera(mob);
		// 原版 setCamera 内部会把本体 teleportTo 到镜头实体脚下，这里立刻把本体送回锚点：
		// 心魄在外，身体得留在原处。客户端拿到锚点后每刻自己钉住。
		player.setPos(anchor.x, anchor.y, anchor.z);
		player.connection.teleport(anchor.x, anchor.y, anchor.z, p.anchorYaw, p.anchorPitch);
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();

		ServerPlayNetworking.send(player, new PuppetStatePayload(mob.getId(),
				anchor.x, anchor.y, anchor.z));
		player.displayClientMessage(Component.literal(
				"§d夺魂 §8» §f你住进了 " + mob.getName().getString()
						+ " §7｜WASD 走　空格跳　左键撕咬　Shift 急停　「离魂 · 归体」抽身"), false);
		player.displayClientMessage(Component.literal(
				"§8你的肉身还站在原处，看得见、也不躲——§7不去招惹的话，谁都不会主动来动它§8。"), false);
	}

	/** 每服务器刻驱动一次（由 SanityManager.onServerTick 直接调用，不走每秒循环） */
	public static void tick(ServerPlayer player, ReverbPlayerData data) {
		UUID uid = player.getUUID();
		Possession p = ACTIVE.get(uid);
		if (p == null) {
			// 2.9.59 那版给留在原地的本体加过隐身，而隐身标记会跟着玩家的 playerdata 存下来：
			// 升级到不隐身的版本后，人还是隐的，而且第一人称根本看不出来——本体就这么「消失」在
			// 存档里了。没喝隐身药水却隐着，那就是我们留下的残渣，直接清掉。
			if (player.isInvisible() && !player.hasEffect(MobEffects.INVISIBILITY)) {
				player.setInvisible(false);
			}
			return;
		}
		ServerLevel level = player.serverLevel();
		if (!player.isAlive() || player.getHealth() <= 0.0F) {
			// 肉身死了。心魄没有可回去的地方，必须先收回来——否则画面会一直挂在
			// 那具生物身上，你能看见自己的尸体却动不了，也进不了死亡界面。
			// release 里对死人不动位置（isAlive 为 false 的分支），尸体留在原处。
			release(player, "§c肉身断了气，心魄被硬拽了回来。");
			return;
		}
		if (!data.activeReverbs.contains("duo_hun")) {
			release(player, "§7回响断了，心魄自己飘了回来。");
			return;
		}
		if (p.level != level) {
			release(player, "§7隔着世界，心魄找不到回来的路。");
			return;
		}
		Mob mob = puppetOf(p);
		if (mob == null || !mob.isAlive()) {
			// 身体不见了，可能是三种：死了、区块被卸载、或者它自己走进了传送门被搬到别的维度。
			// 跨维度的情形必须单独说清楚——否则玩家只会看到一句「身体碎了」，然后发现那只生物
			// 好端端地站在下界里，头顶还挂着被夺魂时写上去的标记。
			if (puppetInAnyDimension(p) != null) {
				release(player, "§7它踏进了另一道门，心魄追不过去——被硬拽了回来。");
				return;
			}
			// 身体被打死：心魄无处可栖，被弹回施展夺魂之前站的那一点。
			// 这里必须走 release 的完整回位流程（连客户端一起传送），只改服务端坐标会被位置校正拽走。
			release(player, "§c那具身体碎了——你被弹回心魄离体时站的地方。");
			return;
		}
		// 踩进传送门（或已经在传送冷却里）就立刻收手：门的那一头是另一个维度，
		// 心魄过不去，被控的身体也不该带着我们的 noAi 标记掉进下界/末地。
		// 这一条要写在距离判断之前——否则你会先看到「身体走得太远」这种不相干的提示。
		if (isTouchingPortal(mob)) {
			release(player, "§7它一脚踩进了传送门，心魄被那道门推了回来。");
			return;
		}
		// 生物与玩家不在同一个维度（被指令、别的模组或门搬走了）：强制收回。
		if (mob.level() != p.level || mob.level() != player.serverLevel()) {
			release(player, "§7它去了别的世界，心魄够不着——回来了。");
			return;
		}
		if (mob.position().distanceToSqr(p.anchor) > LEASH_RANGE * LEASH_RANGE) {
			release(player, "§7身体走得太远，线断了，心魄被拽了回来。");
			return;
		}
		if (level.getGameTime() - p.startTime > MAX_TICKS) {
			release(player, "§7心魄在外头待得太久，开始发冷——它自己回来了。");
			return;
		}

		// 镜头被外力拉回时立刻挂回去。创造↔生存切换走的就是
		// ServerPlayer#setGameMode 里那句 setCamera(this)——它会把你直接弹回自己身上，
		// 而服务端这边的接管状态还在，客户端于是「看着自己、却什么也按不动」。
		// PuppetGameModeMixin 会在切换当场补一次，这里每一刻再兜一次底。
		//
		// 判断要窄：只有当镜头真的「跑到别处」时才重挂。区块重载后 puppetOf 返回的是新实例，
		// 用 != 比对象会因为引用变了而每刻都成立——而 reattachCamera 里带一次 teleport，
		// 每刻传送一次就足以让画面疯狂抖动。所以这里比 id：同一只生物换了对象不算异常。
		if (!isCameraOn(player, mob)) {
			reattachCamera(player, p, mob);
		}

		// 肉身钉在原地：位置、速度都锁死。它就是一具"雕像"——看得见、有碰撞、会挨打，
		// 但一步也不会自己挪。客户端也在同一个锚点上钉着（PuppetClient），两头一起锁，
		// 才不会出现本体慢慢被怪推走、几十秒后触发位置校正把人拽回怪物堆里的情况。
		double drift = player.position().distanceToSqr(p.anchor);
		if (drift > 0.01D) {
			player.setPos(p.anchor.x, p.anchor.y, p.anchor.z);
			player.setDeltaMovement(Vec3.ZERO);
			// 漂出两格（被爆炸推、被别的模组搬动）就强制校正一次客户端，
			// 只改服务端坐标是没用的——客户端会照着自己那份位置跑。
			if (drift > 4.0D) {
				player.connection.teleport(p.anchor.x, p.anchor.y, p.anchor.z,
						player.getYRot(), player.getXRot());
			}
		}
		player.setDeltaMovement(Vec3.ZERO);
		// 本体必须是"看得见"的。隐身标记会跟着存档活下来（见 enter 里的说明），
		// 出体期间每刻再清一次，免得刚清完又被别的模组/同步包写回去。
		if (player.isInvisible() && !player.hasEffect(MobEffects.INVISIBILITY)) {
			player.setInvisible(false);
		}
		// 生存/冒险下本体身上不该挂着无敌：它不是靠无敌躲开仇恨的（真正的豁免在
		// PuppetTargetMixin 里），可一旦无敌残留，你先动手之后的「还击」也会一并失效——
		// LivingEntity#canBeSeenAsEnemy() 里原本那条 !isInvulnerable() 会把它按住。
		if (player.isInvulnerable() && !player.isCreative() && !player.isSpectator()) {
			player.setInvulnerable(false);
		}
		// 你人在别人身体里，看不到背后的肉身被谁啃了。掉血就吭一声，
		// 否则等你回来只会发现自己莫名其妙少了半管血。
		if (p.lastHealth >= 0.0F && player.getHealth() < p.lastHealth - 0.05F) {
			player.displayClientMessage(Component.literal(
					"§c你的肉身正在挨打 §8| §f剩 " + Math.round(player.getHealth())
							+ " §8/ " + Math.round(player.getMaxHealth()) + " 点"), true);
		}
		p.lastHealth = player.getHealth();
		// 心魄不在体内，火也不该在。无敌只挡伤害，挡不住 setRemainingFireTicks。
		if (player.getRemainingFireTicks() > 0) {
			player.setRemainingFireTicks(0);
		}

		// 身体的动作（朝向 / 迈步 / 跳跃 / 速度）已经由 PuppetDriveMixin 在
		// LivingEntity#aiStep 的头部写进去了——那是同一刻、travel 之前，按键当场生效。
		// 这里只处理「咬」这种带冷却的离散动作。
		tickAttack(mob, player, p);

		// 每半秒扫一遍周围：把还锁着这具身体的怪统一松口。
		// 索敌那两道闸（canBeSeenAsEnemy / canAttack）管的是"新目标"，可有些路径
		// （受击反击、寄生感染、模组自己写的仇恨）绕过它们，或者在我们接管之前就已经锁上了。
		// 这一扫是最后一道保险，也是"被所有生物当成中立生物"的兜底。
		if (level.getGameTime() % 10L == 0L) {
			for (Mob other : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(48.0D))) {
				if (other != mob && other.getTarget() == mob) {
					other.setTarget(null);
					other.getNavigation().stop();
				}
			}
		}

		if (level.getGameTime() % 10L == 0L) {
			player.displayClientMessage(Component.literal(
					"§d夺魂 §8| §f" + mob.getName().getString()
							+ " §8" + Math.round(mob.getHealth()) + "/" + Math.round(mob.getMaxHealth())
							+ " §8| 距本体 §8" + Math.round(mob.position().distanceTo(p.anchor)) + " 格"), true);
		}
	}

	/**
	 * 把这一刻的输入写进这具身体。<strong>由 {@code PuppetDriveMixin} 在
	 * {@code LivingEntity#aiStep} 的头部调用</strong>——不是每秒循环、也不是服务器刻末尾。
	 *
	 * <p>时机是这里最关键的一点。原版 {@code aiStep} 的顺序是：先 {@code serverAiStep}
	 * （AI，已掐断），再处理跳跃，最后 {@code travel} 消费 {@code zza / xxa} 算位移。
	 * 如果等到这一整段跑完才写输入，本次按键就要下一刻才生效，再叠上位置同步的插值，
	 * 手感就是「起步慢半拍、松手还在滑」——也就是漂移感的来源。
	 * 写在 {@code aiStep} 头部，键盘按下的这一 tick 就落在 {@code travel} 里。</p>
	 */
	public static void applyInput(Mob mob) {
		Possession p = possessionOf(mob);
		if (p == null) {
			return;
		}
		ServerPlayer owner = ownerOf(p);
		long now = mob.level().getGameTime();
		PuppetInputPayload input = INPUT.get(p.ownerId);
		if (input == null || now - p.lastInputTick > STALE_INPUT_TICKS) {
			// 还没收到第一包 / 输入已经过期：让它站住，别拿上一包的遗留按键继续走
			float yaw = owner != null ? owner.getYRot() : mob.getYRot();
			float pitch = owner != null ? owner.getXRot() : mob.getXRot();
			input = new PuppetInputPayload(yaw, pitch, (byte) 0, (byte) 0, (byte) 0);
		}

		// 0. 每刻再压一次：NoAI 是存档里的一个布尔量，区块重载、模组交互、
		//    甚至我们自己的崩溃兜底都可能把它翻回 false。真正的封停由
		//    PuppetServerAiMixin / PuppetAiMixin 在调用点上做，这里只是让状态可见、可读、可存档。
		if (!mob.isNoAi()) {
			mob.setNoAi(true);
		}
		if (mob.getTarget() != null) {
			mob.setTarget(null);
		}

		// 1. 头：yaw 跟鼠标，pitch 夹在 ±90 以内。
		//    身体的朝向（yBodyRot）一并硬设——玩家的身体本来就是瞬间跟着视角转的，
		//    交给原版 BodyRotationControl 平滑的话，你会看到它一边走一边把身子慢慢拧过来。
		float yaw = input.yaw();
		float pitch = Mth.clamp(input.pitch(), -90.0F, 90.0F);
		mob.setYRot(yaw);
		mob.setYHeadRot(yaw);
		mob.yBodyRot = yaw;
		mob.setXRot(pitch);

		// 2. 腿：LivingEntity 每刻用 zza / xxa 决定这一脚往哪迈，直接改它们就够了，
		//    不自己调 travel()——那会和原版的物理跑两遍，走起来像抽搐。
		float forward = input.forward();
		float strafe = input.strafe();
		if (input.shift()) {
			forward = 0.0F;
			strafe = 0.0F;
		}
		float len = Mth.sqrt(forward * forward + strafe * strafe);
		if (len > 1.0F) {
			forward /= len;
			strafe /= len;
		}
		// 速度取<strong>玩家自己</strong>的移动速度属性（0.1，含药水/装备加成），
		// 不用生物自己的——僵尸 0.23、蜘蛛 0.3，照搬会快出一倍。
		// 原版地面位移公式是 getSpeed() * (0.216 / 摩擦³)，玩家与生物走的是同一条，
		// 所以只要 speed 相同，走起来就一样快。
		float speed = owner != null
				? (float) owner.getAttributeValue(Attributes.MOVEMENT_SPEED)
				: PLAYER_WALK_SPEED;
		if (speed <= 0.0F) {
			speed = PLAYER_WALK_SPEED;
		}
		if (input.sprint()) {
			speed *= SPRINT_BONUS;
		}
		mob.setSpeed(speed);
		mob.zza = forward;
		mob.xxa = strafe;
		mob.getNavigation().stop();

		// 3. 跳：交给原版 jumpFromGround（同一个 noJumpDelay、同一套音效与冲刺跳加成），
		//    不自己写 deltaMovement——手写会和原版的重力/摩擦叠成抽搐。
		mob.setJumping(input.jump() && !input.shift());
	}

	/** 「咬」是离散动作，带冷却，放在每刻末尾处理 */
	private static void tickAttack(Mob mob, ServerPlayer owner, Possession p) {
		if (p.attackCooldown > 0) {
			p.attackCooldown--;
		}
		PuppetInputPayload input = INPUT.get(p.ownerId);
		if (input == null || !input.attack() || p.attackCooldown > 0) {
			return;
		}
		LivingEntity victim = findVictim(mob, owner);
		if (victim != null) {
			mob.swing(InteractionHand.MAIN_HAND);
			mob.doHurtTarget(victim);
			mob.setLastHurtMob(victim);
			p.attackCooldown = ATTACK_COOLDOWN;
			// 你先动了手。这 15 秒里那具站在原地的肉身不再豁免——被打的那只怪会顺着仇恨
			// 直接找上它（而不是去追你借来的这副手脚：那具身体打不动，追它等于白跑）。
			markProvoked(owner);
			if (victim instanceof Mob hurt) {
				hurt.setLastHurtByMob(owner);
				hurt.setTarget(owner);
			}
		}
	}

	/**
	 * 把镜头重新挂到被夺的身体上（切游戏模式、别的模组改 camera 时用）。
	 *
	 * <p>{@code ServerPlayer#setCamera} 内部会把本体 {@code teleportTo} 到镜头实体脚下，
	 * 所以挂完必须立刻把本体送回锚点，并把锚点与实体 id 重新下发一遍给客户端。</p>
	 */
	public static void reattachCamera(ServerPlayer player, Possession p, Mob mob) {
		player.setCamera(mob);
		// 切模式不该顺手把肉身变回无敌——它一直是那具站在原处、会被啃的身体。
		// 创造/旁观本来就打不到，也就无所谓无敌；切进生存的这一刻必须让它重新可被攻击，
		// 否则 LivingEntity#canBeSeenAsEnemy() 会一直是 false，怪再也不会去找那具肉身。
		boolean keepInvulnerable = p.hadInvulnerable && (player.isCreative() || player.isSpectator());
		player.setInvulnerable(keepInvulnerable);
		player.setNoGravity(true);
		// 朝向用<strong>此刻</strong>的玩家朝向，不用 anchorYaw：切游戏模式不该顺手把视角拧回出体那一刻，
		// 玩家正看着哪儿就保持哪儿。
		player.connection.teleport(p.anchor.x, p.anchor.y, p.anchor.z, player.getYRot(), player.getXRot());
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		ServerPlayNetworking.send(player, new PuppetStatePayload(mob.getId(),
				p.anchor.x, p.anchor.y, p.anchor.z));
	}

	/** 供 {@code PuppetGameModeMixin} 用：若正在夺魂，把镜头重新挂回去 */
	public static void reattachCameraIfPossessing(ServerPlayer player) {
		Possession p = player == null ? null : ACTIVE.get(player.getUUID());
		if (p == null) {
			return;
		}
		Mob mob = puppetOf(p);
		if (mob != null) {
			reattachCamera(player, p, mob);
		}
	}

	/** 从实体反查它此刻被谁住着（没有则 null） */
	private static Possession possessionOf(Entity e) {
		if (ACTIVE.isEmpty()) {
			// 绝大多数时候没人夺魂，这个短路让每只生物每刻的调用都变成一次空判断
			return null;
		}
		for (Possession p : ACTIVE.values()) {
			if (p.level == e.level() && p.entityUuid.equals(e.getUUID())) {
				return p;
			}
		}
		return null;
	}

	private static ServerPlayer ownerOf(Possession p) {
		MinecraftServer server = p.level.getServer();
		return server == null ? null : server.getPlayerList().getPlayer(p.ownerId);
	}

	/** 前方的可咬目标：锥角约 ±57°，两格半以内 */
	private static LivingEntity findVictim(Mob mob, ServerPlayer owner) {
		Vec3 eye = mob.getEyePosition();
		Vec3 look = mob.getLookAngle();
		AABB box = mob.getBoundingBox().inflate(3.2D);
		LivingEntity best = null;
		double bestDot = 0.55D;
		for (LivingEntity le : mob.level().getEntitiesOfClass(LivingEntity.class, box)) {
			if (le == mob || le == owner || !le.isAlive() || le.isRemoved() || le.isSpectator()) {
				continue;
			}
			if (le instanceof Player other && (other.isCreative() || other.isSpectator())) {
				continue;
			}
			Vec3 to = le.getEyePosition().subtract(eye);
			double dist = to.length();
			if (dist > 3.4D || dist < 1.0E-4D) {
				continue;
			}
			double dot = to.normalize().dot(look);
			if (dot > bestDot) {
				bestDot = dot;
				best = le;
			}
		}
		return best;
	}

	/** 把这具身体的意志还给它自己（收回心魄、登出、崩服兜底共用） */
	private static void restorePuppet(Possession p) {
		Mob mob = puppetOf(p);
		if (mob == null) {
			// 它可能在另一个维度（踩了传送门、被指令搬走）：那边的实例也要还它 AI，
			// 否则这只生物会永远顶着一身 noAi 站在下界里，谁也推不动。
			mob = puppetInAnyDimension(p);
		}
		if (mob != null) {
			mob.removeTag(NO_AI_TAG);
			mob.setNoAi(false);
			mob.getNavigation().stop();
			mob.setTarget(null);
			// 顺带把它身上残留的驱动力抹掉，免得解绑瞬间它带着上次的速度冲出去
			mob.zza = 0.0F;
			mob.xxa = 0.0F;
			mob.setJumping(false);
		}
	}

	/** 收回心魄。message 为 null 时静默（回响关闭、登出等场景） */
	private static void release(ServerPlayer player, String message) {
		UUID uid = player.getUUID();
		Possession p = 		ACTIVE.remove(uid);
		INPUT.remove(uid);
		PROVOKED.remove(uid);
		HURT_NOTICE.remove(uid);
		if (p == null) {
			return;
		}

		// 1. 镜头先回自己身上，否则会一直挂在别人脑袋里
		player.setCamera(player);
		player.setInvulnerable(p.hadInvulnerable);
		player.setNoGravity(p.hadNoGravity);
		// 出体期间我们把火焰刻清零了（否则站在火边会让肉身悄悄攒火）。
		// 归体时还原成出体前的值：正常情况是 0，回体就绝不会带着被控生物的火回来。
		player.setRemainingFireTicks(Math.max(0, p.fireTicksBefore));

		// 2. 把意志还给那具身体
		restorePuppet(p);

		// 3. 回位。活人一律回到施展夺魂之前的那一点（含朝向）：
		//    必须用 connection.teleport 才能把客户端一起搬过去，只 setPos 会被原版位置校正拽回来。
		//    死亡时不纠正位置，让尸体按原版逻辑倒在该倒的地方。
		if (player.isAlive()) {
			player.setDeltaMovement(Vec3.ZERO);
			player.resetFallDistance();
			if (player.serverLevel() == p.level) {
				player.connection.teleport(p.anchor.x, p.anchor.y, p.anchor.z, p.anchorYaw, p.anchorPitch);
			} else {
				// 本体被外力跨了维度（极罕见）：连着维度一起搬回去
				player.teleportTo(p.level, p.anchor.x, p.anchor.y, p.anchor.z,
						EnumSet.noneOf(RelativeMovement.class), p.anchorYaw, p.anchorPitch);
			}
			player.setPos(p.anchor.x, p.anchor.y, p.anchor.z);
		}

		// 4. 客户端解锚（-1 = 结束），并顺手把锚点坐标再给一遍，免得它下一次钉在旧点上
		ServerPlayNetworking.send(player, new PuppetStatePayload(-1,
				p.anchor.x, p.anchor.y, p.anchor.z));
		if (message != null) {
			player.displayClientMessage(Component.literal(message), true);
		}
	}
}
