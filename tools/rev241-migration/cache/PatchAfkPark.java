import net.runelite.cache.fs.*;
import net.runelite.cache.index.FileData;
import net.runelite.cache.index.IndexData;

import java.io.File;
import java.util.*;

/**
 * The Karn AFK Sanctuary island (2026-11-28, user: "a clean map with correct place for every object ... new park, mix").
 * A brand new map square, 1216-1279 x 4672-4735 (region 4937, mx 19 / my 73), built from nothing: a 58 x 58 grass island
 * with a sand shore, ringed by a box hedge, in open water -- the eight squares around it are sea, so there is no black
 * edge anywhere in view and no way in or out but the portal (arrival = teleport, AfkZone.ENTRANCE).
 * <p>
 * Layout (local tile coordinates, x east / y north), mirrored about x 31.5:
 * <ul>
 * <li>South: the Karn arrival plaza (grey stone, crimson border) x 24-39, y 8-16 -- Edgeville portal, two bank chests,
 * the AFK Leaderboard, braziers. The server spawns the AFK Masters there.</li>
 * <li>The main avenue x 30-33 runs north from the plaza to a fountain court; three garden rows cross it (paths y 22-23,
 * 32-33, 42-43) plus a north row (y 51-52). Every station stands in the middle of its own stone pad on a row.</li>
 * <li>West wing (gathering): Mining / Thieving, Hunter / Fishing, Woodcutting / Farming. East wing (artisan): Cooking /
 * Smithing, Herblore / Firemaking, Fletching / Crafting. North: Agility, Runecrafting. The Fallen Astral Core sits in a
 * round stone court where the middle row crosses the avenue.</li>
 * <li>Every station, bank, the portal and the Core get an OSRS minimap icon: invisible ground markers 63342-63361 that
 * carry only opcode 82 (map area).</li>
 * </ul>
 * Everything (stations included) is a static map loc, so the client, the server and the minimap all read one source.
 * {@link #design()} is also used by the preview renderer. Idempotent: re-running rewrites the same nine squares.
 */
public class PatchAfkPark {

	public static final int MX = 19, MY = 73, REGION = MX << 8 | MY, BASE_X = MX * 64, BASE_Y = MY * 64;
	/** the lighting / environment files (2-4) are copied from Edgeville */
	static final int LIGHT_FROM = 12342;

	/* floors: the values a map stores (overlay / underlay id + 1) */
	static final int GRASS = 49, GRASS_DARK = 48, GRASS_LIGHT = 50, SAND_U = 68, WATER = 6, PATH = 12, PAD = 174, PLAZA = 20,
		CRIMSON = 328, COURT = 174, GRAVEL = 260;
	static final int BLOCKED = 1;

	/* objects */
	static final int HEDGE = 1116, LAMP = 63340, BRAZIER = 63337, BENCH = 5615, FOUNTAIN = 3641, BUSH = 1125, SHRUB = 1392,
		PALM_A = 1122, PALM_B = 1119, PALM_C = 1120, BANK_CHEST = 4483, PORTAL_OUT = 63336, BOARD = 63341;
	static final int[] FLOWERBEDS = { 1200, 1201, 2730 }; // red, yellow, blue

	/** station objects (AfkStation) with their size */
	static final int WC = 63320, MINE = 63321, FISH = 63322, THIEF = 63323, RC = 63324, AGIL = 63325, COOK = 63326, CRAFT = 63327,
		FARM = 63328, FM = 63329, FLETCH = 63330, HERB = 63331, HUNT = 63332, SMITH = 63333, CORE = 63334;

