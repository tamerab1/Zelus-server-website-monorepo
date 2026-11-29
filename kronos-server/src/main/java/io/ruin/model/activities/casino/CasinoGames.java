package io.ruin.model.activities.casino;

import io.ruin.model.content.blackjack.BlackjackCurrency;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.dialogue.NPCDialogue;
import io.ruin.model.inter.dialogue.OptionsDialogue;
import io.ruin.model.inter.utils.Option;

import java.security.SecureRandom;

/**
 * The Karn Casino's house games (2026-11-29): shared limits and the masters' talk. The games themselves are windows:
 * {@link DiceGame} (1198) and {@link MinesGame} (1197); Blackjack is content.blackjack. In-game currency only --
 * Platinum tokens (1 = 1,000 coins) or PK points, never Donator points (real money must never be staked against the house).
 */
public final class CasinoGames {

	private CasinoGames() {
	}

	static final SecureRandom RNG = new SecureRandom();

	/** the house currencies, smallest / largest stake for one bet */
	static final BlackjackCurrency[] CURRENCIES = { BlackjackCurrency.PLATINUM_TOKENS, BlackjackCurrency.PK_POINTS };
	static final int[] MIN_BET = { 10, 10 };
	static final int[] MAX_BET = { 250_000, 50_000 };
	/** a win paying at least this is announced (platinum tokens = 100M coins; PKP) */
	static final long[] BROADCAST_AT = { 100_000, 20_000 };

	public static void diceTalk(Player p, NPC n) {
		p.dialogue(new NPCDialogue(n, "Pick a number, roll over it. The lower your number, the likelier the win -- and the smaller the"
				+ " payout. Every roll is fair and logged."),
			new OptionsDialogue("Dice Master",
				new Option("Let's roll.", () -> dice(p)),
				new Option("How are payouts worked out?", () -> p.dialogue(new NPCDialogue(n,
					"You win if the roll (0.00 to 100.00) is over your target. The payout is 99 divided by (100 minus your"
						+ " target): over 50 pays x1.98, over 90 pays x9.9, over 98 pays x49.5."))),
				new Option("Maybe later.", p::closeDialogue)));
	}

	public static void dice(Player p) {
		DiceGame.open(p);
	}

	public static void minesTalk(Player p, NPC n) {
		p.dialogue(new NPCDialogue(n, "A 5 by 5 board hides your choice of mines. Every gem you find raises your multiplier --"
			+ " cash out before you hit a mine!"), new OptionsDialogue("Mines Master",
			new Option("Let's play.", () -> mines(p)),
			new Option("Maybe later.", p::closeDialogue)));
	}

	public static void mines(Player p) {
		if (!CasinoZone.canPlay(p))
			return;
		MinesGame.open(p);
	}
}
