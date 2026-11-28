package io.ruin.model.activities.afk;

import io.ruin.cache.Color;
import io.ruin.model.entity.player.Player;
import io.ruin.model.entity.player.SecondaryGroup;
import io.ruin.model.inter.dialogue.OptionsDialogue;
import io.ruin.model.inter.utils.Option;
import lombok.extern.slf4j.Slf4j;

/**
 * The AFK Sanctuary's time bank (user 2026-11-21: "players need accumulated AFK Time ... each vote grants 4h 30m,
 * stackable up to 24h ... donator scaling ... extra time for Vote Points"). Time is kept in game ticks
 * ({@code afkTimeTicks}, 100 = 1 minute) and spent one tick per tick of active station skilling (the Surge's core is
 * free).
 * <p>
 * Karn's donator ranks mapped onto the brief's tiers (the brief's rank names don't exist here):
 * <pre>
 *  rank                        per vote   bonus XP / tokens
 *  none                        4h 30m      +0%
 *  Donator           (Bronze)   5h         +5%
 *  Super Donator     (Super)    6h         +10%
 *  Elite / Noble     (Extreme)  7h         +15%
 *  Gold / Platinum   (Legendary)8h         +25%
 *  Legendary Donator (Royal)    unlimited  +30%
 *  Supreme Donator   (Divine)   unlimited  +50%
 * </pre>
 * Votes fill the bank up to {@link #VOTE_CAP}; Vote Point purchases may go past it, up to {@link #BUY_CAP}.
 */
@Slf4j
public final class AfkTime {

	private AfkTime() {
	}

	static final int TICKS_PER_MINUTE = 100, TICKS_PER_HOUR = 6000;
	static final int VOTE_CAP = 24 * TICKS_PER_HOUR;
	static final int BUY_CAP = 96 * TICKS_PER_HOUR;
	/** {hours, vote points} */
	static final int[][] PACKS = { { 1, 10 }, { 12, 100 }, { 24, 180 }, { 48, 340 } };

	static boolean unlimited(Player p) {
		SecondaryGroup g = p.getSecondaryGroup();
		return g == SecondaryGroup.LEGENDARY_DONATOR || g == SecondaryGroup.SUPREME_DONATOR;
	}

	/** AFK time (ticks) one vote adds */
	static int perVote(Player p) {
		return switch (p.getSecondaryGroup()) {
			case DONATOR -> 5 * TICKS_PER_HOUR;
			case SUPER_DONATOR -> 6 * TICKS_PER_HOUR;
			case ELITE_DONATOR, NOBLE_DONATOR -> 7 * TICKS_PER_HOUR;
			case GOLD_DONATOR, PLATINUM_DONATOR -> 8 * TICKS_PER_HOUR;
			default -> 4 * TICKS_PER_HOUR + 30 * TICKS_PER_MINUTE;
		};
	}

	/** the donator bonus on sanctuary XP and tokens (0.05 = +5%) */
	static double bonus(Player p) {
		return switch (p.getSecondaryGroup()) {
			case DONATOR -> 0.05;
			case SUPER_DONATOR -> 0.10;
			case ELITE_DONATOR, NOBLE_DONATOR -> 0.15;
			case GOLD_DONATOR, PLATINUM_DONATOR -> 0.25;
			case LEGENDARY_DONATOR -> 0.30;
			case SUPREME_DONATOR -> 0.50;
			default -> 0;
		};
	}

	static boolean hasTime(Player p) {
		return unlimited(p) || p.afkTimeTicks > 0;
	}

	/** VoteHandler.grantClaimedVotes: {@code votes} newly claimed vote sites */
	public static void onVotes(Player p, int votes) {
		if (votes <= 0)
			return;
		if (unlimited(p)) {
			p.sendMessage(Color.DARK_GREEN.wrap("Your rank already has unlimited AFK Sanctuary time."));
			return;
		}
		long before = p.afkTimeTicks;
		if (before >= VOTE_CAP) {
			p.sendMessage(Color.DARK_RED.wrap("Your AFK time is already at the 24 hour vote limit (" + format(p) + ")."));
			return;
		}
		long added = Math.min((long) perVote(p) * votes, VOTE_CAP - before);
		p.afkTimeTicks = (int) (before + added);
		p.sendMessage(Color.DARK_GREEN.wrap("Your votes add " + duration(added) + " of AFK Sanctuary time (now " + format(p) + ")."));
	}

	/** spends one tick of AFK time; false when the bank is empty */
	static boolean spend(Player p) {
		if (unlimited(p))
			return true;
		if (p.afkTimeTicks <= 0)
			return false;
		p.afkTimeTicks--;
		return true;
	}

	static String format(Player p) {
		return unlimited(p) ? "Unlimited" : duration(Math.max(0, p.afkTimeTicks));
	}

	static String duration(long ticks) {
		long minutes = ticks / TICKS_PER_MINUTE;
		long h = minutes / 60, m = minutes % 60;
		return h > 0 ? h + "h " + m + "m" : m + "m";
	}

	/* ------------------------------------------------------------------ the AFK Master's "AFK-time" */

	static void check(Player p) {
		String rank = p.getSecondaryGroup() == SecondaryGroup.NONE ? "no donator rank" : p.getSecondaryGroup().Name;
		p.sendMessage(Color.DARK_RED.wrap("AFK time: " + format(p) + ". Each vote adds " + (unlimited(p) ? "nothing (unlimited)"
			: duration(perVote(p))) + " (" + rank + ", +" + Math.round(bonus(p) * 100) + "% XP and tokens). Vote Points: "
			+ p.votePoints + "."));
		buyMenu(p);
	}

	static void buyMenu(Player p) {
		if (unlimited(p))
			return;
		Option[] options = new Option[PACKS.length + 1];
		for (int i = 0; i < PACKS.length; i++) {
			int[] pack = PACKS[i];
			options[i] = new Option(pack[0] + "h of AFK time - " + pack[1] + " Vote Points", () -> buy(p, pack[0], pack[1], false));
		}
		options[PACKS.length] = new Option("Nothing for now.");
		p.dialogue(new OptionsDialogue("Buy AFK time? (you have " + p.votePoints + " Vote Points)", options));
	}

	static void buy(Player p, int hours, int points, boolean confirmed) {
		if (unlimited(p))
			return;
		if (p.votePoints < points) {
			p.sendMessage("You need " + points + " Vote Points for " + hours + "h of AFK time.");
			return;
		}
		long add = (long) hours * TICKS_PER_HOUR;
		if (p.afkTimeTicks + add > BUY_CAP) {
			p.sendMessage("You can bank at most " + duration(BUY_CAP) + " of AFK time (you have " + format(p) + ").");
			return;
		}
		if (!confirmed) {
			p.dialogue(new OptionsDialogue("Spend " + points + " Vote Points on " + hours + "h of AFK time?",
				new Option("Yes.", () -> buy(p, hours, points, true)),
				new Option("No.")));
			return;
		}
		p.votePoints -= points;
		p.afkTimeTicks = (int) (p.afkTimeTicks + add);
		p.sendMessage(Color.DARK_GREEN.wrap("You buy " + hours + "h of AFK time for " + points + " Vote Points (now " + format(p) + ")."));
		log.info("[AFK] {} bought {}h AFK time for {} vote points", p.getName(), hours, points);
	}
}
