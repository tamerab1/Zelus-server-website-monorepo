package io.ruin.model.activities.afk;

import io.ruin.cache.Color;
import io.ruin.cache.ObjType;
import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.InterfaceHandler;
import io.ruin.model.inter.ToplevelComponent;
import io.ruin.model.inter.actions.DefaultAction;
import io.ruin.model.inter.actions.SimpleAction;
import io.ruin.model.inter.dialogue.OptionsDialogue;
import io.ruin.model.inter.utils.Option;
import io.ruin.model.item.Item;
import io.ruin.model.ScrollbarClientScript;
import io.ruin.network.PacketSender;
import lombok.extern.slf4j.Slf4j;

import java.util.*;

/**
 * The AFK Token Shop (window 1194, BuildKarnHub.afkShop; the Five Seals Token Shop's art with three tabs; user
 * 2026-11-21: "all items untradeable and always kept on death, zero raw GP or tradable BiS gear"). Paid in Karn AFK
 * tokens from the inventory. Outfits / Flex / Fuel, eight cards each; an outfit card sells the whole set. Every piece
 * (not the consumables) is on the "AFK Skilling" collection log page, whose completion gives the AFK Sovereign title
 * (LoyaltyTitle 30227) and skill lamps.
 * <p>
 * Server-side checks on every click: the window is open, the click's tab is the open tab, the amount is positive and
 * capped by the tokens held (long maths, no overflow), inventory room for every piece; the "Buy N for X?" question
 * re-runs all of them when answered. Buys of 50,000+ tokens are logged.
 * <p>
 * 2026-11-28 (user: "add a scroll option to the shop"): the cards sit in a scroll area (two rows of four show) with a
 * scrollbar; a tab holds up to {@link #CARDS} cards, unused card layers are hidden. The AFK Partyhat is the first card.
 */
@Slf4j
public final class AfkShop {

	private AfkShop() {
	}

	static final int GROUP = 1194, CLOSE = 5, FIRST_TAB = 7, TAB_STRIDE = 3, PURSE_ITEM = 16, PURSE = 17, SCROLL = 18,
		SCROLLBAR = 19, FIRST_CARD = 20, CARD_STRIDE = 7, INFO = 132, CARDS = 16, TABS = 3;
	/** a card's children: its layer, art, item grid, name, price, Buy button, Buy label */
	static final int C_LAYER = 0, C_ITEM = 2, C_NAME = 3, C_PRICE = 4, C_BUY = 5;
	/** the scroll area: 212 high, one row of cards = 106 */
	static final int SCROLL_HEIGHT = 212, ROW_HEIGHT = 106, PER_ROW = 4;
	private static final int INV_BASE = 3300, PURSE_INV = INV_BASE + CARDS, LOG_AT = 50_000;

	record Card(String name, int price, int[] items, boolean consumable, String info) {
		int icon() {
			return items[items.length > 1 ? 1 : 0];
		}
	}

	static Card set(String name, int price, String info, int... items) {
		return new Card(name, price, items, false, info);
	}

	static Card one(String name, int price, int item, String info) {
		return new Card(name, price, new int[] { item }, false, info);
	}

	static Card fuel(String name, int price, int item, String info) {
		return new Card(name, price, new int[] { item }, true, info);
	}

	static final Card[][] CATALOG = {
		{ // Outfits
			one("AFK Partyhat", 500_000, AfkItems.AFK_PARTYHAT, "A partyhat woven from the night sky the Sanctuary dreams of."),
			set("Corrupted armour set", 50_000, "Helm, platebody, platelegs and kiteshield of the corrupted Deadman look.", 20838, 20840, 20842, 20846),
			set("Evil chicken outfit", 60_000, "Head, wings, legs and feet of the Evil Chicken.", 20439, 20436, 20442, 20433),
			set("Chicken outfit", 30_000, "Head, wings, legs and feet: cluck.", 11021, 11020, 11022, 11019),
			set("Pheasant outfit", 20_000, "Hat, cape, legs and boots of the Forestry pheasant.", 28620, 28616, 28622, 28618),
			set("Zealot's robes", 15_000, "Helm, robe top, robe bottom and boots of the Zealots.", 25438, 25434, 25436, 25440),
			set("Dark squall robes", 15_000, "Hood, robe top and robe bottom of the Dark Squall.", 29566, 29568, 29570),
			set("Bomber outfit", 12_000, "Bomber jacket and cap.", 9944, 9945),
			one("Karn AFK cape", 100_000, AfkItems.AFK_CAPE, "Karn's crimson-and-gold cape for the Sanctuary's most patient."),
		},
		{ // Flex
			one("Red boxing gloves", 250_000, 42823, "Crimson-red boxing gloves."),
			one("Gold boxing gloves", 250_000, 42824, "Polished gold boxing gloves."),
			one("Black boxing gloves", 250_000, 42825, "Jet-black boxing gloves."),
			one("White boxing gloves", 250_000, 42826, "Pure white boxing gloves."),
			one("Cyan boxing gloves", 250_000, 42827, "Bright cyan boxing gloves."),
			one("Pink boxing gloves", 250_000, 42828, "Hot pink boxing gloves."),
			one("Rubber chicken", 200_000, 4566, "The classic. Squeak."),
			one("Gnome scarf", 50_000, 9470, "A cosy gnome scarf."),
		},
		{ // Fuel
			one("Bob the cat slippers", 5_000, 27806, "Slippers in the shape of Bob the cat."),
			one("Mole slippers", 5_000, 23285, "Slippers in the shape of a mole."),
			one("Frog slippers", 5_000, 23288, "Slippers in the shape of a frog."),
			one("Bonesack", 10_000, 7918, "A sack of bones to wear."),
			fuel("AFK skiller scroll", 15_000, AfkItems.SKILLER_SCROLL, "Read: double AFK Sanctuary XP for 6 hours of online time."),
			fuel("AFK fortune scroll", 8_000, AfkItems.FORTUNE_SCROLL, "Read: +10% drop rate for 30 minutes of online time."),
			fuel("Five Seals entry pass", 5_000, AfkItems.SEAL_PASS, "Read: your next run of The Five Seals pays x1.25."),
			fuel("AFK mystery box", 4_000, AfkItems.MYSTERY_BOX, "Tokens, scrolls, Five Seals passes, lamps and a rare pair of slippers."),
		},
	};

