package io.ruin.model.activities.casino;

import io.ruin.HooksV2;
import io.ruin.Server;
import io.ruin.db.PlayerDatabase;
import io.ruin.cache.Color;
import io.ruin.model.World;
import io.ruin.model.entity.npc.NPC;
import io.ruin.model.entity.npc.NPCAction;
import io.ruin.model.entity.player.Player;
import io.ruin.model.inter.dialogue.MessageDialogue;
import io.ruin.model.inter.dialogue.NPCDialogue;
import io.ruin.model.inter.dialogue.OptionsDialogue;
import io.ruin.model.inter.utils.Option;
import io.ruin.model.map.Bounds;
import io.ruin.model.map.Direction;
import io.ruin.model.map.Position;
import io.ruin.model.map.object.actions.ObjectAction;
import io.ruin.model.skills.magic.spells.modern.ModernTeleport;
import io.ruin.network.incoming.handlers.CommandHandler;
import lombok.extern.slf4j.Slf4j;

/**
 * The Karn Casino (user 2026-11-29: "custom casino island ... 500 total level and 2 hours gameplay ... bj table, bj
 * master ... dice and mines"). Map square 5706, 1408-1471 x 4736-4799 (cache stage 71 PatchCasinoIsland): an island in
 * open sea, reached only by teleport.
 * <ul>
 * <li>Way in: {@code ::gamble} / {@code ::casino}, the old gamble-pen barrier east of the Edgeville bank, and back out by the
 * Home portal on the arrival plaza. Entry needs {@link #MIN_TOTAL_LEVEL} total level or {@link #MIN_PLAY_MINUTES} minutes
 * played (user 2026-11-30: either one is enough); staff and players given {@code ::casinopass} are exempt.</li>
 * <li>The whole island is the gamble zone ({@code Gamble.GAMBLE_ZONE}): players right-click "Gamble" each other for
 * flower poker / dice duel / 55x2 on the twelve lanes of the flower garden ({@link #LANES}).</li>
 * <li>NPCs: two Blackjack Masters behind the Karn Blackjack Tables, the Dice Master, the Mines Master and the Casino Host.</li>
 * </ul>
 */
@Slf4j
public final class CasinoZone {

	private CasinoZone() {
	}

	public static final int BASE_X = 1408, BASE_Y = 4736;
	public static final Bounds ZONE = new Bounds(BASE_X, BASE_Y, BASE_X + 63, BASE_Y + 63, 0);
	public static final Position ENTRANCE = new Position(BASE_X + 31, BASE_Y + 12, 0);
	/** the home side: just north of the old gamble pen's barrier (3123,3478) */
	static final Position HOME_ARRIVAL = new Position(3123, 3480, 0);

	public static final int MIN_TOTAL_LEVEL = 500, MIN_PLAY_MINUTES = 30;

	public static final int BLACKJACK_MASTER = 30700, DICE_MASTER = 30701, MINES_MASTER = 30702, HOST = 30703;
	public static final int EXIT_PORTAL = 63380, MINES_MACHINE = 63381, DICE_MACHINE = 63382;

	/**
	 * The flower lanes (7 x 2 each), as stage 71 lays them: column A x 1416-1422 starts at its east edge and plants west,
	 * column B x 1427-1433 starts at its west edge and plants east; rows from y 4757 every 4.
	 */
	public static final Lane[] LANES;

	public record Lane(Bounds bounds, boolean plantWest) {
	}

	static {
		int[] ys = { 21, 25, 29, 33, 37, 41 };
		LANES = new Lane[ys.length * 2];
		int i = 0;
		for (int y : ys) {
			// 7 x 2 (stage 71): start tile, five flower tiles, exit tile
			LANES[i++] = new Lane(new Bounds(BASE_X + 8, BASE_Y + y, BASE_X + 14, BASE_Y + y + 1, 0), true);
			LANES[i++] = new Lane(new Bounds(BASE_X + 19, BASE_Y + y, BASE_X + 25, BASE_Y + y + 1, 0), false);
		}
	}

	/**
	 * The dice room (user 2026-11-29: the old bar, south-west; "this area will be the dice and 55x2 players gambling 1vs1,
	 * when they accept the game should start there"): nine stations, host on the west tile, guest two tiles east, the
	 * dice-roller between them one tile north. 55x2 and Dice Duel games move both players onto a free station.
	 */
	public record DiceSpot(Position host, Position guest, Position dealer) {
	}

