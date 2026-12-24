package mokhaiotl.loot;

import io.ruin.cache.ItemID;
import io.ruin.model.entity.player.Player;
import io.ruin.model.item.Item;
import io.ruin.model.item.loot.LootItem;
import io.ruin.model.item.loot.LootTable;

import java.util.ArrayList;
import java.util.List;

/**
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-08-20
 */
public interface Loot {

	/** Set while the lobby chest's reward interface is open; its take/bank buttons require it. */
	String CHEST_OPEN_KEY = "MOKHAIOTL_CHEST_OPEN";

	static List<Item> getSortedItems(Player player) {
		var rewards = new ArrayList<Item>();
		for (var item : player.mokhaiotlRewardItems) {
			Item existing = null;
			for (var r : rewards) {
				if (r.getId() == item.getId()) {
					existing = r;
					break;
				}
			}
			if (existing != null)
				existing.setAmount(existing.getAmount() + item.getAmount());
			else
				rewards.add(new Item(item.getId(), item.getAmount()));
		}
		return rewards;
	}

	/**
	 * Hands the run's rewards to the player (bank or inventory, overflow dropped) and logs them.
	 * The list is emptied first so the same rewards can never be handed out twice.
	 */
	static void claim(Player player, boolean toBank) {
		var rewards = new ArrayList<>(player.mokhaiotlRewardItems);
		player.mokhaiotlRewardItems.clear();
		for (var item : rewards) {
			player.addToCollectionLog(item);
			var amount = item.getAmount();
			if (toBank)
				amount -= player.getBank().deposit(item.getId(), amount);
			if (amount > 0)
				player.getInventory().addOrDrop(item.getId(), amount);
		}
	}

	/**
	 * The regular table, one roll per delve with quantities as at delve 3 (OSRS). Weights are the
	 * wiki rates out of 312 (= 104 x 3, for raw shark 10/312 and shark lure 5/312).
	 */
	LootTable LOOT_TABLE = new LootTable()
		.addTable("Regular", 1,
			// Weapons and armour
			new LootItem(ItemID.DRAGON_MED_HELM + 1, 1, 15),
			new LootItem(ItemID.DRAGON_PLATELEGS + 1, 2, 4, 3),
			new LootItem(ItemID.MYSTIC_EARTH_STAFF + 1, 1, 15),
			new LootItem(ItemID.RUNE_PICKAXE + 1, 1, 3, 15),
			// Runes and ammunition
			new LootItem(ItemID.DEATH_RUNE, 50, 70, 15),
			new LootItem(ItemID.CHAOS_RUNE, 50, 70, 15),
			new LootItem(ItemID.EARTH_RUNE, 500, 1_000, 15),
			new LootItem(ItemID.FIRE_RUNE, 500, 1_000, 15),
			new LootItem(ItemID.CANNONBALL, 200, 600, 15),
			new LootItem(ItemID.ONYX_BOLTS, 5, 15, 15),
			// Ores
			new LootItem(ItemID.COAL + 1, 15, 50, 15),
			new LootItem(ItemID.GOLD_ORE + 1, 20, 60, 15),
			new LootItem(ItemID.RUNITE_ORE + 1, 3, 6, 15),
			// Seeds
			new LootItem(ItemID.CELASTRUS_SEED, 1, 9),
			new LootItem(ItemID.RANARR_SEED, 1, 3, 6),
			new LootItem(ItemID.SPIRIT_SEED, 1, 9),
			// Resources
			new LootItem(ItemID.AETHER_CATALYST, 151, 400, 15),
			new LootItem(ItemID.DRAGON_DART_TIP, 30, 90, 15),
			new LootItem(ItemID.RAW_SHARK + 1, 20, 35, 10),
			new LootItem(ItemID.SHARK_LURE, 40, 70, 5),
			new LootItem(ItemID.SUN_KISSED_BONES, 18, 75, 15),
			// Other
			new LootItem(ItemID.TOOTH_HALF_OF_MOON_KEY, 1, 3),
			new LootItem(ItemID.DEMON_TEAR, 100, 300, 21),
			new LootItem(ItemID.MOKHAIOTL_WAYSTONE, 1, 2, 21)
		);
}
