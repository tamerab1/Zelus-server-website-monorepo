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

import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Karn Casino Dice (2026-11-29), window 1198 (BuildKarnHub.casinoDice, cache stage 42; Roat Pkz's Dice as the reference):
 * pick a target 2-98 (the bar: red up to the target, green above it; click the bar, the -5 / -1 / +1 / +5 buttons or type
 * it), roll 0.00-100.00, win if the roll is over the target. Payout x 99 / (100 - target): a 1% house edge at every
 * target. Platinum tokens or PK points only. Every roll is logged, big wins are broadcast. Played at the Dice machines /
 * the Dice Master.
 */
public final class DiceGame {

	private DiceGame() {
	}

	static final int GROUP = 1198, CLOSE = 2, TITLE = 3;
	static final int ROLL = 10, BAR_GREEN = 14, HANDLE = 15, FIRST_ZONE = 16, ZONES = 19, MULT = 45, TARGET = 51, CHANCE = 57,
		FIRST_STEP = 58, STEP_STRIDE = 20, STATUS = 139, BALANCE = 146, CURRENCY = 147, BET = 173, BET_HALF = 174, BET_DOUBLE = 194,
		PROFIT = 219, HISTORY = 225, SESSION = 226, ACTION = 227;
	static final int STONE_LABEL = 19, GREEN_LABEL = 1;
	/** the bar inside the main panel (BuildKarnHub.DICE_BAR_*) */
	static final int BAR_X = 10, BAR_Y = 106, BAR_W = 254;
	static final int[] STEPS = { -5, -1, 1, 5 };
	/** ticks between rolls (no macro spam) */
	static final int ROLL_COOLDOWN = 2;

	static final class State {
		int currency, stake = 100, target = 50;
		String lastRoll = "";
		boolean lastWon;
		final ArrayDeque<String> history = new ArrayDeque<>();
		long sessionProfit;
		int rolls, wins;
		long nextRollTick;
	}

	private static final Map<Integer, State> STATES = new ConcurrentHashMap<>();

	static State state(Player p) {
		return STATES.computeIfAbsent(p.getUserId(), k -> new State());
	}

	public static void register() {
		InterfaceHandler.register(GROUP, h -> {
			h.actions[CLOSE] = (SimpleAction) Player::closeInterfaces;
			for (int i = 0; i < ZONES; i++) {
				int t = 5 * (i + 1);
				h.actions[FIRST_ZONE + i] = (SimpleAction) p -> setTarget(p, t);
			}
			for (int i = 0; i < STEPS.length; i++) {
				int d = STEPS[i];
				h.actions[FIRST_STEP + i * STEP_STRIDE] = (SimpleAction) p -> setTarget(p, state(p).target + d);
			}
			h.actions[TARGET] = (SimpleAction) p -> p.integerInput("Roll over which number? (2-98)", t -> setTarget(p, t));
			h.actions[CURRENCY] = (SimpleAction) p -> {
				State s = state(p);
				s.currency = (s.currency + 1) % CasinoGames.CURRENCIES.length;
				s.stake = MinesGame.clampStake(s.currency, s.stake);
				refresh(p);
			};
			h.actions[BET] = (SimpleAction) p -> {
				State s = state(p);
				int cur = s.currency;
				p.integerInput("Bet (" + NumberUtils.formatNumber(CasinoGames.MIN_BET[cur]) + "-" + NumberUtils.formatNumber(CasinoGames.MAX_BET[cur])
					+ " " + CasinoGames.CURRENCIES[cur].shortName + "):", amt -> {
					s.stake = MinesGame.clampStake(cur, amt);
					refresh(p);
				});
			};
			h.actions[BET_HALF] = (SimpleAction) p -> changeStake(p, state(p).stake / 2L);
			h.actions[BET_DOUBLE] = (SimpleAction) p -> changeStake(p, state(p).stake * 2L);
			h.actions[ACTION] = (SimpleAction) DiceGame::roll;
		});
	}

	public static void open(Player p) {
		if (!CasinoZone.canPlay(p))
			return;
		p.openInterface(ToplevelComponent.MAINMODAL, GROUP);
		p.getPacketSender().sendString(GROUP, TITLE, "Karn Casino - Dice");
		refresh(p);
	}

	private static void changeStake(Player p, long stake) {
		State s = state(p);
		s.stake = MinesGame.clampStake(s.currency, stake);
		refresh(p);
	}

	private static void setTarget(Player p, int t) {
		State s = state(p);
		s.target = Math.max(2, Math.min(98, t));
		refresh(p);
	}

	static long payout(int stake, int target) {
		return (long) Math.floor(stake * 99.0 / (100 - target));
	}

	private static void roll(Player p) {
		State s = state(p);
		long now = io.ruin.Server.currentTick();
		if (now < s.nextRollTick)
			return;
		if (!CasinoZone.canPlay(p)) {
			p.closeInterfaces();
			return;
		}
		BlackjackCurrency c = CasinoGames.CURRENCIES[s.currency];
		if (!c.remove(p, s.stake)) {
			p.sendMessage("You don't have " + NumberUtils.formatNumber(s.stake) + " " + c.displayName + ".");
			return;
		}
		s.nextRollTick = now + ROLL_COOLDOWN;
		int roll = CasinoGames.RNG.nextInt(10_001); // 0.00 - 100.00
		boolean won = roll > s.target * 100;
		long win = won ? payout(s.stake, s.target) : 0;
		String shown = String.format("%d.%02d", roll / 100, roll % 100);
		if (won)
			c.add(p, (int) Math.min(Integer.MAX_VALUE, win));
		s.rolls++;
		if (won)
			s.wins++;
		s.sessionProfit += win - s.stake;
		s.lastRoll = shown;
		s.lastWon = won;
		s.history.addFirst((won ? "<col=30d030>" : "<col=ff3030>") + shown + "</col>");
		while (s.history.size() > 4)
			s.history.removeLast();
		io.ruin.services.Loggers.logHouseGame(p, "dice", c.name(), s.stake, win, "target=" + s.target + " roll=" + shown);
		if (won && win >= CasinoGames.BROADCAST_AT[s.currency])
			Broadcast.WORLD.sendNews(Icon.ANNOUNCEMENT, "Karn Casino", p.getName() + " just won " + NumberUtils.formatNumber(win)
				+ " " + c.displayName + " at the Dice table (rolled " + shown + " over " + s.target + ")!");
		refresh(p);
	}

	private static void refresh(Player p) {
		State s = state(p);
		PacketSender ps = p.getPacketSender();
		BlackjackCurrency c = CasinoGames.CURRENCIES[s.currency];
		int pos = s.target * BAR_W / 100;
		ps.setAlignment(GROUP, BAR_GREEN, pos, 0);
		ps.setAlignment(GROUP, HANDLE, BAR_X + pos - 7, BAR_Y - 6);
		ps.sendString(GROUP, MULT, String.format("%.4f", 99.0 / (100 - s.target)) + "x");
		ps.sendString(GROUP, TARGET, s.target + ".00");
		ps.sendString(GROUP, CHANCE, String.format("%.4f", (100 - s.target) * 10_000.0 / 10_001.0) + "%");
		ps.sendString(GROUP, ROLL, s.lastRoll.isEmpty() ? "Roll over " + s.target + " to win!"
			: (s.lastWon ? "<col=30d030>Rolled " + s.lastRoll + " - WIN!" : "<col=ff3030>Rolled " + s.lastRoll + " - lost"));
		ps.sendString(GROUP, STATUS, s.lastRoll.isEmpty()
			? "Welcome to Dice! Pick a target on the bar, set your bet<br>and press Roll Dice. The lower the target, the likelier the win."
			: "You need a roll over " + s.target + ".00 to win. A win pays x" + String.format("%.2f", 99.0 / (100 - s.target)) + ".");
		ps.sendString(GROUP, BALANCE, NumberUtils.formatNumber(c.balance(p)) + " " + c.displayName);
		ps.sendString(GROUP, CURRENCY + STONE_LABEL, "Switch currency (" + c.shortName + ")");
		ps.sendString(GROUP, BET, NumberUtils.formatNumber(s.stake) + " " + c.shortName);
		ps.sendString(GROUP, PROFIT, NumberUtils.formatNumber(payout(s.stake, s.target) - s.stake) + " " + c.shortName);
		ps.sendString(GROUP, HISTORY, s.history.isEmpty() ? "-" : String.join("  ", s.history));
		ps.sendString(GROUP, SESSION, "Session: " + s.rolls + " rolls, " + s.wins + " wins<br>Profit: "
			+ (s.sessionProfit >= 0 ? "<col=30d030>" : "<col=ff3030>") + NumberUtils.formatNumber(s.sessionProfit) + " " + c.shortName + "</col>");
		ps.sendString(GROUP, ACTION + GREEN_LABEL, "Roll Dice!");
	}
}
