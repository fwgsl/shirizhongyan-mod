package com.shirizhongyan.reverbs;

import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * V1.2 改订第 12 条「双生花」的主动部分（v2.9.38 改订，仅 Fabric）。
 *
 * <p>「完全复制」：把准星所指的一只生物整套抄下来——</p>
 * <ol>
 *   <li><b>身体</b>：最大生命（当前血量按比例落位）、攻击、护甲、移速、抗击退、外形与碰撞箱；</li>
 *   <li><b>技能</b>：飞行、爬墙、受击传送、近战点燃、铁傀儡挑飞、苦力怕自爆、火免、水下呼吸；</li>
 *   <li><b>状态效果</b>：目标身上所有药水效果原样复制。</li>
 * </ol>
 *
 * <p><b>不复制回响</b>：v2.9.38 起取消「接管对方回响」这一层，双生花只借身体、技能与状态效果，
 * 别人的回响（癫人、嫁祸、原物……）一概抄不来，自己身上的回响也不会因为复制而被换掉。</p>
 *
 * <p>复制永久保留，直到<b>与另一个生物重新缔结</b>、回响关闭、死亡或登出——换目标时先整套归还再套新的。
 * 同生共死双向：它死你死，你死它死。</p>
 *
 * <p>与「化形」共用同一套变形通道，二者互斥，不能同时生效（见 {@link #guardExclusive}）。</p>
 */
public final class ShuangShengHua {
	/** 基础额外理智 + 每复制一项的追加值 */
	public static final int BASE_COST = 8;
	public static final int PER_TRAIT_COST = 3;

	private static final String[] KEYS = {
			"max_health", "attack_damage", "armor", "speed", "knockback_resistance"};

	/** 会飞 */
	private static final Set<String> FLYERS = Set.of(
			"ghast", "happy_ghast", "phantom", "blaze", "ender_dragon", "wither", "allay", "bee",
			"parrot", "bat", "vex", "breeze");
	/** 会爬墙 */
	private static final Set<String> CLIMBERS = Set.of("spider", "cave_spider");
	/** 受击会瞬移 */
	private static final Set<String> TELEPORTERS = Set.of("enderman");
	/** 近战附带点燃 */
	private static final Set<String> BURNERS = Set.of("blaze", "magma_cube", "wither_skeleton", "zombified_piglin");
	/** 天生抗火 */
	private static final Set<String> FIRE_IMMUNE = Set.of(
			"blaze", "magma_cube", "strider", "wither", "wither_skeleton", "zombified_piglin");
	/** 天生水下呼吸 */
	private static final Set<String> WATER_BREATHERS = Set.of(
			"dolphin", "squid", "glow_squid", "drowned", "guardian", "elder_guardian", "turtle",
			"axolotl", "cod", "salmon", "tropical_fish", "pufferfish", "tadpole");

	private ShuangShengHua() {
	}

	/** 注册被动技能事件（由主入口调用一次）：挑飞、点燃、受击传送、苦力怕自爆 */
	public static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (damageTaken <= 0.0F) {
				return;
			}
			// 我打别人：铁傀儡挑飞 / 烈焰系点燃
			if (source.getEntity() instanceof ServerPlayer attacker && entity != attacker && entity.isAlive()) {
				Set<String> sk = skillsOf(SanityManager.getData(attacker));
				if (sk.contains("smash")) {
					Vec3 dir = entity.position().subtract(attacker.position());
					double len = Math.max(0.001D, Math.hypot(dir.x, dir.z));
					entity.setDeltaMovement(dir.x / len * 0.55D, 0.62D, dir.z / len * 0.55D);
					entity.hurtMarked = true;
				}
				if (sk.contains("burn")) {
					entity.setRemainingFireTicks(Math.max(entity.getRemainingFireTicks(), 100));
				}
			}
			// 别人打我：末影人式瞬移
			if (entity instanceof ServerPlayer hurt) {
				Set<String> sk = skillsOf(SanityManager.getData(hurt));
				if (sk.contains("teleport") && hurt.getRandom().nextFloat() < 0.35F) {
					double dx = (hurt.getRandom().nextDouble() - 0.5D) * 16.0D;
					double dz = (hurt.getRandom().nextDouble() - 0.5D) * 16.0D;
					hurt.randomTeleport(hurt.getX() + dx, hurt.getY(), hurt.getZ() + dz, true);
				}
			}
		});
		// 苦力怕形态：死亡时炸一下（不破坏方块）
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!(entity instanceof ServerPlayer player)) {
				return;
			}
			if (!skillsOf(SanityManager.getData(player)).contains("blast")) {
				return;
			}
			player.serverLevel().explode(player, player.getX(), player.getY(), player.getZ(),
					3.0F, Level.ExplosionInteraction.NONE);
		});
	}

	/**
	 * 互斥兜底：化形与双生花不能同时生效。若因存档、嫁接、其它模组等原因两者并存，
	 * 保留<b>先到的</b>，后到的当场平息；正处在变形中时优先保留变形来源那个。
	 */
	public static boolean guardExclusive(ServerPlayer player, ReverbPlayerData data) {
		if (data == null || !data.activeReverbs.contains("hua_xing")
				|| !data.activeReverbs.contains("shuang_sheng_hua")) {
			return false;
		}
		String drop;
		if ("hua_xing".equals(data.morphSource)) {
			drop = "shuang_sheng_hua";
		} else if ("shuang_sheng_hua".equals(data.morphSource)) {
			drop = "hua_xing";
		} else {
			// 不在变形中：按入栏时刻，后到的退（同刻 / 无记录时让双生花退）
			drop = SanityManager.laterReverb(data, "hua_xing", "shuang_sheng_hua", "shuang_sheng_hua");
		}
		String keep = drop.equals("hua_xing") ? "shuang_sheng_hua" : "hua_xing";
		Reverb dr = Reverbs.get(drop);
		Reverb kr = Reverbs.get(keep);
		SanityManager.forceDisable(player, drop,
				"§c「" + (kr != null ? kr.name : keep) + "」先至，「" + (dr != null ? dr.name : drop)
						+ "」与它共用同一副躯壳，后到者自行退去。");
		return true;
	}

	/** 轮盘「双生·复制」：与准星所指对象完全同频——身体、技能、状态效果与回响整套接管 */
	public static void copy(ServerPlayer player, ReverbPlayerData data) {
		if (!data.activeReverbs.contains("shuang_sheng_hua")) {
			player.displayClientMessage(Component.literal("§7唯有双生花在身，方能与之同形同命。"), true);
			return;
		}
		if (data.activeReverbs.contains("hua_xing")) {
			player.displayClientMessage(Component.literal("§c化形尚在，两副躯壳会互相撕扯——先平息化形。"), true);
			return;
		}
		LivingEntity target = findTarget(player);
		if (target == null || target == player || !target.isAlive()) {
			player.displayClientMessage(Component.literal("§7准星所指并无可缔结的生物。"), true);
			return;
		}

		// 变形前先记住当前血量比例，换完最大生命再按比例落位
		float ratio = player.getMaxHealth() <= 0.0F ? 1.0F
				: Math.max(0.0F, Math.min(1.0F, player.getHealth() / player.getMaxHealth()));

		// 换目标 = 把上一层整套归还：属性、效果、回响、飞行、体型、外观都不留
		unapply(player, data);

		List<String> got = new ArrayList<>();
		if (copyOne(player, target, Attributes.MAX_HEALTH, KEYS[0])) {
			got.add("生命");
		}
		if (copyOne(player, target, Attributes.ATTACK_DAMAGE, KEYS[1])) {
			got.add("攻击");
		}
		if (copyOne(player, target, Attributes.ARMOR, KEYS[2])) {
			got.add("护甲");
		}
		if (copyOne(player, target, Attributes.MOVEMENT_SPEED, KEYS[3])) {
			got.add("移速");
		}
		if (copyOne(player, target, Attributes.KNOCKBACK_RESISTANCE, KEYS[4])) {
			got.add("抗击退");
		}

		// 血量变成对方的血量：上限已换过去，当前值按原比例落位
		float max = player.getMaxHealth();
		player.setHealth(Math.max(1.0F, Math.min(max, ratio * max)));

		// 外形与体型（v2.9.38：目标只可能是生物，玩家已被排除）
		MorphManager.apply(player, data, target.getType(), Long.MAX_VALUE, "shuang_sheng_hua");

		// 状态效果整套抄
		int effects = copyEffects(player, data, target);
		// 技能：飞行 / 火免 / 水下呼吸是即时挂上的，其余走事件与每刻
		// （v2.9.38：不再复制对方的回响，双生花只借身体、技能与状态效果）
		applySkills(player, data);

		// 同生共死的另一半改绑到这只生物
		SanityManager.boundEntity().put(player.getUUID(), target.getId());
		data.shuangCopyUntil = 0;

		Adv.onShuangCopy(player);
		Set<String> skills = skillsOf(data);
		int cost = BASE_COST + PER_TRAIT_COST * (got.size() + (effects > 0 ? 1 : 0)
				+ (skills.isEmpty() ? 0 : 1));
		SanityManager.spendExtra(player, cost);
		player.displayClientMessage(Component.literal("§b双生花与「" + target.getName().getString() + "」完全同频："
				+ (got.isEmpty() ? "只借得外形" : String.join("、", got) + "与外形")
				+ (effects > 0 ? "，抄来 " + effects + " 个状态效果" : "")
				+ (skills.isEmpty() ? "" : "，附带" + skillNames(skills))
				+ "。直到你与另一个生命重新缔结为止（理智 -" + cost + "）。"), true);
	}

	/** 每刻（由 onServerTick 直接调用）：蜘蛛爬墙 */
	public static void tickFast(ServerPlayer player, ReverbPlayerData data) {
		if (data == null || !data.activeReverbs.contains("shuang_sheng_hua")) {
			return;
		}
		if (!skillsOf(data).contains("climb")) {
			return;
		}
		if (!player.horizontalCollision || player.isInWater()) {
			return;
		}
		Vec3 v = player.getDeltaMovement();
		if (v.y >= 0.16D) {
			return;
		}
		player.setDeltaMovement(v.x, 0.16D, v.z);
		player.fallDistance = 0.0F;
		player.hurtMarked = true;
	}

	/** 每秒：同生共死判定 + 维持飞行 */
	public static void tick(ServerPlayer player, ReverbPlayerData data) {
		Set<String> skills = skillsOf(data);
		if (skills.contains("fly") && !player.getAbilities().mayfly) {
			setFlight(player, true);
		}
		Integer boundId = SanityManager.boundEntity().get(player.getUUID());
		if (boundId == null || !player.isAlive()) {
			return;
		}
		Entity bound = player.serverLevel().getEntity(boundId);
		if (!(bound instanceof LivingEntity le) || le.isAlive()) {
			return;
		}
		SanityManager.boundEntity().remove(player.getUUID());
		if (player.isCreative() || player.isSpectator() || player.isInvulnerable()) {
			player.displayClientMessage(Component.literal("§7双生花的另一半已经凋零，契约就此断绝。"), false);
			return;
		}
		player.displayClientMessage(Component.literal("§c双生花的另一半凋零，你随它一同坠入终焉。"), false);
		player.hurt(player.damageSources().magic(), Float.MAX_VALUE);
	}

	/** 回响结束 / 死亡 / 登出：整套归还，并解除共生绑定 */
	public static void clear(ServerPlayer player, ReverbPlayerData data) {
		if (player != null) {
			unapply(player, data);
			SanityManager.boundEntity().remove(player.getUUID());
		}
		if (data != null) {
			data.shuangCopyUntil = 0;
		}
	}

	// ==================== 内部 ====================

	/** 摘掉双生花这一层的全部效果：属性、状态效果、回响、飞行、外形 */
	private static void unapply(ServerPlayer player, ReverbPlayerData data) {
		clearTraits(player);
		clearCopiedEffects(player, data);
		clearCopiedReverbs(player, data);
		setFlight(player, false);
		if (data != null && MorphManager.ownedBy(data, "shuang_sheng_hua")) {
			MorphManager.clear(player, data);
		}
	}

	/** 摘掉复制来的五项属性 */
	private static void clearTraits(ServerPlayer player) {
		for (String key : KEYS) {
			AttributeInstance inst = attrs(player, key);
			if (inst != null) {
				inst.removeModifier(id(key));
			}
		}
		if (player.getHealth() > player.getMaxHealth()) {
			player.setHealth(player.getMaxHealth());
		}
	}

	/** 状态效果整套抄下来（含时长与等级），并记账以便归还 */
	private static int copyEffects(ServerPlayer player, ReverbPlayerData data, LivingEntity target) {
		int n = 0;
		for (MobEffectInstance inst : new ArrayList<>(target.getActiveEffects())) {
			Holder<MobEffect> effect = inst.getEffect();
			player.addEffect(new MobEffectInstance(effect, inst.getDuration(), inst.getAmplifier(),
					inst.isAmbient(), inst.isVisible(), inst.showIcon()));
			ResourceLocation key = BuiltInRegistries.MOB_EFFECT.getKey(effect.value());
			if (key != null && !data.shuangEffects.contains(key.toString())) {
				data.shuangEffects.add(key.toString());
			}
			n++;
		}
		return n;
	}

	/** 技能里需要「常驻挂上」的部分：飞行、火免、水下呼吸 */
	private static void applySkills(ServerPlayer player, ReverbPlayerData data) {
		Set<String> skills = skillsOf(data);
		if (skills.contains("fly")) {
			setFlight(player, true);
		}
		if (skills.contains("fire_immune")) {
			grantEffect(player, data, MobEffects.FIRE_RESISTANCE);
		}
		if (skills.contains("water_breath")) {
			grantEffect(player, data, MobEffects.WATER_BREATHING);
		}
	}

	/** 挂一个无限时长的被动效果，并记进复制账本 */
	private static void grantEffect(ServerPlayer player, ReverbPlayerData data, Holder<MobEffect> effect) {
		player.addEffect(new MobEffectInstance(effect, MobEffectInstance.INFINITE_DURATION, 0, false, false));
		ResourceLocation key = BuiltInRegistries.MOB_EFFECT.getKey(effect.value());
		if (key != null && !data.shuangEffects.contains(key.toString())) {
			data.shuangEffects.add(key.toString());
		}
	}

	/** 归还复制来的状态效果 */
	private static void clearCopiedEffects(ServerPlayer player, ReverbPlayerData data) {
		if (data == null || data.shuangEffects.isEmpty()) {
			return;
		}
		for (String key : new ArrayList<>(data.shuangEffects)) {
			ResourceLocation rl = ResourceLocation.tryParse(key);
			if (rl == null) {
				continue;
			}
			BuiltInRegistries.MOB_EFFECT.getHolder(rl).ifPresent(player::removeEffect);
		}
		data.shuangEffects.clear();
	}

	/**
	 * 归还「以前抄来的回响」+ 撤掉临时解锁。
	 *
	 * <p>v2.9.38 起不再复制回响，这里只作为<b>旧存档清账</b>保留：2.9.37 存档里可能还留着
	 * {@code shuangReverbs} 记录，升级后第一次换目标 / 关回响时顺手把那些回响摘掉，
	 * 免除「早就该消失却一直在生效」的残留。</p>
	 */
	private static void clearCopiedReverbs(ServerPlayer player, ReverbPlayerData data) {
		if (data == null) {
			return;
		}
		for (String rid : new ArrayList<>(data.shuangReverbs)) {
			if (data.activeReverbs.remove(rid)) {
				ReverbEffects.onDisable(player, data, rid);
			}
		}
		data.shuangReverbs.clear();
		for (String rid : new ArrayList<>(data.shuangTempUnlocked)) {
			data.unlocked.remove(rid);
		}
		data.shuangTempUnlocked.clear();
	}

	/** 目标属性值 − 玩家基础值，作为 ADD_VALUE 临时修饰符挂上去 */
	private static boolean copyOne(ServerPlayer player, LivingEntity target, Holder<Attribute> attr,
			String key) {
		AttributeInstance theirs = target.getAttribute(attr);
		AttributeInstance mine = player.getAttribute(attr);
		if (theirs == null || mine == null) {
			return false;
		}
		mine.removeModifier(id(key));
		double delta = theirs.getValue() - mine.getBaseValue();
		if (Math.abs(delta) < 1.0E-4D) {
			return false;
		}
		mine.addTransientModifier(new AttributeModifier(id(key), delta,
				AttributeModifier.Operation.ADD_VALUE));
		return true;
	}

	private static AttributeInstance attrs(ServerPlayer player, String key) {
		return switch (key) {
			case "max_health" -> player.getAttribute(Attributes.MAX_HEALTH);
			case "attack_damage" -> player.getAttribute(Attributes.ATTACK_DAMAGE);
			case "armor" -> player.getAttribute(Attributes.ARMOR);
			case "speed" -> player.getAttribute(Attributes.MOVEMENT_SPEED);
			case "knockback_resistance" -> player.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
			default -> null;
		};
	}

	private static ResourceLocation id(String key) {
		return ResourceLocation.fromNamespaceAndPath("shirizhongyan", "shuangsheng_" + key);
	}

	/**
	 * 准星目标：只认生物。
	 *
	 * <p>v2.9.38 去掉了「找不到生物时再看准星上有没有别的玩家」的兜底——那一段原本是为了抄对方的回响。
	 * 现在不抄回响，对玩家施展既拿不到外形（玩家没有可复制的模型）也拿不到任何独有内容，
	 * 留着只会让人以为「对着人放了却没反应」。</p>
	 */
	private static LivingEntity findTarget(ServerPlayer player) {
		return NuoYi.findLookTarget(player) instanceof LivingEntity le ? le : null;
	}

	// ==================== 技能表 ====================

	/** 当前形态拥有的技能集合（完全由「当前变形目标」派生，换目标即自动替换） */
	private static Set<String> skillsOf(ReverbPlayerData data) {
		if (data == null || !"shuang_sheng_hua".equals(data.morphSource)) {
			return Set.of();
		}
		return skillsOfPath(pathOf(data.morphType));
	}

	private static Set<String> skillsOfPath(String path) {
		Set<String> out = new LinkedHashSet<>();
		if (path.isEmpty()) {
			return out;
		}
		if (FLYERS.contains(path)) {
			out.add("fly");
		}
		if (CLIMBERS.contains(path)) {
			out.add("climb");
		}
		if (TELEPORTERS.contains(path)) {
			out.add("teleport");
		}
		if (BURNERS.contains(path)) {
			out.add("burn");
		}
		if (FIRE_IMMUNE.contains(path)) {
			out.add("fire_immune");
		}
		if (WATER_BREATHERS.contains(path)) {
			out.add("water_breath");
		}
		if ("iron_golem".equals(path)) {
			out.add("smash");
		}
		if ("creeper".equals(path)) {
			out.add("blast");
		}
		return out;
	}

	private static String skillNames(Set<String> skills) {
		Set<String> names = new LinkedHashSet<>();
		for (String s : skills) {
			names.add(switch (s) {
				case "fly" -> "「飞行」";
				case "climb" -> "「攀墙」";
				case "teleport" -> "「瞬移」";
				case "burn" -> "「附火」";
				case "fire_immune" -> "「抗火」";
				case "water_breath" -> "「水下呼吸」";
				case "smash" -> "「重击·挑飞」";
				case "blast" -> "「自爆」";
				default -> s;
			});
		}
		return String.join("", names);
	}

	private static String pathOf(String typeId) {
		if (typeId == null || typeId.isEmpty()) {
			return "";
		}
		ResourceLocation rl = ResourceLocation.tryParse(typeId);
		return rl == null ? "" : rl.getPath();
	}

	/** 飞行开关：滞空还开着、或玩家是创造/旁观时不收，避免两套系统互相打 */
	private static void setFlight(ServerPlayer player, boolean on) {
		if (!on) {
			ReverbPlayerData d = SanityManager.getData(player);
			boolean zhiKong = d != null && d.activeReverbs.contains("zhi_kong");
			if (zhiKong || player.isCreative() || player.isSpectator()) {
				return;
			}
		}
		player.getAbilities().mayfly = on;
		if (!on) {
			player.getAbilities().flying = false;
		}
		player.onUpdateAbilities();
	}
}
