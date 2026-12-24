package io.ruin.model.activities.casino;

import io.ruin.api.utils.NumberUtils;
import io.ruin.cache.Icon;
import io.ruin.model.content.blackjack.BlackjackCurrency;
import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.InterfaceHandler;
import io.ruin.model.inter.ToplevelComponent;
import io.ruin.model.inter.actions.SimpleAction;
import io.ruin.network.PacketSender;
import io.ruin.utility.Broadcast;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Karn Casino Mines (2026-11-29), window 1197 (BuildKarnHub.casinoMines, cache stage 42; Roat Pkz's Mines as the
 * reference): a 5 x 5 board of stone tiles hides 1-24 mines; every safe tile (a gem) raises the multiplier, the player
 * cashes out whenever they like, a mine (the explosion) loses the stake. After a round the remaining mines are shown as
 * bombs; safe tiles that were never opened stay closed.
 * <p>
 * Multiplier after k safe tiles with m mines = 0.98 x C(25, k) / C(25 - m, k) (a 2% house edge at every step). Stakes are
 * Platinum tokens or PK points (never Donator points). The stake leaves the purse when the round starts; logging out
 * mid-round cashes out what the board is worth (refunds it if no tile is open). Every round is logged, big wins are
 * broadcast. Played at the Mines machines / the Mines Master.
 */
public final class MinesGame {

	private MinesGame() {
	}

	static final int GROUP = 1197, CLOSE = 2, TITLE = 3;
	static final int FIRST_CHIP = 4, CHIP_STRIDE = 3, CHIPS = 7;
	static final int FIRST_TILE = 30, TILE_STRIDE = 23, TILE_PRESSED = 9, TILE_GEM = 20, TILE_BOMB = 21, TILE_BOOM = 22;
	static final int FOOTER = 605, BALANCE = 612, CURRENCY = 613, BET = 639, BET_HALF = 640, BET_DOUBLE = 660,
		MINES_LESS = 681, MINES = 701, MINES_MORE = 702, LEFT = 727, PROFIT_LABEL = 728, PROFIT = 733, RANDOM = 734, ACTION = 754;
	/** a stone button's label (IfKit.STONE_LABEL_OFFSET); the green button's label is the next comp */
	static final int STONE_LABEL = 19, GREEN_LABEL = 1;

	static final double RTP = 0.98;
	/** the most one round can pay, per currency (platinum tokens = 5B coins; PKP) */
	static final long[] MAX_WIN = { 5_000_000, 1_000_000 };

	static final class State {
		int currency, stake = 100, mines = 3;
		/** the stake and currency of the round in play, fixed when it starts (the bet box can't change a live round) */
		int roundStake, roundCurrency, roundMines;
		boolean active;
		final boolean[] mine = new boolean[25], open = new boolean[25];
		int safe, hit = -1;
		long sessionProfit;
		double sessionBest;
	}

	private static final Map<Integer, State> STATES = new ConcurrentHashMap<>();

	static State state(Player p) {
		return STATES.computeIfAbsent(p.getUserId(), k -> new State());
	}

	public static void register() {
		InterfaceHandler.register(GROUP, h -> {
			h.actions[CLOSE] = (SimpleAction) Player::closeInterfaces;
			for (int i = 0; i < 25; i++) {
				int tile = i;
				h.actions[FIRST_TILE + i * TILE_STRIDE] = (SimpleAction) p -> reveal(p, tile);
			}
			h.actions[CURRENCY] = (SimpleAction) MinesGame::switchCurrency;
			h.actions[BET] = (SimpleAction) MinesGame::enterStake;
			h.actions[BET_HALF] = (SimpleAction) p -> changeStake(p, s -> s / 2);
			h.actions[BET_DOUBLE] = (SimpleAction) p -> changeStake(p, s -> s * 2);
			h.actions[MINES_LESS] = (SimpleAction) p -> changeMines(p, -1);
			h.actions[MINES_MORE] = (SimpleAction) p -> changeMines(p, 1);
			h.actions[RANDOM] = (SimpleAction) MinesGame::randomTile;
			h.actions[ACTION] = (SimpleAction) MinesGame::action;
		});
	}

	public static void open(Player p) {
		p.openInterface(ToplevelComponent.MAINMODAL, GROUP);
		p.getPacketSender().sendString(GROUP, TITLE, "Karn Casino - Mines");
		refresh(p, true);
	}

	/* ------------------------------------------------------------------ maths */

	/** 0.98 x C(25, k) / C(25 - m, k) */
	static double multiplier(int mines, int safe) {
		double m = RTP;
		for (int i = 0; i < safe; i++)
			m *= (25.0 - i) / (25.0 - mines - i);
		return m;
	}

	static long cashValue(State s) {
		if (s.safe == 0)
			return 0;
		return Math.min(MAX_WIN[s.roundCurrency], (long) Math.floor(s.roundStake * multiplier(s.roundMines, s.safe)));
	}

