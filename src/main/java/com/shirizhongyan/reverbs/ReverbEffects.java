package com.shirizhongyan.reverbs;

import com.shirizhongyan.advancement.Adv;
import com.shirizhongyan.sanity.MobReverbManager;
import com.shirizhongyan.sanity.ReverbPlayerData;
import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 全部回响的效果实现。
 * 瞬时回响：trigger() 一次性执行；持续回响：tick() 每秒驱动 + onDisable() 关闭副作用。
 * 第一批采用简化实现（详见交付说明），后续批次升级。
 */
public final class ReverbEffects {
	private ReverbEffects() {
	}

	// ==================== 瞬时回响 ====================

	/** 瞬时回响：返回是否实施成功（失败时不进入冷却、不消耗理智） */
	public static boolean trigger(ServerPlayer player, ReverbPlayerData data, String id) {
		ServerLevel level = player.serverLevel();
		return switch (id) {
			// 全部回响已持续化（O 键走持续开关），trigger 仅保留招灾被动检测入口
			case "zhao_zai" -> zhaoZaiAuto(player, level);
			default -> {
				player.displayClientMessage(Component.literal("§c此回响尚未成形。"), false);
				yield false;
			}
		};
	}

	/** 招灾：周围仇恨生物≥15 才触发，刷怪 30 秒；触发后立刻进入 60 秒冷却 */
	private static boolean zhaoZai(ServerPlayer player, ServerLevel level) {
		long now = level.getServer().getTickCount();
		Map<UUID, Long> cooldown = SanityManager.zhaoZaiCooldown();
		Long cd = cooldown.get(player.getUUID());
		if (cd != null && now < cd) {
			player.displayClientMessage(Component.literal("§c母神的恩泽尚未平复，招灾仍在沉睡（冷却中）。"), false);
			return false;
		}
		List<Mob> haters = level.getEntitiesOfClass(Mob.class,
				AABB.ofSize(player.position(), 32, 16, 32),
				m -> m.isAlive() && m.getTarget() == player);
		if (haters.size() < 10) {
			player.displayClientMessage(Component.literal("§c仇恨你的怪物尚不足 10 只（当前 " + haters.size() + "），灾厄不肯降临。"), false);
			return false;
		}
		SanityManager.zhaoZaiActiveUntil().put(player.getUUID(), now + 600);
		// 触发后立刻进入 60 秒倒计时（倒计时结束后才能再次触发）
		cooldown.put(player.getUUID(), now + 1200);
		spawnWave(player, level, 20);
		player.displayClientMessage(Component.literal("§4招灾降临！怪物自四面八方奔涌而来……（持续 30 秒）"), false);
		return true;
	}

	/** 招灾被动自动触发（招灾开启期间每时每刻检测）：触发刷怪；触发后立刻进入 60 秒冷却 */
	public static boolean zhaoZaiAuto(ServerPlayer player, ServerLevel level) {
		long now = level.getServer().getTickCount();
		Map<UUID, Long> cooldown = SanityManager.zhaoZaiCooldown();
		Long cd = cooldown.get(player.getUUID());
		if (cd != null && now < cd) {
			return false;
		}
		// 激活期内（30 秒刷怪窗口）不重复触发，避免反复播报刷屏
		Long active = SanityManager.zhaoZaiActiveUntil().get(player.getUUID());
		if (active != null && now < active) {
			return false;
		}
		SanityManager.zhaoZaiActiveUntil().put(player.getUUID(), now + 600);
		// 触发后立刻进入 60 秒倒计时（倒计时结束后才能再次触发）
		cooldown.put(player.getUUID(), now + 1200);
		spawnWave(player, level, 20);
		player.displayClientMessage(Component.literal("§4招灾降临！怪物自四面八方奔涌而来……（持续 30 秒）"), false);
		return true;
	}

