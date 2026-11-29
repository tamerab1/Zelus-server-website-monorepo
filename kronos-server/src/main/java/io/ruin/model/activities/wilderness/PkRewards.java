package io.ruin.model.activities.wilderness;

import io.ruin.cache.Color;
import io.ruin.cache.Icon;
import io.ruin.model.World;
import io.ruin.model.content.pvppreset.SpawnedItems;
import io.ruin.model.entity.player.Player;
import io.ruin.model.item.Item;
import io.ruin.model.item.ItemContainer;
import io.ruin.utility.Broadcast;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * PK Phase 1 (2026-11-29): the numbers behind a player kill and a Bounty Hunter target kill, in one place to tune.
 * <p>
 * Before this, a kill paid a flat 4-10 PKP (an AGS cost ~1,000 kills) and a target kill 3-10 BH points (a Fang cost
 * ~4,000 target kills), the ::doublepkp toggle did nothing to kill rewards, and the hotspot never moved.
 * <p>
 * PKP for a kill = (base by the victim's risk + shutdown bonus + own-streak bonus) x donator bonus x event multiplier,
 * capped. The risk base is what makes farming naked alts worthless; the 5-minute same-victim rule, the IP/HWID checks
 * and the anti-farm pipeline in {@code Killer.reward} still run first.
 */
public final class PkRewards {

	private PkRewards() {
	}

	/* ---------------- PK points ---------------- */

	/** Base PKP by the victim's risked wealth (protect value of inventory + equipment + looting bag + pouches). */
	public static final long[] RISK_THRESHOLDS = {100_000, 500_000, 1_100_000, 2_500_000};
	public static final int[] RISK_BASE_PKP = {10, 50, 75, 100, 150};
	/** + this per kill in the victim's streak (ending a streak pays), up to the max. */
	public static final int SHUTDOWN_PKP_PER_KILL = 10, SHUTDOWN_PKP_MAX = 250;
	/** + this per kill in the killer's own streak, up to the max. */
	public static final int STREAK_PKP_PER_KILL = 3, STREAK_PKP_MAX = 60;
	/** One kill never pays more than this, multipliers included. */
	public static final int MAX_PKP_PER_KILL = 1_000;

	/* ---------------- Bounty Hunter ---------------- */

	public static final int BH_BASE_POINTS = 50;
	public static final int BH_STREAK_POINTS_PER_KILL = 10, BH_STREAK_POINTS_MAX = 150;
	/** Seconds before the next target, by donator tier (index = {@link #donatorTier}). */
	private static final int[] BH_KILLER_COOLDOWN_S = {60, 50, 45, 40, 35, 30, 25, 20, 10};
	private static final int[] BH_VICTIM_COOLDOWN_S = {120, 110, 100, 90, 80, 70, 60, 45, 30};

	/* ---------------- Local testing ---------------- */

	/** Toggled by the admin ::pktest command; only ever honoured on a DEV world. */
	public static volatile boolean devTestMode;

	/** True when same-IP / same-PC / repeat-victim checks should be skipped (DEV world + ::pktest on). */
	public static boolean identityChecksOff() {
		return devTestMode && World.isDev();
	}

	/* ---------------- Double PKP weekend ---------------- */

	/** Friday 18:00 to Monday 06:00, server time. */
	public static volatile boolean weekendActive;

	/** 0 = none, 1 regular, 2 super, 3 elite, 4 noble, 5 gold, 6 platinum, 7 legendary, 8 supreme. */
	public static int donatorTier(Player p) {
		if (p.isSupremeDonator()) return 8;
		if (p.isLegendaryDonator()) return 7;
		if (p.isPlatinumDonator()) return 6;
		if (p.isGoldDonator()) return 5;
		if (p.isNobleDonator()) return 4;
		if (p.isEliteDonator()) return 3;
		if (p.isSuperDonator()) return 2;
		if (p.isRegularDonator()) return 1;
		return 0;
	}

	/** +5% per donator tier: regular 1.05 ... supreme 1.40. */
	public static double donatorMultiplier(Player p) {
		return 1.0 + 0.05 * donatorTier(p);
	}

	/** x2 for ::doublepkp or the weekend (they don't stack with each other). */
	public static int eventMultiplier() {
		return (World.doublePkp || weekendActive) ? 2 : 1;
	}

	public static boolean inHotspot(Player p) {
		Hotspot active = Hotspot.ACTIVE;
		return active != null && p.getPosition().inBounds(active.bounds);
	}

	/** What the victim had on them, phantom (spawned / preset) items excluded so they can't fake risk. */
	public static long risk(Player p) {
		long wealth = wealth(p.getInventory()) + wealth(p.getEquipment());
		if (p.getInventory().hasId(11941))
			wealth += wealth(p.getLootingBag());
		if (p.getInventory().hasId(12791))
			wealth += wealth(p.getRunePouch());
		if (p.getInventory().hasId(27281))
			wealth += wealth(p.DivinerunePouch);
		return wealth;
	}

	private static long wealth(ItemContainer container) {
		if (container == null)
			return 0;
		long wealth = 0;
		for (Item item : container.getItems()) {
			if (item != null && !SpawnedItems.isSpawned(item))
				wealth += (long) item.getAmount() * item.getDef().protectValue;
		}
		return wealth;
	}

	public static int riskBase(long risk) {
		int i = 0;
		while (i < RISK_THRESHOLDS.length && risk >= RISK_THRESHOLDS[i])
			i++;
		return RISK_BASE_PKP[i];
	}

	/** The breakdown of one kill's PKP, for the chat message. */
	public static final class Payout {
		public int base, shutdown, streak, total;
		public boolean hotspot;
		public int event;
	}

	public static Payout pkp(Player killer, Player victim, int killerSpree, int victimSpree) {
		Payout p = new Payout();
		p.base = riskBase(risk(victim));
		p.shutdown = Math.min(SHUTDOWN_PKP_MAX, SHUTDOWN_PKP_PER_KILL * victimSpree);
		p.streak = Math.min(STREAK_PKP_MAX, STREAK_PKP_PER_KILL * Math.max(0, killerSpree - 1));
		p.hotspot = inHotspot(killer);
		p.event = eventMultiplier();
		double total = (p.base + p.shutdown + p.streak) * donatorMultiplier(killer) * p.event * (p.hotspot ? 2 : 1);
		p.total = (int) Math.min(MAX_PKP_PER_KILL, Math.round(total));
		return p;
	}

	public static int bhPoints(Player killer, int bhStreak) {
		int pts = BH_BASE_POINTS + Math.min(BH_STREAK_POINTS_MAX, BH_STREAK_POINTS_PER_KILL * Math.max(0, bhStreak - 1));
		return (int) Math.round(pts * donatorMultiplier(killer) * eventMultiplier());
	}

	public static long bhKillerCooldownMs(Player p) {
		return BH_KILLER_COOLDOWN_S[donatorTier(p)] * 1000L;
	}

	public static long bhVictimCooldownMs(Player p) {
		return BH_VICTIM_COOLDOWN_S[donatorTier(p)] * 1000L;
	}

	/* ---------------- Weekend event ---------------- */

	static boolean isWeekendWindow(LocalDateTime now) {
		DayOfWeek d = now.getDayOfWeek();
		int h = now.getHour();
		return (d == DayOfWeek.FRIDAY && h >= 18)
			|| d == DayOfWeek.SATURDAY
			|| d == DayOfWeek.SUNDAY
			|| (d == DayOfWeek.MONDAY && h < 6);
	}

	public static void register() {
		weekendActive = isWeekendWindow(LocalDateTime.now(ZoneId.systemDefault()));
		World.startEvent(e -> {
			while (true) {
				e.delay(100); // once a minute
				boolean now = isWeekendWindow(LocalDateTime.now(ZoneId.systemDefault()));
				if (now != weekendActive) {
					weekendActive = now;
					Broadcast.WORLD.sendNews(Icon.SERVER_RATES, now
						? "Double PKP Weekend has started! Player kills and Bounty Hunter targets pay double until Monday 06:00."
						: "Double PKP Weekend is over. See you on Friday at 18:00!");
				}
			}
		});
	}

	/** One chat line explaining a kill's PKP. */
	public static String describe(Payout p, Player victim, int balance) {
		StringBuilder sb = new StringBuilder();
		sb.append("<shad=000000><col=BA0000>[PK Points]</shad> <col=0C2AC1>+").append(p.total).append(" PKP for killing ")
			.append(victim.getName()).append(" (risk ").append(p.base);
		if (p.shutdown > 0)
			sb.append(", shutdown +").append(p.shutdown);
		if (p.streak > 0)
			sb.append(", streak +").append(p.streak);
		sb.append(")");
		if (p.hotspot)
			sb.append(Color.ORANGE_RED.wrap(" x2 hotspot"));
		if (p.event > 1)
			sb.append(Color.ORANGE_RED.wrap(" x2 event"));
		sb.append("<col=0C2AC1>. You now have ").append(balance).append(" PKP.");
		return sb.toString();
	}
}
