package com.shirizhongyan.item;

import com.shirizhongyan.ShirizhongyanMod;
import com.shirizhongyan.reverbs.Reverb;
import com.shirizhongyan.reverbs.Reverbs;

import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.sounds.SoundEvents;

import java.util.List;
import java.util.Map;

import java.util.HashMap;
import java.util.Map;

/**
 * 物品注册：通用"回响之眼" + 每个回响一个专属眼球（{id}_eye）+ 花环。
 * 所有 mod 物品统一放入专属创造标签页「终焉回响」。
 */
public final class ModItems {
	/** 通用回响之眼：击杀敌对生物概率掉落，吃下随机解锁一个未解锁回响 */
	public static final Item REVERB_EYE = new ReverbEyeItem(null);
	/** 花环：8 朵任意花合成，使用恢复 50 理智 */
	public static final Item WREATH = new WreathItem();
	/** 纸剑专属材料等级：数值与钻石一致（挖掘 8、攻击加成 4、等级 3、附魔 10），但耐久只有 50 */
	public static final net.minecraft.world.item.Tier PAPER_TIER = new net.minecraft.world.item.Tier() {
		@Override
		public int getUses() {
			return 50;
		}

		@Override
		public float getSpeed() {
			return 8.0f;
		}

		@Override
		public float getAttackDamageBonus() {
			return 4.0f;
		}

		@Override
		public net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> getIncorrectBlocksForDrops() {
			return Tiers.DIAMOND.getIncorrectBlocksForDrops();
		}

		@Override
		public int getEnchantmentValue() {
			return 10;
		}

		@Override
		public Ingredient getRepairIngredient() {
			return Ingredient.of(Items.PAPER);
		}
	};
	/** 纸剑：数值与钻石剑一致（攻击 7、攻速 1.6），耐久仅 50；名称金色 */
	public static final Item PAPER_SWORD = new SwordItem(PAPER_TIER,
			new Item.Properties().attributes(SwordItem.createAttributes(PAPER_TIER, 3, -2.4f)));
	/** 纸皇冠：头盔位装备，白色纸质王冠纹理；耐久 50，防御 1 */
	public static final ArmorMaterial PAPER_CROWN_MATERIAL = new ArmorMaterial(
			Map.of(ArmorItem.Type.HELMET, 1),
			0,
			SoundEvents.ARMOR_EQUIP_LEATHER,
			() -> Ingredient.of(Items.PAPER),
			List.of(new ArmorMaterial.Layer(ShirizhongyanMod.id("paper_crown"))),
			0.0f, 0.0f);
	public static final Item PAPER_CROWN = new ArmorItem(Holder.direct(PAPER_CROWN_MATERIAL), ArmorItem.Type.HELMET,
			new Item.Properties().durability(50));
	/** 手指：爆燃专属技能「断指」扣两颗心获得，右键掷出雪球实体（v2.9.23 起经技能轮盘释放） */
	public static final Item FINGER = new FingerItem();
	/** 原物之石：原物回响期间占住快捷栏第 1 格的那组原石，不放进创造标签页（玩家拿不到） */
	public static final Item YUAN_WU_STONE = new YuanWuStoneItem(new Item.Properties());

	private static final Map<String, Item> EYE_ITEMS = new HashMap<>();

	/** 专属创造标签页「终焉回响」 */
	public static final CreativeModeTab TAB = FabricItemGroup.builder()
			.icon(() -> new ItemStack(REVERB_EYE))
			.title(Component.translatable("itemGroup.shirizhongyan"))
			.displayItems((displayContext, entries) -> {
				entries.accept(REVERB_EYE);
				entries.accept(WREATH);
				entries.accept(PAPER_SWORD);
				entries.accept(PAPER_CROWN);
				entries.accept(FINGER);
				entries.accept(com.shirizhongyan.block.ModBlocks.ECHO_DISPLAY_ITEM);
				for (Item eye : EYE_ITEMS.values()) {
					entries.accept(eye);
				}
			})
			.build();

	public static void register() {
		Registry.register(BuiltInRegistries.ITEM, ShirizhongyanMod.id("reverb_eye"), REVERB_EYE);
		Registry.register(BuiltInRegistries.ITEM, ShirizhongyanMod.id("hua_huan"), WREATH);
		Registry.register(BuiltInRegistries.ITEM, ShirizhongyanMod.id("paper_sword"), PAPER_SWORD);
		Registry.register(BuiltInRegistries.ITEM, ShirizhongyanMod.id("paper_crown"), PAPER_CROWN);
		Registry.register(BuiltInRegistries.ITEM, ShirizhongyanMod.id("finger"), FINGER);
		Registry.register(BuiltInRegistries.ITEM, ShirizhongyanMod.id("yuan_wu_stone"), YUAN_WU_STONE);

		for (Reverb r : Reverbs.ALL.values()) {
			Item eye = new ReverbEyeItem(r.id);
			EYE_ITEMS.put(r.id, eye);
			Registry.register(BuiltInRegistries.ITEM, ShirizhongyanMod.id(r.id + "_eye"), eye);
		}

		// 激发之眼：非回响专属眼（右键提升理智上限）
		Item jiFaEye = new ReverbEyeItem("ji_fa");
		EYE_ITEMS.put("ji_fa", jiFaEye);
		Registry.register(BuiltInRegistries.ITEM, ShirizhongyanMod.id("ji_fa_eye"), jiFaEye);

		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, ShirizhongyanMod.id("main"), TAB);
	}

	/** 根据回响 id 获取对应专属眼球物品 */
	public static Item getEyeItem(String reverbId) {
		return EYE_ITEMS.getOrDefault(reverbId, REVERB_EYE);
	}
}
