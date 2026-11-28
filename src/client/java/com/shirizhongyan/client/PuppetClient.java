package com.shirizhongyan.client;

import com.shirizhongyan.network.PuppetInputPayload;
import com.shirizhongyan.network.PuppetStatePayload;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 夺魂的客户端半边。
 *
 * <p>视角被服务端用 {@code ClientboundSetCameraPacket} 挂到生物身上之后，原版的移动包只会
 * 驱动玩家自己的身子，服务端拿不到键盘意图。所以这里每客户端刻做两件事：</p>
 * <ol>
 *   <li>把玩家当前的朝向（鼠标转的正是它）写进镜头实体，让转视角当场生效；</li>
 *   <li>把 WASD / 空格 / Shift / 鼠标左键打包抬给服务端，由它去拧那具身体。</li>
 * </ol>
 *
 * <p><strong>抖动是从哪儿来的</strong>：相机取朝向用 {@code Entity#getViewYRot(partialTick)}，
 * 也就是 {@code Mth.rotLerp(partialTick, yRotO, yRot)}——<strong>上一刻</strong>与
 * <strong>这一刻</strong>之间插值。而 {@code baseTick} 每刻开头会把 {@code yRotO} 记成当时的朝向。
 * 真正要防的是服务端：它每 3 刻广播一次实体旋转，客户端的 {@code lerpTo} 会把这个值记成
 * {@code lerpYRot}，随后 {@code lerpPositionAndRotationStep} 每刻把实体朝那个（落后的）角度拽。
 * 于是同一刻里两个力在拉相机，屏幕上就成了鬼畜式旋转。这一层由
 * {@code PuppetRotationMixin} 拦住（旋转插值目标钉回本地朝向）。</p>
 *
 * <p>而<strong>本类只负责把「当前朝向」写进去</strong>，绝不碰 {@code yRotO}：
 * 一旦把 O 字段也写成同一个新值，插值就退化成常量——镜头每刻瞬间跳到新朝向再静止 50 毫秒，
 * 快转时一顿一顿。交给原版维护，镜头才连续。</p>
 */
public final class PuppetClient {
	/** 正在被接管的生物网络 id；-1 表示没在夺魂 */
	private static int puppetId = -1;
	/** 肉身锚点：原版 setCamera 会把本体传送到镜头实体脚下，服务端随后把本体送回来，锚点必须客户端也记一份 */
	private static double anchorX;
	private static double anchorY;
	private static double anchorZ;
	/** 镜头实体连续对不上的刻数（服务端自己会把镜头挂回来，这里只做长时间兜底） */
	private static int mismatchTicks;

	private PuppetClient() {
	}

	public static void onState(PuppetStatePayload payload) {
		puppetId = payload.entityId();
		anchorX = payload.anchorX();
		anchorY = payload.anchorY();
		anchorZ = payload.anchorZ();
		mismatchTicks = 0;
	}

	public static boolean active() {
		return puppetId >= 0;
	}

	public static int puppetId() {
		return puppetId;
	}

	/** 这个实体是不是正被我们接管的那具身体（供客户端 mixin 判断） */
	public static boolean isPuppet(Entity entity) {
		return entity != null && puppetId >= 0 && entity.getId() == puppetId;
	}

	/**
	 * 此刻是否真的要按住玩家的输入不放：镜头确实挂在那具身体上才算。
	 *
	 * <p>切游戏模式那一瞬间镜头会被原版拉回玩家自己，若还照旧清空输入，就会出现
	 * 「画面在自己身上、键盘却完全没反应」。服务端下一 tick 会把镜头挂回来，
	 * 这中间的空窗期宁可让玩家正常走两步。</p>
	 */
	public static boolean shouldFreezeOwnBody() {
		Minecraft mc = Minecraft.getInstance();
		return active() && mc.player != null && isPuppet(mc.getCameraEntity());
	}

	public static void reset() {
		puppetId = -1;
		mismatchTicks = 0;
	}

	public static void tick(Minecraft mc) {
		if (puppetId < 0) {
			return;
		}
		if (mc.player == null || mc.level == null) {
			reset();
			return;
		}
		// 先把肉身钉在锚点。客户端不知道服务端的 noGravity，放任它自己 tick 的话，
		// 重力会一点点把本地玩家拖下去，几十秒后就和服务端对不上、触发位置校正弹回。
		LocalPlayer self = mc.player;
		if (self.position().distanceToSqr(anchorX, anchorY, anchorZ) > 0.01D) {
			self.setPos(anchorX, anchorY, anchorZ);
		}
		self.setDeltaMovement(Vec3.ZERO);

		Entity cam = mc.getCameraEntity();
		if (!isPuppet(cam)) {
			// 镜头被别人（切游戏模式等）拉走：先自己当场掰回来，别等服务端。
			// 服务端每刻也在补（DuoXinPo#tick），但那是下一 tick 的事——这一瞬间你正从
			// 自己的脑袋里往外看，会以为"本体没了、人也动不了"。
			Entity target = mc.level.getEntity(puppetId);
			if (target != null && !target.isRemoved()) {
				mc.setCameraEntity(target);
				mismatchTicks = 0;
				cam = target;
			} else {
				// 实体确实没了（区块没加载 / 已经被收走）：等一会儿再放弃，
				// 急着 reset 会让客户端先把自己摘出去、之后再也对不上。
				if (++mismatchTicks > 200) {
					reset();
				}
				return;
			}
		}
		mismatchTicks = 0;

		// 朝向：鼠标改的一直是玩家实体（MouseHandler 里调的 player.turn），镜头却在别人身上，
		// 所以这几行是「转得动」的关键。
		//
		// 关于 O（上一刻）字段：2.9.58 那版是把 yRotO / xRotO / yHeadRotO 一起写平的，
		// 因为当时相机读的就是这具身体的 {@code getViewYRot(partialTick)}——插值端点
		// 被"鼠标"和"服务端包"轮流改写，只能把两端压成同一个值才能不抖。
		//
		// 现在相机已经由 PuppetViewYaw / PuppetViewPitch 直接取玩家的实时朝向，插值这条路
		// 对镜头不再有影响。所以这里<strong>刻意不写平 O 字段</strong>：这具身体的
		// {@code baseTick} 每刻开头会做 {@code yRotO = getYRot()}，正好把「上一刻的朝向」
		// 存好；我们在刻末尾写入这一刻的新值，插值区间就是正确的 [上刻, 本刻]。
		// 一旦把 O 也写成同一个数，插值退化成常量，模型和影子反而会每 50 毫秒跳一格。
		float yaw = mc.player.getYRot();
		float pitch = mc.player.getXRot();
		cam.setYRot(yaw);
		cam.setXRot(pitch);
		if (cam instanceof LivingEntity le) {
			// 头部与身体朝向一起跟，不交给 BodyRotationControl 慢慢拧——
			// 不然会一边走一边把身子慢慢转过来，看起来像拖了一条尾巴。
			le.setYHeadRot(yaw);
			le.yBodyRot = yaw;
		}

		byte flags = 0;
		if (mc.options.keyJump.isDown()) {
			flags |= PuppetInputPayload.FLAG_JUMP;
		}
		if (mc.options.keyShift.isDown()) {
			flags |= PuppetInputPayload.FLAG_SHIFT;
		}
		if (mc.options.keySprint.isDown()) {
			flags |= PuppetInputPayload.FLAG_SPRINT;
		}
		if (mc.options.keyAttack.isDown()) {
			flags |= PuppetInputPayload.FLAG_ATTACK;
		}

		byte forward = (byte) ((mc.options.keyUp.isDown() ? 1 : 0) - (mc.options.keyDown.isDown() ? 1 : 0));
		byte strafe = (byte) ((mc.options.keyLeft.isDown() ? 1 : 0) - (mc.options.keyRight.isDown() ? 1 : 0));

		ClientPlayNetworking.send(new PuppetInputPayload(yaw, pitch, flags, forward, strafe));
	}
}
