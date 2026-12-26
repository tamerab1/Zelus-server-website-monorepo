package io.ruin.model.activities.wilderness;

import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.dialogue.MessageDialogue;
import io.ruin.model.inter.dialogue.OptionsDialogue;
import io.ruin.model.inter.utils.Option;
import io.ruin.model.map.Bounds;
import io.ruin.model.map.object.actions.ObjectAction;

public class BloodyChest {

	// Objects
	private static final int CLOSED_CHEST = 32572;

	// Items
	private static final int BLOODY_KEY_EASY = 3606;
	private static final int BLOODY_KEY_MEDIUM = 3608;
	private static final int BLOODY_KEY_HARD = 7297;

	// Bounds
	public static final Bounds BLOODY_DUNGEON = new Bounds(3004, 10230, 3061, 10293, -1);

	public static void attemptPickupBloodyKey(Player player) {
		if (player.bloodyKeyWarning) {
			player.dialogue(
				new MessageDialogue("<col=ff0000>Warning:</col> Picking up this key will high-risk skull you, teleblock you, and all players will be able to attack you!"),
				new OptionsDialogue("Are you sure you wish to pickup this key?",
					new Option("Yes, I'm brave.", () -> pickupBloodyKey(player)),
					new Option("Eep! No thank you.", () -> player.sendFilteredMessage("You decide to not to pickup the key.")),
					new Option("Yes please, don't show this message again.", () -> {
						player.bloodyKeyWarning = false;
						pickupBloodyKey(player);
					}))
			);
		} else {
			pickupBloodyKey(player);
		}
	}

	public static void pickupBloodyKey(Player player) {

	}

	public static boolean hasBloodyKey(Player player) {
		return player.getInventory().hasId(BLOODY_KEY_EASY) ||
			player.getInventory().hasId(BLOODY_KEY_MEDIUM) ||
			player.getInventory().hasId(BLOODY_KEY_HARD);
	}

	public static void register() {
		ObjectAction.register(CLOSED_CHEST, "open", (player, obj) -> {
			// no key source and no loot table exist: it used to ask for a key, "unlock" and give nothing
			player.sendMessage("The Bloody Chest is sealed shut. It isn't in use at the moment.");
		});
	}

}
