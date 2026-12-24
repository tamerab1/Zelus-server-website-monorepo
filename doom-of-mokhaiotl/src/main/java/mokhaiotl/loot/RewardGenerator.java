package mokhaiotl.loot;

import core.api.Random;
import io.ruin.cache.Icon;
import io.ruin.cache.ItemID;
import io.ruin.model.content.drop_rate.DropRateBonusManager;
import io.ruin.model.entity.player.Player;
import io.ruin.model.item.Item;
import io.ruin.utility.Broadcast;

import java.util.ArrayList;
import java.util.List;

/**
 * Rewards for one cleared delve, following the OSRS Doom of Mokhaiotl drop mechanics.
 *
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-08-20
 */
public class RewardGenerator {

	private static final int DOM_PET = 31130;

	public List<Item> generateLoot(Player player) {
		int delveLevel = player.get("MOKHAIOTL_DELVE_LEVEL", 1);
		var bonus = 1 + DropRateBonusManager.getInstance().getTotalBonusDropRate(player) / 100.0;
		var rewards = new ArrayList<Item>();

		// Guaranteed demon tears from delve 3
		var tears = getGuaranteedTears(delveLevel);
		if (tears > 0)
			rewards.add(new Item(ItemID.DEMON_TEAR, tears));

		rollUnique(player, delveLevel, bonus, rewards);
		rollDom(player, delveLevel, bonus, rewards);

		// One roll on the regular table; quantities are rolled as at delve 3, then Qn = Q3 + trunc(Q3 x Mn)
		var regular = Loot.LOOT_TABLE.rollItem();
		if (regular != null) {
			var multiplier = getQuantityMultiplier(delveLevel);
			var amount = regular.getAmount() + (int) (regular.getAmount() * multiplier);
			rewards.add(new Item(regular.getId(), Math.max(1, amount)));
		}

		// Elite clue: 1/75 at delves 1-2, 1/50 afterwards
		if (Random.get() < bonus / (delveLevel <= 2 ? 75.0 : 50.0))
			rewards.add(new Item(ItemID.CLUE_SCROLL_ELITE, 1));
		return rewards;
	}

	/** Each eligible unique has the same per-item rate; at most one unique per delve. */
	private void rollUnique(Player player, int delveLevel, double bonus, List<Item> rewards) {
		var uniques = getEligibleUniques(delveLevel);
		var perItemRate = getUniqueRate(delveLevel);
		if (uniques.isEmpty() || perItemRate <= 0)
			return;
		if (Random.get() >= bonus * uniques.size() / perItemRate)
			return;
		var unique = new Item(Random.get(uniques), 1);
		rewards.add(unique);
		announce(player, unique, delveLevel);
	}

	/** Dom: 1/1,000 at delve 6, 1/750 at 7, 1/500 at 8 and 1/250 from delve 9. */
	private void rollDom(Player player, int delveLevel, double bonus, List<Item> rewards) {
		var rate = switch (delveLevel) {
			case 1, 2, 3, 4, 5 -> 0;
			case 6 -> 1_000;
			case 7 -> 750;
			case 8 -> 500;
			default -> 250;
		};
		if (rate == 0 || Random.get() >= bonus / rate)
			return;
		var pet = new Item(DOM_PET, 1);
		rewards.add(pet);
		announce(player, pet, delveLevel);
	}

	private List<Integer> getEligibleUniques(int delveLevel) {
		if (delveLevel <= 1)
			return List.of();
		if (delveLevel == 2)
			return List.of(ItemID.MOKHAIOTL_CLOTH);
		if (delveLevel == 3)
			return List.of(ItemID.MOKHAIOTL_CLOTH, ItemID.EYE_OF_AYAK);
		return List.of(ItemID.MOKHAIOTL_CLOTH, ItemID.EYE_OF_AYAK, ItemID.AVERNIC_TREDS);
	}

	/** The "1 in N" rate of each eligible unique. */
	private int getUniqueRate(int delveLevel) {
		return switch (delveLevel) {
			case 1 -> 0;
			case 2 -> 2_500;
			case 3 -> 2_000;
			case 4 -> 1_350;
			case 5 -> 810;
			case 6 -> 765;
			case 7 -> 720;
			case 8 -> 630;
			default -> 540;
		};
	}

	private double getQuantityMultiplier(int delveLevel) {
		return switch (delveLevel) {
			case 1 -> -0.5;
			case 2 -> -0.35;
			case 3 -> 0;
			case 4 -> 0.05;
			case 5 -> 0.1;
			case 6 -> 0.12;
			case 7 -> 0.14;
			case 8 -> 0.17;
			default -> 0.2;
		};
	}

	/** 50 at delve 3, +10 per delve, capped at 100 from delve 8. */
	private int getGuaranteedTears(int delveLevel) {
		if (delveLevel < 3)
			return 0;
		return Math.min(100, 50 + (delveLevel - 3) * 10);
	}

	private void announce(Player player, Item item, int delveLevel) {
		Broadcast.WORLD.sendNewsDropMessage(player, Icon.RARE_DROP,
			"<col=000000>" + player.getName(),
			" received <shad=D80808>" + item.getDef().name.toLowerCase() + "</shad> from the Doom of Mokhaiotl (delve "
				+ delveLevel + ")!");
	}
}
