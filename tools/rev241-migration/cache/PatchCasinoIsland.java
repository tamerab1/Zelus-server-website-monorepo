import net.runelite.cache.fs.*;
import net.runelite.cache.index.IndexData;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * The Karn Casino island (2026-11-29, user: "custom casino island ... make sure to add the bj table too, bj master ...
 * dice and mines"). A new map square, 1408-1471 x 4736-4799 (region 5706, mx 22 / my 74), built like the AFK island
 * (stage 67, {@link PatchAfkPark}): a hedged island in open sea, the eight squares round it sea, reached only by
 * teleport (server: io.ruin.model.activities.casino.CasinoZone).
 * <p>
 * Layout (local tile coordinates, x east / y north):
 * <ul>
 * <li>South: the arrival plaza x 24-39, y 7-17 -- the Home portal, two bank chests, braziers.</li>
 * <li>West: the Flower Poker garden x 7-26, y 19-44 -- twelve 6 x 2 grass lanes (x 9-14 and 19-24, rows from y 21 every 4)
 * on gravel; the gravel rows between lanes are where the flower NPC stands.</li>
 * <li>East: the Dice &amp; Mines pavilion x 37-56, y 19-31 (the Dice Master and Mines Master), and the Blackjack hall
 * x 37-56, y 35-48 with two Karn Blackjack Tables (65522), a Blackjack Master behind each.</li>
 * <li>North: the fountain court with the Casino Host.</li>
 * </ul>
 * Also writes the casino npcs (30700-30703, copies of the Blackjack Dealer 30609 renamed with their own options) and the
 * island's exit portal 63380 (a copy of the AFK island's "Home portal" 63336, so it gets its own handler).
 * Idempotent: re-running rewrites the same nine squares and defs.
 */
public class PatchCasinoIsland {

	public static final int MX = 22, MY = 74, REGION = MX << 8 | MY, BASE_X = MX * 64, BASE_Y = MY * 64;

	static final int TABLE = 65522, EXIT_PORTAL = 63380, PORTAL_SRC = 63336;
	/** the Dice / Mines machines (BuildCasinoMachines -> assets/casino/model_<id>.dat), 1 x 1, screen to the south */
	static final int MINES_MACHINE = 63381, DICE_MACHINE = 63382, MINES_MODEL = 62900, DICE_MODEL = 62901;
	public static final int[] DICE_MACHINE_X = { 40, 42, 44 }, MINES_MACHINE_X = { 49, 51, 53 };
	public static final int MACHINE_Y = 29;
	static final int MARK_BANK = 63357, MARK_PORTAL = 63358, MARK_GAMBLE = 63345;

	/** npc id, name, options 1-5 */
	static final Object[][] NPCS = {
		{ 30700, "Blackjack Master", new String[] { "Talk-to", "Play Blackjack", null, null, null } },
		{ 30701, "Dice Master", new String[] { "Talk-to", "Play Dice", null, null, null } },
		{ 30702, "Mines Master", new String[] { "Talk-to", "Play Mines", null, null, null } },
		{ 30703, "Casino Host", new String[] { "Talk-to", "Rules", null, null, null } },
	};
	static final int NPC_BASE = 30609;

	/** the flower lanes: local south-west corners (6 x 2 each). Column A (x 9) plants west from its east edge, B east. */
	public static final int[] LANE_X = { 8, 19 };
	public static final int[] LANE_Y = { 21, 25, 29, 33, 37, 41 };
	public static final int LANE_W = 7, LANE_H = 2;
	/** floors (stored overlay id = def + 1): red 330 (72080f), gold 156 (fab737), dark 10 (222222) */
	static final int FP_RED = 331, FP_GOLD = 157, FP_DARK = 11;
	/** the iron railing (model 15397 as a straight wall) */
	static final int RAILING = 15601;

	/** where the server stands its npcs (local); kept clear of locs */
	public static final int[][] NPC_SPOTS = {
		{ 41, 40 }, { 51, 40 }, // Blackjack Masters (south of each table, facing north)
		{ 42, 22 }, // Dice Master (facing north, toward the Dice machines)
		{ 51, 22 }, // Mines Master
		{ 31, 48 }, // Casino Host
	};

	/* ---- round 4/5 decor objects: 63383-63394 + 63402 = our models 62902-62914 (BuildCasinoMachines, vertex colours) ---- */
	static final int F_RED = 63383, F_GOLD = 63384, F_WHITE = 63385, F_BLACK = 63386, ROPE_X = 63387, ROPE_POST = 63388,
		ROPE_Z = 63389, PALM = 63390, COCKTAIL = 63391, STOOL = 63392, BAR = 63393, SHELF = 63394, LANE_RAIL = 63402;
	/** decor object -> {model, type, solid}; type 22 = ground decoration (no menu) */
	static final int[][] DECOR = {
		{ F_RED, 62902, 22, 0 }, { F_GOLD, 62903, 22, 0 }, { F_WHITE, 62904, 22, 0 }, { F_BLACK, 62905, 22, 0 },
		{ ROPE_X, 62906, 10, 0 }, { ROPE_POST, 62907, 10, 0 }, { ROPE_Z, 62913, 10, 0 },
		{ PALM, 62908, 10, 1 }, { COCKTAIL, 62909, 10, 1 }, { STOOL, 62910, 10, 0 }, { BAR, 62911, 10, 1 }, { SHELF, 62912, 10, 1 },
		{ LANE_RAIL, 62914, 10, 0 },
	};
	static final String[] DECOR_NAMES = { null, null, null, null, "Velvet rope", "Velvet rope", "Velvet rope", "Potted palm",
		"Cocktail table", "Bar stool", "Bar", "Back bar", "Lane rail" };