	/* ------------------------------------------------------------------ setup */

	private static boolean locked(Player p, State s) {
		if (s.active) {
			p.sendMessage("Finish this round first: open a tile or cash out.");
			return true;
		}
		return false;
	}

	private static void switchCurrency(Player p) {
		State s = state(p);
		if (locked(p, s))
			return;
		s.currency = (s.currency + 1) % CasinoGames.CURRENCIES.length;
		s.stake = clampStake(s.currency, s.stake);
		refresh(p, false);
	}

	static int clampStake(int cur, long stake) {
		return (int) Math.max(CasinoGames.MIN_BET[cur], Math.min(CasinoGames.MAX_BET[cur], stake));
	}

	private static void changeStake(Player p, java.util.function.LongUnaryOperator f) {
		State s = state(p);
		if (locked(p, s))
			return;
		s.stake = clampStake(s.currency, f.applyAsLong(s.stake));
		refresh(p, false);
	}

	private static void enterStake(Player p) {
		State s = state(p);
		if (locked(p, s))
			return;
		int cur = s.currency;
		p.integerInput("Bet (" + NumberUtils.formatNumber(CasinoGames.MIN_BET[cur]) + "-" + NumberUtils.formatNumber(CasinoGames.MAX_BET[cur])
			+ " " + CasinoGames.CURRENCIES[cur].shortName + "):", amt -> {
			// the box can be answered after Start game: a live round keeps the stake it was started with
			if (s.active || s.currency != cur) {
				p.sendMessage("Finish this round first: open a tile or cash out.");
				return;
			}
			s.stake = clampStake(cur, amt);
			refresh(p, false);
		});
	}

	private static void changeMines(Player p, int d) {
		State s = state(p);
		if (locked(p, s))
			return;
		s.mines = Math.max(1, Math.min(24, s.mines + d));
		refresh(p, false);
	}

	/* ------------------------------------------------------------------ play */

	private static void action(Player p) {
		State s = state(p);
		if (s.active)
			cashOut(p, s, false);
		else
			start(p, s);
	}

	private static void start(Player p, State s) {
		if (!CasinoZone.canPlay(p)) {
			p.closeInterfaces();
			return;
		}
		BlackjackCurrency c = CasinoGames.CURRENCIES[s.currency];
		if (!c.remove(p, s.stake)) {
			p.sendMessage("You don't have " + NumberUtils.formatNumber(s.stake) + " " + c.displayName + ".");
			refresh(p, false);
			return;
		}
		java.util.Arrays.fill(s.mine, false);
		java.util.Arrays.fill(s.open, false);
		for (int placed = 0; placed < s.mines; ) {
			int t = CasinoGames.RNG.nextInt(25);
			if (!s.mine[t]) {
				s.mine[t] = true;
				placed++;
			}
		}
		s.roundStake = s.stake;
		s.roundCurrency = s.currency;
		s.roundMines = s.mines;
		s.safe = 0;
		s.hit = -1;
		s.active = true;
		refresh(p, true);
	}

	private static void randomTile(Player p) {
		State s = state(p);
		if (!s.active) {
			p.sendMessage("Press Start game first.");
			return;
		}
		java.util.List<Integer> closed = new java.util.ArrayList<>();
		for (int i = 0; i < 25; i++)
			if (!s.open[i])
				closed.add(i);
		if (!closed.isEmpty())
			reveal(p, closed.get(CasinoGames.RNG.nextInt(closed.size())));
	}

	private static void reveal(Player p, int tile) {
		State s = state(p);
		if (!s.active || s.open[tile])
			return;
		s.open[tile] = true;
		BlackjackCurrency c = CasinoGames.CURRENCIES[s.roundCurrency];
		if (s.mine[tile]) {
			s.active = false;
			s.hit = tile;
			s.sessionProfit -= s.roundStake;
			p.sendMessage("<col=ff3030>BOOM!</col> You hit a mine and lose " + NumberUtils.formatNumber(s.roundStake) + " " + c.displayName + ".");
			io.ruin.services.Loggers.logHouseGame(p, "mines", c.name(), s.roundStake, 0, "mines=" + s.roundMines + " safe=" + s.safe + " hit");
			refresh(p, true);
			return;
		}
		s.safe++;
		if (s.safe == 25 - s.roundMines || cashValue(s) >= MAX_WIN[s.roundCurrency]) { // the whole board, or nothing more to win
			cashOut(p, s, false);
			return;
		}
		refresh(p, false);
	}

