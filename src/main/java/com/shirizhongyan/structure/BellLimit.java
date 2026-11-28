package com.shirizhongyan.structure;

import com.shirizhongyan.ShirizhongyanMod;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 「一座世界最多四座巨钟」的闸门。
 *
 * <p>为什么不在结构 JSON 里限：原版的 {@code spacing / separation} 只能控制「多久一座」，
 * 控制不了「最多几座」。所以只能在真正落子那一刻拦——见 {@code BellLimitMixin}。</p>
 *
 * <p>计数必须落盘：worldgen 是在工作线程里跑的，每次重开服务器都从 0 数起的话，
 * 玩家每重启一次就能多刷四座。这里用 {@link SavedData} 存，读取时缓存进
 * {@link AtomicInteger}，工作线程只做无锁自增，落盘交给 {@code tick}。</p>
 *
 * <p>初值检测：老存档在这个版本之前已经长出了若干座钟，而 {@code SavedData} 里没有账。
 * 所以第一次启动时用 {@code findNearestMapStructure} 从原点往外找，找满四次为止，
 * 把「已经存在的」补记进去——否则老存档会凭空多出四座。</p>
 */
public final class BellLimit {
	/** 自然生成上限。巧物手工制作的另算，不占这四座。 */
	public static final int MAX = 4;

	private static final ResourceLocation ECHO_BELL =
			ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "echo_bell");

	/** 当前世界里已自然生成了几座（工作线程只读这个值） */
	private static final AtomicInteger COUNT = new AtomicInteger(0);

	/** 上一次落盘的值，用来判断要不要写盘 */
	private static int lastSaved = -1;

	private BellLimit() {
	}

	/** 这次要落的是不是巨钟 */
	public static boolean isEchoBell(StructureSet.StructureSelectionEntry entry) {
		if (entry == null) {
			return false;
		}
		return entry.structure().unwrapKey()
				.map(k -> k.location().equals(ECHO_BELL))
				.orElse(false);
	}

	/** 还允许再长一座吗 */
	public static boolean hasRoom() {
		return COUNT.get() < MAX;
	}

	/** 刚刚长出了一座 */
	public static void onPlaced() {
		COUNT.incrementAndGet();
	}

	public static int count() {
		return COUNT.get();
	}

	/** 服务器启动：读档；第一次运行时先数一遍旧钟 */
	public static void init(MinecraftServer server) {
		ServerLevel level = server.overworld();
		State state = level.getDataStorage().computeIfAbsent(State.factory(), "shirizhongyan_echo_bells");
		if (state.scanned) {
			COUNT.set(state.count);
			lastSaved = state.count;
			ShirizhongyanMod.LOGGER.info("[巨钟] 从存档读到 {} 座（上限 {}）", state.count, MAX);
			return;
		}
		int existing = 0;
		try {
			existing = scanExisting(level);
		} catch (Throwable t) {
			// 数不出来就当没有——宁可让老存档多长一座，也不能因为一次探测把服务器卡死在启动阶段
			ShirizhongyanMod.LOGGER.warn("[巨钟] 数旧钟失败，按 0 计：{}", t.toString());
			existing = 0;
		}
		state.count = existing;
		state.scanned = true;
		state.setDirty();
		COUNT.set(existing);
		lastSaved = existing;
		ShirizhongyanMod.LOGGER.info("[巨钟] 世界里已存在 {} 座（自然生成上限 {}），手工造钟另计", existing, MAX);
	}

	/** 计数变了就写盘（每 5 秒检查一次，避免结构生成把磁盘写崩） */
	public static void tick(MinecraftServer server) {
		if (server.getTickCount() % 100 != 0) {
			return;
		}
		int now = COUNT.get();
		if (now == lastSaved) {
			return;
		}
		ServerLevel level = server.overworld();
		State state = level.getDataStorage().computeIfAbsent(State.factory(), "shirizhongyan_echo_bells");
		state.count = now;
		state.scanned = true;
		state.setDirty();
		lastSaved = now;
	}

	/**
	 * 数一遍世界里已经长出来的钟。
	 *
	 * <p>没有「列出所有结构起点」的 API，只能一遍遍找最近的：找到一个，就把它旁边当作新的起点
	 * 再找下一个，直到找满 {@link #MAX} 个或再也找不到。</p>
	 *
	 * <p>半径刻意压到 64 区块（约 1000 格）：{@code findNearestMapStructure} 和 /locate 一样，
	 * 会为了判定群系把候选区块算出来，半径开大会在启动时卡住十几秒。64 区块下候选点只有十几个，
	 * 一次扫完不到一秒；代价是「远在 1000 格之外的旧钟数不到」，那种情况最多让世界多长一座。</p>
	 */
	private static int scanExisting(ServerLevel level) {
		int found = 0;
		BlockPos from = new BlockPos(0, 64, 0);
		for (int i = 0; i < MAX; i++) {
			BlockPos hit = level.findNearestMapStructure(tag(level), from, 64, false);
			if (hit == null) {
				break;
			}
			found++;
			// 钟本身有十几格宽，偏得太近会再次找到同一座
			from = hit.offset(64, 0, 64);
		}
		return found;
	}

	private static net.minecraft.tags.TagKey<Structure> tag(ServerLevel level) {
		return net.minecraft.tags.TagKey.create(Registries.STRUCTURE,
				ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "echo_bell"));
	}

	/** 存档：只记两件事——数到几座、有没有数过 */
	public static class State extends SavedData {
		int count;
		boolean scanned;

		public static SavedData.Factory<State> factory() {
			return new SavedData.Factory<>(State::new,
					(tag, provider) -> {
						State s = new State();
						s.count = tag.getInt("Count");
						s.scanned = tag.getBoolean("Scanned");
						return s;
					}, net.minecraft.util.datafix.DataFixTypes.LEVEL);
		}

		@Override
		public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
			tag.putInt("Count", this.count);
			tag.putBoolean("Scanned", this.scanned);
			return tag;
		}
	}
}