	/** every item the shop hands out (untradeable at boot, AfkItems.register) */
	static Set<Integer> allItemIds() {
		Set<Integer> ids = new TreeSet<>();
		for (Card[] tab : CATALOG)
			for (Card c : tab)
				for (int id : c.items)
					ids.add(id);
		return ids;
	}

	/** the open tab per viewer: every click is checked against it */
	private static final Map<Player, Integer> TAB = new WeakHashMap<>();

	static void register() {
		InterfaceHandler.register(GROUP, h -> {
			h.actions[CLOSE] = (SimpleAction) Player::closeInterfaces;
			for (int t = 0; t < TABS; t++) {
				int tab = t;
				h.actions[FIRST_TAB + t * TAB_STRIDE] = (SimpleAction) p -> tab(p, tab);
			}
			for (int i = 0; i < CARDS; i++) {
				int card = i;
				h.actions[FIRST_CARD + i * CARD_STRIDE + C_BUY] = (DefaultAction) (p, option, slot, itemId) -> {
					int tab = TAB.getOrDefault(p, -1);
					if (tab < 0)
						return;
					switch (option) {
						case 1 -> buy(p, tab, card, 1, false);
						case 2 -> buy(p, tab, card, 5, false);
						case 3 -> buy(p, tab, card, 10, false);
						default -> p.integerInput("How many would you like to buy?", n -> buy(p, tab, card, n, false));
					}
				};
				h.actions[FIRST_CARD + i * CARD_STRIDE + C_ITEM] = (DefaultAction) (p, option, slot, itemId) -> info(p, card);
			}
		});
	}

	public static void open(Player p) {
		io.ruin.model.map.route.routes.TargetRoute.reset(p);
		p.openInterface(ToplevelComponent.MAINMODAL, GROUP);
		slot(p, PURSE_ITEM, PURSE_INV, new Item(AfkItems.TOKENS, 1), "");
		tab(p, 0);
	}

	private static void slot(Player p, int child, int inv, Item item, String op) {
		PacketSender ps = p.getPacketSender();
		ps.sendClientScript(149, "IviiiIsssss", GROUP << 16 | child, inv, 2, 2, 0, -1, op, "", "", "", "");
		ps.sendIfEvents(GROUP, child, 0, 0, op.isEmpty() ? 1024 : 1026);
		ps.sendItems(-1, child, inv, item);
	}

	private static void tab(Player p, int tab) {
		if (!p.isVisibleInterface(GROUP) || tab < 0 || tab >= TABS)
			return;
		TAB.put(p, tab);
		PacketSender ps = p.getPacketSender();
		for (int t = 0; t < TABS; t++)
			ps.setHidden(GROUP, FIRST_TAB + t * TAB_STRIDE + 1, t != tab);
		Card[] cards = CATALOG[tab];
		for (int i = 0; i < CARDS; i++) {
			int base = FIRST_CARD + i * CARD_STRIDE;
			boolean used = i < cards.length;
			ps.setHidden(GROUP, base + C_LAYER, !used);
			if (!used)
				continue;
			Card c = cards[i];
			slot(p, base + C_ITEM, INV_BASE + i, new Item(c.icon(), 1), "Info");
			ps.sendString(GROUP, base + C_NAME, c.name);
			ps.sendString(GROUP, base + C_PRICE, String.format("%,d tokens", c.price));
			// the cache's clickMask enables only op1; Buy 1 / 5 / 10 / X only on the consumables
			ps.sendIfEvents(GROUP, base + C_BUY, -1, -1, c.consumable ? 2 | 4 | 8 | 16 : 2);
		}
		scrollbar(p, cards.length);
		purse(p);
		ps.sendString(GROUP, INFO, switch (tab) {
			case 0 -> "Prestige outfits: buying a card gives the whole set. Everything here is untradeable and kept on death.";
			case 1 -> "Flex for the truly patient. Every piece counts toward the AFK Skilling collection log.";
			default -> "Comforts and fuel. Right-click Buy on a scroll, pass or box for 1 / 5 / 10 / X.";
		});
	}