	/** minimap markers: our own invisible defs (opcode 82 only), id -> map area */
	static final int MARKER0 = 63342;
	static final int[][] MARKER_AREAS = {
		{ 63342, 36 }, // Woodcutting: tree
		{ 63343, 46 }, // Mining: mining site
		{ 63344, 28 }, // Fishing: fishing spot
		{ 63345, 84 }, // Thieving: stall
		{ 63346, 21 }, // Runecrafting: altar
		{ 63347, 51 }, // Agility
		{ 63348, 68 }, // Cooking: range
		{ 63349, 37 }, // Crafting: spinning wheel
		{ 63350, 81 }, // Farming: patch
		{ 63351, 83 }, // Firemaking: fire
		{ 63352, 19 }, // Fletching: arrows
		{ 63353, 30 }, // Herblore: apothecary
		{ 63354, 65 }, // Hunter
		{ 63355, 10 }, // Smithing: anvil
		{ 63356, 45 }, // the Fallen Astral Core: star
		{ 63357, 5 },  // bank
		{ 63358, 58 }, // the Edgeville portal: transportation
	};

	/** a loc placed by the design: local x / y (0-63) */
	public record Loc(int id, int x, int y, int type, int rot) {
	}

	/** the island: terrain per tile (plane 0) and its locs */
	public static final class Design {
		public final int[][] underlay = new int[64][64], overlay = new int[64][64], settings = new int[64][64];
		/** overlay shape (0 = full tile, 1 = diagonal half) + rotation (shape 1: 0 SW, 1 NW, 2 NE, 3 SE half paved) */
		public final int[][] shape = new int[64][64], rotation = new int[64][64];
		/** the terrain height byte (1 = ground level 0; each step is 8 units higher) */
		public final int[][] height = new int[64][64];
		public final List<Loc> locs = new ArrayList<>();
		/** footprint of every solid loc, to catch overlaps */
		final boolean[][] taken = new boolean[64][64];
		/** tiles a station or the arrival spot needs left walkable (players stand there) */
		final boolean[][] keepClear = new boolean[64][64];

		/** levels a rectangle to its average height (plazas and courts sit flat) */
		void level(int x0, int y0, int x1, int y1) {
			int sum = 0, n = 0;
			for (int x = x0; x <= x1; x++)
				for (int y = y0; y <= y1; y++) {
					sum += height[x][y];
					n++;
				}
			int h = Math.round((float) sum / n);
			for (int x = x0; x <= x1; x++)
				for (int y = y0; y <= y1; y++)
					height[x][y] = h;
		}

		static boolean paved(int ov) {
			return ov > 0 && ov != WATER;
		}

		/**
		 * Rounds every paved edge with diagonal half tiles (overlay shape 1): a paved tile that sticks out with exactly two
		 * paved neighbours on adjacent sides is cut to the half facing them, and a grass tile in a notch (two adjacent paved
		 * neighbours) gets the half facing them. Shape 1 rotation = the paved half: 0 SW, 1 NW, 2 NE, 3 SE (read off the OSRS
		 * maps' own diagonals, ShapeStats). Edges between two pavings stay square (the other half would show grass).
		 */
		void smoothEdges() {
			int[][] ov = new int[64][64];
			for (int x = 0; x < 64; x++)
				ov[x] = overlay[x].clone();
			for (int x = 1; x < 63; x++)
				for (int y = 1; y < 63; y++) {
					boolean n = paved(ov[x][y + 1]), e = paved(ov[x + 1][y]), s = paved(ov[x][y - 1]), w = paved(ov[x - 1][y]);
					int rot = s && w && !n && !e ? 0 : n && w && !s && !e ? 1 : n && e && !s && !w ? 2 : s && e && !n && !w ? 3 : -1;
					if (rot < 0 || taken[x][y] || keepClear[x][y])
						continue;
					int from = rot == 0 || rot == 1 ? ov[x - 1][y] : ov[x + 1][y];
					int other = rot == 0 || rot == 3 ? ov[x][y - 1] : ov[x][y + 1];
					if (from != other)
						continue; // two different pavings meet here: keep it square
					if (paved(ov[x][y]) && ov[x][y] != from)
						continue;
					overlay[x][y] = from;
					shape[x][y] = 1;
					rotation[x][y] = rot;
				}
		}

		void floor(int x0, int y0, int x1, int y1, int ov) {
			for (int x = x0; x <= x1; x++)
				for (int y = y0; y <= y1; y++)
					overlay[x][y] = ov;
		}

