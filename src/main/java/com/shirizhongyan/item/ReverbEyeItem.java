package com.shirizhongyan.item;

import com.shirizhongyan.sanity.MobName;
import com.shirizhongyan.sanity.MobReverbManager;
import com.shirizhongyan.sanity.SanityManager;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.InteractionResult;

import java.util.ArrayList;
import java.util.List;

/**
 * 回响之眼物品。reverbId 为 null 表示通用回响之眼（随机给生物按入一种回响）；
 * 否则为专属眼球（给生物按入那一种 / 激发之眼加理智上限）。
 *
 * <p><b>右键生物</b>这一路是另一套语义：把回响「嫁接」进它体内。</p>
 * <ul>
 *   <li>通用回响之眼：随机按入一种它还没有的回响，<b>消耗 1 枚</b>；</li>
 *   <li>{@code 嫁接之眼}（jia_jie）：不按回响，只授予<b>嫁接能力</b>——此后它杀死任何生物
 *       都会夺走对方的全部回响，头顶挂 {@code §b[嫁接]}；</li>
 *   <li>具体回响眼（18 种生物回响之一）：按入那一种，不消耗；</li>
 *   <li>玩家专属回响（灵视/双生花/癫人/招灾/破万法/原物/巧物……）：按不进去，明说。</li>
 * </ul>
 *
 * <p><b>以前为什么「右键没反应」</b>：旧实现只认 {@code MOB_REVERBS} 里的 18 个 id，
 * 其它一律 {@code return PASS}。而 {@code PASS} 会让客户端继续走 {@code startUseItem}
 * 的物品使用分支 —— 也就是说拿着「嫁接之眼」右键生物，既没嫁接到，眼还被
 * {@link #use} 当普通眼球吃掉了，看起来就是「右键无效」。
 * 现在除了激发之眼（仍然 {@code PASS}，右键生物照旧加理智上限），
 * 其余分支都明确 {@code CONSUME}（成功或提示），不会再掉进「吃眼」的兜底。</p>
 */
public class ReverbEyeItem extends Item {
	/** 一只生物能装下的回响名额（含嫁接能力这一个） */
	private static final int CAP = MobReverbManager.MAX_REVERBS_TOTAL;

	private final String reverbId;

	public ReverbEyeItem(String reverbId) {
		super(new Item.Properties().stacksTo(16));
		this.reverbId = reverbId;
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
			boolean consumed;
			if ("ji_fa".equals(this.reverbId)) {
				// 激发之眼：右键提升理智上限（不走回响解锁逻辑）
				consumed = SanityManager.useInspireEye(serverPlayer);
			} else {
				consumed = SanityManager.eatEye(serverPlayer, this.reverbId);
			}
			if (consumed && !player.getAbilities().instabuild) {
				player.getItemInHand(hand).shrink(1);
			}
		}
		return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
	}

	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
		if (player.level().isClientSide) {
			// 客户端只负责「这一下算数」：不 CONSUME 的话客户端会继续去调 use()，
			// 手里的眼就被当成普通眼球吃掉了。
			return InteractionResult.SUCCESS;
		}
		if (target instanceof Player) {
			return InteractionResult.PASS;
		}
		if (!(target instanceof Mob mob)) {
			return InteractionResult.CONSUME;
		}
		// 名字用它「本来叫什么」：customName 里挂着 §b[爆闪] 这类尾巴，
		// 直接 getName() 会把标签当名字念出来（「[爆闪]」已经会嫁接了）。
		// 原本没名字的怪就不点名，用「它」。
		String who = label(mob);

		// 激发之眼不参与生物嫁接：照旧走 use() 加理智上限
		if ("ji_fa".equals(this.reverbId)) {
			return InteractionResult.PASS;
		}

		// 嫁接之眼：只给「嫁接能力」，不给回响
		if ("jia_jie".equals(this.reverbId)) {
			if (MobReverbManager.isGraftCapable(mob)) {
				tell(player, "§7" + who + "已经会嫁接了——它杀死生物便继承对方的回响。");
				return InteractionResult.CONSUME;
			}
			MobReverbManager.grantGraftAbility(mob);
			tell(player, "§b你把「嫁接之眼」按入" + who + "的眉心——它学会了嫁接。"
					+ "此后它杀死任何生物，都会夺走对方身上的回响。");
			return InteractionResult.CONSUME;
		}

		// 名额已满（含嫁接最多 5 个）：先挡住，别白白吃掉眼球
		if (MobReverbManager.atReverbCap(mob)) {
			tell(player, "§7" + who + "体内已经挂满了（含嫁接最多 " + CAP + " 个），再也按不进新的回响了。");
			return InteractionResult.CONSUME;
		}

		// 通用回响之眼：随机按入一种它还没有的
		if (this.reverbId == null) {
			List<String> pool = new ArrayList<>();
			for (String rid : MobReverbManager.MOB_REVERBS) {
				if (!MobReverbManager.hasReverb(mob, rid)) {
					pool.add(rid);
				}
			}
			if (pool.isEmpty()) {
				tell(player, "§7" + who + "体内已经承载了全部回响，再按不进去了。");
				return InteractionResult.CONSUME;
			}
			String rid = pool.get(player.getRandom().nextInt(pool.size()));
			MobReverbManager.assignReverb(mob, rid);
			if (!player.getAbilities().instabuild) {
				// 用「手上这个栈」而不是参数副本：确保扣的是玩家真正握着的那一叠
				player.getItemInHand(hand).shrink(1);
			}
			if (player instanceof ServerPlayer sp) {
				com.shirizhongyan.advancement.Adv.onInject(sp, mob);
			}
			tell(player, "§b你把回响之眼按入" + who + "的眉心——它获得了「"
					+ MobReverbManager.name(rid) + "」的回响。");
			return InteractionResult.CONSUME;
		}

		// 具体生物回响之眼
		if (MobReverbManager.MOB_REVERBS.contains(this.reverbId)) {
			if (!MobReverbManager.assignReverb(mob, this.reverbId)) {
				tell(player, "§7" + who + "体内已有「"
						+ MobReverbManager.name(this.reverbId) + "」的回响——同一种按不进第二次。");
				return InteractionResult.CONSUME;
			}
			if (player instanceof ServerPlayer sp) {
				com.shirizhongyan.advancement.Adv.onInject(sp, mob);
			}
			tell(player, "§b你将回响之眼按入" + who + "的眉心——它获得了「"
					+ MobReverbManager.name(this.reverbId) + "」的回响。");
			return InteractionResult.CONSUME;
		}

		// 玩家专属回响：按不进生物体内。这里必须 CONSUME，否则客户端会回退到 use()
		// 把这枚眼当成普通眼球吃掉。
		tell(player, "§7「" + MobReverbManager.name(this.reverbId) + "」是人的回响，按不进"
				+ who + "体内。");
		return InteractionResult.CONSUME;
	}

	/** 提示语里的称呼：有本名就「阿黄」，没有就「它」 */
	private static String label(Mob mob) {
		String n = MobName.original(mob);
		return n.isEmpty() ? "它" : "「" + n + "」";
	}

	private static void tell(Player player, String text) {
		player.displayClientMessage(net.minecraft.network.chat.Component.literal(text), false);
	}
}