	/** sizes the scroll area to the tab's rows (clientscript 10532: count * 15 + height / 3) and scrolls to the top */
	private static void scrollbar(Player p, int cards) {
		int contentHeight = (cards + PER_ROW - 1) / PER_ROW * ROW_HEIGHT;
		int count = contentHeight <= SCROLL_HEIGHT ? 0 : (int) Math.ceil((contentHeight - SCROLL_HEIGHT / 3D) / 15D);
		ScrollbarClientScript.create()
			.interfaceId(GROUP)
			.containerId(SCROLL)
			.scrollbarChildId(SCROLLBAR)
			.childrenCount(count)
			.withDarkGraphics()
			.build()
			.send(p);
	}

	private static void purse(Player p) {
		p.getPacketSender().sendString(GROUP, PURSE, String.format("%,d AFK tokens", p.getInventory().getAmount(AfkItems.TOKENS)));
	}

	private static void info(Player p, int card) {
		int tab = TAB.getOrDefault(p, -1);
		if (tab < 0 || !p.isVisibleInterface(GROUP) || card < 0 || card >= CATALOG[tab].length)
			return;
		Card c = CATALOG[tab][card];
		p.getPacketSender().sendString(GROUP, INFO, c.name + " - " + c.info + String.format(" %,d tokens%s.", c.price, c.consumable ? " each" : ""));
	}

	private static void confirm(Player p, String question, Runnable yes) {
		p.unsafeDialogue(new OptionsDialogue(question, new Option("Yes, buy it.", yes), new Option("No.")));
	}

	static void buy(Player p, int tab, int card, int requested, boolean confirmed) {
		if (!p.isVisibleInterface(GROUP) || TAB.getOrDefault(p, -1) != tab || tab < 0 || tab >= TABS || card < 0
			|| card >= CATALOG[tab].length)
			return;
		if (requested <= 0)
			return;
		Card c = CATALOG[tab][card];
		int amount = c.consumable ? requested : 1;
		long have = p.getInventory().getAmount(AfkItems.TOKENS);
		amount = (int) Math.min(amount, have / c.price);
		if (amount <= 0) {
			p.sendMessage(String.format("You need %,d Karn AFK tokens for that.", c.price));
			return;
		}
		// room: tokens leaving the inventory completely free their slot
		long cost = (long) amount * c.price;
		int free = p.getInventory().getFreeSlots() + (have == cost ? 1 : 0);
		int needed = 0;
		for (int id : c.items) {
			ObjType def = ObjType.get(id);
			if (def == null) {
				p.sendMessage("That item isn't available right now.");
				return;
			}
			needed += def.stackable ? (p.getInventory().contains(id) ? 0 : 1) : amount;
		}
		if (needed > free) {
			if (!c.consumable || free <= 0) {
				p.sendMessage("You need " + needed + " free inventory slot" + (needed == 1 ? "" : "s") + " for that.");
				return;
			}
			amount = Math.min(amount, free); // consumables: buy what fits
			cost = (long) amount * c.price;
		}
		if (!confirmed) {
			int n = amount;
			confirm(p, String.format("Buy %s%s for %,d tokens?", c.consumable ? n + " x " : "", c.name, cost),
				() -> buy(p, tab, card, n, true));
			return;
		}
		if (p.getInventory().remove(AfkItems.TOKENS, (int) cost) != cost) {
			p.sendMessage("Your tokens changed; nothing was bought.");
			return;
		}
		boolean clog = !c.consumable;
		for (int id : c.items) {
			p.getInventory().addOrSendToBank(id, amount);
			if (clog)
				p.addToCollectionLog(new Item(id, 1));
		}
		if (clog)
			io.ruin.model.content.loyaltytitles.LoyaltyTitleManager.checkAllUnlocks(p);
		p.sendMessage(Color.DARK_GREEN.wrap(String.format("You buy %s%s for %,d Karn AFK tokens.", c.consumable ? amount + " x " : "", c.name, cost)));
		if (cost >= LOG_AT)
			log.info("[AFK shop] {} ({}) bought {} x {} for {} tokens", p.getName(), p.getIp(), amount, c.name, cost);
		purse(p);
	}
}