	public static final DiceSpot[] DICE_SPOTS;

	static {
		int[] xs = { 9, 13, 17 }, ys = { 9, 12, 15 };
		DICE_SPOTS = new DiceSpot[xs.length * ys.length];
		int i = 0;
		for (int y : ys)
			for (int x : xs)
				DICE_SPOTS[i++] = new DiceSpot(new Position(BASE_X + x, BASE_Y + y, 0), new Position(BASE_X + x + 2, BASE_Y + y, 0),
					new Position(BASE_X + x + 1, BASE_Y + y + 1, 0));
	}

	private static final long[] DICE_LEASE = new long[DICE_SPOTS.length];

	public static synchronized int claimDiceSpot() {
		long now = Server.currentTick();
		java.util.List<Integer> free = new java.util.ArrayList<>();
		int oldest = 0;
		for (int i = 0; i < DICE_SPOTS.length; i++) {
			if (DICE_LEASE[i] <= now)
				free.add(i);
			if (DICE_LEASE[i] < DICE_LEASE[oldest])
				oldest = i;
		}
		int spot = free.isEmpty() ? oldest : free.get(io.ruin.api.utils.Random.get(free.size() - 1));
		DICE_LEASE[spot] = now + 300; // 3 minutes: a dice duel to 3 is well under that
		return spot;
	}

	public static synchronized void releaseDiceSpot(int spot) {
		if (spot >= 0 && spot < DICE_SPOTS.length)
			DICE_LEASE[spot] = 0;
	}

	/** lane index -> the tick its current game's lease runs out (a game frees it on its own when it ends) */
	private static final long[] LANE_LEASE = new long[LANES.length];
	private static final int LANE_LEASE_TICKS = 200; // 2 minutes: a flower game is well under that

	/** a free lane (random among the free ones), or the one whose lease runs out first if all twelve are busy */
	public static synchronized int claimLane() {
		long now = Server.currentTick();
		java.util.List<Integer> free = new java.util.ArrayList<>();
		int oldest = 0;
		for (int i = 0; i < LANES.length; i++) {
			if (LANE_LEASE[i] <= now)
				free.add(i);
			if (LANE_LEASE[i] < LANE_LEASE[oldest])
				oldest = i;
		}
		int lane = free.isEmpty() ? oldest : free.get(io.ruin.api.utils.Random.get(free.size() - 1));
		LANE_LEASE[lane] = now + LANE_LEASE_TICKS;
		return lane;
	}

	public static synchronized void releaseLane(int lane) {
		if (lane >= 0 && lane < LANES.length)
			LANE_LEASE[lane] = 0;
	}

	public static boolean inZone(Player p) {
		return p.getPosition().inBounds(ZONE);
	}

	/* ------------------------------------------------------------------ requirements */

	public static long playMinutes(Player p) {
		return p.playTime * (long) Server.tickMs() / 60_000L;
	}

	/** null if the player may gamble, else the reason they can't. Either requirement is enough (user 2026-11-30). */
	public static String requirementProblem(Player p) {
		if (p.isStaff() || p.casinoPass)
			return null;
		int total = p.getStats().totalLevel;
		long minutes = playMinutes(p);
		if (total >= MIN_TOTAL_LEVEL || minutes >= MIN_PLAY_MINUTES)
			return null;
		return "The casino needs " + MIN_TOTAL_LEVEL + " total level or " + MIN_PLAY_MINUTES + " minutes played (you have " + total
			+ " and " + minutes + " min).";
	}

	/* ------------------------------------------------------------------ ::casinopass */

