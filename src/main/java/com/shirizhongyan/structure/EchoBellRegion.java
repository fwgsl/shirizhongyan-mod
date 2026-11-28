package com.shirizhongyan.structure;

import com.shirizhongyan.ShirizhongyanMod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.BlockPos.MutableBlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import java.util.ArrayList;
import java.util.List;

/**
 * 「残响之钟」整座建筑的边界识别与抹除。
 *
 * <p>离析只要啃掉钟上一格木头、一格铜、一块屏，整座钟就该一起散掉——它是一座建筑，
 * 不是一个方块堆。问题是：世界上没有任何东西标着「这些方块属于同一座建筑」。</p>
 *
 * <p>两条路，先走后一条的便宜路：</p>
 * <ol>
 *   <li><b>世界生成出来的钟</b>：结构管理器里存着 {@link StructureStart}，它的包围盒就是
 *       整座建筑的边界，直接拿来用，一格都不会差；</li>
 *   <li><b>用 {@code /place structure} 摆出来的钟</b>：命令只放方块、不登记结构起点，
 *       管理器里查不到。于是靠「钟的形状」反推原点：钟体是一口 9×9×9 的实心铜钟，
 *       8 个特征位置（唇口 6 点 + 钟冠 + 钟身）里至少有 6 处必须是涂蜡铜块。
 *       候选原点只有 13×25×13 个，逐个试，越早失败越早跳过，一次判定几毫秒。</li>
 * </ol>
 *
 * <p>建筑尺寸写死成 13×25×13（= {@code tools/gen_structures.py} 里的 W/H），
 * 改结构尺寸时这里要同步改。</p>
 */
public final class EchoBellRegion {
	/** 与 gen_structures.py 的 W 保持一致 */
	public static final int W = 13;
	/** 结构最高到 y=24（地基 y=0） */
	public static final int H = 25;
	public static final int D = 13;

	/** 钟体特征点（结构内相对坐标）：唇口 9×9 环上 6 点、钟冠中心、钟身中心 */
	private static final int[][] COPPER_PROBES = {
			{6, 9, 2}, {2, 9, 6}, {10, 9, 2}, {2, 9, 10}, {10, 9, 10}, {6, 9, 10},
			{6, 16, 6}, {6, 12, 6},
	};
	/** 8 个特征点里至少要对上几个才认（允许玩家先挖掉两块） */
	private static final int MIN_COPPER = 6;
	/** 抹除的下限：一整座钟有一千多块，少于此数必定是误判，宁可不拆 */
	private static final int MIN_BLOCKS = 100;

	private static final MutableBlockPos CURSOR = new MutableBlockPos();

	private EchoBellRegion() {
	}

	/**
	 * 若这一格属于残响之钟，就把整座钟抹掉。
	 *
	 * @return 抹掉的方块数；这一格不是钟的一部分时返回 0（调用方照常处理那一格）
	 */
	public static int erase(ServerLevel level, BlockPos hit) {
		BoundingBox box = boundsOf(level, hit);
		if (box == null) {
			return 0;
		}
		return erase(level, box);
	}

	/**
	 * 这一格所属的钟的包围盒；不是钟就返回 null。
	 *
	 * <p>给调用方一个「先问价、后付账」的机会：整座钟的价钱和一块木头的价钱相差两个数量级，
	 * 所以必须先判定是不是钟、再决定扣多少理智，最后才真正抹除。判定本身有开销
	 * （{@code /place structure} 摆出来的钟要逐个候选原点试），所以拿到盒之后请直接用
	 * {@link #erase(ServerLevel, BoundingBox)}，不要再让它自己重算一遍。</p>
	 */
	public static BoundingBox boundsOf(ServerLevel level, BlockPos hit) {
		BoundingBox natural = naturalBounds(level, hit);
		if (natural != null) {
			return natural;
		}
		BlockPos origin = detectOrigin(level, hit);
		if (origin == null) {
			return null;
		}
		return new BoundingBox(origin.getX(), origin.getY(), origin.getZ(),
				origin.getX() + W - 1, origin.getY() + H - 1, origin.getZ() + D - 1);
	}