	/*
	 * Round 5 (user 2026-11-29: "looks like an old minecraft game ... use 3d or high quality content"): real OSRS assets.
	 * Construction pieces are cloned without their "Remove" (build mode) options: {new id, source id, walk-through}.
	 */
	static final int HUGE_PLANT = 63395, SMALL_FERN = 63396, GILDED_BENCH = 63397, OPULENT_TABLE = 63398, RUG_CENTRE = 63399,
		RUG_EDGE = 63400, RUG_CORNER = 63401;
	static final int[][] CLONES = {
		{ HUGE_PLANT, 5133, 0 }, { SMALL_FERN, 5135, 0 }, { GILDED_BENCH, 13306, 0 }, { OPULENT_TABLE, 13299, 0 },
		{ RUG_CENTRE, 41126, 1 }, { RUG_EDGE, 41128, 1 }, { RUG_CORNER, 41130, 1 },
	};
	/** the Blue Moon Inn's bar (1 x 2) and bar pumps, as they are */
	static final int INN_BAR = 6152, BAR_PUMPS = 4273;
	/** floors (stored overlay ids): Varrock Palace stone (171-173), light Falador stone for the walks (123), dark (11) */
	static final int FL_STONE = 171, FL_STONE_B = 172, FL_STONE_C = 173, FL_WALK = 123, FL_DARK = 11;
	/**
	 * Round 7 floors (stored overlay ids), all drawn by 117HD as hard-edged gloss marble (client tile override
	 * KARN_CASINO_FLOORS, area KARN_CASINO): dark marble 2 (#444444) everywhere, a light / mid checker 4 / 3 (#888888 /
	 * #666666) on the walks, the flower hall 11 (#222222), the lanes red 331 / gold 157 with light ends.
	 */
	static final int M_DARK = 2, M_MID = 3, M_LIGHT = 4, M_BLACK = 11, M_RED = 331, M_GOLD = 157;

	static void checker(PatchAfkPark.Design d, int x0, int y0, int x1, int y1) {
		for (int x = x0; x <= x1; x++)
			for (int y = y0; y <= y1; y++)
				d.overlay[x][y] = (x + y) % 2 == 0 ? M_LIGHT : M_MID;
	}

	/** a tile holds one ground decoration: floor pieces skip tiles that already carry one (the minimap markers) */
	static boolean[][] groundTaken;

	static void ground(PatchAfkPark.Design d, int id, int x, int y, int rot) {
		if (groundTaken[x][y])
			return;
		groundTaken[x][y] = true;
		d.put(id, x, y, 22, rot, 1, 1, false);
	}

	static void marker(PatchAfkPark.Design d, int id, int x, int y) {
		groundTaken[x][y] = true;
		d.deco(id, x, y);
	}

	/**
	 * An opulent rug over x0..x1, y0..y1 (Construction's pieces: the corner model sits in its tile's south-east quarter at
	 * rotation 0 = the rug's north-west corner, the edge model in the south half = the north edge; rotation turns clockwise).
	 */
	static void rug(PatchAfkPark.Design d, int x0, int y0, int x1, int y1) {
		for (int x = x0; x <= x1; x++)
			for (int y = y0; y <= y1; y++) {
				boolean w = x == x0, e = x == x1, s = y == y0, n = y == y1;
				if (n && w) ground(d, RUG_CORNER, x, y, 0);
				else if (n && e) ground(d, RUG_CORNER, x, y, 1);
				else if (s && e) ground(d, RUG_CORNER, x, y, 2);
				else if (s && w) ground(d, RUG_CORNER, x, y, 3);
				else if (n) ground(d, RUG_EDGE, x, y, 0);
				else if (e) ground(d, RUG_EDGE, x, y, 1);
				else if (s) ground(d, RUG_EDGE, x, y, 2);
				else if (w) ground(d, RUG_EDGE, x, y, 3);
				else ground(d, RUG_CENTRE, x, y, 0);
			}
	}

	/** a velvet rope line along y (posts every 2 tiles, rope to the next) */
	static void ropeAlongY(PatchAfkPark.Design d, int x, int y0, int y1) {
		for (int y = y0; y <= y1; y += 2)
			d.put(y + 2 <= y1 ? ROPE_Z : ROPE_POST, x, y, 10, 0, 1, 1, false);
	}

	static void plant(PatchAfkPark.Design d, int id, int x, int y) {
		int sz = id == HUGE_PLANT ? 2 : 1;
		for (int i = x; i < x + sz; i++)
			for (int j = y; j < y + sz; j++)
				if (d.taken[i][j] || d.keepClear[i][j])
					return;
		d.solid(id, x, y, sz, sz);
	}

	/** an opulent table (4 x 2) with a gilded bench on each of its 8 long-side tiles */
	static void dining(PatchAfkPark.Design d, int x, int y) {
		d.solid(OPULENT_TABLE, x, y, 4, 2);
		for (int i = x; i < x + 4; i++) {
			d.put(GILDED_BENCH, i, y - 1, 10, 0, 1, 1, true);
			d.put(GILDED_BENCH, i, y + 2, 10, 2, 1, 1, true);
		}
	}

