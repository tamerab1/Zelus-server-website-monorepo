package io.ruin.model.activities.afk;

import io.ruin.model.World;
import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.ToplevelComponent;
import io.ruin.network.PacketSender;

import java.util.HashSet;
import java.util.Set;

/**
 * The AFK Sanctuary HUD (overlay 1195, BuildKarnHub.afkHud, cache stage 42): shown to everyone inside the sanctuary,
 * refreshed every 3 ticks by AfkZone's event. Lines: the station, AFK time left, session XP (+ XP/hr), session tokens
 * (+ tokens/hr), the Fallen Astral Core countdown.
 */
public final class AfkHud {

	private AfkHud() {
	}

	static final int GROUP = 1195, STATION = 8, TIME = 9, XP = 10, TOKENS = 11, SURGE = 12;

	/** userIds that have the HUD open */
	private static final Set<Integer> VIEWERS = new HashSet<>();

	static void tick() {
		World.getPlayerStream().forEach(p -> {
			if (p.isOnline() && AfkZone.inZone(p))
				refresh(p);
			else if (VIEWERS.contains(p.getUserId()))
				close(p);
		});
		VIEWERS.removeIf(id -> World.getPlayer(id, true) == null);
	}

	static void refresh(Player p) {
		if (!AfkZone.inZone(p)) {
			close(p);
			return;
		}
		if (!p.isVisibleInterface(GROUP))
			p.openInterface(ToplevelComponent.OVERLAY, GROUP);
		VIEWERS.add(p.getUserId());
		PacketSender ps = p.getPacketSender();
		AfkSession s = p.afkSession;
		long now = io.ruin.Server.currentTick();
		ps.sendString(GROUP, STATION, s == null ? "Idle - click a station" : s.station.label);
		ps.sendString(GROUP, TIME, "AFK time: " + AfkTime.format(p));
		if (s == null) {
			ps.sendString(GROUP, XP, "XP: -");
			ps.sendString(GROUP, TOKENS, "Tokens: -");
		} else {
			long ticks = Math.max(1, now - s.startTick);
			ps.sendString(GROUP, XP, String.format("XP: %,d (%s/hr)", s.xp, compact(s.xp * 6000 / ticks)));
			ps.sendString(GROUP, TOKENS, String.format("Tokens: %,d (%s/hr)", s.tokens, compact(s.tokens * 6000 / ticks)));
		}
		ps.sendString(GROUP, SURGE, AfkSurge.status());
	}

	private static void close(Player p) {
		VIEWERS.remove(p.getUserId());
		if (p.isOnline() && p.isVisibleInterface(GROUP))
			p.closeInterface(ToplevelComponent.OVERLAY);
	}

	static String compact(long v) {
		if (v >= 1_000_000)
			return String.format("%.1fm", v / 1_000_000.0);
		if (v >= 1_000)
			return String.format("%.1fk", v / 1_000.0);
		return Long.toString(v);
	}
}
