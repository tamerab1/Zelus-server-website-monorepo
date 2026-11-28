package io.ruin.model.activities.afk;

import io.ruin.model.map.Position;

/**
 * One player's AFK action: the station, the tile they stand on (moving ends it), the next payout tick and the session's
 * running totals for the HUD. Lives on the player ({@code afkSession}) and in {@link AfkZone}'s session map; every access
 * is from the game thread.
 */
public final class AfkSession {

	final AfkStation station;
	final Position tile;
	final long startTick;
	long nextPayTick;
	long xp;
	long tokens;
	/** fractional tokens from the donator bonus, carried so +5% .. +50% isn't lost to rounding */
	double tokenCarry;
	int actions;
	/** told once that a maxed skill gains no XP */
	boolean maxedWarned;

	AfkSession(AfkStation station, Position tile, long now, long nextPayTick) {
		this.station = station;
		this.tile = tile;
		this.startTick = now;
		this.nextPayTick = nextPayTick;
	}

	public AfkStation station() {
		return station;
	}
}
