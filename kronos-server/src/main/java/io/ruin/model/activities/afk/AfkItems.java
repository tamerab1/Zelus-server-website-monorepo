package io.ruin.model.activities.afk;

import io.ruin.api.utils.Random;
import io.ruin.cache.Color;
import io.ruin.cache.ObjType;
import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.dialogue.OptionsDialogue;
import io.ruin.model.inter.utils.Option;
import io.ruin.model.item.Item;
import io.ruin.model.item.actions.ItemAction;
import io.ruin.model.stat.StatType;

import java.util.Map;

/**
 * The AFK Sanctuary's items (cache stage 64) and their effects:
 * <ul>
 * <li>42816 Karn AFK tokens (the shop currency), 42817 AFK skiller scroll (2x sanctuary XP for 6 hours), 42818 AFK fortune
 * scroll (+10% drop rate for 30 minutes, Player.calculateDropRate), 42819 Five Seals entry pass (the next Five Seals run
 * pays x1.25, FiveSealsRun.payout; entry to the Seals is free, so the pass is a blessing), 42820 AFK mystery box.</li>
 * <li>Untradeable, so always kept on death (IKOD keeps every untradeable): our items and every AFK Shop item, set at
 * boot ({@link #register}) - note this makes those official items (outfits, slippers, ...) untradeable everywhere.</li>
 * <li>Skilling outfits: +2.5% sanctuary XP a piece, +10% for the set, in their skill.</li>
 * </ul>
 * Scroll timers run while online only, like the server's other boost scrolls (saved as ticks left on every tick).
 */
public final class AfkItems {

	private AfkItems() {
	}

	public static final int TOKENS = 42816, SKILLER_SCROLL = 42817, FORTUNE_SCROLL = 42818, SEAL_PASS = 42819, MYSTERY_BOX = 42820,
		AFK_CAPE = 42821, CRIMSON_WISP = 42822, AFK_PARTYHAT = 42829, SKILL_LAMP = 11187;
	static final int SKILLER_TICKS = 6 * 6000, FORTUNE_TICKS = 30 * 100;

	/** skilling outfit pieces per skill (head, body, legs, feet[, hands]) */
	private static final Map<StatType, int[]> OUTFITS = Map.of(
		StatType.Woodcutting, new int[] { 10941, 10939, 10940, 10933 },   // lumberjack
		StatType.Mining, new int[] { 12013, 12014, 12015, 12016 },        // prospector
		StatType.Fishing, new int[] { 13258, 13259, 13260, 13261 },       // angler
		StatType.Thieving, new int[] { 5554, 5553, 5555, 5557, 5556 },    // rogue
		StatType.Firemaking, new int[] { 20708, 20704, 20706, 20710 },    // pyromancer
		StatType.Runecrafting, new int[] { 26850, 26852, 26854, 26856 }   // raiments of the eye
	);

	static void register() {
		ItemAction.registerInventory(SKILLER_SCROLL, "read", (p, item) -> confirmScroll(p, item, true));
		ItemAction.registerInventory(FORTUNE_SCROLL, "read", (p, item) -> confirmScroll(p, item, false));
		ItemAction.registerInventory(SEAL_PASS, "read", (p, item) -> p.dialogue(new OptionsDialogue(
			"Bless your next Five Seals run (x1.25 pay)?",
			new Option("Yes, read the pass.", () -> {
				if (p.getInventory().remove(SEAL_PASS, 1) != 1) // gone since the question: nothing happens
					return;
				p.afkSealPasses++;
				p.sendMessage(Color.DARK_GREEN.wrap("The pass glows: your next " + p.afkSealPasses + " Five Seals run"
					+ (p.afkSealPasses == 1 ? "" : "s") + " pay x1.25."));
			}),
			new Option("Not yet."))));
		ItemAction.registerInventory(MYSTERY_BOX, "open", (p, item) -> {
			if (p.getInventory().getFreeSlots() < 1) {
				p.sendMessage("You need a free inventory slot to open the box.");
				return;
			}
			if (p.getInventory().remove(MYSTERY_BOX, 1) == 1)
				openBox(p);
		});
		for (int id : new int[] { TOKENS, SKILLER_SCROLL, FORTUNE_SCROLL, SEAL_PASS, MYSTERY_BOX, AFK_CAPE, CRIMSON_WISP })
			untradeable(id);
		for (int id : AfkShop.allItemIds())
			untradeable(id);
	}

	private static void untradeable(int id) {
		ObjType def = ObjType.get(id);
		if (def == null)
			return;
		def.tradeable = false;
		int noted = def.notedId;
		if (noted > 0 && noted != id && ObjType.get(noted) != null)
			ObjType.get(noted).tradeable = false;
	}

