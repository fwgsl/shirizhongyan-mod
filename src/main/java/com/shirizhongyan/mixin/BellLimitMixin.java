package com.shirizhongyan.mixin;

import com.shirizhongyan.structure.BellLimit;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 「一座世界最多四座巨钟」的落点。
 *
 * <p>原版结构配置只能描述「隔多远长一座」，描述不了「总共几座」——那是个全局约束，
 * 而 {@code spacing} 是局部随机。所以只能拦在真正落子那一刻：这是原版决定
 * 「这个区块要不要长出这个结构」的最后一关，返回 false 就等于这块地什么都没发生。</p>
 *
 * <p>两处注入：进入时查名额，满了直接否掉；正常返回且结果为真时才记一笔。
 * 被否掉的那次不会走到 RETURN 注入点（方法体压根没执行），所以不会误计数。</p>
 *
 * <p>巧物手工造钟不走这条路径（它直接往世界上贴结构模板），因此不占这四个名额。</p>
 */
@Mixin(ChunkGenerator.class)
public class BellLimitMixin {
	@Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
	private void shirizhongyan$blockWhenFull(StructureSet.StructureSelectionEntry entry,
			StructureManager structureManager, RegistryAccess registries, RandomState randomState,
			StructureTemplateManager templateManager, long seed, ChunkAccess chunk,
			ChunkPos chunkPos, SectionPos sectionPos, CallbackInfoReturnable<Boolean> cir) {
		if (BellLimit.isEchoBell(entry) && !BellLimit.hasRoom()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "tryGenerateStructure", at = @At("RETURN"))
	private void shirizhongyan$countPlaced(StructureSet.StructureSelectionEntry entry,
			StructureManager structureManager, RegistryAccess registries, RandomState randomState,
			StructureTemplateManager templateManager, long seed, ChunkAccess chunk,
			ChunkPos chunkPos, SectionPos sectionPos, CallbackInfoReturnable<Boolean> cir) {
		if (Boolean.TRUE.equals(cir.getReturnValue()) && BellLimit.isEchoBell(entry)) {
			BellLimit.onPlaced();
		}
	}
}