	public static PatchAfkPark.Design design() {
		PatchAfkPark.Design d = new PatchAfkPark.Design();
		groundTaken = new boolean[64][64];
		java.util.Random rnd = new java.util.Random(5706);

		/* sea, a sand shore, grass up to the hedge; inside it a palace stone floor (three close shades, like Varrock Palace) */
		for (int x = 0; x < 64; x++)
			for (int y = 0; y < 64; y++) {
				boolean land = x >= 3 && x <= 60 && y >= 3 && y <= 60;
				double cdx = Math.max(0, Math.max(5.5 - x, x - 57.5)), cdy = Math.max(0, Math.max(5.5 - y, y - 57.5));
				if (cdx > 0 && cdy > 0 && Math.hypot(cdx, cdy) > 3.0)
					land = false;
				double edge = Math.min(Math.min(x - 3, 60 - x), Math.min(y - 3, 60 - y)) - (cdx > 0 && cdy > 0 ? Math.hypot(cdx, cdy) : 0);
				if (!land) {
					d.underlay[x][y] = PatchAfkPark.SAND_U;
					d.overlay[x][y] = PatchAfkPark.WATER;
					d.settings[x][y] = PatchAfkPark.BLOCKED;
					d.height[x][y] = 1;
					continue;
				}
				d.underlay[x][y] = edge < 1.5 ? PatchAfkPark.SAND_U : PatchAfkPark.GRASS;
				d.height[x][y] = 1 + (int) Math.round(Math.min(1, (edge + 0.5) / 4.0) * 3);
				if (x >= 7 && x <= 56 && y >= 7 && y <= 56)
					d.overlay[x][y] = M_DARK;
			}
		d.level(6, 6, 57, 57);

		/* minimap markers first (they own their tile's ground-decoration slot) */
		marker(d, MARK_PORTAL, 31, 8);
		marker(d, MARK_BANK, 26, 12);
		marker(d, MARK_BANK, 37, 12);
		marker(d, MARK_GAMBLE, 16, 31);
		marker(d, MARK_GAMBLE, 35, 25); // on the paths, so no rug gets a hole
		marker(d, MARK_GAMBLE, 35, 41);

		/* ---- the arrival plaza: a light stone court with an opulent rug ---- */
		checker(d, 24, 7, 39, 17);
		rug(d, 27, 9, 36, 15);
		for (int x = 29; x <= 34; x++)
			for (int y = 10; y <= 14; y++)
				d.keepClear[x][y] = true;
		d.solid(EXIT_PORTAL, 31, 8, 2, 2);
		d.put(PatchAfkPark.BANK_CHEST, 26, 12, 10, 1, 1, 1, true);
		d.put(PatchAfkPark.BANK_CHEST, 37, 12, 10, 3, 1, 1, true);
		plant(d, HUGE_PLANT, 24, 7);
		plant(d, HUGE_PLANT, 38, 7);
		plant(d, HUGE_PLANT, 24, 16);
		plant(d, HUGE_PLANT, 38, 16);

		/* ---- the avenue (light stone) with velvet ropes either side, and the paths into each wing ---- */
		checker(d, 30, 18, 33, 47);
		checker(d, 27, 31, 29, 33);
		checker(d, 34, 24, 36, 26);
		checker(d, 34, 40, 36, 42);
		ropeAlongY(d, 29, 18, 30);
		ropeAlongY(d, 29, 34, 46);
		ropeAlongY(d, 34, 18, 22);
		ropeAlongY(d, 34, 28, 38);
		ropeAlongY(d, 34, 44, 46);

		/* ---- west: the Flower Poker hall. Each lane: a stone start tile, five red / gold checkered flower tiles (crisp tile
		 * models -- floor colours blend in HD), a stone exit tile, and a low brass rail between the two players' rows ---- */
		d.floor(7, 19, 26, 44, M_BLACK);
		for (int lx : LANE_X)
			for (int ly : LANE_Y) {
				for (int x = lx; x < lx + LANE_W; x++)
					for (int y = ly; y < ly + LANE_H; y++) {
						boolean end = x == lx || x == lx + LANE_W - 1;
						d.overlay[x][y] = end ? M_LIGHT : (x + y) % 2 == 0 ? M_RED : M_GOLD;
					}
				d.put(LANE_RAIL, lx, ly, 10, 0, 1, 1, false);
			}
		for (int x = 7; x <= 26; x++)
			for (int y = 19; y <= 44; y++)
				d.keepClear[x][y] = true;

		/* ---- east: the Dice & Mines pavilion and the Blackjack hall on opulent rugs ---- */
		rug(d, 37, 19, 56, 31);
		rug(d, 37, 35, 56, 48);
		for (int[] s : NPC_SPOTS)
			for (int x = s[0] - 1; x <= s[0] + 1; x++)
				for (int y = s[1] - 1; y <= s[1] + 1; y++)
					if (!(x >= 40 && x <= 52 && y >= 41 && y <= 42))
						d.keepClear[x][y] = true;
		for (int x = 39; x <= 53; x++)
			d.keepClear[x][43] = true;
		for (int x = 38; x <= 55; x++)
			d.keepClear[x][28] = true;
		for (int x : DICE_MACHINE_X)
			d.solid(DICE_MACHINE, x, MACHINE_Y, 1, 1);
		for (int x : MINES_MACHINE_X)
			d.solid(MINES_MACHINE, x, MACHINE_Y, 1, 1);
		plant(d, HUGE_PLANT, 46, 29);
		plant(d, SMALL_FERN, 38, 20);
		plant(d, SMALL_FERN, 55, 20);
		plant(d, SMALL_FERN, 38, 30);
		plant(d, SMALL_FERN, 55, 30);
		d.put(TABLE, 40, 41, 10, 2, 3, 2, true);
		d.put(TABLE, 50, 41, 10, 2, 3, 2, true);
		plant(d, HUGE_PLANT, 45, 36);
		plant(d, HUGE_PLANT, 45, 46);
		plant(d, SMALL_FERN, 38, 36);
		plant(d, SMALL_FERN, 55, 36);
		plant(d, SMALL_FERN, 38, 47);
		plant(d, SMALL_FERN, 55, 47);

		/* ---- north: the fountain court (light stone) with the Casino Host ---- */
		for (int x = 25; x <= 38; x++)
			for (int y = 47; y <= 56; y++)
				if (Math.hypot(x - 31.5, y - 52) <= 4.6)
					d.overlay[x][y] = (x + y) % 2 == 0 ? M_LIGHT : M_MID;
		d.solid(PatchAfkPark.FOUNTAIN, 30, 51, 3, 3);
		d.put(PatchAfkPark.BENCH, 27, 51, 10, 1, 2, 1, true);
		d.put(PatchAfkPark.BENCH, 35, 51, 10, 3, 2, 1, true);

		/* ---- the corners: two dining lounges (opulent tables + gilded benches on rugs) and the bar ---- */
		rug(d, 8, 46, 23, 55);
		dining(d, 10, 49);
		dining(d, 17, 49);
		plant(d, HUGE_PLANT, 8, 54);
		plant(d, HUGE_PLANT, 22, 54);
		plant(d, SMALL_FERN, 8, 46);
		plant(d, SMALL_FERN, 23, 46);

		rug(d, 41, 8, 55, 17);
		dining(d, 43, 11);
		dining(d, 50, 11);
		plant(d, HUGE_PLANT, 41, 16);
		plant(d, HUGE_PLANT, 54, 16);
		plant(d, SMALL_FERN, 41, 8);
		plant(d, SMALL_FERN, 55, 8);

		// the bar (south-west): the Blue Moon Inn's counter along y 12 (1 x 2 pieces turned east-west), pumps at its ends
		rug(d, 8, 8, 22, 17);
		for (int x = 10; x <= 18; x += 2)
			d.put(INN_BAR, x, 12, 10, 1, 2, 1, true);
		d.put(BAR_PUMPS, 9, 12, 10, 0, 1, 1, true);
		d.put(BAR_PUMPS, 20, 12, 10, 0, 1, 1, true);
		plant(d, HUGE_PLANT, 8, 15);
		plant(d, HUGE_PLANT, 21, 15);

		/* north-east and the strips by the avenue: plants */
		for (int x = 40; x <= 54; x += 4)
			plant(d, HUGE_PLANT, x, 52);
		for (int y : new int[] { 20, 24, 28, 36, 40, 44 })
			plant(d, SMALL_FERN, 27, y);
		for (int y : new int[] { 20, 29, 33, 37, 45 })
			plant(d, SMALL_FERN, 36, y);

		/* ---- the hedge ring and palms on the shore ---- */
		for (int x = 6; x <= 57; x++)
			for (int y = 6; y <= 57; y++) {
				boolean edge = x == 6 || x == 57 || y == 6 || y == 57;
				if (edge && !d.taken[x][y])
					d.solid(PatchAfkPark.HEDGE, x, y, 1, 1);
			}
		int[] palms = { PatchAfkPark.PALM_A, PatchAfkPark.PALM_B, PatchAfkPark.PALM_C };
		int pi = 0;
		for (int t = 8; t <= 55; t += 6)
			for (int[] p : new int[][] { { 5, t }, { 58, t + 3 }, { t + 3, 5 }, { t, 58 } })
				if (!d.taken[p[0]][p[1]])
					d.solid(palms[pi++ % 3], p[0], p[1], 1, 1);
		return d;
	}