		void put(int id, int x, int y, int type, int rot, int sx, int sy, boolean solid) {
			if ((rot & 1) == 1) {
				int t = sx;
				sx = sy;
				sy = t;
			}
			for (int i = x; i < x + sx; i++)
				for (int j = y; j < y + sy; j++) {
					if (i < 0 || j < 0 || i > 63 || j > 63)
						throw new IllegalStateException("loc " + id + " off the square at " + x + "," + y);
					if (solid && taken[i][j])
						throw new IllegalStateException("loc " + id + " at " + x + "," + y + " overlaps another at " + i + "," + j);
					if (solid && keepClear[i][j])
						throw new IllegalStateException("loc " + id + " at " + x + "," + y + " blocks a kept-clear tile " + i + "," + j);
					if (solid)
						taken[i][j] = true;
				}
			locs.add(new Loc(id, x, y, type, rot));
		}

		void solid(int id, int x, int y, int sx, int sy) {
			put(id, x, y, 10, 0, sx, sy, true);
		}

		void deco(int id, int x, int y) { // walkable ground decoration (flowerbeds, markers)
			put(id, x, y, id >= MARKER0 && id < MARKER0 + 32 ? 22 : 10, 0, 1, 1, false);
		}
	}

	static final int[][] SIZES = { // object -> size x, y
		{ WC, 2, 2 }, { MINE, 1, 1 }, { FISH, 3, 3 }, { THIEF, 2, 2 }, { RC, 4, 4 }, { AGIL, 1, 1 }, { COOK, 1, 2 }, { CRAFT, 1, 1 },
		{ FARM, 2, 2 }, { FM, 1, 3 }, { FLETCH, 2, 1 }, { HERB, 1, 1 }, { HUNT, 1, 1 }, { SMITH, 1, 1 }, { CORE, 4, 4 },
		{ PORTAL_OUT, 2, 2 }, { BOARD, 2, 3 }, { FOUNTAIN, 3, 3 }, { BENCH, 2, 1 }, { PALM_A, 1, 1 }, { PALM_B, 1, 1 }, { PALM_C, 1, 1 },
	};

	static int[] size(int id) {
		for (int[] s : SIZES)
			if (s[0] == id)
				return new int[] { s[1], s[2] };
		return new int[] { 1, 1 };
	}

	static int marker(int station) {
		int i = switch (station) {
			case WC -> 0; case MINE -> 1; case FISH -> 2; case THIEF -> 3; case RC -> 4; case AGIL -> 5; case COOK -> 6; case CRAFT -> 7;
			case FARM -> 8; case FM -> 9; case FLETCH -> 10; case HERB -> 11; case HUNT -> 12; case SMITH -> 13; case CORE -> 14;
			default -> throw new IllegalArgumentException("no marker for " + station);
		};
		return MARKER_AREAS[i][0];
	}

	/* the grid */
	static final int AV_X0 = 30, AV_X1 = 33;            // main avenue
	static final int[] ROWS = { 22, 32, 42 };          // garden row paths (y, y + 1)
	static final int NORTH_ROW = 51;
	static final int ROW_X0 = 9, ROW_X1 = 54;
	static final int[] WEST = { 13, 22 }, EAST = { 41, 50 }; // pad centre columns (the pad spans c - 3 .. c + 2 for a 2x2)

	/**
	 * A station in the middle of a stone pad centred on (cx, cy) (half-tile centre = cx - 0.5): the pad is station size + 4
	 * each way, the station sits 2 in from the pad's south-west corner, its marker on the station's own south-west tile.
	 */
	static void station(Design d, int id, int cx, int cy) {
		int[] s = size(id);
		int px0 = cx - (s[0] + 4) / 2, py0 = cy - (s[1] + 4) / 2;
		d.floor(px0, py0, px0 + s[0] + 3, py0 + s[1] + 3, PAD);
		int sx = px0 + 2, sy = py0 + 2;
		if (id == AGIL) // the balance beam is a ground decoration (its only model is type 22)
			d.put(id, sx, sy, 22, 0, 1, 1, false);
		else if (id == HUNT) // the bird snare is walkable
			d.put(id, sx, sy, 10, 0, 1, 1, false);
		else
			d.solid(id, sx, sy, s[0], s[1]);
		// a tile holds one ground decoration: the beam is one, so its marker goes on the next tile
		d.deco(marker(id), id == AGIL ? sx + 1 : sx, sy);
	}