	private static void spawnWave(ServerPlayer player, ServerLevel level, int count) {
		boolean nether = level.dimension() == net.minecraft.world.level.Level.NETHER;
		boolean end = level.dimension() == net.minecraft.world.level.Level.END;
		// 招灾刷出的怪物最多同时存在 25 个（tag 标记，死亡自然移除）
		for (int i = 0; i < count; i++) {
			long alive = level.getEntitiesOfClass(Mob.class,
					new net.minecraft.world.phys.AABB(player.getX() - 128, player.getY() - 128, player.getZ() - 128,
							player.getX() + 128, player.getY() + 128, player.getZ() + 128),
					m -> m.isAlive() && m.getTags().contains("srz_zhaozai")).size();
			if (alive >= 25) {
				return;
			}
			Mob mob;
			if (nether) {
				// 地狱：僵尸猪灵 / 猪灵蛮兵 / 猪灵 / 末影人（均对玩家有仇恨）
				mob = switch (player.getRandom().nextInt(4)) {
					case 0 -> net.minecraft.world.entity.EntityType.ZOMBIFIED_PIGLIN.create(level);
					case 1 -> net.minecraft.world.entity.EntityType.PIGLIN_BRUTE.create(level);
					case 2 -> net.minecraft.world.entity.EntityType.PIGLIN.create(level);
					default -> net.minecraft.world.entity.EntityType.ENDERMAN.create(level);
				};
			} else if (end) {
				// 末地：末影螨 / 末影人（对玩家有仇恨）
				mob = switch (player.getRandom().nextInt(2)) {
					case 0 -> net.minecraft.world.entity.EntityType.ENDERMITE.create(level);
					default -> net.minecraft.world.entity.EntityType.ENDERMAN.create(level);
				};
			} else {
				mob = switch (player.getRandom().nextInt(3)) {
					case 0 -> net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
					case 1 -> net.minecraft.world.entity.EntityType.SKELETON.create(level);
					default -> net.minecraft.world.entity.EntityType.SPIDER.create(level);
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
				y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) x, (int) z);
			}
			mob.moveTo(x, y, z, player.getRandom().nextFloat() * 360, 0);
			mob.setTarget(player);
			mob.addTag("srz_zhaozai");
			ZHAOZAI_SPAWN_TICK.put(mob.getId(), (long) level.getServer().getTickCount());
			level.addFreshEntity(mob);
		}
	}

	/** 招灾刷出的怪物按类型装备武器（猪灵金剑/弩、猪灵蛮兵金斧、骷髅弓、僵尸猪灵金剑） */
	private static void equipWaveMob(Mob mob) {
		net.minecraft.world.entity.EntityType<?> t = mob.getType();
		if (t == net.minecraft.world.entity.EntityType.SKELETON) {
			mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
					new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BOW));
		} else if (t == net.minecraft.world.entity.EntityType.PIGLIN) {
			mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
					new net.minecraft.world.item.ItemStack(mob.getRandom().nextBoolean()
							? net.minecraft.world.item.Items.GOLDEN_SWORD : net.minecraft.world.item.Items.CROSSBOW));
		} else if (t == net.minecraft.world.entity.EntityType.PIGLIN_BRUTE) {
			mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
					new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_AXE));
		} else if (t == net.minecraft.world.entity.EntityType.ZOMBIFIED_PIGLIN) {
			mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,
					new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_SWORD));
		}
	}

	/** 嫁祸：仇恨转移给附近血量最高实体，自身虚弱 10 秒 */
	private static boolean jiaHuo(ServerPlayer player, ServerLevel level) {
		List<Mob> haters = level.getEntitiesOfClass(Mob.class,
				AABB.ofSize(player.position(), 24, 16, 24),
				m -> m.isAlive() && m.getTarget() == player);
		if (haters.isEmpty()) {
			player.displayClientMessage(Component.literal("§c没有仇恨你的怪物，嫁祸无处施展。"), false);
			return false;
		}
		List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(player.position(), 24, 16, 24),
				e -> e.isAlive() && e != player && !(e instanceof Mob m && m.getTarget() == player));
		LivingEntity target = candidates.stream()
				.max(Comparator.comparingDouble(LivingEntity::getHealth)).orElse(null);
		if (target == null) {
			player.displayClientMessage(Component.literal("§c附近没有可供嫁祸的实体。"), false);
			return false;
		}
		for (Mob hater : haters) {
			hater.setTarget(target);
		}
		player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 160, 0));
		player.displayClientMessage(Component.literal("§b嫁祸成功！" + target.getName().getString() + " 承接了怪物的仇恨（你陷入 8 秒虚弱）。"), false);
		return true;
	}

	/** 爆闪：半径 10 格怪物定身 5 秒，并失去对玩家/生物的仇恨（周围无生物时不触发） */
	private static boolean baoShan(ServerPlayer player, ServerLevel level) {
		List<Mob> mobs = level.getEntitiesOfClass(Mob.class,
				AABB.ofSize(player.position(), 20, 16, 20), m -> m.isAlive());
		if (mobs.isEmpty()) {
			player.displayClientMessage(Component.literal("§c周围空无一物，爆闪无从绽放。"), false);
			return false;
		}
		for (Mob m : mobs) {
			m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 9));
			if (m instanceof Mob mob) { mob.setTarget(null);
			mob.setLastHurtByMob(null); }
		}
		player.displayClientMessage(Component.literal("§b爆闪！" + mobs.size() + " 只怪物被定在原地，仇恨烟消云散。"), false);
		return true;
	}

	/** 疯长：范围内生物定住 20 秒（周围无生物时不触发） */
	private static boolean fengZhang(ServerPlayer player, ServerLevel level) {
		List<Mob> mobs = level.getEntitiesOfClass(Mob.class,
				AABB.ofSize(player.position(), 24, 16, 24), m -> m.isAlive());
		if (mobs.isEmpty()) {
			player.displayClientMessage(Component.literal("§c周围空无一物，疯长无从滋生。"), false);
			return false;
		}
		for (Mob m : mobs) {
			m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 400, 9));
		}
		player.displayClientMessage(Component.literal("§b疯长！草木疯长，" + mobs.size() + " 个生物被牢牢缠住。"), false);
		return true;
	}

	/** 离析：抹除最近生物。成功：每 4 点血理智 +1（封顶 500）；失败：消耗理智 -10，且不进入冷却 */
	private static boolean liXi(ServerPlayer player, ReverbPlayerData data, ServerLevel level) {
		List<Mob> mobs = level.getEntitiesOfClass(Mob.class,
				AABB.ofSize(player.position(), 12, 12, 12), m -> m.isAlive());
		if (mobs.isEmpty()) {
			data.sanity = Math.max(0, data.sanity - 10);
			player.displayClientMessage(Component.literal("§c离析落空：附近没有可抹除的生灵，理智流失 10 点。"), false);
			return false;
		}
		Mob target = mobs.get(0);
		String name = target.getName().getString();
		int gain = (int) Math.ceil(target.getHealth() / 4.0);
		data.sanity = Math.min(SanityManager.MAX_SANITY, data.sanity + gain);
		target.discard();
		player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0));
		player.displayClientMessage(Component.literal("§4离析！" + name + " 被抹除，理智 +" + gain + "。"), false);
		return true;
	}

	/** 惊雷：范围雷电重击（大幅强化），自身受伤+20% 持续 10 秒（周围无生物时不触发） */
	private static boolean jingLei(ServerPlayer player, ServerLevel level) {
		List<Mob> mobs = level.getEntitiesOfClass(Mob.class,
				AABB.ofSize(player.position(), 24, 16, 24), m -> m.isAlive());
		if (mobs.isEmpty()) {
			player.displayClientMessage(Component.literal("§c周围空无一物，惊雷无从落下。"), false);
			return false;
		}
		for (Mob m : mobs) {
			m.hurt(m.damageSources().lightningBolt(), 20.0f);
		}
		SanityManager.setJingLeiDebuff(player, level.getServer().getTickCount() + 200);
		player.displayClientMessage(Component.literal("§b惊雷炸响！" + mobs.size() + " 只怪物被天雷贯穿（此后 10 秒你承受更多伤害）。"), false);
		return true;
	}

	/** 入梦：半径 20 格生物各 1/3 概率禁锢 20 秒（受击解除在伤害事件中处理；周围无生物时不触发） */
	private static boolean ruMeng(ServerPlayer player, ServerLevel level) {
		List<Mob> mobs = level.getEntitiesOfClass(Mob.class,
				AABB.ofSize(player.position(), 40, 20, 40), m -> m.isAlive());
		if (mobs.isEmpty()) {
			player.displayClientMessage(Component.literal("§c周围空无一物，入梦无从编织。"), false);
			return false;
		}
		int count = 0;
		for (Mob m : mobs) {
			if (player.getRandom().nextInt(3) == 0) {
				m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 400, 9));
				m.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 400, 0));
				count++;
			}
		}
		player.displayClientMessage(Component.literal("§b入梦……" + count + " 个生物坠入梦魇（20 秒）。"), false);
		return true;
	}

	/** 无垢：清除自身所有负面效果（无负面效果时不触发） */
	private static boolean wuGou(ServerPlayer player) {
		int removed = 0;
		for (MobEffectInstance inst : new ArrayList<>(player.getActiveEffects())) {
			if (inst.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
				player.removeEffect(inst.getEffect());
				removed++;
			}
		}
		if (removed == 0) {
			player.displayClientMessage(Component.literal("§c你周身洁净，无垢无需施展。"), false);
			return false;
		}
		player.displayClientMessage(Component.literal("§b无垢！" + removed + " 个负面效果被涤荡一空。"), false);
		return true;
	}

	/** 寒冰（瞬时）：瞬间冻结周围生物（减速 30 秒），周围无生物时不触发 */
	private static boolean hanBing(ServerPlayer player, ServerLevel level) {
		List<Mob> mobs = level.getEntitiesOfClass(Mob.class,
				AABB.ofSize(player.position(), 40, 20, 40), m -> m.isAlive());
		if (mobs.isEmpty()) {
			player.displayClientMessage(Component.literal("§c周围空无一物，寒冰无从绽放。"), false);
			return false;
		}
		for (Mob m : mobs) {
			m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 600, 3));
		}
		player.displayClientMessage(Component.literal("§b寒冰绽放！" + mobs.size() + " 个生物被凛冽寒气冻结（减速 30 秒）。"), false);
		return true;
	}

	// ==================== 持续回响 ====================

	public static void tick(ServerPlayer player, ReverbPlayerData data, String id) {
		ServerLevel level = player.serverLevel();
		switch (id) {
			case "qiao_wu" -> qiaoWu(player);
			case "tian_xing_jian" -> tianXingJian(player, data);
			case "shuang_sheng_hua" -> {
				shuangShengHua(player, level);
				ShuangShengHua.tick(player, data);
			}
			case "ju_hua" -> juHua(player);
			case "bu_mie" -> buMie(player);
			case "dian_ren" -> dianRen(player, level);
			case "ying_hua" -> yingHua(player);
			case "man_li" -> manLi(player);
			case "jing_lei" -> jingLeiTick(player, data, level);
			case "jia_huo" -> jiaHuoTick(player, data, level);
			case "bao_shan" -> baoShanTick(player, data, level);
			case "feng_zhang" -> fengZhangTick(player, data, level);
			case "li_xi" -> liXiTick(player, data, level);
			case "ru_meng" -> ruMengTick(player, data, level);
			case "wu_gou" -> wuGouTick(player, data, level);
			case "han_bing" -> hanBingTick(player, data, level);
			case "zhi_yu" -> zhiYuTick(player, data, level);
			case "zhi_fu" -> ZhiFu.tick(player, data);
			case "zhi_kong" -> ZhiKong.tick(player);
			case "hua_xing" -> HuaXing.tick(player, data);
			case "chi_yan" -> ChiYan.tick(player, level);
			case "po_wan_fa" -> { }
			case "bao_ran" -> { }
			case "nuo_yi" -> { } // 牵引每刻驱动，见 SanityManager.onServerTick → NuoYi.tick
			case "duo_hun" -> { } // 夺魂每刻驱动，见 SanityManager.onServerTick → DuoXinPo.tick
			case "ling_shi" -> lingShiTick(player, level);
			default -> { }
		}
	}

	/**
	 * 灵视（持续）：每秒扫一遍半径 32 格内的生灵。
	 *
	 * <p>这里只做两件慢活：续夜视，以及给还没掷过「天生是否带残响」的生物补掷一次——
	 * 存档里的老怪是在这套机制之前生成的，光靠 {@code ENTITY_LOAD} 可能早就错过了，
	 * 于是玩家开了灵视却一只带残响的都找不到。</p>
	 *
	 * <p>行动栏上那行「周围几只、其中几只带残响」不在这里刷：见 {@link #lingShiHud}，
	 * 它由玩家 tick 每 0.5 秒直接驱动。{@code tickCount % 40} 那种写法会被这个
	 * 「每秒才调一次」的入口再卡一道，实际两秒才动一格。</p>
	 */
	private static void lingShiTick(ServerPlayer player, ServerLevel level) {
		// 夜视：眼睛被「打开」了，暗处也该看得清。
		// 只有当玩家身上没有更长的夜视时才续——否则会把人家自己喝的 8 分钟药水压成 15 秒。
		MobEffectInstance night = player.getEffect(MobEffects.NIGHT_VISION);
		if (night == null || night.getDuration() < 100) {
			player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 300, 0, false, false, false));
		}

		// 给还没掷过「天生是否带残响」的生物补掷一次——存档里的老怪是在这套机制之前生成的，
		// 光靠 ENTITY_LOAD 可能早就错过了，于是玩家开了灵视却一只带残响的都找不到。
		double r2 = 32.0 * 32.0;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(player.position(), 68, 68, 68),
				e -> e != player && e.isAlive() && !(e instanceof ServerPlayer)
						&& e.distanceToSqr(player) <= r2)) {
			MobReverbManager.rollIfNeeded(e);
		}
	}

	/**
	 * 灵视面板：行动栏上那行「周围 N 只生灵，其中 M 只带着残响」。
	 *
	 * <p>独立成一个方法，是为了按 0.5 秒的节奏刷——原先它挤在「每秒一次的持续回响」里，
	 * 又被 {@code tickCount % 40} 卡一道，数字实际两秒才动一下；刚给一只怪喂了回响、
	 * 或者刚砍死一只，玩家要盯两秒才看到数字变，看起来就像根本没在更新。</p>
	 *
	 * <p>统计口径不变：32 格内、不含自己、不含其他玩家（玩家头上的回响另有名牌）。
	 * 「带着残响」指身上有任何一种回响，不一定正在激荡——这行字是用来找猎物的。</p>
	 */
	public static void lingShiHud(ServerPlayer player) {
		ServerLevel level = player.serverLevel();
		double r2 = 32.0 * 32.0;
		List<LivingEntity> mobs = level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(player.position(), 68, 68, 68),
				e -> e != player && e.isAlive() && !(e instanceof ServerPlayer)
						&& e.distanceToSqr(player) <= r2);
		int with = 0;
		for (LivingEntity e : mobs) {
			if (MobReverbManager.hasReverb(e)) {
				with++;
			}
		}
		player.displayClientMessage(Component.literal(
				"§b灵视 §8· §7周围 §f" + mobs.size() + " §7只生灵，其中 §b"
						+ with + " §7只带着残响"), true);
	}

	/**
	 * 惊雷（持续）：每秒对周围 24 格生物 25% 概率雷击；每命中一只额外扣 5 理智。
	 *
	 * <p>「理智越低伤害越高」不是一句宣传语：满理智时雷落在 10~30，理智见底时抬到 30~50，
	 * 整体仍压在原定的 10~50 区间内。所以理智越接近崩塌，这一手越像真的天罚。</p>
	 */
	private static void jingLeiTick(ServerPlayer player, ReverbPlayerData data, ServerLevel level) {
		int max = Math.max(1, data.sanityMax);
		float low = 1.0f - Math.min(1.0f, Math.max(0, data.sanity) / (float) max);
		int floor = Math.round(10.0f + 20.0f * low);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(player.position(), 24, 16, 24),
				en -> en.isAlive() && en != player)) {
			if (e.getRandom().nextFloat() < 0.25f) {
				e.hurt(player.damageSources().lightningBolt(), floor + e.getRandom().nextInt(21));
				SanityManager.spendExtra(player, 5);
				level.playSound(null, e.getX(), e.getY(), e.getZ(),
						net.minecraft.sounds.SoundEvents.LIGHTNING_BOLT_THUNDER,
						net.minecraft.sounds.SoundSource.WEATHER, 1.0f, 1.0f);
			}
		}
	}

	/** 嫁祸（持续）：每秒对周围 16 格仇恨你的生物 25% 概率转移仇恨给附近血量最高实体；每转移一只扣 5 理智 */
	private static void jiaHuoTick(ServerPlayer player, ReverbPlayerData data, ServerLevel level) {
		List<Mob> haters = level.getEntitiesOfClass(Mob.class,
				AABB.ofSize(player.position(), 32, 16, 32),
				m -> m.isAlive() && m.getTarget() == player);
		if (haters.isEmpty()) {
			return;
		}
		List<LivingEntity> candidates = level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(player.position(), 32, 16, 32),
				e -> e.isAlive() && e != player && !(e instanceof Mob m && m.getTarget() == player));
		LivingEntity scapegoat = candidates.stream()
				.max(Comparator.comparingDouble(LivingEntity::getHealth)).orElse(null);
		if (scapegoat == null) {
			return;
		}
		for (Mob h : haters) {
			if (h.getRandom().nextFloat() < 0.25f) {
				h.setTarget(scapegoat);
				SanityManager.spendExtra(player, 5);
			}
		}
	}

	/** 爆闪（持续）：每秒 25% 概率定身周围生物 5 秒 + 清除仇恨（已有减速的不重复施加、不扣理智）；每命中一只扣 5 理智 */
	/** 下一次可以闪的时刻（爆闪是「每 2 秒闪一下」，不是每秒软控） */
	private static final Map<UUID, Integer> BAO_SHAN_NEXT = new HashMap<>();

	/**
	 * 爆闪：<b>打断</b>，不是减速。
	 *
	 * <p>每 40 tick 自动闪一次：半径 12 格内所有生物失明 3 秒、正在使用的物品被打断
	 * （喝药 / 拉弓 / 举盾）、目标清零，并僵直 1 秒。闪完就结束了，它们会重新锁定你——
	 * 所以这一手用来脱战、用来打断围攻，而「一直黏着」的持续减速不再给它。</p>
	 */
	private static void baoShanTick(ServerPlayer player, ReverbPlayerData data, ServerLevel level) {
		int now = (int) level.getGameTime();
		Integer next = BAO_SHAN_NEXT.get(player.getUUID());
		if (next != null && now < next) {
			return;
		}
		BAO_SHAN_NEXT.put(player.getUUID(), now + 40);

		double r2 = 12.0 * 12.0;
		for (LivingEntity m : level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(player.position(), 26, 16, 26),
				en -> en.isAlive() && en != player && en.distanceToSqr(player) <= r2)) {
			m.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 0));
			m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 20, 9, false, false));
			if (m instanceof Mob mob) {
				mob.setTarget(null);
				mob.setLastHurtByMob(null);
			}
			// 打断正在做的事：喝药、拉弓、举盾都会被这一下打回原形
			m.stopUsingItem();
			level.sendParticles(ParticleTypes.END_ROD,
					m.getX(), m.getY() + m.getBbHeight() * 0.8, m.getZ(), 3, 0.2, 0.2, 0.2, 0.01);
		}
		level.sendParticles(ParticleTypes.FLASH,
				player.getX(), player.getY() + 1.4, player.getZ(), 1, 0, 0, 0, 0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 2.0f, 1.7f);
		SanityManager.spendExtra(player, 6);
	}

	/**
	 * 疯长（持续）：保留原有的「每秒 25% 概率定身周围生物」；
	 * V1.2 第 8 条新增：每秒对以玩家为中心 3×3×3 范围的方块施加一次骨粉效果
	 * （作物催熟、草方块蔓延、树苗催生等，不可催熟的方块自然跳过，不额外扣理智）。
	 */
	/**
	 * 疯长：<b>改造地形</b>，不是减速。
	 *
	 * <p>交给 {@link FengZhang}：每秒按距离由近到远，取周围最多 10 只生物，
	 * 在它们脚下长矮草 / 蕨 / 甜浆果丛（有依托时是藤蔓）；站在上面的生物每秒掉 2 点血并减速。
	 * 敌人绕开植株就不受影响——这一手决定的是「在哪打」，不是「谁被削弱」。</p>
	 */
	private static void fengZhangTick(ServerPlayer player, ReverbPlayerData data, ServerLevel level) {
		FengZhang.tickPlayer(player, level);

		// 骨粉照旧：脚下 3×3×3 的作物还要催熟（这是「生长」的本来面目）
		ItemStack meal = new ItemStack(Items.BONE_MEAL);
		BlockPos center = player.blockPosition();
		for (int dy = -1; dy <= 1; dy++) {
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					BlockPos pos = center.offset(dx, dy, dz);
					BlockState st = level.getBlockState(pos);
					if (st.isAir() || st.hasBlockEntity() || !level.isLoaded(pos)) {
						continue;
					}
					try {
						BoneMealItem.growCrop(meal, level, pos);
					} catch (Throwable ignored) {
						// 某些模组的方块不接受骨粉，单格失败不影响其它格
					}
				}
			}
		}
	}

	/** 天行健恢复失明进度（UUID → 已累计秒数） */
	private static final java.util.Map<java.util.UUID, Integer> TXJ_BLIND_RECOVER = new java.util.HashMap<>();
	/** 招灾刷出怪物的生成 tick（实体 id → 生成 tick；供过期自动消散） */
	private static final java.util.Map<Integer, Long> ZHAOZAI_SPAWN_TICK = new java.util.HashMap<>();

	/** 玩家登出：清理该玩家在回响效果层的全部状态（供 SanityManager 登出事件调用） */
	public static void onLogout(java.util.UUID uid) {
		TXJ_BLIND_RECOVER.remove(uid);
		ZhiFu.onLogout(uid);
		NuoYi.onLogout(uid);
		DuoXinPo.onLogout(uid);
		ZhuNeng.onLogout(uid);
	}

	/** 查询招灾怪物生成 tick */
	public static Long zhaoZaiSpawnTick(int entityId) {
		return ZHAOZAI_SPAWN_TICK.get(entityId);
	}

	/** 移除招灾怪物计时条目 */
	public static void zhaoZaiSpawnRemove(int entityId) {
		ZHAOZAI_SPAWN_TICK.remove(entityId);
	}

	/** 离析（持续）：准星对准的生物被高亮标记并立即抹除；抹除消耗理智 = 生物血量/4（每 4 血扣 1）；理智不足则不抹除、不扣理智 */
	private static void liXiTick(ServerPlayer player, ReverbPlayerData data, ServerLevel level) {
		net.minecraft.world.phys.Vec3 eye = player.getEyePosition();
		net.minecraft.world.phys.Vec3 look = player.getLookAngle().scale(30);
		net.minecraft.world.phys.AABB box = new net.minecraft.world.phys.AABB(eye, eye.add(look)).inflate(2.5);
		LivingEntity target = null;
		double best = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box,
				en -> en.isAlive() && en != player)) {
			net.minecraft.world.phys.Vec3 to = e.getEyePosition().subtract(eye);
			double d = to.length();
			if (d < best && to.normalize().dot(player.getLookAngle()) > 0.85) {
				best = d;
				target = e;
			}
		}
		if (target != null) {
			// 高亮标记：白金色轮廓，提示这只生物将被抹除
			target.addEffect(new MobEffectInstance(MobEffects.GLOWING, 25, 0));
			// 新特性「离析 × 不灭」：若对准的是拥有不灭回响（生效中）的玩家，
			// 双方同时大量流失理智，不灭一方消耗最快（先被耗尽）；期间不抹除目标
			if (target instanceof ServerPlayer tp) {
				ReverbPlayerData tData = SanityManager.getData(tp);
				if (tData.activeReverbs.contains("bu_mie")) {
					data.sanity -= 10;      // 离析方：每秒 -10
					tData.sanity -= 25;     // 不灭方：每秒 -25，理智最快耗尽
					player.displayClientMessage(Component.literal("§4离析锁定了「不灭」的持有者——双方理智急速流失，不灭正被最快耗尽！"), false);
					tp.displayClientMessage(Component.literal("§4你的「不灭」被离析锁定，理智正以极速流失！"), false);
					return;
				}
				// 抹除玩家：固定消耗 150 理智（不足则扣到 0，最低 0）；
				// 必须用 kill() 走正常死亡流程——绝不能对玩家 discard()（会把玩家实体从世界移除而不断开连接，造成"幽灵卡死"无法互动）
				int cost = Math.min(150, data.sanity);
				data.sanity -= cost;
				// 特判：Avaritia 无尽套（无尽贪婪）4 件齐穿会免疫一切死亡（其 ALLOW_DEATH 拦截除自身无限伤害外的所有死亡）。
				// 离析之力先崩解其 1 件护甲（头盔，掉落而非销毁），使免死失效后再处决
				if (wearingAvaritiaInfinity(tp)) {
					net.minecraft.world.item.ItemStack helm = tp.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
					if (!helm.isEmpty()) {
						net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(
								level, tp.getX(), tp.getY() + 0.5, tp.getZ(), helm);
						drop.setPickUpDelay(10);
						level.addFreshEntity(drop);
						tp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, net.minecraft.world.item.ItemStack.EMPTY);
					}
					tp.displayClientMessage(Component.literal("§5你的无尽护甲在离析之力下崩解脱落！"), false);
				}
				double dx = tp.getX(), dy = tp.getY(), dz = tp.getZ();
				tp.kill();
				level.playSound(null, dx, dy, dz,
						net.minecraft.sounds.SoundEvents.WITHER_DEATH,
						net.minecraft.sounds.SoundSource.HOSTILE, 1.0f, 1.2f);
				player.displayClientMessage(Component.literal("§5离析崩解了目标的灵魂，其存在被彻底抹去……"), false);
				return;
			}
			// 抹除生物：消耗理智 = 每 2 点血（1 颗心）扣 2 点理智；当前理智不足则不抹除、不扣理智
			int cost = (int) Math.ceil(target.getHealth() / 2.0) * 2;
			if (data.sanity < cost) {
				return;
			}
			data.sanity -= cost;
			// discard() 直接移除实体（不受 BOSS 免疫 / 复活机制影响）
			double dx = target.getX(), dy = target.getY(), dz = target.getZ();
			target.discard();
			level.playSound(null, dx, dy, dz,
					net.minecraft.sounds.SoundEvents.WITHER_DEATH,
					net.minecraft.sounds.SoundSource.HOSTILE, 1.0f, 1.2f);
			// 成就「一个白衣医者的思量……」：离析生物（需同时离析过方块）
			com.shirizhongyan.advancement.Adv.onLiXiMob(player);
		}
	}

	/** 检测玩家是否 4 件齐穿 Avaritia 无尽套（无尽贪婪）：齐穿时该 mod 会免疫一切死亡 */
	private static boolean wearingAvaritiaInfinity(ServerPlayer p) {
		return isAvaritiaInfinitySlot(p, net.minecraft.world.entity.EquipmentSlot.HEAD, "avaritia:infinity_helmet")
				&& isAvaritiaInfinitySlot(p, net.minecraft.world.entity.EquipmentSlot.CHEST, "avaritia:infinity_chestplate")
				&& isAvaritiaInfinitySlot(p, net.minecraft.world.entity.EquipmentSlot.LEGS, "avaritia:infinity_leggings")
				&& isAvaritiaInfinitySlot(p, net.minecraft.world.entity.EquipmentSlot.FEET, "avaritia:infinity_boots");
	}

	private static boolean isAvaritiaInfinitySlot(ServerPlayer p, net.minecraft.world.entity.EquipmentSlot slot, String itemId) {
		net.minecraft.world.item.ItemStack st = p.getItemBySlot(slot);
		if (st.isEmpty()) {
			return false;
		}
		return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).toString().equals(itemId);
	}

	/** 入梦（持续）：每秒 25% 概率禁锢周围生物 15 秒（已有减速效果的不重复施加、不扣理智）；每命中一只扣 5 理智 */
	/**
	 * 入梦：<b>定点让人睡过去</b>，不是范围减速。
	 *
	 * <p>交给 {@link RuMeng}：每秒补位，最多同时睡 5 只；睡着期间原版 AI 直接停摆。
	 * 一打就醒、醒来仇恨挂到动手的人身上。数量给足了，但每次只睡「最近的那几只」，
	 * 所以它是「先摘掉几个再打剩下的」，不是一键清场。</p>
	 */
	private static void ruMengTick(ServerPlayer player, ReverbPlayerData data, ServerLevel level) {
		RuMeng.tick(player, level);
	}

	/**
	 * 无垢（持续）：每秒清掉自身 1 个负面（4 点理智）；
	 * 同时替周围 8 格内「没把你当攻击目标」的生物各清 1 个（每只 2 点，每秒最多 3 只）。
	 *
	 * <p>为什么带这一层：无垢的名字是「不染」，它不该只把自己洗干净。
	 * 站在牛群、村民、自己养的狼中间开一次，周围的污浊一并退去——
	 * 但它有边界：把你当猎物的那种，不救。</p>
	 */
	private static void wuGouTick(ServerPlayer player, ReverbPlayerData data, ServerLevel level) {
		if (cleanseOneHarmful(player)) {
			SanityManager.spendExtra(player, 4);
		}
		List<LivingEntity> allies = level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(player.position(), 16, 12, 16),
				e -> e != player && e.isAlive() && e.distanceToSqr(player) <= 64.0
						&& !(e instanceof ServerPlayer)
						&& !(e instanceof Mob m && m.getTarget() == player));
		int cleansed = 0;
		for (LivingEntity ally : allies) {
			if (cleansed >= 3) {
				break;
			}
			if (cleanseOneHarmful(ally)) {
				SanityManager.spendExtra(player, 2);
				cleansed++;
			}
		}
	}

	/** 清掉一个负面效果；没有就返回 false（不扣理智、不广播） */
	private static boolean cleanseOneHarmful(LivingEntity entity) {
		for (MobEffectInstance inst : new ArrayList<>(entity.getActiveEffects())) {
			if (inst.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
				entity.removeEffect(inst.getEffect());
				return true;
			}
		}
		return false;
	}

	/** 寒冰（持续）：每秒 25% 概率对周围生物施加 3 秒减速（已有减速的不重复施加、不扣理智；理智越低减速越强）；减速结束后才会概率重新获得；每只扣 2 理智 */
	/**
	 * 寒冰：<b>真冻上</b>，不是减速。
	 *
	 * <p>改用原版冻结机制（{@code setTicksFrozen}）：冻实之后移速大减、周期性受冻结伤害，
	 * 而且和「缓慢」是完全独立的两条链——不会再和前三个回响抢同一个效果。
	 * 范围从 40 收到 16：它该是「拖住近身的一片」，不是覆盖半个战场。</p>
	 */
	private static void hanBingTick(ServerPlayer player, ReverbPlayerData data, ServerLevel level) {
		double r2 = 16.0 * 16.0;
		for (LivingEntity m : level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(player.position(), 34, 20, 34),
				en -> en.isAlive() && en != player && en.canFreeze() && en.distanceToSqr(player) <= r2)) {
			if (m.getRandom().nextFloat() >= 0.25f) {
				continue;
			}
			int target = m.getTicksRequiredToFreeze() + 100;
			if (m.getTicksFrozen() < target) {
				m.setTicksFrozen(target);
			}
			level.sendParticles(ParticleTypes.SNOWFLAKE,
					m.getX(), m.getY() + m.getBbHeight() * 0.6, m.getZ(), 6, 0.25, 0.3, 0.25, 0.01);
			SanityManager.spendExtra(player, 2);
		}
	}

	/**
	 * 治愈（持续）：回响期间一直生效——周围 8 格内「没把你当攻击目标」的生物每秒刷新生命恢复 III；
	 * 同时每秒推进一格自身阴翳：双盲 → 单盲 → 重见光明；眼睛复原后，改为每秒讨回 1 次已用的攫取次数。
	 */
	private static void zhiYuTick(ServerPlayer player, ReverbPlayerData data, ServerLevel level) {
		// 治愈之光：半径 8 格内——自己、所有玩家、以及不把你当猎物的生物（牛羊村民这类
		// 非敌对生物全在内）都吃得到生命恢复 II。旧实现把自己和玩家都排除在外，
		// 于是「开了治愈反而不回血」。
		player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 41, 1, true, false, true));
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(player.position(), 16, 12, 16),
				en -> en.isAlive() && en != player && !(en instanceof Mob m && m.getTarget() == player))) {
			e.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 41, 1, true, false, true));
		}

		boolean changed = false;
		if (data.blindSide != 0) {
			if (data.blindSide == 3) {
				data.blindSide = player.getRandom().nextBoolean() ? 1 : 2;
				player.displayClientMessage(Component.literal("§a治愈之光驱散一侧阴翳……还有一只眼仍陷黑暗。"), false);
			} else {
				data.blindSide = 0;
				data.halfBlind = false;
				player.displayClientMessage(Component.literal("§a最后一片阴翳散去，你重见光明！"), false);
			}
			changed = true;
		} else if (data.totalSac > 0) {
			data.totalSac--;
			player.displayClientMessage(Component.literal("§a治愈替你讨回了 1 次攫取——黑暗中又多了一次机会。"), false);
			changed = true;
		}
		if (changed) {
			SanityManager.syncState(player, data);
		}
	}

	/**
	 * 持续回响开启瞬间的一次性效果。
	 * 寒冰：开启时一次性给周围生物施加长时间减速，不再每秒刷新。
	 */
	public static void onEnable(ServerPlayer player, ReverbPlayerData data, String id) {
		Adv.onReverbEnable(player);
		// 记下入栏时刻：互斥对万一撞上时，靠它分辨谁是后到的
		SanityManager.stampReverb(player, data, id);
		// 寒冰已改为瞬时回响，不再走持续回响开启逻辑
		switch (id) {
			case "yuan_wu" -> YuanWu.onEnable(player);
			case "wang_you" -> WangYou.onEnable(player, data);
			case "zhi_fu" -> ZhiFu.onEnable(player, data);
			case "nuo_yi" -> NuoYi.onEnable(player);
			case "duo_hun" -> DuoXinPo.onEnable(player);
			case "zhu_neng" -> ZhuNeng.onEnable(player, data);
			case "yue_qian" -> YueQian.onEnable(player, data);
			case "zhi_kong" -> ZhiKong.onEnable(player);
			case "chi_yan" -> ChiYan.onEnable(player);
			// 不灭：每一轮开启都是新的身体，疼从零开始算
			case "bu_mie" -> {
				data.buMieDamage = 0;
				data.buMieKillPending = false;
			}
			default -> { }
		}
	}

	public static void onDisable(ServerPlayer player, ReverbPlayerData data, String id) {
		onDisable(player, data, id, false);
	}

	/**
	 * 关闭单个回响。{@code dispelled = true} 表示被「破万法」强行破除：
	 * 效果与主动平息完全一致（该收的收回、该散的散掉），
	 * 唯一区别是忘忧要一次偿还账上的<strong>全部</strong>伤害，而不是一半。
	 */
	public static void onDisable(ServerPlayer player, ReverbPlayerData data, String id, boolean dispelled) {
		switch (id) {
			case "yuan_wu" -> YuanWu.onDisable(player);
			case "wang_you" -> WangYou.onDisable(player, data, dispelled);
			case "zhi_fu" -> ZhiFu.onDisable(player, data);
			case "nuo_yi" -> NuoYi.onDisable(player);
			case "duo_hun" -> DuoXinPo.onDisable(player);
			case "zhu_neng" -> ZhuNeng.onDisable(player, data);
			case "yue_qian" -> YueQian.onDisable(player, data);
			case "zhao_zai" -> {
				// 关闭招灾：立即结束刷怪期（不再吸引仇恨、不再刷怪）
				SanityManager.zhaoZaiActiveUntil().remove(player.getUUID());
			}
			case "qiao_wu" -> {
				// 巧物为纯增益回响：关闭无任何负面副作用
			}
			case "ju_hua" -> {
				// 关闭巨化：移除体型与攻击范围修饰符
				net.minecraft.world.entity.ai.attributes.AttributeInstance scale =
						player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
				if (scale != null) {
					scale.removeModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shirizhongyan", "giant_scale"));
				}
				net.minecraft.world.entity.ai.attributes.AttributeInstance range =
						player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE);
				if (range != null) {
					range.removeModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shirizhongyan", "giant_range"));
				}
			}
			case "ying_hua" -> {
				// 关闭硬化：移除护甲加成
				net.minecraft.world.entity.ai.attributes.AttributeInstance armor =
						player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR);
				if (armor != null) {
					armor.removeModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shirizhongyan", "hardening_armor"));
				}
			}
			case "shuang_sheng_hua" -> {
				SanityManager.boundEntity().remove(player.getUUID());
				ShuangShengHua.clear(player, data);
			}
			case "zhi_kong" -> ZhiKong.onDisable(player);
			case "hua_xing" -> HuaXing.clear(player, data);
			case "feng_zhang" -> FengZhang.cleanup(player.getUUID());
			case "ru_meng" -> RuMeng.wakeAll(player.getUUID());
			case "bao_shan" -> BAO_SHAN_NEXT.remove(player.getUUID());
			case "ling_shi" -> {
				// 只撤自己续的那份（300 tick 以内）；玩家自己喝的夜视动辄几分钟，不碰
				MobEffectInstance night = player.getEffect(MobEffects.NIGHT_VISION);
				if (night != null && night.getDuration() <= 320) {
					player.removeEffect(MobEffects.NIGHT_VISION);
				}
			}
			case "bu_mie" -> {
				// 平息不灭：疼账随之作废。
				// 注意不能在这里把 sacCharges 重置成 2——天行健每驱散一边失明会 +1，
				// 那是一次次攒下来的，关一次不灭就抹掉等于白恢复。
				data.buMieDamage = 0;
				data.buMieKillPending = false;
			}
			case "bao_ran" -> {
				// 关闭爆燃：取消未燃尽的引信窗口（含 armed 退膛）；自身残留的爆燃烙印也一并解除（避免自杀）
				data.baoRanWindowUntil = 0;
				data.baoRanArmed = false;
				SanityManager.removeBaoRanBrand(player);
			}
			case "sheng_sheng" -> {
				// 关闭生生不息：手里的息种作废，之后即使命中也不再叠「不息」
				data.shengWindowUntil = 0;
				data.shengArmed = false;
			}
			case "chi_yan" -> {
				// 关闭赤炎：只停两件事——周围不再继续窜火、每秒 1 点自伤停止。
				// 已经点着的火、身上正在烧的火都交给世界自然处理，不额外熄火也不清火。
			}
			default -> { }
		}
	}

	/** 巧物：手持工具时效率提升 + 力量 III 增伤 + 耐久保护；修复周围铁傀儡血量与损坏铁砧；关闭后工具额外损耗 */
	private static void qiaoWu(ServerPlayer player) {
		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 21, 2));
		net.minecraft.world.item.ItemStack stack = player.getMainHandItem();
		if (stack.getItem() instanceof net.minecraft.world.item.DiggerItem) {
			player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 21, 2));
			// 耐久保护：每 3 tick（0.15 秒）修复 1 点，约每秒 6.6 点，工具仍会缓慢磨损
			if (stack.getDamageValue() > 0 && player.tickCount % 3 == 0) {
				stack.setDamageValue(stack.getDamageValue() - 1);
			}
		}
		ServerLevel level = player.serverLevel();
		// 周围铁傀儡血量恢复到最高
		List<net.minecraft.world.entity.animal.IronGolem> golems = level.getEntitiesOfClass(
				net.minecraft.world.entity.animal.IronGolem.class,
				AABB.ofSize(player.position(), 24, 16, 24),
				g -> g.isAlive() && g.getHealth() < g.getMaxHealth());
		for (net.minecraft.world.entity.animal.IronGolem g : golems) {
			g.setHealth(g.getMaxHealth());
		}
	}

	/** 把玩家周围 32 格（x/z）、16 格（y）内所有锉/损坏铁砧直接替换成最好的铁砧，返回修复数量 */
	public static int fixAnvilsAround(ServerPlayer player) {
		ServerLevel level = player.serverLevel();
		int px = (int) Math.floor(player.getX());
		int py = (int) Math.floor(player.getY());
		int pz = (int) Math.floor(player.getZ());
		int count = 0;
		for (int x = px - 32; x <= px + 32; x++) {
			for (int z = pz - 32; z <= pz + 32; z++) {
				for (int y = py - 16; y <= py + 16; y++) {
					net.minecraft.core.BlockPos pos = new net.minecraft.core.BlockPos(x, y, z);
					net.minecraft.world.level.block.state.BlockState state = level.getBlockState(pos);
					if (state.is(net.minecraft.world.level.block.Blocks.CHIPPED_ANVIL)
							|| state.is(net.minecraft.world.level.block.Blocks.DAMAGED_ANVIL)) {
						level.setBlock(pos, net.minecraft.world.level.block.Blocks.ANVIL.defaultBlockState(), 3);
						count++;
					}
				}
			}
		}
		return count;
	}

	/**
	 * 巧物背包处理（由服务器 tick 每 20 tick 调用一次）：
	 * 背包/盔甲/副手内锉铁砧、损坏铁砧替换成最好的铁砧；所有未满耐久物品恢复 2 点耐久。
	 */
	public static void repairBackpack(net.minecraft.server.level.ServerPlayer player) {
		net.minecraft.world.entity.player.Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			net.minecraft.world.item.ItemStack s = inv.getItem(i);
			if (s.isEmpty()) {
				continue;
			}
			if (s.is(net.minecraft.world.item.Items.CHIPPED_ANVIL)
					|| s.is(net.minecraft.world.item.Items.DAMAGED_ANVIL)) {
				inv.setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ANVIL, s.getCount()));
				continue;
			}
			if (s.isDamageableItem() && s.getDamageValue() > 0) {
				s.setDamageValue(Math.max(0, s.getDamageValue() - 2));
			}
		}
	}

	/** 蛮力：力量 VII 增伤 + 击退（击退在攻击事件） */
	private static void manLi(ServerPlayer player) {
		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 21, 6));
	}

	/** 硬化：回响期间获得额外 10 点护甲值（半条护甲）；抗性提升 III，理智越低抗性越高（最高 V） */
	private static void yingHua(ServerPlayer player) {
		net.minecraft.world.entity.ai.attributes.AttributeInstance armor =
				player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR);
		if (armor != null) {
			net.minecraft.resources.ResourceLocation mid =
					net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shirizhongyan", "hardening_armor");
			armor.removeModifier(mid);
			armor.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
					mid, 10.0,
					net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
		}
		// 抗性：基础 III（2），理智越低越高，理智 0 及以下达到 V（4）
		int sanity = SanityManager.getData(player).sanity;
		int lv = 3 + (500 - Math.min(500, Math.max(0, sanity))) * 2 / 500;
		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 21, lv - 1));
	}

	/** 天行健：消耗饥饿回血+力量 V+生命恢复 V+速度 III+急迫 III+抗性 III，饥饿耗尽自动关闭 */
	private static void tianXingJian(ServerPlayer player, ReverbPlayerData data) {
		player.heal(player.getMaxHealth() * 0.4f);
		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 21, 4));
		player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 21, 4));
		player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 21, 2));
		player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 21, 2));
		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 21, 2));
		// 天行健逐渐恢复失明：每 10~20 秒恢复一边（双盲先恢复一边，再恢复另一边）
		if (data.blindSide != 0) {
			int step = TXJ_BLIND_RECOVER.getOrDefault(player.getUUID(), 0) + 1;
			TXJ_BLIND_RECOVER.put(player.getUUID(), step);
			int need = 10 + player.getRandom().nextInt(11);
			if (step >= need) {
				TXJ_BLIND_RECOVER.remove(player.getUUID());
				if (data.blindSide == 3) {
					data.blindSide = player.getRandom().nextBoolean() ? 1 : 2;
					data.sacCharges++;
					player.displayClientMessage(Component.literal("§b天行健的光辉驱散了一侧阴翳，你重获一次攫取之力……还有一只眼仍陷黑暗。"), false);
				} else {
					data.blindSide = 0;
					data.sacCharges++;
					player.displayClientMessage(Component.literal("§b天行健的光辉驱散最后阴翳，你重见光明，并重获一次攫取之力！"), false);
				}
				SanityManager.syncState(player, data);
			}
		} else {
			TXJ_BLIND_RECOVER.remove(player.getUUID());
		}
	}

	/**
	 * 双生花：开启时自动与 20 格内生命上限最高的生物缔结共生（之后可用轮盘「双生·复制」改绑准星所指）。
	 * 同生共死由 {@link ShuangShengHua#tick} 判定：任一方死亡，另一方立刻跟着死。
	 */
	private static void shuangShengHua(ServerPlayer player, ServerLevel level) {
		Map<UUID, Integer> bound = SanityManager.boundEntity();
		Integer boundId = bound.get(player.getUUID());
		if (boundId != null) {
			Entity e = level.getEntity(boundId);
			if (e instanceof LivingEntity) {
				// 还活着就不用管；已经倒下也先留着，交给 tick 执行同生共死
				return;
			}
			// 实体已被卸载 / 跨维度：允许重新缔结
			bound.remove(player.getUUID());
		}
		LivingEntity best = level.getEntitiesOfClass(LivingEntity.class,
						AABB.ofSize(player.position(), 20, 16, 20),
						e -> e.isAlive() && e != player && !(e instanceof ServerPlayer)).stream()
				.max(Comparator.comparingDouble(LivingEntity::getMaxHealth)).orElse(null);
		if (best == null) {
			return;
		}
		bound.put(player.getUUID(), best.getId());
		player.displayClientMessage(Component.literal("§b双生花与「" + best.getName().getString()
				+ "」缔结共生：它死你死，你死它死。用轮盘「双生·复制」可借它的形貌、血量与技能。"), false);
	}

	/** 巨化：体型放大（SCALE 属性，渲染+碰撞真实变大）+ 攻击范围扩大 + 力量 V + 抗性 III + 速度 IV */
	private static void juHua(ServerPlayer player) {
		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, 21, 4));
		player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 21, 2));
		player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 21, 3));
		// 体型放大 70%（SCALE 属性，先移除旧修饰符再添加）
		net.minecraft.world.entity.ai.attributes.AttributeInstance scaleAttr =
				player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE);
		if (scaleAttr != null) {
			net.minecraft.resources.ResourceLocation sid =
					net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shirizhongyan", "giant_scale");
			scaleAttr.removeModifier(sid);
			scaleAttr.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(
					sid, 0.7,
					net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		}
		// 攻击范围 +5 格
		net.minecraft.world.entity.ai.attributes.AttributeInstance rangeAttr =
				player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ENTITY_INTERACTION_RANGE);
		if (rangeAttr != null) {
			net.minecraft.resources.ResourceLocation modId =
					net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("shirizhongyan", "giant_range");
			net.minecraft.world.entity.ai.attributes.AttributeModifier mod =
					new net.minecraft.world.entity.ai.attributes.AttributeModifier(
							modId, 5.0,
							net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE);
			rangeAttr.removeModifier(modId);
			rangeAttr.addTransientModifier(mod);
		}
	}

	/** 不灭：锁血（伤害事件）+ tick 兜底 */
	private static void buMie(ServerPlayer player) {
		if (player.getHealth() < 1.0f && !player.isDeadOrDying()) {
			player.setHealth(1.0f);
		}
	}

	/** 癫人：自身成为怪物最高仇恨目标（只挑得动爪子的，牛羊村民不在此列） */
	private static void dianRen(ServerPlayer player, ServerLevel level) {
		List<Mob> mobs = level.getEntitiesOfClass(Mob.class,
				AABB.ofSize(player.position(), 40, 20, 40),
				m -> m.isAlive() && m.getTarget() != player
						// 没有攻击力属性的（牛、羊、鸡、村民……）本来就没有攻击 goal，
						// 给它们塞 target 只会让 AI 拿着一个永远打不出去的目标空转
						&& m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) != null);
		for (Mob m : mobs) {
			if (player.getRandom().nextInt(2) == 0) {
				m.setTarget(player);
			}
		}
	}

}
