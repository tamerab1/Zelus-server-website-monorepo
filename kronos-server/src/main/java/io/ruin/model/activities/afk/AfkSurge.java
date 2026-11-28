package io.ruin.model.activities.afk;

import io.ruin.api.utils.Random;
import io.ruin.cache.Color;
import io.ruin.model.World;
import io.ruin.model.entity.player.Player;
import io.ruin.model.map.object.GameObject;
import io.ruin.utility.Broadcast;
import lombok.extern.slf4j.Slf4j;

import java.util.HashMap;
import java.util.Map;

/**
 * The Fallen Astral Core (user 2026-11-21): every 25 minutes a global announcement and the core (object 63334, 4 x 4)
 * lands in the Sanctuary's round court for 2 minutes. Siphoning it ({@link AfkStation#CORE}) pays 3x tokens and XP in the
 * player's lowest station skill, without spending AFK time. When it fades, everyone who siphoned at least
 * {@link #MIN_TICKS} ticks (and is still online) rolls the bonus cache: extra tokens, a Five Seals entry pass or an AFK
 * mystery box.
 * <p>
 * Driven by AfkZone's world event, one call a game tick: no timers or threads of its own. {@code ::afkevent} starts one
 * now ({@link #forceStart}).
 */
@Slf4j
public final class AfkSurge {

	private AfkSurge() {
	}

	static final int INTERVAL = 2500, DURATION = 200, MIN_TICKS = 15;
	static final int CORE = 63334, CORE_X = 1246, CORE_Y = 4703; // the middle of the island's round court (kept clear for it, stage 67 / 69)

	private static GameObject core;
	private static long endsAt, nextAt;
	private static boolean force;
	/** userId -> ticks siphoned this Surge */
	private static final Map<Integer, Integer> CONTRIBUTION = new HashMap<>();

	static void schedule() {
		nextAt = io.ruin.Server.currentTick() + INTERVAL;
	}

	public static boolean active() {
		return core != null;
	}

	/** ::afkevent: start a Surge on the next tick (false when one is already up) */
	public static boolean forceStart() {
		if (active())
			return false;
		force = true;
		return true;
	}

	static void tick() {
		long now = io.ruin.Server.currentTick();
		if (core == null) {
			if (force || (nextAt > 0 && now >= nextAt))
				begin(now);
		} else if (now >= endsAt)
			end(now);
	}

	private static void begin(long now) {
		force = false;
		CONTRIBUTION.clear();
		core = GameObject.spawn(CORE, CORE_X, CORE_Y, 0, 10, 0);
		endsAt = now + DURATION;
		Broadcast.WORLD.sendNews(Color.DARK_RED.wrap("[AFK Event] A Fallen Astral Core has materialized at the center of the Karn"
			+ " AFK Sanctuary! Siphon it within 2 minutes (::afk)."));
	}

	private static void end(long now) {
		GameObject c = core;
		core = null;
		nextAt = now + INTERVAL;
		try {
			if (c != null)
				c.remove();
		} catch (Exception e) {
			log.error("Unable to remove the Fallen Astral Core", e);
		}
		AfkZone.stopCore();
		int rewarded = 0;
		for (Map.Entry<Integer, Integer> e : CONTRIBUTION.entrySet()) {
			if (e.getValue() < MIN_TICKS)
				continue;
			Player p = World.getPlayer(e.getKey(), true); // by userId (getPlayer(int) is the world index)
			if (p == null || !p.isOnline())
				continue;
			rollCache(p);
			rewarded++;
		}
		CONTRIBUTION.clear();
		Broadcast.WORLD.sendNews(Color.DARK_RED.wrap("[AFK Event] The Fallen Astral Core has faded. " + rewarded + " siphoner"
			+ (rewarded == 1 ? "" : "s") + " claimed its bonus cache. The next one lands in 25 minutes."));
	}

	static void contribute(Player p) {
		CONTRIBUTION.merge(p.getUserId(), 1, Integer::sum);
	}

	private static void rollCache(Player p) {
		int roll = Random.get(1, 100);
		if (roll <= 70) {
			int tokens = Random.get(150, 400);
			AfkItems.give(p, AfkZone.TOKENS, tokens);
			p.sendMessage(Color.DARK_GREEN.wrap("The core's cache holds " + tokens + " Karn AFK tokens."));
		} else if (roll <= 88) {
			AfkItems.give(p, AfkItems.SEAL_PASS, 1);
			p.sendMessage(Color.DARK_GREEN.wrap("The core's cache holds a Five Seals entry pass!"));
		} else {
			AfkItems.give(p, AfkItems.MYSTERY_BOX, 1);
			p.sendMessage(Color.DARK_GREEN.wrap("The core's cache holds an AFK mystery box!"));
		}
	}

	/** HUD line */
	static String status() {
		long now = io.ruin.Server.currentTick();
		if (core != null)
			return "Astral Core: " + clock(endsAt - now) + " left - siphon it!";
		return nextAt > 0 ? "Next Astral Core: " + clock(nextAt - now) : "";
	}

	static String clock(long ticks) {
		long s = Math.max(0, Math.round(ticks * 0.6));
		return String.format("%d:%02d", s / 60, s % 60);
	}
}