	private static void cashOut(Player p, State s, boolean loggingOut) {
		if (!s.active)
			return;
		BlackjackCurrency c = CasinoGames.CURRENCIES[s.roundCurrency];
		s.active = false;
		long win = cashValue(s);
		if (s.safe == 0) { // nothing opened: the stake goes back
			c.add(p, s.roundStake);
			io.ruin.services.Loggers.logHouseGame(p, "mines", c.name(), s.roundStake, s.roundStake, "mines=" + s.roundMines + " cancelled");
		} else {
			double mult = multiplier(s.roundMines, s.safe);
			c.add(p, (int) Math.min(Integer.MAX_VALUE, win));
			s.sessionProfit += win - s.roundStake;
			s.sessionBest = Math.max(s.sessionBest, mult);
			if (!loggingOut)
				p.sendMessage("<col=30d030>Cashed out " + NumberUtils.formatNumber(win) + " " + c.displayName + " (x" + fmt(mult) + ").</col>");
			io.ruin.services.Loggers.logHouseGame(p, "mines", c.name(), s.roundStake, win, "mines=" + s.roundMines + " safe=" + s.safe
				+ (loggingOut ? " logout" : ""));
			if (win >= CasinoGames.BROADCAST_AT[s.roundCurrency])
				Broadcast.WORLD.sendNews(Icon.ANNOUNCEMENT, "Karn Casino", p.getName() + " just cashed out "
					+ NumberUtils.formatNumber(win) + " " + c.displayName + " at the Mines table (x" + fmt(mult) + ")!");
		}
		if (!loggingOut)
			refresh(p, true);
	}

	/** Player.logout: a live board is cashed out (or refunded if no tile is open) so a stake is never lost to a logout */
	public static void onLogout(Player p) {
		State s = STATES.get(p.getUserId());
		if (s != null && s.active)
			cashOut(p, s, true);
	}

	/* ------------------------------------------------------------------ view */

	static String fmt(double d) {
		return String.format("%.2f", d);
	}

	private static void refresh(Player p, boolean board) {
		State s = state(p);
		PacketSender ps = p.getPacketSender();
		BlackjackCurrency c = CasinoGames.CURRENCIES[s.currency];
		ps.sendString(GROUP, BALANCE, NumberUtils.formatNumber(c.balance(p)) + " " + c.displayName);
		ps.sendString(GROUP, CURRENCY + STONE_LABEL, "Switch currency (" + c.shortName + ")");
		ps.sendString(GROUP, BET, NumberUtils.formatNumber(s.stake) + " " + c.shortName);
		ps.sendString(GROUP, MINES, s.mines + (s.mines == 1 ? " mine" : " mines"));
		int closedSafe = 25 - s.mines - s.safe;
		ps.sendString(GROUP, LEFT, "Gems " + closedSafe + "   |   Mines " + s.mines);
		double now = s.safe == 0 ? 1 : multiplier(s.mines, s.safe);
		ps.sendString(GROUP, PROFIT_LABEL, "Total profit (x" + fmt(now) + "):");
		ps.sendString(GROUP, PROFIT, s.active && s.safe > 0 ? NumberUtils.formatNumber(cashValue(s) - s.stake) + " " + c.shortName : "0 " + c.shortName);
		ps.sendString(GROUP, ACTION + GREEN_LABEL, s.active ? (s.safe == 0 ? "Cancel (refund)" : "Cashout! " + NumberUtils.formatNumber(cashValue(s))) : "Start game");
		ps.sendString(GROUP, FOOTER, "Session profit: " + (s.sessionProfit >= 0 ? "<col=30d030>" : "<col=ff3030>")
			+ NumberUtils.formatNumber(s.sessionProfit) + " " + c.shortName + "</col>   |   Best: x" + fmt(s.sessionBest));
		// the next multipliers: the strip starts at the next tile
		for (int i = 0; i < CHIPS; i++) {
			int k = s.safe + 1 + i;
			String t = k <= 25 - s.mines ? "x" + fmt(multiplier(s.mines, k)) : "";
			ps.sendString(GROUP, FIRST_CHIP + i * CHIP_STRIDE + 2, (i == 0 && s.active ? "<col=ffff00>" : "") + t);
		}
		boolean showMines = !s.active && s.hit >= 0 || !s.active && anyOpen(s);
		for (int i = 0; i < 25; i++) {
			if (!board && !s.open[i])
				continue; // mid-round only opened tiles change
			int base = FIRST_TILE + i * TILE_STRIDE;
			boolean gem = s.open[i] && !s.mine[i];
			boolean boom = i == s.hit;
			boolean bomb = !boom && showMines && s.mine[i];
			ps.setHidden(GROUP, base + TILE_PRESSED, !(s.open[i] || bomb));
			ps.setHidden(GROUP, base + TILE_GEM, !gem);
			ps.setHidden(GROUP, base + TILE_BOMB, !bomb);
			ps.setHidden(GROUP, base + TILE_BOOM, !boom);
		}
	}

	private static boolean anyOpen(State s) {
		for (boolean o : s.open)
			if (o)
				return true;
		return false;
	}
}