	/* ================================================================== round 6: the Burthorpe Games Room as the casino
	 * User 2026-11-29 ("lets go with 2"): instead of an island built from scratch, region 5706 becomes a copy of the real
	 * Burthorpe Games Room (region 8781: terrain, lighting, walls, doors, rugs, bar, store rooms kept as Jagex made them),
	 * the eight squares round it empty (black, as round any dungeon). Removed from the copy: the central hall's game
	 * tables / stools / fireplaces and their floor pieces, the ladders, the stools in the four game rooms. Added:
	 *   - the central hall: the twelve flower lanes (two columns, x 20-26 and 37-43, rows from y 21 every 4), each a start
	 *     tile, five red / gold checkered tiles (floor models) and an exit tile, a low brass rail between the rows;
	 *   - the west rooms: three Dice machines (y 16-23 room) and three Mines machines (y 25-30 room) on the west wall, facing
	 *     east; the east rooms: a Karn Blackjack Table each (dealer to the south, players north);
	 *   - the south room (the old entrance): the Home portal where the ladder was, a bank chest either side.
	 * ================================================================== */
	static final int GAMES_ROOM = 8781;
	static final boolean USE_GAMES_ROOM = false;
	static final java.util.Set<Integer> LADDERS = java.util.Set.of(4620, 4622, 4627, 4643, 4644, 4645, 4646, 4647, 4648, 11198, 11199,
		11200, 11201);
	/** the four game rooms off the corridor: {x0, y0, x1, y1} */
	static final int[][] SIDE_ROOMS = { { 8, 16, 14, 23 }, { 8, 25, 14, 30 }, { 49, 16, 55, 22 }, { 49, 24, 55, 30 } };
	public static final int[] GR_LANE_X = { 20, 37 };
	public static final int GR_DICE_X = 9, GR_MINES_X = 9;
	public static final int[] GR_DICE_Y = { 17, 19, 21 }, GR_MINES_Y = { 25, 27, 29 };
	public static final int[][] GR_TABLES = { { 50, 18 }, { 50, 26 } }; // south-west tile, rotation 2 (players north)
	public static final int GR_PORTAL_X = 31, GR_PORTAL_Y = 8;

