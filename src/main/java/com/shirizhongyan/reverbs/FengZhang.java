package com.shirizhongyan.reverbs;

import com.shirizhongyan.sanity.MobReverbManager;
import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 疯长：不再是无条件减速光环，而是<b>把战场长出来</b>。
 *
 * <p>每秒一次，按「离施法者由近到远」取周围最多 10 只生物，在它们脚下可生长的地面上
 * 各长一株矮草 / 蕨 / 甜浆果丛（有依托时是藤蔓）。站在这些植株上的生物每秒吃 2 点伤害
 * 并减速——所以这一手不是「站在我旁边就被削弱」，而是
 * <strong>「我决定这一片地形长成什么样」</strong>：敌人绕开植株就免疫，
 * 追进来就要付代价。</p>
 *
 * <p>生物版（带「疯长」回响的生物）走同一套：以自己为中心长，只是不扣理智。</p>
 *
 * <p>长出来的东西全部记账（{@link #PLANTED}），回响关闭、破裂、死亡时按记录逐格收回，
 * 不会在存档里留下一片来历不明的草地。每棵植株的世界实例只由记录里那个 BlockPos 指认，
 * 收回时还要确认那一格仍是自己种的类型——玩家事后在那儿放了东西就不会被误删。</p>
 */
public final class FengZhang {
	/** 找目标的半径 */
	private static final double RADIUS = 10.0;
	/** 一次最多照看几只生物 */
	private static final int MAX_CREATURES = 10;
	/** 玩家版同时存在的植株上限 */
	private static final int PLAYER_BLOCK_CAP = 80;
	/** 生物版同时存在的植株上限（生物会乱跑，不需要那么多） */
	private static final int MOB_BLOCK_CAP = 24;
	/** 荆棘伤害 */
	private static final float THORN_DAMAGE = 2.0f;

	/** 谁种下了哪些格子 */
	private static final Map<UUID, List<BlockPos>> PLANTED = new HashMap<>();
	/** 这些格子长在哪个世界（收回时要用） */
	private static final Map<UUID, ServerLevel> OWNER_LEVEL = new HashMap<>();

	private FengZhang() {
	}

	// ==================== 驱动 ====================

	/** 玩家版：每秒一次 */
	public static void tickPlayer(ServerPlayer player, ServerLevel level) {
		grow(level, player, player.getUUID(), PLAYER_BLOCK_CAP, player);
	}

	/** 生物版：带「疯长」回响的生物也长，只是不扣理智 */
	public static void tickMob(LivingEntity mob, ServerLevel level) {
		grow(level, mob, mob.getUUID(), MOB_BLOCK_CAP, null);
	}

	private static void grow(ServerLevel level, LivingEntity center, UUID owner, int cap, ServerPlayer payer) {
		double r2 = RADIUS * RADIUS;
		List<LivingEntity> targets = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class,
				AABB.ofSize(center.position(), RADIUS * 2 + 2, 12, RADIUS * 2 + 2),
				e -> e != center && e.isAlive() && e.distanceToSqr(center) <= r2));
		// 越靠近施法者的生物越先长——被围住时先在贴身的那几只脚下铺开
		targets.sort(Comparator.comparingDouble(e -> e.distanceToSqr(center)));

		List<BlockPos> placed = PLANTED.computeIfAbsent(owner, k -> new ArrayList<>());
		OWNER_LEVEL.put(owner, level);

		int done = 0;
		for (LivingEntity e : targets) {
			if (done >= MAX_CREATURES || placed.size() >= cap) {
				break;
			}
			BlockPos pos = plantSpot(level, e);
			if (pos == null || placed.contains(pos)) {
				continue;
			}
			BlockState plant = pickPlant(level, pos);
			if (plant == null || !level.getBlockState(pos).canBeReplaced()) {
				continue;
			}
			level.setBlockAndUpdate(pos, plant);
			placed.add(pos.immutable());
			if (payer != null) {
				// 每长一棵额外 1 点理智：长得越铺张，脑子掉得越快
				SanityManager.spendExtra(payer, 1);
			}
			done++;
		}

		// 站在植株上的要付代价。自己长出来的东西不扎自己：带「疯长」的生物免疫
		for (LivingEntity e : targets) {
			if (!isThorn(level.getBlockState(e.blockPosition()))) {
				continue;
			}
			if (e instanceof Mob m && MobReverbManager.hasReverb(m, "feng_zhang")) {
				continue;
			}
			e.hurt(level.damageSources().sweetBerryBush(), THORN_DAMAGE);
			e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 0, false, false));
		}
	}

	// ==================== 植株 ====================

	/** 这只生物脚下能不能长东西；能长则返回植株该放的那一格 */
	private static BlockPos plantSpot(ServerLevel level, LivingEntity e) {
		BlockPos feet = e.blockPosition();
		BlockState ground = level.getBlockState(feet.below());
		boolean soil = ground.is(BlockTags.DIRT) || ground.is(Blocks.MOSS_BLOCK) || ground.is(Blocks.FARMLAND);
		if (!soil) {
			return null;
		}
		return level.getBlockState(feet).canBeReplaced() ? feet : null;
	}

	private static BlockState pickPlant(ServerLevel level, BlockPos pos) {
		int r = level.getRandom().nextInt(100);
		if (r < 35) {
			return Blocks.SHORT_GRASS.defaultBlockState();
		}
		if (r < 62) {
			return Blocks.FERN.defaultBlockState();
		}
		if (r < 88) {
			return Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3);
		}
		// 藤蔓要有个能挂的地方：上方实心就往下垂
		if (level.getBlockState(pos.above()).isSolidRender(level, pos.above())) {
			return Blocks.VINE.defaultBlockState().setValue(VineBlock.UP, true);
		}
		return Blocks.SHORT_GRASS.defaultBlockState();
	}

	public static boolean isThorn(BlockState st) {
		return st.is(Blocks.SHORT_GRASS)
				|| st.is(Blocks.FERN)
				|| st.is(Blocks.TALL_GRASS)
				|| st.is(Blocks.SWEET_BERRY_BUSH)
				|| st.is(Blocks.VINE);
	}

	// ==================== 收回 ====================

	/** 关闭 / 破除 / 死亡：把这次长出来的东西逐格收回 */
	public static void cleanup(UUID owner) {
		List<BlockPos> list = PLANTED.remove(owner);
		ServerLevel level = OWNER_LEVEL.remove(owner);
		if (list == null || level == null) {
			return;
		}
		for (BlockPos p : list) {
			// 只收自己种的那类：玩家后来在这儿放了别的东西就不动
			if (isThorn(level.getBlockState(p)) && level.isLoaded(p)) {
				level.removeBlock(p, false);
			}
		}
	}
}
