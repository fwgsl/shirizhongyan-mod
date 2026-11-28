package com.shirizhongyan.mixin;

import com.shirizhongyan.reverbs.DuoXinPo;

import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * 心魄在别人身体里的时候，<strong>肉身一秒钟也不许站在那具身体的位置上</strong>。
 *
 * <p>原版 {@code ServerPlayer#tick()} 有一段专门伺候「旁观/镜头挂在别的实体上」的逻辑：</p>
 *
 * <pre>
 * Entity entity = this.getCamera();
 * if (entity != this) {
 *     this.absMoveTo(entity.getX(), entity.getY(), entity.getZ(), entity.getYRot(), entity.getXRot());
 *     this.serverLevel().getChunkSource().move(this);   // ← 区块追踪也跟过去
 *     ...
 * }
 * </pre>
 *
 * <p>它本身是给旁观模式用的：人被搬到镜头实体脚下，才能正常接收那一带的区块。
 * 我们借它来让客户端看得见被夺生物周围的地形（不然镜头那边全是未加载区块），
 * 代价是——<strong>整段 {@code tickChildren} 里，肉身就停在那具身体的位置上</strong>。
 * 而这半刻里还有一大堆东西在按位置找实体：</p>
 *
 * <ul>
 *   <li>实体 tick 列表后面的 {@code AreaEffectCloud}（滞留药水、龙息）；</li>
 *   <li>方块实体 tick 里的信标 {@code BeaconBlockEntity#applyEffects}、潮涌核心
 *       {@code ConduitBlockEntity}——它们只认「范围内的玩家」，而那一刻你恰好是那个位置的"玩家"；</li>
 *   <li>方块自己的 {@code entityInside}：凋灵玫瑰的凋零、甜浆果丛、火焰、细雪……</li>
 * </ul>
 *
 * <p>于是就会出现「收回心魄之后，身上莫名其妙多了那具生物那儿的药水效果」——
 * 效果不是被抄过来的，是<strong>你本人真的在那半刻里站到了那个位置</strong>。
 * 之前 {@code DuoXinPo#tick} 在 {@code END_SERVER_TICK} 把位置拉回去，只能让画面看不出来，
 * 那半刻已经吃进去的效果是收不回的。</p>
 *
 * <p>所以这里只拦一个调用点：<strong>区块追踪照旧跟镜头走，位置立刻拉回锚点</strong>。
 * 两边都保住——客户端仍有地形可看，肉身再也不会沾上那具身体所在环境的任何东西。</p>
 */
@Mixin(ServerPlayer.class)
public abstract class PuppetAnchorMixin {

	@Redirect(
			method = "tick",
			at = @At(value = "INVOKE",
					target = "Lnet/minecraft/server/level/ServerChunkCache;move(Lnet/minecraft/server/level/ServerPlayer;)V"))
	private void shirizhongyan$chunkTrackingStaysPositionComesBack(ServerChunkCache chunkCache, ServerPlayer self) {
		// 先让它照原样把「这个玩家现在看哪一片区块」记到镜头那边
		chunkCache.move(self);
		// 再当场把身体搬回施展夺魂时站的那一点
		DuoXinPo.snapBodyBack(self);
	}
}