	static boolean inBox(MapCodec.Loc l, int x0, int y0, int x1, int y1) {
		return l.x >= x0 && l.x <= x1 && l.y >= y0 && l.y <= y1;
	}

	/** the casino's locs: the Games Room's, minus what makes room for the games, plus the games */
	static List<MapCodec.Loc> gamesRoomLocs(List<MapCodec.Loc> src) {
		List<MapCodec.Loc> out = new ArrayList<>();
		for (MapCodec.Loc l : src) {
			if (LADDERS.contains(l.id))
				continue;
			if (l.plane == 0 && l.type >= 9 && inBox(l, 19, 19, 44, 44))
				continue; // the central hall: tables, stools, fireplaces, their floor pieces (walls and wall decorations stay)
			boolean sideRoomStool = false;
			for (int[] r : SIDE_ROOMS)
				if (l.plane == 0 && l.id == 1102 && inBox(l, r[0], r[1], r[2], r[3]))
					sideRoomStool = true;
			if (sideRoomStool)
				continue;
			out.add(new MapCodec.Loc(l.id, l.plane, l.x, l.y, l.type, l.rotation));
		}
		/* the flower lanes */
		for (int lx : GR_LANE_X)
			for (int ly : LANE_Y) {
				for (int x = lx + 1; x < lx + LANE_W - 1; x++)
					for (int y = ly; y < ly + LANE_H; y++)
						out.add(new MapCodec.Loc((x + y) % 2 == 0 ? F_RED : F_GOLD, 0, x, y, 22, 0));
				out.add(new MapCodec.Loc(LANE_RAIL, 0, lx, ly, 10, 0));
			}
		/* machines (screens face east: rotation 3), tables, portal, banks, minimap markers */
		for (int y : GR_DICE_Y)
			out.add(new MapCodec.Loc(DICE_MACHINE, 0, GR_DICE_X, y, 10, 3));
		for (int y : GR_MINES_Y)
			out.add(new MapCodec.Loc(MINES_MACHINE, 0, GR_MINES_X, y, 10, 3));
		for (int[] t : GR_TABLES)
			out.add(new MapCodec.Loc(TABLE, 0, t[0], t[1], 10, 2));
		out.add(new MapCodec.Loc(EXIT_PORTAL, 0, GR_PORTAL_X, GR_PORTAL_Y, 10, 0));
		out.add(new MapCodec.Loc(PatchAfkPark.BANK_CHEST, 0, 29, 10, 10, 0));
		out.add(new MapCodec.Loc(PatchAfkPark.BANK_CHEST, 0, 34, 10, 10, 0));
		out.add(new MapCodec.Loc(MARK_PORTAL, 0, GR_PORTAL_X, GR_PORTAL_Y + 2, 22, 0));
		out.add(new MapCodec.Loc(MARK_BANK, 0, 29, 11, 22, 0));
		out.add(new MapCodec.Loc(MARK_GAMBLE, 0, 31, 31, 22, 0));
		out.add(new MapCodec.Loc(MARK_GAMBLE, 0, 11, 23, 22, 0));
		out.add(new MapCodec.Loc(MARK_GAMBLE, 0, 52, 23, 22, 0));
		return out;
	}

	/** black, walkable-nowhere squares round the hall (as round any dungeon) */
	static byte[] voidTerrain() {
		MapCodec.Terrain t = new MapCodec.Terrain();
		t.planes = new MapCodec.Tile[4][64][64];
		for (int z = 0; z < 4; z++)
			for (int x = 0; x < 64; x++)
				for (int y = 0; y < 64; y++) {
					MapCodec.Tile tl = new MapCodec.Tile();
					tl.height = 1;
					if (z == 0) {
						tl.settings = PatchAfkPark.BLOCKED;
						tl.order.add((int) 'S');
					}
					t.planes[z][x][y] = tl;
				}
		return MapCodec.encodeTerrain(t, true);
	}

	/* ------------------------------------------------------------------ defs */

	/*
	 * Round 7 outfits (user 2026-11-29: "every npc a different nice outfit that matches the gambling; the black-outfit ones
	 * (the bj dealer) wear a black partyhat"): npc -> {hat, shirt, legs}; shirt/legs -1 = keep the Blackjack Dealer's
	 * black tuxedo. Others are a Man (3106: head 215, jaw 246, hands 177, feet 181) in the elegant set + matching partyhat.
	 * Each set's shirt and legs recolour the same source colours the same way (gold does not, so purple stands in).
	 */
	static final int[][] OUTFITS = {
		{ 30700, 11862, -1, -1 },        // Blackjack Master: tuxedo + black partyhat
		{ 30701, 1046, 10416, 10418 },   // Dice Master: purple elegant + purple partyhat
		{ 30702, 1042, 10408, 10410 },   // Mines Master: blue elegant + blue partyhat
		{ 30703, 1038, 10404, 10406 },   // Casino Host: red elegant + red partyhat
	};
	static final int MAN = 3106;
	static final int[] MAN_KEEP = { 215, 246, 177, 181 };

	static int i32at(byte[] seg, int off) {
		return ((seg[off] & 0xff) << 24) | ((seg[off + 1] & 0xff) << 16) | ((seg[off + 2] & 0xff) << 8) | (seg[off + 3] & 0xff);
	}

	static byte[] segOf(String kind, byte[] def, DefRewriter.ParamKinds pk, int op) {
		for (byte[] seg : DefRewriter.segments(kind, def, DefRewriter.IDENTITY, pk))
			if ((seg[0] & 0xff) == op)
				return seg;
		return null;
	}