	public static Design design() {
		Design d = new Design();
		/* sea, a sand shore that blends into the grass, grass in three shades (large soft patches) */
		for (int x = 0; x < 64; x++)
			for (int y = 0; y < 64; y++) {
				boolean land = x >= 3 && x <= 60 && y >= 3 && y <= 60;
				double cdx = Math.max(0, Math.max(5.5 - x, x - 57.5)), cdy = Math.max(0, Math.max(5.5 - y, y - 57.5));
				if (cdx > 0 && cdy > 0 && Math.hypot(cdx, cdy) > 3.0)
					land = false; // rounded island corners
				double edge = Math.min(Math.min(x - 3, 60 - x), Math.min(y - 3, 60 - y)) - (cdx > 0 && cdy > 0 ? Math.hypot(cdx, cdy) : 0);
				if (!land) {
					d.underlay[x][y] = SAND_U;
					d.overlay[x][y] = WATER;
					d.settings[x][y] = BLOCKED;
					d.height[x][y] = 1;
					continue;
				}
				double n = Math.sin(x * 0.23 + 1.3) * Math.cos(y * 0.19 - 0.4) + 0.6 * Math.sin((x + y) * 0.11 + 2.1);
				d.underlay[x][y] = edge < 1.5 ? SAND_U : n > 1.05 ? GRASS_LIGHT : n < -0.65 ? GRASS_DARK : GRASS;
				// gentle ground: a beach slope up from the water, soft rolls inland (heights 1-7)
				double rise = Math.min(1, (edge + 0.5) / 4.0);
				d.height[x][y] = 1 + (int) Math.round(rise * (3 + 1.6 * (1 + Math.sin(x * 0.17) * Math.cos(y * 0.21 + 0.7))));
			}

		/* the arrival plaza (Karn stone): crimson-mortar crazy paving border, marble field; level ground */
		d.floor(24, 7, 39, 17, CRIMSON);
		d.floor(25, 8, 38, 16, PLAZA);
		d.level(23, 6, 40, 18);
		/* the avenue and the garden rows */
		d.floor(AV_X0, 18, AV_X1, 53, PATH);
		for (int r : ROWS)
			d.floor(ROW_X0, r, ROW_X1, r + 1, PATH);
		d.floor(17, NORTH_ROW, 46, NORTH_ROW + 1, PATH);
		/* the Core's round court */
		for (int x = 24; x <= 39; x++)
			for (int y = 25; y <= 40; y++) {
				double r = Math.hypot(x - 31.5, y - 32.5);
				if (r <= 6.6)
					d.overlay[x][y] = r > 5.6 ? CRIMSON : COURT;
			}
		d.level(24, 25, 39, 40);
		/* the fountain court at the avenue's north end (marble) */
		for (int x = 26; x <= 37; x++)
			for (int y = 48; y <= 57; y++)
				if (Math.hypot(x - 31.5, y - 52.5) <= 4.6)
					d.overlay[x][y] = PLAZA;

		/* players stand here: the arrival tile and a ring round it, the avenue's middle lane */
		for (int x = 29; x <= 34; x++)
			for (int y = 10; y <= 14; y++)
				d.keepClear[x][y] = true;

		/* stations */
		int a = ROWS[0] + 1, b = ROWS[1] + 1, c = ROWS[2] + 1, n = NORTH_ROW + 1;
		station(d, MINE, WEST[0], a);
		station(d, THIEF, WEST[1], a);
		station(d, HUNT, WEST[0], b);
		station(d, FISH, WEST[1], b);
		station(d, WC, WEST[0], c);
		station(d, FARM, WEST[1], c);
		station(d, COOK, EAST[0], a);
		station(d, SMITH, EAST[1], a);
		station(d, HERB, EAST[0], b);
		station(d, FM, EAST[1], b);
		station(d, FLETCH, EAST[0], c);
		station(d, CRAFT, EAST[1], c);
		station(d, AGIL, WEST[1], n);
		station(d, RC, EAST[0], n);
		/* the Core lands in the middle of the round court during a surge (AfkSurge spawns it at CORE_X / CORE_Y = local 30, 31
		 * = 1246,4703; user 2026-11-28: no fountain there, keep it clean for the Core): keep its 4 x 4 clear, mark the spot */
		for (int x = 30; x <= 33; x++)
			for (int y = 31; y <= 34; y++)
				d.keepClear[x][y] = true;
		d.deco(marker(CORE), 31, 32);

		/* the plaza: the Edgeville portal at the south edge, banks either side, the leaderboard, braziers on the corners */
		d.solid(PORTAL_OUT, 31, 8, 2, 2);
		d.deco(MARKER_AREAS[16][0], 31, 8);
		d.put(BANK_CHEST, 26, 12, 10, 1, 1, 1, true);
		d.deco(MARKER_AREAS[15][0], 26, 12);
		d.put(BANK_CHEST, 37, 12, 10, 3, 1, 1, true);
		d.deco(MARKER_AREAS[15][0], 37, 12);
		// the AFK Leaderboard: in the north court, south-west tile 1248,4724, facing south down the avenue (user 2026-11-28;
		// this board's rotation 0 faces east, so 1 = south; 2 x 3 turned = 3 x 2)
		d.put(BOARD, 32, 52, 10, 1, 2, 3, true);
		for (int[] br : new int[][] { { 25, 8 }, { 38, 8 }, { 25, 16 }, { 38, 16 } })
			d.solid(BRAZIER, br[0], br[1], 1, 1);
		/* braziers round the Core's court */
		for (int[] br : new int[][] { { 26, 27 }, { 37, 27 }, { 26, 38 }, { 37, 38 } })
			d.solid(BRAZIER, br[0], br[1], 1, 1);



		/* lampposts where the rows meet the avenue (on the grass corners) and at the row ends */
		for (int r : ROWS) {
			if (r == ROWS[1])
				continue; // the Core's court has its braziers
			for (int[] l : new int[][] { { AV_X0 - 1, r - 1 }, { AV_X1 + 1, r - 1 }, { AV_X0 - 1, r + 2 }, { AV_X1 + 1, r + 2 } })
				d.solid(LAMP, l[0], l[1], 1, 1);
		}
		for (int r : ROWS)
			for (int[] l : new int[][] { { ROW_X0 - 1, r }, { ROW_X1 + 1, r + 1 } })
				d.solid(LAMP, l[0], l[1], 1, 1);
		d.solid(LAMP, AV_X0 - 1, 17, 1, 1);
		d.solid(LAMP, AV_X1 + 1, 17, 1, 1);

		/* flowerbeds lining the avenue between the rows, alternating colours */
		int fb = 0;
		for (int y = 18; y <= 47; y++) {
			boolean row = false;
			for (int r : ROWS)
				if (y >= r - 1 && y <= r + 2)
					row = true;
			if (row || (y >= 25 && y <= 40))
				continue;
			int id = FLOWERBEDS[(fb++ / 2) % 3];
			if (d.taken[AV_X0 - 1][y] || d.taken[AV_X1 + 1][y])
				continue;
			d.deco(id, AV_X0 - 1, y);
			d.deco(id, AV_X1 + 1, y);
		}

		/* benches facing the avenue in the gaps between the rows */
		for (int y : new int[] { 28, 37 }) {
			d.put(BENCH, 24, y, 10, 1, 2, 1, true);
			d.put(BENCH, 39, y, 10, 3, 2, 1, true);
		}

		/* two flower gardens either side of the plaza: a bed border round a bench, bushes on the corners */
		garden(d, 11, 9);
		garden(d, 43, 9);

		/* the hedge ring, two in from the shore, open nowhere (the island is reached only by portal) */
		for (int x = 6; x <= 57; x++)
			for (int y = 6; y <= 57; y++) {
				boolean edge = x == 6 || x == 57 || y == 6 || y == 57;
				if (edge && !d.taken[x][y])
					d.solid(HEDGE, x, y, 1, 1);
			}

		/* palms along the shore, bushes in the garden corners */
		int[] palms = { PALM_A, PALM_B, PALM_C };
		int pi = 0;
		for (int t = 8; t <= 55; t += 6) {
			for (int[] p : new int[][] { { 5, t }, { 58, t + 3 }, { t + 3, 5 }, { t, 58 } })
				if (!d.taken[p[0]][p[1]])
					d.solid(palms[pi++ % 3], p[0], p[1], 1, 1);
		}
		for (int[] bsh : new int[][] { { 8, 8 }, { 55, 8 }, { 8, 55 }, { 55, 55 }, { 9, 8 }, { 54, 8 }, { 8, 54 }, { 55, 54 } })
			if (!d.taken[bsh[0]][bsh[1]])
				d.solid(bsh[0] % 2 == 0 ? BUSH : SHRUB, bsh[0], bsh[1], 1, 1);
		d.smoothEdges();
		return d;
	}

