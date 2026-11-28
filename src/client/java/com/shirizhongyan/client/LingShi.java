package com.shirizhongyan.client;

import com.shirizhongyan.reverbs.ReverbLabel;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * 「灵视」在客户端的全部判定。
 *
 * <p>灵视的效果一点都不需要服务端参与——它是<strong>只糊在自己眼里的一层光</strong>：
 * 生物的轮廓与头顶的回响名牌都在渲染阶段临时判定，服务端既不给实体挂 Glowing，
 * 也不广播任何东西。因此同一台服务器上，开了灵视的人看得见，旁边没开的人什么也看不见。</p>
 *
 * <p>名牌这件事分两层，因为「看见生物」和「看见它的回响」不该绑死：</p>
 * <ul>
 *   <li>名字本身（{@code 旺财}）—— 谁都能看见，那是这只生物的名字；</li>
 *   <li>尾巴上的回响（{@code §b[嫁祸]}）—— 只有灵视看得见。</li>
 * </ul>
 * <p>于是没开灵视的人看到的是一只叫「旺财」的僵尸，开了灵视才多出一截。
 * 只有当名字<strong>整串都是回响标签</strong>（生物本来没名字）时才整行隐去。</p>
 *
 * <p>为什么可以纯客户端做：服务端把「原名 + 标签」整串写进 {@code customName} 同步下来，
 * 数据人人都有；这里只是在画之前把不该看的那一段裁掉。原版名牌本来就只有
 * 32 格内才渲染（{@code EntityRenderer#render} 里的 {@code distanceToSqr <= 1024}），
 * 正好等于灵视的 32 格，不需要另外判距离。</p>
 */
public final class LingShi {
	public static final String ID = "ling_shi";
	/** 可见半径：32 格 */
	public static final double RADIUS = 32.0;
	private static final double RADIUS_SQ = RADIUS * RADIUS;

	private LingShi() {
	}

	/** 本玩家此刻是否开着灵视（生效回响由 {@code ReverbStatePayload} 同步下来）。 */
	public static boolean active() {
		return ClientState.active.contains(ID);
	}

	/** 这个实体要不要因为灵视而浮出轮廓。 */
	public static boolean shouldGlow(Entity entity) {
		if (entity == null || !active()) {
			return false;
		}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || entity == mc.player) {
			return false;
		}
		// 只描生物。玩家不在此列——灵视看的是「生灵的轮廓」，玩家的回响另行挂在名牌上。
		if (!(entity instanceof LivingEntity) || entity instanceof Player) {
			return false;
		}
		if (!entity.isAlive() || entity.isRemoved()) {
			return false;
		}
		if (entity.level() != mc.player.level()) {
			return false;
		}
		return entity.distanceToSqr(mc.player) <= RADIUS_SQ;
	}

	/** 上一次渲染实体时记下的种类名（客户端语言，中文服就是中文） */
	private static String lastTypeName = "";

	/**
	 * 记下这只生物「本来叫什么」。
	 *
	 * <p>服务端把标签写进 {@code customName} 之后，原版就不再画「僵尸」这个类型名了，
	 * 头顶只剩一行 {@code §b[嫁祸]}。这里在 {@code shouldShowName} 里顺手记下类型名，
	 * 等 {@code renderNameTag} 发现「原名是空的」时补回去——服务端拼不出中文类型名
	 * （dedicated server 的语言是 en_us），只有客户端能做这件事。</p>
	 */
	public static void rememberTypeName(LivingEntity entity) {
		lastTypeName = entity.getType().getDescription().getString();
	}

	/** 这行名牌里是否挂着本模组写的回响标签。 */
	public static boolean isReverbNameTag(Entity entity) {
		if (entity == null || !entity.hasCustomName()) {
			return false;
		}
		Component name = entity.getCustomName();
		return name != null && ReverbLabel.isTagged(name.getString());
	}

	/**
	 * 整行是否应当隐去。
	 *
	 * <p>只隐「没有原始名字、整串都是标签」的那一类。有名字的生物照旧显示名字，
	 * 只是把尾巴裁掉（见 {@link #trimNameTag}）。</p>
	 */
	public static boolean hidesNameTag(Entity entity) {
		if (active() || !isReverbNameTag(entity)) {
			return false;
		}
		Component name = entity.getCustomName();
		return name != null && ReverbLabel.strip(name.getString()).isEmpty();
	}

	/**
	 * 裁掉名牌里不该被看见的回响尾巴。
	 *
	 * <p><b>死规则：生物身上的回响（包括 {@code [嫁接]}）只有灵视者看得见。</b>
	 * 没灵视的人只看到原名；原本没名字的整行隐去。</p>
	 *
	 * <p>有灵视时如果这具身体本来没名字，补上种类名——否则头顶只有
	 * {@code §b[嫁祸]} 一行，看起来像这怪名字叫「嫁祸」。</p>
	 *
	 * <p>返回 {@code null} 表示「保持原样」，免得每次渲染都新建一个 {@link Component}。</p>
	 */
	public static Component trimNameTag(Component name) {
		if (name == null) {
			return name;
		}
		String raw = name.getString();
		if (!ReverbLabel.isTagged(raw)) {
			return name;
		}
		String orig = ReverbLabel.strip(raw);
		if (!active()) {
			return orig.isEmpty() ? name : Component.literal(orig);
		}
		if (orig.isEmpty() && !lastTypeName.isEmpty()) {
			return Component.literal(lastTypeName + " " + raw);
		}
		return name;
	}
}
