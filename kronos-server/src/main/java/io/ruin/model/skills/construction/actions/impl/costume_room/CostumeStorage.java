package io.ruin.model.skills.construction.actions.impl.costume_room;

import io.ruin.cache.EnumMap;
import io.ruin.cache.ObjType;
import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.handlers.OptionScroll;
import io.ruin.model.inter.utils.Option;
import io.ruin.model.item.Item;
import io.ruin.model.skills.construction.Buildable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-07-07
 */
public enum CostumeStorage {
	FANCY_DRESS_BOX(3291),
	ARMOUR_CASE(3290),
	MAGIC_WARDROBE(3289),
	CAPE_RACK(3292),
	BEGINNER_TREASURE_TRAILS(3293),
	EASY_TREASURE_TRAILS(3294),
	MEDIUM_TREASURE_TRAILS(3295),
	HARD_TREASURE_TRAILS(3296),
	ELITE_TREASURE_TRAILS(3297),
	MASTER_TREASURE_TRAILS(3298),
	TOY_BOX(3299),
	;

	private static final int PAGE = 100;

	private final int enumMapId;
	private Set<Integer> items;

	CostumeStorage(int enumMapId) {
		this.enumMapId = enumMapId;
	}

	/** Every costume piece this storage takes (the cache's costume enums). */
	private Set<Integer> items() {
		if (items == null) {
			Set<Integer> ids = new LinkedHashSet<>();
			EnumMap costumes = EnumMap.get(enumMapId);
			if (costumes != null && costumes.intValues != null)
				for (int displayed : costumes.intValues)
					ids.addAll(new Outfit(displayed).contents().keySet());
			ids.removeIf(id -> id <= 0);
			items = ids;
		}
		return items;
	}

	private static boolean accepts(int id, CostumeStorage... storages) {
		return Arrays.stream(storages).anyMatch(storage -> storage.items().contains(id));
	}

	private static List<Integer> stored(Player player, CostumeStorage... storages) {
		return player.house.getCostumeItems().keySet().stream().filter(id -> accepts(id, storages)).sorted().toList();
	}

	public static boolean isEmpty(Player player, CostumeStorage... storages) {
		return player.house == null || stored(player, storages).isEmpty();
	}

	/** The pieces this player keeps here: click one to take it out. */
	public static void open(Player player, int page, CostumeStorage... storages) {
		if (player.house == null) {
			player.sendMessage("You need a house of your own to store costumes.");
			return;
		}
		List<Integer> stored = stored(player, storages);
		int from = page * PAGE < stored.size() ? page * PAGE : 0;
		int to = Math.min(stored.size(), from + PAGE);
		List<Option> options = new ArrayList<>();
		options.add(new Option("Store all matching items from my inventory", () -> {
			depositAll(player, storages);
			open(player, page, storages);
		}));
		for (int id : stored.subList(from, to))
			options.add(new Option("Take " + ObjType.get(id).name, () -> {
				withdraw(player, id);
				open(player, page, storages);
			}));
		if (stored.size() > PAGE)
			options.add(new Option("Next page", () -> open(player, to < stored.size() ? from / PAGE + 1 : 0, storages)));
		OptionScroll.open(player, "Costume storage (" + stored.size() + " stored)", options);
	}

	/** One of each piece, as the player's own saved list (House.costumeItems). */
	public static boolean deposit(Player player, Item item, boolean message, CostumeStorage... storages) {
		String refused = null;
		if (player.house == null)
			refused = "You need a house of your own to store costumes.";
		else if (item == null || !accepts(item.getId(), storages))
			refused = "You can't store that here.";
		else if (item.hasAttributes())
			refused = "You can't store an item that holds charges or upgrades.";
		else if (player.house.getCostumeItems().containsKey(item.getId()))
			refused = "You already have one of those stored.";
		if (refused != null) {
			if (message)
				player.sendMessage(refused);
			return false;
		}
		if (player.getInventory().remove(item.getId(), 1) != 1)
			return false;
		player.house.getCostumeItems().put(item.getId(), 1);
		if (message)
			player.sendMessage("You store the " + item.getDef().name + ".");
		return true;
	}

	private static void depositAll(Player player, CostumeStorage... storages) {
		int count = 0;
		for (Item item : player.getInventory().getItems().clone())
			if (item != null && deposit(player, item, false, storages))
				count++;
		player.sendMessage(count == 0 ? "You aren't carrying anything new that can be stored here."
			: "You store " + count + " item" + (count == 1 ? "" : "s") + ".");
	}

	private static void withdraw(Player player, int id) {
		if (!player.getInventory().hasRoomFor(id)) {
			player.sendMessage("You don't have room for that item.");
			return;
		}
		if (player.house.getCostumeItems().remove(id) != null)
			player.getInventory().add(id, 1);
	}

	public static int getMaxStorageForBuiltObject(Buildable storageUnit) {
		return switch (storageUnit) {
			case OAK_CAPE_RACK -> 0;
			case OAK_MAGIC_WARDROBE, TEAK_CAPE_RACK -> 1;
			case OAK_ARMOUR_CASE, CARVED_OAK_MAGIC_WARDROBE, OAK_FANCY_DRESS_BOX -> 2;
			case TEAK_MAGIC_WARDROBE -> 3;
			case TEAK_ARMOUR_CASE, CARVED_TEAK_MAGIC_WARDROBE, TEAK_FANCY_DRESS_BOX -> 4;
			case MAHOGANY_MAGIC_WARDROBE, MAHOGANY_CAPE_RACK -> 5;
			case GILDED_MAGIC_WARDROBE -> 6;
			case GILDED_CAPE_RACK -> 10;
			default -> Integer.MAX_VALUE;
		};
	}
}