	/** a 10 x 7 garden from (x0, y0): a gravel square ringed with flowerbeds, a bench each side facing in, bushes on the corners */
	static void garden(Design d, int x0, int y0) {
		d.floor(x0 + 1, y0 + 1, x0 + 8, y0 + 5, GRAVEL);
		for (int x = x0; x <= x0 + 9; x++)
			for (int y = y0; y <= y0 + 6; y++) {
				boolean edge = x == x0 || x == x0 + 9 || y == y0 || y == y0 + 6;
				boolean corner = (x == x0 || x == x0 + 9) && (y == y0 || y == y0 + 6);
				if (corner)
					d.solid(BUSH, x, y, 1, 1);
				else if (edge && !(y == y0 + 6 && (x == x0 + 4 || x == x0 + 5))) // an opening on the north side
					d.deco(FLOWERBEDS[(x + y) % 3], x, y);
			}
		d.put(BENCH, x0 + 4, y0 + 1, 10, 0, 2, 1, true);
		d.solid(SHRUB, x0 + 2, y0 + 3, 1, 1);
		d.solid(SHRUB, x0 + 7, y0 + 3, 1, 1);
		d.solid(LAMP, x0 + 4, y0 + 7, 1, 1);
	}

	/* ------------------------------------------------------------------ cache */