	/** an item's recolour pairs (op 40) */
	static List<int[]> recolours(byte[] def, DefRewriter.ParamKinds pk, String kind) {
		List<int[]> out = new ArrayList<>();
		byte[] seg = segOf(kind, def, pk, 40);
		if (seg == null)
			return out;
		int n = seg[1] & 0xff;
		for (int i = 0; i < n; i++) {
			int o = 2 + i * 4;
			out.add(new int[] { ((seg[o] & 0xff) << 8) | (seg[o + 1] & 0xff), ((seg[o + 2] & 0xff) << 8) | (seg[o + 3] & 0xff) });
		}
		return out;
	}

	/** the npc record with its body models, chathead models and recolours replaced */
	static byte[] dress(byte[] def, DefRewriter.ParamKinds pk, List<Integer> models, List<Integer> heads, List<int[]> recol, byte[] stand, byte[] walk) {
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		for (byte[] seg : DefRewriter.segments("npc", def, DefRewriter.IDENTITY, pk)) {
			int op = seg[0] & 0xff;
			if (op == 0)
				break;
			if (op == 61 || op == 62 || op == 40 || ((op == 13 || op == 17) && stand != null))
				continue;
			b.writeBytes(seg);
		}
		b.write(61);
		b.write(models.size());
		for (int m : models)
			PatchKeeperOutfit.i32(b, m);
		b.write(62);
		b.write(heads.size());
		for (int m : heads)
			PatchKeeperOutfit.i32(b, m);
		// one pair per source colour (the first wins)
		java.util.LinkedHashMap<Integer, Integer> pairs = new java.util.LinkedHashMap<>();
		for (int[] r : recol)
			pairs.putIfAbsent(r[0], r[1]);
		if (!pairs.isEmpty()) {
			b.write(40);
			b.write(pairs.size());
			for (var e : pairs.entrySet()) {
				b.write(e.getKey() >> 8);
				b.write(e.getKey());
				b.write(e.getValue() >> 8);
				b.write(e.getValue());
			}
		}
		if (stand != null)
			b.writeBytes(stand);
		if (walk != null)
			b.writeBytes(walk);
		b.write(0);
		byte[] out = b.toByteArray();
		DefRewriter.rewrite("npc", out, DefRewriter.IDENTITY, pk);
		return out;
	}

	static byte[] outfit(byte[] def, int npc, Map<Integer, byte[]> items, Map<Integer, byte[]> npcs, byte[] dealer, DefRewriter.ParamKinds pk) {
		for (int[] o : OUTFITS) {
			if (o[0] != npc)
				continue;
			byte[] hat = items.get(o[1]);
			int hatModel = i32at(segOf("item", hat, pk, 45), 1), hatHead = i32at(segOf("item", hat, pk, 51), 1);
			List<int[]> recol = new ArrayList<>(recolours(hat, pk, "item"));
			List<Integer> models = new ArrayList<>(), heads = new ArrayList<>();
			byte[] stand = null, walk = null;
			if (o[2] < 0) { // the dealer's tuxedo
				byte[] m = segOf("npc", dealer, pk, 61), h = segOf("npc", dealer, pk, 62);
				for (int i = 0; i < (m[1] & 0xff); i++)
					models.add(i32at(m, 2 + i * 4));
				for (int i = 0; i < (h[1] & 0xff); i++)
					heads.add(i32at(h, 2 + i * 4));
				recol.addAll(recolours(dealer, pk, "npc"));
			} else {
				byte[] man = npcs.get(MAN), shirt = items.get(o[2]), legs = items.get(o[3]);
				for (int k : MAN_KEEP)
					models.add(k);
				models.add(i32at(segOf("item", shirt, pk, 45), 1));
				byte[] arms = segOf("item", shirt, pk, 46);
				if (arms != null)
					models.add(i32at(arms, 1));
				models.add(i32at(segOf("item", legs, pk, 45), 1));
				byte[] h = segOf("npc", man, pk, 62);
				for (int i = 0; i < (h[1] & 0xff); i++)
					heads.add(i32at(h, 2 + i * 4));
				recol.addAll(recolours(shirt, pk, "item"));
				recol.addAll(recolours(legs, pk, "item"));
				recol.addAll(recolours(man, pk, "npc"));
				stand = segOf("npc", man, pk, 13);
				walk = segOf("npc", man, pk, 17);
			}
			models.add(hatModel);
			heads.add(hatHead);
			return dress(def, pk, models, heads, recol, stand, walk);
		}
		return def;
	}

	static byte[] npcCopy(byte[] src, DefRewriter.ParamKinds pk, String name, String[] ops) {
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		for (byte[] seg : DefRewriter.segments("npc", src, DefRewriter.IDENTITY, pk)) {
			int op = seg[0] & 0xff;
			if (op == 0)
				break;
			if (op == 2 || (op >= 30 && op <= 34))
				continue;
			b.writeBytes(seg);
		}
		PatchFiveSealsArt.string(b, 2, name);
		for (int i = 0; i < ops.length; i++)
			if (ops[i] != null)
				PatchFiveSealsArt.string(b, 30 + i, ops[i]);
		b.write(0);
		byte[] out = b.toByteArray();
		DefRewriter.rewrite("npc", out, DefRewriter.IDENTITY, pk); // parses back
		return out;
	}