	private static void confirmScroll(Player p, Item item, boolean skiller) {
		String what = skiller ? "double AFK Sanctuary XP for 6 hours" : "+10% drop rate for 30 minutes";
		p.dialogue(new OptionsDialogue("Read the scroll: " + what + "?",
			new Option("Yes.", () -> {
				if (p.getInventory().remove(skiller ? SKILLER_SCROLL : FORTUNE_SCROLL, 1) != 1) // gone since the question
					return;
				io.ruin.utility.TickDelay timer = skiller ? p.afkSkillerTimer : p.afkFortuneTimer;
				int left = Math.max(0, timer.remaining());
				long total = Math.min(Integer.MAX_VALUE / 2, (long) left + (skiller ? SKILLER_TICKS : FORTUNE_TICKS));
				timer.delay((int) total);
				saveTimers(p);
				p.sendMessage(Color.DARK_GREEN.wrap("You read the scroll: " + what + " (" + AfkTime.duration(total) + " left)."));
			}),
			new Option("No.")));
	}

	/** Player.updateTimers, every tick: the scrolls' time left, saved with the player */
	public static void saveTimers(Player p) {
		p.afkSkillerRemaining = Math.max(0, p.afkSkillerTimer.remaining());
		p.afkFortuneRemaining = Math.max(0, p.afkFortuneTimer.remaining());
	}

	static void restoreTimers(Player p) {
		if (p.afkSkillerRemaining > 0)
			p.afkSkillerTimer.delay(p.afkSkillerRemaining);
		if (p.afkFortuneRemaining > 0)
			p.afkFortuneTimer.delay(p.afkFortuneRemaining);
	}

	/** Player.calculateDropRate: the AFK fortune scroll's +10% */
	public static int dropRateBonus(Player p) {
		return p.afkFortuneTimer != null && p.afkFortuneTimer.isDelayed() ? 10 : 0;
	}

	/** FiveSealsRun.payout: a read Five Seals entry pass blesses one run (x1.25) */
	public static double sealPassMultiplier(Player p) {
		if (p.afkSealPasses <= 0)
			return 1.0;
		p.afkSealPasses--;
		p.sendMessage(Color.DARK_GREEN.wrap("Your Five Seals entry pass blesses this run's pay (x1.25)."));
		return 1.25;
	}

	static double outfitBonus(Player p, StatType skill) {
		int[] set = OUTFITS.get(skill);
		if (set == null)
			return 0;
		int worn = 0;
		for (int id : set)
			if (p.getEquipment().hasId(id))
				worn++;
		return worn >= 4 ? 0.10 : worn * 0.025;
	}

	/** inventory, else bank (a full inventory and bank drops it under the player) */
	static void give(Player p, int id, int amount) {
		p.getInventory().addOrSendToBank(id, amount);
	}

	private static void openBox(Player p) {
		int roll = Random.get(1, 100);
		if (roll <= 55) {
			int tokens = Random.get(1000, 4000);
			give(p, TOKENS, tokens);
			p.sendMessage(Color.DARK_GREEN.wrap("The AFK mystery box holds " + tokens + " Karn AFK tokens."));
		} else if (roll <= 70) {
			give(p, FORTUNE_SCROLL, 1);
			p.sendMessage(Color.DARK_GREEN.wrap("The AFK mystery box holds an AFK fortune scroll."));
		} else if (roll <= 80) {
			give(p, SKILLER_SCROLL, 1);
			p.sendMessage(Color.DARK_GREEN.wrap("The AFK mystery box holds an AFK skiller scroll."));
		} else if (roll <= 90) {
			give(p, SEAL_PASS, 1);
			p.sendMessage(Color.DARK_GREEN.wrap("The AFK mystery box holds a Five Seals entry pass."));
		} else if (roll <= 98) {
			give(p, SKILL_LAMP, 1);
			p.sendMessage(Color.DARK_GREEN.wrap("The AFK mystery box holds an experience lamp."));
		} else {
			int[] slippers = { 27806, 23285, 23288 };
			int id = slippers[Random.get(0, slippers.length - 1)];
			give(p, id, 1);
			p.addToCollectionLog(new Item(id, 1));
			io.ruin.model.content.loyaltytitles.LoyaltyTitleManager.checkAllUnlocks(p);
			p.sendMessage(Color.DARK_GREEN.wrap("The AFK mystery box holds a pair of " + ObjType.get(id).name + "!"));
		}
	}
}