	static MapCodec.Tile tile(int underlay, int overlay, int settings, int shape, int rotation, int height) {
		MapCodec.Tile t = new MapCodec.Tile();
		t.height = Math.max(1, height); // explicit height (1 reads as ground level 0)
		if (overlay > 0) {
			t.overlay = overlay;
			t.shape = shape;
			t.rotation = rotation;
			t.order.add((int) 'O');
		}
		if (settings > 0) {
			t.settings = settings;
			t.order.add((int) 'S');
		}
		if (underlay > 0) {
			t.underlay = underlay;
			t.order.add((int) 'U');
		}
		return t;
	}

	static MapCodec.Terrain terrain(Design d) {
		MapCodec.Terrain t = new MapCodec.Terrain();
		t.planes = new MapCodec.Tile[4][64][64];
		for (int z = 0; z < 4; z++)
			for (int x = 0; x < 64; x++)
				for (int y = 0; y < 64; y++)
					t.planes[z][x][y] = z == 0 && d != null
						? tile(d.underlay[x][y], d.overlay[x][y], d.settings[x][y], d.shape[x][y], d.rotation[x][y], d.height[x][y])
						: z == 0 ? tile(SAND_U, WATER, BLOCKED, 0, 0, 1) : new MapCodec.Tile();
		return t;
	}