	private static HooksV2.Result command(CommandHandler.Hook.Handle cmd) {
		if (!cmd.command().equals("casinopass"))
			return HooksV2.Result.Pass;
		Player staff = cmd.player();
		if (!staff.isAdmin())
			return HooksV2.Result.Pass;
		String[] args = cmd.args();
		boolean revoke = args.length > 1 && args[args.length - 1].equalsIgnoreCase("off");
		String name = String.join(" ", revoke ? java.util.Arrays.copyOf(args, args.length - 1) : args).trim();
		if (name.isEmpty()) {
			staff.sendMessage("Usage: ::casinopass <player> [off]  (lets a player into the casino without the requirements)");
			return HooksV2.Result.Return;
		}
		boolean grant = !revoke;
		Player online = World.getPlayer(name);
		if (online != null) {
			online.casinoPass = grant;
			staff.sendMessage((grant ? "Gave " : "Took ") + online.getName() + (grant ? " a" : "'s") + " casino pass.");
			online.sendMessage(grant ? "You've been given access to the Karn Casino (::casino)." : "Your Karn Casino pass was removed.");
			return HooksV2.Result.Return;
		}
		String uuid = name.toLowerCase();
		PlayerDatabase.db().mutateAsync(uuid, pp -> {
			if (pp == null) {
				staff.sendMessage("Unable to find [" + uuid + "]");
				return;
			}
			pp.casinoPass = grant;
			staff.sendMessage((grant ? "Gave " : "Took ") + uuid + (grant ? " a" : "'s") + " casino pass (offline).");
		});
		return HooksV2.Result.Return;
	}

	/* ------------------------------------------------------------------ travel */

	public static void travelIn(Player p) {
		String why = requirementProblem(p);
		if (why != null) {
			p.dialogue(new MessageDialogue(Color.DARK_RED.wrap("Karn Casino") + "<br>" + why));
			return;
		}
		p.dialogue(new OptionsDialogue("Gambling can lose you whatever you stake. Enter the Karn Casino?",
			new Option("Yes, I understand the risk.", () -> teleport(p, ENTRANCE, true)),
			new Option("No, not today.", p::closeDialogue)));
	}

	public static void travelHome(Player p) {
		teleport(p, HOME_ARRIVAL, false);
	}

	private static String cannotTravel(Player p) {
		if (p.wildernessLevel > 20 || p.pvpAttackZone)
			return "You can't teleport from here.";
		if (p.getCombat().isDefending(10) || p.getCombat().isAttacking(10))
			return "You can't teleport while in combat.";
		if (p.inDynamicMap || p.boat != null)
			return "You can't teleport out of an instance from here.";
		if (p.isLocked() || p.getGamble().started)
			return "You're busy.";
		return null;
	}

	private static void teleport(Player p, Position to, boolean arriving) {
		String why = cannotTravel(p);
		if (why != null) {
			p.sendMessage(why);
			return;
		}
		p.getMovement().startTeleport(event -> {
			ModernTeleport.playEffect(event, p);
			p.getMovement().teleport(to.getX(), to.getY(), to.getZ());
			if (arriving)
				p.sendMessage(Color.DARK_RED.wrap("Welcome to the Karn Casino!") + " Right-click a player and Gamble for flower poker"
					+ " or dice duels, or try the Blackjack, Dice and Mines tables.");
		});
	}

	/* ------------------------------------------------------------------ npcs */

