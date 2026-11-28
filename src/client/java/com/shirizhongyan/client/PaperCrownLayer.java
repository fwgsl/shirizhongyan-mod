package com.shirizhongyan.client;

import com.shirizhongyan.item.ModItems;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * 纸皇冠 3D 渲染层：一顶用纸折出来的方形王冠。
 *
 * <p>造型按 Minecraft 的方块感来：四面正方形纸箍——正、后、左、右各一片平纸板，
 * 四片宽度取 {@code 2R + 厚度}，于是首尾正好在角上拼成直角，从上看是一个方框而不是圆环。
 * 纸箍整体略朝外倾，上沿每面挂两枚转 45° 的菱形纸尖（前后两面高、左右两面低），
 * 下沿再压一道外翻的方形折边。</p>
 *
 * <p>每片纸按自己朝向单独调亮度——四面就是四档，同一束光打上去明暗分明，
 * 相邻面之间是硬转折，没有圆柱那种渐变。</p>
 */
public class PaperCrownLayer extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
	private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath("shirizhongyan", "textures/entity/paper_crown.png");

	/**
	 * 头部局部坐标：y 正向朝下，头顶在 -8，脖子在 0；外层皮肤「帽子层」再膨胀 0.5，
	 * 所以头顶最高的实体面在 -8.50。整顶皇冠必须整体落在 -8.54 以上，
	 * 只要有一截低于它，就会插进头里、和头皮互相穿插。
	 */
	/** 几面：正方形，四条边各一片纸板 */
	private static final int SIDES = 4;
	/** 每面顶上挂几枚纸尖 */
	private static final int POINTS_PER_SIDE = 3;
	/** 同一面上相邻两枚纸尖的间距（略大于纸尖宽度，留一道缝） */
	private static final float POINT_SPACING = 3.0f;

	/** 折边（最底下一层）：中心高度、面中心到轴的距离、厚度、高度 */
	private static final float RIM_Y = -8.74f;
	private static final float RIM_R = 4.78f;
	private static final float RIM_T = 0.34f;
	private static final float RIM_H = 0.40f;

	/** 纸箍：中心高度、面中心到轴的距离、厚度、高度、朝外倾的角度 */
	private static final float BAND_Y = -9.60f;
	private static final float BAND_R = 4.70f;
	private static final float BAND_T = 0.25f;
	private static final float BAND_H = 2.0f;
	private static final float BAND_TILT = 3.0f;
	/** 纸箍上沿（y 向下为正，所以是减）：纸尖接在这里 */
	private static final float BAND_TOP = BAND_Y - BAND_H / 2.0f;

	/** 纸尖：面中心到轴的距离、厚度、边长（转 45° 后成菱形）；高低两档 */
	private static final float POINT_R = 4.42f;
	private static final float POINT_T = 0.20f;
	private static final float POINT_TALL = 2.9f;
	private static final float POINT_SHORT = 2.1f;

	/** 光照方向（头部局部坐标，指向光源）：左前上方 */
	private static final float LIGHT_X = -0.46f;
	private static final float LIGHT_Z = -0.88f;

	private final ModelPart face;
	private final ModelPart pointTall;
	private final ModelPart pointShort;
	private final ModelPart rim;

	public PaperCrownLayer(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> parent) {
		super(parent);
		ModelPart root = createLayer().bakeRoot();
		this.face = root.getChild("face");
		this.pointTall = root.getChild("point_tall");
		this.pointShort = root.getChild("point_short");
		this.rim = root.getChild("rim");
	}

	/**
	 * 所有纸片都建在原点、朝 +Z，具体摆位在渲染时按角度算——
	 * 这样同一片纸可以旋转复用 4 次；也躲开了 ModelPart 旋转顺序固定（Z→Y→X）
	 * 摆不出「先绕 Y 转、再在纸面内转 45°」的问题。
	 */
	public static LayerDefinition createLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();

		// 纸箍一片：宽度取 2R + 厚度，四片首尾正好在角上拼成直角正方形
		float faceW = 2.0f * BAND_R + BAND_T;
		root.addOrReplaceChild("face", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-faceW / 2.0f, -BAND_H / 2.0f, -BAND_T / 2.0f, faceW, BAND_H, BAND_T),
				PartPose.ZERO);

		// 高纸尖：转 45° 成菱形，下半截埋进纸箍，露出的是 2.9 宽、1.45 高的三角
		root.addOrReplaceChild("point_tall", CubeListBuilder.create()
				.texOffs(0, 16).addBox(-POINT_TALL / 2.0f, -POINT_TALL / 2.0f, -POINT_T / 2.0f,
						POINT_TALL, POINT_TALL, POINT_T),
				PartPose.ZERO);
		// 低纸尖：露出 2.1 宽、1.05 高
		root.addOrReplaceChild("point_short", CubeListBuilder.create()
				.texOffs(0, 24).addBox(-POINT_SHORT / 2.0f, -POINT_SHORT / 2.0f, -POINT_T / 2.0f,
						POINT_SHORT, POINT_SHORT, POINT_T),
				PartPose.ZERO);

		// 下沿折边：方形一圈，比纸箍稍厚、稍突出，像纸箍末端翻折过来
		float rimW = 2.0f * RIM_R + RIM_T;
		root.addOrReplaceChild("rim", CubeListBuilder.create()
				.texOffs(0, 32).addBox(-rimW / 2.0f, -RIM_H / 2.0f, -RIM_T / 2.0f, rimW, RIM_H, RIM_T),
				PartPose.ZERO);

		return LayerDefinition.create(mesh, 64, 64);
	}

	@Override
	public void render(PoseStack pose, MultiBufferSource buffer, int light, AbstractClientPlayer player,
			float limbSwing, float limbSwingAmount, float delta, float ageInTicks, float headYaw, float headPitch) {
		if (!player.getItemBySlot(EquipmentSlot.HEAD).is(ModItems.PAPER_CROWN)) {
			return;
		}
		VertexConsumer vc = buffer.getBuffer(RenderType.entityCutout(TEX));

		pose.pushPose();
		this.getParentModel().head.translateAndRotate(pose);

		for (int i = 0; i < SIDES; i++) {
			float angle = i * (360.0f / SIDES);
			float nx = (float) Math.sin(Math.toRadians(angle));
			float nz = (float) Math.cos(Math.toRadians(angle));
			float dot = nx * LIGHT_X + nz * LIGHT_Z; // -1（背光）~ 1（正对光）

			// 纸箍：四面就是四档亮度，相邻面硬转折
			draw(pose, this.face, angle, BAND_Y, BAND_R, 0.0f, BAND_TILT, 0.0f,
					tone(dot, 0.80f, 0.20f), vc, light);

			// 纸尖：每面三枚，前后两面高、左右两面低；菱形下半截被纸箍挡住，露出三角形
			ModelPart point = (i % 2) == 0 ? this.pointTall : this.pointShort;
			int color = tone(dot, 0.86f, 0.14f);
			float mid = (POINTS_PER_SIDE - 1) / 2.0f;
			for (int k = 0; k < POINTS_PER_SIDE; k++) {
				float off = (k - mid) * POINT_SPACING;
				draw(pose, point, angle, BAND_TOP, POINT_R, 45.0f, 0.0f, off, color, vc, light);
			}

			// 下沿折边：压暗，做出纸箍翻折的阴影
			draw(pose, this.rim, angle, RIM_Y, RIM_R, 0.0f, 0.0f, 0.0f,
					tone(dot, 0.70f, 0.18f), vc, light);
		}

		pose.popPose();
	}

	/** 把一片纸摆到指定角度：先绕头顶转、再沿法线推出、最后在纸面内自转并朝外倾。 */
	private static void draw(PoseStack pose, ModelPart part, float angleDeg, float y, float radius,
			float spinDeg, float tiltDeg, float shiftX, int color, VertexConsumer vc, int light) {
		pose.pushPose();
		pose.translate(0.0f, y / 16.0f, 0.0f);
		pose.mulPose(Axis.YP.rotationDegrees(angleDeg));
		if (shiftX != 0.0f) {
			pose.translate(shiftX / 16.0f, 0.0f, 0.0f);
		}
		pose.translate(0.0f, 0.0f, radius / 16.0f);
		if (spinDeg != 0.0f) {
			pose.mulPose(Axis.ZP.rotationDegrees(spinDeg));
		}
		if (tiltDeg != 0.0f) {
			pose.mulPose(Axis.XP.rotationDegrees(tiltDeg));
		}
		part.render(pose, vc, light, OverlayTexture.NO_OVERLAY, color);
		pose.popPose();
	}

	/** 按受光程度算出这一片纸的灰度（乘到白色贴图上）。 */
	private static int tone(float dot, float base, float span) {
		float t = (dot + 1.0f) * 0.5f; // 0~1
		float v = base + span * t;
		int g = Math.max(0, Math.min(255, Math.round(v * 255.0f)));
		return 0xFF000000 | (g << 16) | (g << 8) | g;
	}
}