	/** 按已知的包围盒抹掉整座钟（含音效与粒子）；抹掉的方块数太少时返回 0 */
	public static int erase(ServerLevel level, BoundingBox box) {
		int cleared = clear(level, box);
		if (cleared <= 0) {
			return 0;
		}
		double cx = (box.minX() + box.maxX() + 1) / 2.0;
		double cy = (box.minY() + box.maxY() + 1) / 2.0;
		double cz = (box.minZ() + box.maxZ() + 1) / 2.0;
		// 钟被抽走地基的那一声：先在低处闷一声，再拖一条长余韵
		level.playSound(null, cx, box.minY() + 1.0, cz,
				SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 3.0f, 0.45f);
		level.playSound(null, cx, cy, cz,
				SoundEvents.BELL_RESONATE, SoundSource.BLOCKS, 5.0f, 0.3f);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, cx, cy, cz, 220, 6.0, 7.0, 6.0, 0.08);
		return cleared;
	}

	/** 自然生成的那口钟：结构管理器里有登记，包围盒就是真边界 */
	private static BoundingBox naturalBounds(ServerLevel level, BlockPos hit) {
		Registry<Structure> registry = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
		Structure structure = registry.get(ShirizhongyanMod.id("echo_bell"));
		if (structure == null) {
			return null;
		}
		StructureStart start = level.structureManager().getStructureAt(hit, structure);
		if (start == null || !start.isValid()) {
			return null;
		}
		BoundingBox bb = start.getBoundingBox();
		int w = bb.getXSpan();
		int h = bb.getYSpan();
		int d = bb.getZSpan();
		// 尺寸对不上的绝不乱拆（比如以后改了结构尺寸而这里忘了同步）
		if (w < 9 || w > 24 || d < 9 || d > 24 || h < 18 || h > 42) {
			return null;
		}
		return bb;
	}

	/**
	 * 靠钟体的形状反推原点：原点必须让这一格落在建筑内，所以候选只有 13×25×13 个。
	 * 逐个打分，取最高；不够 {@link #MIN_COPPER} 就当它不是钟。
	 */
	private static BlockPos detectOrigin(ServerLevel level, BlockPos hit) {
		int best = -1;
		int bx = 0;
		int by = 0;
		int bz = 0;
		for (int oy = hit.getY() - (H - 1); oy <= hit.getY(); oy++) {
			for (int oz = hit.getZ() - (D - 1); oz <= hit.getZ(); oz++) {
				for (int ox = hit.getX() - (W - 1); ox <= hit.getX(); ox++) {
					int score = copperScore(level, ox, oy, oz);
					if (score > best) {
						best = score;
						bx = ox;
						by = oy;
						bz = oz;
						if (score == COPPER_PROBES.length) {
							return new BlockPos(bx, by, bz); // 全中，不必再找
						}
					}
				}
			}
		}
		return best >= MIN_COPPER ? new BlockPos(bx, by, bz) : null;
	}

	/** 8 个特征点里对上几个；凑不够下限就立刻返回 -1，别浪费后续查询 */
	private static int copperScore(ServerLevel level, int ox, int oy, int oz) {
		int match = 0;
		for (int i = 0; i < COPPER_PROBES.length; i++) {
			int[] p = COPPER_PROBES[i];
			CURSOR.set(ox + p[0], oy + p[1], oz + p[2]);
			if (isBellCopper(level.getBlockState(CURSOR))) {
				match++;
			} else if (match + (COPPER_PROBES.length - 1 - i) < MIN_COPPER) {
				return -1;
			}
		}
		return match;
	}

	private static boolean isBellCopper(BlockState state) {
		Block b = state.getBlock();
		return b == Blocks.WAXED_COPPER_BLOCK
				|| b == Blocks.WAXED_CHISELED_COPPER
				|| b == Blocks.WAXED_COPPER_GRATE;
	}

	/** 把包围盒里的方块清空（逐格只发客户端更新，不做邻居更新——几千格也不会卡） */
	private static int clear(ServerLevel level, BoundingBox box) {
		List<BlockPos> targets = new ArrayList<>(4200);
		for (int y = box.minY(); y <= box.maxY(); y++) {
			for (int z = box.minZ(); z <= box.maxZ(); z++) {
				for (int x = box.minX(); x <= box.maxX(); x++) {
					CURSOR.set(x, y, z);
					BlockState state = level.getBlockState(CURSOR);
					if (state.isAir() || state.is(Blocks.BEDROCK) || !state.getFluidState().isEmpty()) {
						continue;
					}
					targets.add(CURSOR.immutable());
				}
			}
		}
		if (targets.size() < MIN_BLOCKS) {
			return 0;
		}
		BlockState air = Blocks.AIR.defaultBlockState();
		for (BlockPos p : targets) {
			level.setBlock(p, air, Block.UPDATE_CLIENTS);
		}
		return targets.size();
	}
}