	public static void register() {
		CommandHandler.hooks.register(CommandHandler.Hook.Handle.class, CasinoZone::command);
		ObjectAction.register(EXIT_PORTAL, 1, (p, obj) -> travelHome(p));
		// the Dice / Mines machines in the pavilion (stage 71, models 62901 / 62900)
		ObjectAction.register(MINES_MACHINE, 1, (p, obj) -> CasinoGames.mines(p));
		ObjectAction.register(DICE_MACHINE, 1, (p, obj) -> CasinoGames.dice(p));

		NPCAction.register(BLACKJACK_MASTER, "Talk-to", (p, n) -> p.dialogue(
			new NPCDialogue(n, "Welcome to my table, " + p.getName() + ". Blackjack pays 3 to 2, the dealer stands on all 17s,"
				+ " and every shoe is provably fair."),
			new OptionsDialogue("Play Blackjack?",
				new Option("Deal me in.", () -> openBlackjack(p)),
				new Option("Maybe later.", p::closeDialogue))));
		NPCAction.register(BLACKJACK_MASTER, "Play Blackjack", (p, n) -> openBlackjack(p));

		NPCAction.register(DICE_MASTER, "Talk-to", (p, n) -> CasinoGames.diceTalk(p, n));
		NPCAction.register(DICE_MASTER, "Play Dice", (p, n) -> CasinoGames.dice(p));
		NPCAction.register(MINES_MASTER, "Talk-to", (p, n) -> CasinoGames.minesTalk(p, n));
		NPCAction.register(MINES_MASTER, "Play Mines", (p, n) -> CasinoGames.mines(p));

		NPCAction.register(HOST, "Talk-to", (p, n) -> p.dialogue(
			new NPCDialogue(n, "Welcome to the Karn Casino! Flower poker and dice duels are played between players: right-click"
				+ " someone and choose Gamble. The house tables are Blackjack, Dice and Mines."),
			new OptionsDialogue("Casino Host",
				new Option("How do player games work?", () -> rules(p)),
				new Option("Take me home.", () -> travelHome(p)),
				new Option("Nothing, thanks.", p::closeDialogue))));
		NPCAction.register(HOST, "Rules", (p, n) -> rules(p));

		World.startEvent(e -> {
			e.delay(5); // the maps are in
			try {
				// the user's RSPSi layout (stage 72, 2026-11-29): four tables, each dealer in the railed pocket on its straight side
				new NPC(BLACKJACK_MASTER).spawn(BASE_X + 43, BASE_Y + 36, 0, Direction.NORTH, 0);
				new NPC(BLACKJACK_MASTER).spawn(BASE_X + 51, BASE_Y + 36, 0, Direction.NORTH, 0);
				new NPC(BLACKJACK_MASTER).spawn(BASE_X + 43, BASE_Y + 47, 0, Direction.SOUTH, 0);
				new NPC(BLACKJACK_MASTER).spawn(BASE_X + 51, BASE_Y + 47, 0, Direction.SOUTH, 0);
				// user 2026-11-29: Dice Master 1453,4765 facing south, Mines Master 1456,4756 facing north
				new NPC(DICE_MASTER).spawn(BASE_X + 45, BASE_Y + 29, 0, Direction.SOUTH, 0);
				new NPC(MINES_MASTER).spawn(BASE_X + 48, BASE_Y + 20, 0, Direction.NORTH, 0);
				new NPC(HOST).spawn(BASE_X + 29, BASE_Y + 17, 0, Direction.SOUTH, 0); // user 2026-11-29: 1437,4753 facing south
			} catch (Exception ex) {
				log.error("Unable to furnish the Karn Casino", ex);
			}
		});
	}

	public static void openBlackjack(Player p) {
		if (!canPlay(p))
			return;
		io.ruin.model.content.blackjack.BlackjackInterface.open(p);
	}

	/** the house games: in the casino, requirements met, no ironmen */
	public static boolean canPlay(Player p) {
		if (!inZone(p) && !p.isAdmin()) {
			p.sendMessage("You can only play that inside the Karn Casino (::gamble).");
			return false;
		}
		if (p.getGameMode().isIronMan() && !p.isAdmin()) {
			p.sendMessage("Ironmen can't gamble.");
			return false;
		}
		String why = requirementProblem(p);
		if (why != null) {
			p.sendMessage(why);
			return false;
		}
		return true;
	}

	private static void rules(Player p) {
		p.sendScroll("<col=800000>Karn Casino - how it works",
			"<col=800000>Player games</col> (right-click a player, Gamble):",
			"Both players put their stake in the Gamble window and accept",
			"twice. The stakes are locked by the server until the game ends,",
			"and the winner is paid automatically. Nobody holds your items.",
			"",
			"- Flower Poker: each player plants 5 flowers; best hand wins,",
			"  a tie replants. Played on the lanes in the west garden.",
			"- Dice Duel 55x2: the host rolls 1-100, 55+ wins for the guest.",
			"- Blackjack duel: closest to 21 without going bust.",
			"",
			"<col=800000>House games</col> (the masters in the east halls):",
			"- Blackjack: 3 to 2, dealer stands on all 17s, provably fair.",
			"- Dice: pick a target, roll over it; a lower target pays less.",
			"- Mines: open tiles on a 5x5 board, avoid the mines, cash out",
			"  whenever you like.",
			"",
			"<col=800000>Rules</col>",
			"- " + MIN_TOTAL_LEVEL + " total level or " + MIN_PLAY_MINUTES + " minutes played to enter.",
			"- Ironmen can't gamble. Never lend items for gambling.",
			"- Every game is logged. Staff never host or hold stakes.");
	}
}