	public static void main(String[] a) throws Exception {
		if (a.length != 3 || !a[0].equals("apply"))
			throw new IllegalArgumentException("apply <cache241> <assets/casino>");
		/* round 7 (user 2026-11-29: the Games Room copy looked bad, "restore the latest version"): the island again. The
		 * Games Room path (gamesRoomLocs / GAMES_ROOM) is kept, off, behind USE_GAMES_ROOM. */
		ArchiveFiles gr = null;
		List<MapCodec.Loc> roomLocs;
		PatchAfkPark.Design d = null;
		if (USE_GAMES_ROOM) {
			Store src = new Store(new File(a[1]));
			src.load();
			Archive ga = src.findIndex(5).getArchive(GAMES_ROOM);
			gr = ga.getFiles(src.getStorage().loadArchive(ga));
			src.close();
			roomLocs = gamesRoomLocs(MapCodec.decodeLocs(gr.findFile(1).getContents()));
		} else {
			d = design();
			roomLocs = new ArrayList<>();
			for (PatchAfkPark.Loc l : d.locs)
				roomLocs.add(new MapCodec.Loc(l.id(), 0, l.x(), l.y(), l.type(), l.rot()));
		}
		Store store = new Store(new File(a[1]));
		store.load();
		DefRewriter.ParamKinds pk = DefRewriter.paramKinds(RoundTripDefs.files(store, 11));
		int changed = 0;

		/* npcs */
		Map<Integer, byte[]> npcs = RoundTripDefs.files(store, 9);
		byte[] base = npcs.get(NPC_BASE);
		if (base == null || !new String(base, StandardCharsets.ISO_8859_1).contains("Blackjack Dealer"))
			throw new IllegalStateException("npc " + NPC_BASE + " (the Blackjack Dealer) missing");
		Map<Integer, byte[]> putNpcs = new TreeMap<>();
		for (Object[] n : NPCS) {
			int id = (Integer) n[0];
			PatchKarnAfk.taken(npcs, id, (String) n[1], "npc");
			byte[] def = outfit(npcCopy(base, pk, (String) n[1], (String[]) n[2]), id, RoundTripDefs.files(store, 10), npcs, base, pk);
			if (!Arrays.equals(def, npcs.get(id)))
				putNpcs.put(id, def);
		}
		if (!putNpcs.isEmpty())
			changed += PatchCustoms27.putConfigs(store, 9, putNpcs);

		/* the exit portal: the AFK island's Home portal under its own id */
		Map<Integer, byte[]> locDefs = RoundTripDefs.files(store, PatchColosseum.LOC_GROUP);
		byte[] portal = locDefs.get(PORTAL_SRC);
		if (portal == null || !new String(portal, StandardCharsets.ISO_8859_1).contains("Home portal"))
			throw new IllegalStateException("object " + PORTAL_SRC + " (Home portal) missing");
		byte[] havePortal = locDefs.get(EXIT_PORTAL);
		if (havePortal != null && !new String(havePortal, StandardCharsets.ISO_8859_1).contains("Home portal"))
			throw new IllegalStateException("object " + EXIT_PORTAL + " is taken by something else");
		if (!Arrays.equals(havePortal, portal))
			changed += PatchCustoms27.putConfigs(store, PatchColosseum.LOC_GROUP, new TreeMap<>(Map.of(EXIT_PORTAL, portal)));
		/* the machines: models + 1 x 1 objects shaped like the Karn Blackjack Table's record */
		for (int m : new int[] { MINES_MODEL, DICE_MODEL })
			changed += PatchSolarmane.putSingle(store, 7, m, java.nio.file.Files.readAllBytes(new File(a[2], "model_" + m + ".dat").toPath())) ? 1 : 0;
		Map<Integer, byte[]> putMachines = new TreeMap<>();
		for (Object[] mc : new Object[][] { { MINES_MACHINE, "Mines machine", MINES_MODEL, "Play Mines" }, { DICE_MACHINE, "Dice machine", DICE_MODEL, "Play Dice" } }) {
			int id = (Integer) mc[0];
			byte[] have = locDefs.get(id);
			if (have != null && !new String(have, StandardCharsets.ISO_8859_1).contains((String) mc[1]))
				throw new IllegalStateException("object " + id + " is taken by something else");
			ByteArrayOutputStream b = new ByteArrayOutputStream();
			PatchFiveSealsArt.string(b, 2, (String) mc[1]);
			b.writeBytes(new byte[] { 14, 1, 15, 1, 22 }); // 1 x 1, smooth shading
			int model = (Integer) mc[2];
			b.writeBytes(new byte[] { 6, 1, (byte) (model >>> 24), (byte) (model >>> 16), (byte) (model >>> 8), (byte) model, 10 });
			PatchFiveSealsArt.string(b, 30, (String) mc[3]);
			b.write(0);
			if (!Arrays.equals(b.toByteArray(), have))
				putMachines.put(id, b.toByteArray());
		}
		/* round 4 decor: models + objects (floor tiles are nameless ground decorations; the rest walk-through or 1 x 1 solid) */
		for (int i = 0; i < DECOR.length; i++) {
			int[] dc = DECOR[i];
			changed += PatchSolarmane.putSingle(store, 7, dc[1], java.nio.file.Files.readAllBytes(new File(a[2], "model_" + dc[1] + ".dat").toPath())) ? 1 : 0;
			byte[] have = locDefs.get(dc[0]);
			String nm = DECOR_NAMES[i];
			if (have != null && !(nm == null ? have.length < 24 : new String(have, StandardCharsets.ISO_8859_1).contains(nm)))
				throw new IllegalStateException("object " + dc[0] + " is taken by something else");
			ByteArrayOutputStream b = new ByteArrayOutputStream();
			if (nm != null)
				PatchFiveSealsArt.string(b, 2, nm);
			b.writeBytes(new byte[] { 6, 1, (byte) (dc[1] >>> 24), (byte) (dc[1] >>> 16), (byte) (dc[1] >>> 8), (byte) dc[1], (byte) dc[2] });
			if (dc[3] == 0)
				b.write(17); // walk-through
			if (dc[2] == 22)
				b.writeBytes(new byte[] { 19, 0 }); // no interaction
			b.write(0);
			if (!Arrays.equals(b.toByteArray(), have))
				putMachines.put(dc[0], b.toByteArray());
		}
		/* round 5: Construction / Jagex pieces cloned without their build-mode options (ops 30-34), rugs made walk-through */
		for (int[] cl : CLONES) {
			byte[] src = locDefs.get(cl[1]);
			if (src == null)
				throw new IllegalStateException("object " + cl[1] + " missing");
			byte[] have = locDefs.get(cl[0]);
			ByteArrayOutputStream b = new ByteArrayOutputStream();
			boolean nonSolid = false;
			for (byte[] seg : DefRewriter.segments("obj", src, DefRewriter.IDENTITY, pk)) {
				int op = seg[0] & 0xff;
				if (op == 0)
					break;
				if (op >= 30 && op <= 34)
					continue;
				if (op == 17)
					nonSolid = true;
				b.writeBytes(seg);
			}
			if (cl[2] == 1 && !nonSolid)
				b.write(17);
			b.write(0);
			if (have != null && have.length > 0 && !Arrays.equals(have, b.toByteArray())) {
				String hs = new String(have, StandardCharsets.ISO_8859_1), ss = new String(src, StandardCharsets.ISO_8859_1);
				String name = ss.substring(ss.indexOf((char) 2) + 1, ss.indexOf((char) 0, ss.indexOf((char) 2)));
				if (!hs.contains(name))
					throw new IllegalStateException("object " + cl[0] + " is taken by something else");
			}
			if (!Arrays.equals(b.toByteArray(), have))
				putMachines.put(cl[0], b.toByteArray());
		}
		if (!putMachines.isEmpty()) {
			changed += PatchCustoms27.putConfigs(store, PatchColosseum.LOC_GROUP, putMachines);
			locDefs = RoundTripDefs.files(store, PatchColosseum.LOC_GROUP);
		}
		for (MapCodec.Loc l : roomLocs)
			if (l.id != EXIT_PORTAL && locDefs.get(l.id) == null)
				throw new IllegalStateException("object " + l.id + " missing");

		/* the nine squares: refuse to overwrite a square that holds anything but our own sea */
		Index maps = store.findIndex(5);
		Archive light = maps.getArchive(PatchAfkPark.LIGHT_FROM);
		ArchiveFiles lf = light.getFiles(store.getStorage().loadArchive(light));
		byte[] sea = MapCodec.encodeTerrain(PatchAfkPark.terrain(null), true), dark = voidTerrain();
		for (int dx = -1; dx <= 1; dx++)
			for (int dy = -1; dy <= 1; dy++) {
				int region = (MX + dx) << 8 | (MY + dy);
				boolean island = dx == 0 && dy == 0;
				Archive have = maps.getArchive(region);
				if (have != null && !island) {
					ArchiveFiles hf = have.getFiles(store.getStorage().loadArchive(have));
					if (!Arrays.equals(hf.findFile(0).getContents(), sea) && !Arrays.equals(hf.findFile(0).getContents(), dark))
						throw new IllegalStateException("region " + region + " already holds a map: not overwriting it");
				}
				List<MapCodec.Loc> locs = new ArrayList<>();
				if (island)
					locs.addAll(roomLocs);
				locs.sort(Comparator.<MapCodec.Loc>comparingInt(l -> l.id).thenComparingInt(l -> l.plane << 12 | l.x << 6 | l.y));
				byte[][] files = new byte[5][];
				files[0] = !island ? (USE_GAMES_ROOM ? dark : sea) : USE_GAMES_ROOM ? gr.findFile(0).getContents() : MapCodec.encodeTerrain(PatchAfkPark.terrain(d), true);
				files[1] = MapCodec.encodeLocs(locs);
				MapCodec.decodeTerrain(files[0], false);
				MapCodec.decodeLocs(files[1]);
				for (int f = 2; f < 5; f++)
					files[f] = (island && USE_GAMES_ROOM ? gr : lf).findFile(f).getContents();
				changed += PatchAfkPark.write(store, maps, region, files);
			}
		IndexData id = maps.toIndexData();
		Container ic = new Container(maps.getCompression(), -1);
		ic.compress(id.writeIndexData(), null);
		store.getStorage().store(255, 5, ic.data);
		maps.setCrc(ic.crc);
		store.close();

		/* read every square back */
		Store check = new Store(new File(a[1]));
		check.load();
		for (int dx = -1; dx <= 1; dx++)
			for (int dy = -1; dy <= 1; dy++) {
				int region = (MX + dx) << 8 | (MY + dy);
				Archive ca = check.findIndex(5).getArchive(region);
				ArchiveFiles cf = ca.getFiles(check.getStorage().loadArchive(ca));
				if (cf.getFiles().size() != 5)
					throw new IllegalStateException("region " + region + " has " + cf.getFiles().size() + " files");
				MapCodec.decodeTerrain(cf.findFile(0).getContents(), false);
				MapCodec.decodeLocs(cf.findFile(1).getContents());
			}
		check.close();
		System.out.println("RESULT casino island: " + changed + " change(s); region " + REGION + (USE_GAMES_ROOM ? " (the Burthorpe Games Room + 8 dark squares), " : " (+8 sea squares), ") + roomLocs.size()
			+ " locs, npcs 30700-30703, exit portal " + EXIT_PORTAL);
	}
}
