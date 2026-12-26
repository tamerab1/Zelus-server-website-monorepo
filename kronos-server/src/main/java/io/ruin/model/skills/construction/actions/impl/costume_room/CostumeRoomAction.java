package io.ruin.model.skills.construction.actions.impl.costume_room;

import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.Interface;
import io.ruin.model.inter.InterfaceHandler;
import io.ruin.model.inter.actions.DefaultAction;
import io.ruin.model.inter.actions.SimpleAction;
import io.ruin.model.inter.actions.SlotAction;
import io.ruin.model.inter.dialogue.OptionsDialogue;
import io.ruin.model.inter.utils.Option;
import io.ruin.model.item.Item;
import io.ruin.model.item.actions.ItemObjectAction;
import io.ruin.model.map.object.GameObject;
import io.ruin.model.map.object.actions.ObjectAction;
import io.ruin.model.skills.construction.Buildable;
import io.ruin.model.skills.construction.Hotspot;

import java.util.Arrays;
import java.util.Objects;

import static io.ruin.model.skills.construction.actions.impl.costume_room.CostumeStorage.*;

/**
 * @author Glabay | Glabay-Studios
 * @project reason-server
 * @social Discord: Glabay
 * @since 2025-07-08
 */
public class CostumeRoomAction {

	private static final CostumeStorage[] TREASURE_TRAILS = { BEGINNER_TREASURE_TRAILS, EASY_TREASURE_TRAILS,
		MEDIUM_TREASURE_TRAILS, HARD_TREASURE_TRAILS, ELITE_TREASURE_TRAILS, MASTER_TREASURE_TRAILS };

	public static void register() {
		for (Buildable b : Hotspot.FANCY_DRESS_BOX.getBuildables()) {
			int closed = b.getBuiltObjects()[0];
			int open = closed + 1;
			ObjectAction.register(closed, "open", (player, obj) -> open(player, obj, open));
			ObjectAction.register(open, "close", (player, obj) -> close(player, obj, closed));
			ObjectAction.register(open, "search", (player, obj) -> CostumeStorage.open(player, 0, FANCY_DRESS_BOX));
			ItemObjectAction.register(open, (player, item, obj) -> CostumeStorage.deposit(player, item, true, FANCY_DRESS_BOX));
			b.setRemoveTest((player, room) -> checkStorageEmpty(player, FANCY_DRESS_BOX));
		}

		for (Buildable b : Hotspot.TOY_BOX.getBuildables()) {
			int closed = b.getBuiltObjects()[0];
			int open = closed + 1;
			ObjectAction.register(closed, "open", (player, obj) -> open(player, obj, open));
			ObjectAction.register(open, "close", (player, obj) -> close(player, obj, closed));
			ObjectAction.register(open, "search", (player, obj) -> CostumeStorage.open(player, 0, TOY_BOX));
			ItemObjectAction.register(open, (player, item, obj) -> CostumeStorage.deposit(player, item, true, TOY_BOX));
			b.setRemoveTest((player, room) -> checkStorageEmpty(player, TOY_BOX));
		}

		for (Buildable b : Hotspot.ARMOUR_CASE.getBuildables()) {
			int closed = b.getBuiltObjects()[0];
			int open = closed + 1;
			ObjectAction.register(closed, "open", (player, obj) -> open(player, obj, open));
			ObjectAction.register(open, "close", (player, obj) -> close(player, obj, closed));
			ObjectAction.register(open, "search", (player, obj) -> CostumeStorage.open(player, 0, ARMOUR_CASE));
			ItemObjectAction.register(open, (player, item, obj) -> CostumeStorage.deposit(player, item, true, ARMOUR_CASE));
			b.setRemoveTest((player, room) -> checkStorageEmpty(player, ARMOUR_CASE));
		}

		for (Buildable b : Hotspot.MAGIC_WARDROBE.getBuildables()) {
			int closed = b.getBuiltObjects()[0];
			int open = closed + 1;
			ObjectAction.register(closed, "open", (player, obj) -> open(player, obj, open));
			ObjectAction.register(open, "close", (player, obj) -> close(player, obj, closed));
			ObjectAction.register(open, "search", (player, obj) -> CostumeStorage.open(player, 0, MAGIC_WARDROBE));
			ItemObjectAction.register(open, (player, item, obj) -> CostumeStorage.deposit(player, item, true, MAGIC_WARDROBE));
			b.setRemoveTest((player, room) -> checkStorageEmpty(player, MAGIC_WARDROBE));
		}

		for (Buildable b : Hotspot.CAPE_RACK.getBuildables()) {
			int open = b.getBuiltObjects()[0];
			ObjectAction.register(open, "search", (player, obj) -> CostumeStorage.open(player, 0, CAPE_RACK));
			ItemObjectAction.register(open, (player, item, obj) -> CostumeStorage.deposit(player, item, true, CAPE_RACK));
			b.setRemoveTest((player, room) -> checkStorageEmpty(player, CAPE_RACK));
		}

		for (Buildable b : Hotspot.TREASURE_CHEST.getBuildables()) {
			int closed = b.getBuiltObjects()[0];
			int open = closed + 1;
			ObjectAction.register(closed, "open", (player, obj) -> open(player, obj, open));
			ObjectAction.register(open, "close", (player, obj) -> close(player, obj, closed));
			ObjectAction.register(open, "search", (player, obj) -> CostumeStorage.open(player, 0, TREASURE_TRAILS));
			ItemObjectAction.register(open, (player, item, obj) -> CostumeStorage.deposit(player, item, true, TREASURE_TRAILS));

			b.setRemoveTest((player, room) -> checkStorageEmpty(player, TREASURE_TRAILS));
		}

	}

	private static boolean checkStorageEmpty(Player player, CostumeStorage... types) {
		// this looked at the shared costume list, which is never empty: no costume furniture could ever be removed
		if (!CostumeStorage.isEmpty(player, types)) {
			player.sendMessage("You must take all the items from inside before you can remove it.");
			return false;
		}
		return true;
	}

	private static void open(Player player, GameObject obj, int open) {
		player.animate(536);
		obj.setId(open);
	}

	private static void close(Player player, GameObject obj, int closed) {
		player.animate(535);
		obj.setId(closed);
	}
}
