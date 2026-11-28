package com.shirizhongyan.network;

import com.shirizhongyan.ShirizhongyanMod;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S：夺魂期间的操作输入（每客户端刻一包）。
 *
 * <p>视角被 {@code ClientboundSetCameraPacket} 挂到被控生物身上后，原版的移动包只会驱动
 * 玩家自己的身子，服务端拿不到「W 是否按住」这类意图，因此必须由客户端把输入抬上来。</p>
 *
 * <p>yaw / pitch 同时充当朝向来源：接管期间鼠标转的是玩家实体（{@code MouseHandler} 里
 * 一直调的 {@code player.turn}），而镜头跟的是生物，所以客户端把玩家的朝向填进来，
 * 服务端照着拧生物的头。</p>
 *
 * <p>flags 位：0 跳跃 / 1 潜行（急停）/ 2 疾跑 / 3 攻击（按住即持续挥击，服务端控冷却）。</p>
 */
public record PuppetInputPayload(float yaw, float pitch, byte flags, byte forward, byte strafe)
		implements CustomPacketPayload {

	public static final byte FLAG_JUMP = 1;
	public static final byte FLAG_SHIFT = 1 << 1;
	public static final byte FLAG_SPRINT = 1 << 2;
	public static final byte FLAG_ATTACK = 1 << 3;

	public static final Type<PuppetInputPayload> TYPE = new Type<>(
			ResourceLocation.fromNamespaceAndPath(ShirizhongyanMod.MOD_ID, "puppet_input"));

	public static final StreamCodec<FriendlyByteBuf, PuppetInputPayload> CODEC = new StreamCodec<>() {
		@Override
		public PuppetInputPayload decode(FriendlyByteBuf buf) {
			return new PuppetInputPayload(buf.readFloat(), buf.readFloat(), buf.readByte(),
					buf.readByte(), buf.readByte());
		}

		@Override
		public void encode(FriendlyByteBuf buf, PuppetInputPayload p) {
			buf.writeFloat(p.yaw());
			buf.writeFloat(p.pitch());
			buf.writeByte(p.flags());
			buf.writeByte(p.forward());
			buf.writeByte(p.strafe());
		}
	};

	public boolean jump() {
		return (flags & FLAG_JUMP) != 0;
	}

	public boolean shift() {
		return (flags & FLAG_SHIFT) != 0;
	}

	public boolean sprint() {
		return (flags & FLAG_SPRINT) != 0;
	}

	public boolean attack() {
		return (flags & FLAG_ATTACK) != 0;
	}

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