	public static void main(String[] a) throws Exception {
		if (a.length != 2 || !a[0].equals("apply"))
			throw new IllegalArgumentException("apply <cache241>");
		Design d = design();
		Store store = new Store(new File(a[1]));
		store.load();
		int changed = 0;

		/* the marker defs: opcode 82 (map area), nothing else */
		Map<Integer, byte[]> locDefs = RoundTripDefs.files(store, PatchColosseum.LOC_GROUP);
		Map<Integer, byte[]> put = new TreeMap<>();
		for (int[] m : MARKER_AREAS) {
			// the exact shape of OSRS's own markers (2738 etc.): op 73, op 82 area, op 6 = invisible ground model 1105 as type 22.
			// The client only lists a map icon for a loc that is really in the scene, so a model-less marker showed nothing.
			byte[] def = { 73, 82, (byte) (m[1] >> 8), (byte) m[1], 6, 1, 0, 0, 4, 0x51, 22, 0 };
			byte[] have = locDefs.get(m[0]);
			if (have != null && !Arrays.equals(have, def) && !(have.length <= 12 && (have[0] == 82 || have[0] == 73)))
				throw new IllegalStateException("object " + m[0] + " is already something else");
			if (!Arrays.equals(have, def))
				put.put(m[0], def);
		}
		if (!put.isEmpty())
			changed += PatchCustoms27.putConfigs(store, PatchColosseum.LOC_GROUP, put);
		for (Loc l : d.locs)
			if (l.id < MARKER0 && locDefs.get(l.id) == null)
				throw new IllegalStateException("object " + l.id + " missing");

		/* the nine squares */
		Index maps = store.findIndex(5);
		Archive light = maps.getArchive(LIGHT_FROM);
		ArchiveFiles lf = light.getFiles(store.getStorage().loadArchive(light));
		for (int dx = -1; dx <= 1; dx++)
			for (int dy = -1; dy <= 1; dy++) {
				int region = (MX + dx) << 8 | (MY + dy);
				boolean island = dx == 0 && dy == 0;
				List<MapCodec.Loc> locs = new ArrayList<>();
				if (island)
					for (Loc l : d.locs)
						locs.add(new MapCodec.Loc(l.id, 0, l.x, l.y, l.type, l.rot));
				locs.sort(Comparator.<MapCodec.Loc>comparingInt(l -> l.id).thenComparingInt(l -> l.plane << 12 | l.x << 6 | l.y));
				byte[][] files = new byte[5][];
				files[0] = MapCodec.encodeTerrain(terrain(island ? d : null), true);
				files[1] = MapCodec.encodeLocs(locs);
				MapCodec.decodeTerrain(files[0], false);
				MapCodec.decodeLocs(files[1]);
				for (int f = 2; f < 5; f++)
					files[f] = lf.findFile(f).getContents();
				changed += write(store, maps, region, files);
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
		System.out.println("RESULT afk park: " + changed + " change(s); region " + REGION + " (+8 sea squares), " + d.locs.size()
			+ " locs, markers " + MARKER_AREAS[0][0] + "-" + MARKER_AREAS[MARKER_AREAS.length - 1][0]);
	}

	/** stores one map square group (5 files), adding the archive if it's new; 1 if anything changed */
	static int write(Store store, Index maps, int region, byte[][] files) throws Exception {
		Archive ar = maps.getArchive(region);
		if (ar != null) {
			ArchiveFiles have = ar.getFiles(store.getStorage().loadArchive(ar));
			boolean same = have.getFiles().size() == files.length;
			for (int i = 0; same && i < files.length; i++)
				same = Arrays.equals(have.findFile(i).getContents(), files[i]);
			if (same)
				return 0;
		} else {
			ar = maps.addArchive(region);
			// addArchive appends, and the reference table delta-encodes ids in list order: keep the list sorted
			java.lang.reflect.Field f = Index.class.getDeclaredField("archives");
			f.setAccessible(true);
			@SuppressWarnings("unchecked")
			List<Archive> list = (List<Archive>) f.get(maps);
			list.sort(Comparator.comparingInt(Archive::getArchiveId));
		}
		Container c = new Container(0, -1);
		byte[] raw = SpliceItemOption.joinChunks(Arrays.asList(files));
		c.compress(raw, null);
		store.getStorage().store(5, region, c.data);
		FileData[] fd = new FileData[files.length];
		for (int i = 0; i < fd.length; i++) {
			fd[i] = new FileData();
			fd[i].setId(i);
		}
		ar.setFileData(fd);
		ar.setCompression(0);
		ar.setCrc(c.crc);
		ar.setRevision(ar.getRevision() + 1);
		ar.setCompressedSize(c.data.length);
		ar.setDecompressedSize(raw.length);
		return 1;
	}
}
