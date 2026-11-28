import net.runelite.cache.fs.*;
import net.runelite.cache.index.FileData;
import net.runelite.cache.index.IndexData;

import java.io.File;
import java.util.*;

/**
 * Stage 65 (user 2026-11-21: "utilize the ENTIRE Grand Exchange region ... strip all vanilla GE structures ... seal the
 * outer region perimeter ... single gated entrance facing Edgeville (west)"). Rewrites region 12598 (x 3136-3199,
 * y 3456-3519):
 * <ul>
 * <li><b>Interior</b> = the tiles reachable from the plaza (3164,3480) without crossing the outer wall (its blocked core,
 * terrain flag 1, or a tile holding its pieces 23795 / 23777; the GE's centre platform 3162-3167 / 3487-3492 doesn't count as wall), the south and east openings
 * counted as sealed. Every loc on an interior tile is removed (all four planes: the plaza is a bridge, its booths,
 * pillar and arches live on planes 1-3), except the floor on planes 0-1 (type 22 decoration and the GE's paving slabs:
 * non-solid, unnamed type 10 / 11 locs, round 2 2026-11-21 "the map look broken") and the outer wall's own pieces
 * (walls / pillars touching its blocked core). Every minimap icon marker in the region (type 22 with a map area,
 * op 82) goes as well (round 4: the Sanctuary gets its own icons). Round 6: the clan hall entrance's arched wall (20980,
 * x 3186, y 3471-3473) becomes plain wall faces, so the south-east wall is closed where the clan hall portal stood.</li>
 * <li><b>Seals</b> (round 2: the openings are 4 tiles wide; their end tiles only had edge caps, so a 2-tile seal left
 * a way through on each side): the south opening (x 3163-3166, y 3466-3468) and the east opening (x 3189-3191,
 * y 3488-3491) lose their caps / corners and get the GE wall (23795 plane 0 + 23777 plane 1) along both faces and a
 * blocked core; both Underwall tunnel ends (16529 / 16530) go.</li>
 * <li><b>West gate</b> (round 5: where the Edgeville path meets the wall, the straight bulge x 3140-3142 between its
 * pillars): the wall at y 3488-3489 is opened on the ground (plane 0 pieces removed, core 3141 unblocked; the upper
 * course on plane 1 stays as the lintel), the pillars move to frame it symmetrically (3486 / 3485 -> 3487, with the
 * existing ones at 3490) and the Sanctuary gate (63338 / 63339, stage 64) hangs on the outer face (x 3140,
 * rotation 2).</li>
 * <li>The centre platform's blocked terrain is cleared so the plaza is open around the Fallen Astral Core.</li>
 * </ul>
 * The stations, props, banks and board are server spawns (io.ruin.model.activities.afk.AfkZone). Idempotent.
 * Usage: PatchAfkRegion apply &lt;cache241&gt;
 */
public final class PatchAfkRegion {

	private PatchAfkRegion() {
	}

	static final int REGION = 12598, BX = 3136, BY = 3456;
	static final int WALL0 = 23795, WALL1 = 23777, GATE_A = 63338, GATE_B = 63339;
	/** the openings' tiles: their wall pieces (caps, corners) are replaced by straight faces */
	static boolean sealTile(int x, int y) {
		return x >= 3163 && x <= 3166 && y >= 3466 && y <= 3468 || x >= 3189 && x <= 3191 && y >= 3488 && y <= 3491;
	}

	static final int[][] SEAL_CORE = { { 3163, 3467 }, { 3164, 3467 }, { 3165, 3467 }, { 3166, 3467 },
		{ 3190, 3488 }, { 3190, 3489 }, { 3190, 3490 }, { 3190, 3491 } };
	/** {x, y, rotation} wall faces added on planes 0 (23795) and 1 (23777) */
	static final int[][] SEAL_FACES = {
		{ 3163, 3466, 1 }, { 3164, 3466, 1 }, { 3165, 3466, 1 }, { 3166, 3466, 1 },
		{ 3163, 3468, 3 }, { 3164, 3468, 3 }, { 3165, 3468, 3 }, { 3166, 3468, 3 },
		{ 3189, 3488, 2 }, { 3189, 3489, 2 }, { 3189, 3490, 2 }, { 3189, 3491, 2 },
		{ 3191, 3488, 0 }, { 3191, 3489, 0 }, { 3191, 3490, 0 }, { 3191, 3491, 0 } };
	static final int GATE_Y0 = 3488, GATE_Y1 = 3489, GATE_FACE_X = 3140;
	static final int[][] GATE_TILES = { { 3140, 3488 }, { 3141, 3488 }, { 3142, 3488 }, { 3140, 3489 }, { 3141, 3489 }, { 3142, 3489 } };
	static final int PILLAR_OUT = 23810, PILLAR_IN = 23811, CLAN_ARCH = 20980;
	static final int[][] STRAY_BLOCKS = { { 3182, 3474 }, { 3180, 3472 } };
	static final int CX0 = 3162, CY0 = 3487, CX1 = 3167, CY1 = 3492;

	static boolean centre(int x, int y) {
		return x >= CX0 && x <= CX1 && y >= CY0 && y <= CY1;
	}

	static boolean gate(int x, int y) {
		return x >= 3140 && x <= 3142 && y >= GATE_Y0 && y <= GATE_Y1;
	}

	public static void main(String[] a) throws Exception {
		if (a.length != 2 || !a[0].equals("apply"))
			throw new IllegalArgumentException("apply <cache241>");
		Store store = new Store(new File(a[1]));
		store.load();
		Index maps = store.findIndex(5);
		Archive ar = maps.getArchive(REGION);
		ArchiveFiles f = ar.getFiles(store.getStorage().loadArchive(ar));
		byte[][] files = new byte[ar.getFileData().length][];
		for (int i = 0; i < files.length; i++)
			files[i] = f.findFile(i).getContents();
		MapCodec.Terrain terrain = MapCodec.decodeTerrain(files[0], false);
		MapCodec.Tile[][][] t = terrain.planes;
		List<MapCodec.Loc> locs = MapCodec.decodeLocs(files[1]);
		int before = locs.size();
		Map<Integer, byte[]> defs = RoundTripDefs.files(store, PatchColosseum.LOC_GROUP);
		DefRewriter.ParamKinds pk = DefRewriter.paramKinds(RoundTripDefs.files(store, 11));
		Map<Integer, Boolean> slabs = new HashMap<>(), icons = new HashMap<>(), named = new HashMap<>();

		/* terrain: seal cores blocked, gate core + centre platform open */
		for (int[] c : SEAL_CORE)
			for (int z = 0; z <= 1; z++)
				setBlocked(t[z][c[0] - BX][c[1] - BY], true);
		for (int x = CX0; x <= CX1; x++)
			for (int y = CY0; y <= CY1; y++)
				for (int z = 0; z <= 1; z++)
					setBlocked(t[z][x - BX][y - BY], false);
		for (int[] c : STRAY_BLOCKS) // blocked terrain left under removed GE furniture
			for (int z = 0; z <= 1; z++)
				setBlocked(t[z][c[0] - BX][c[1] - BY], false);
		for (int[] g : GATE_TILES)
			for (int z = 0; z <= 1; z++)
				setBlocked(t[z][g[0] - BX][g[1] - BY], false);

		/* the outer wall's core: blocked tiles that aren't the centre platform or the gate */
		boolean[][] core = new boolean[64][64];
		for (int x = 0; x < 64; x++)
			for (int y = 0; y < 64; y++) {
				int wx = BX + x, wy = BY + y;
				if (centre(wx, wy) || gate(wx, wy))
					continue;
				core[x][y] = blocked(t[0][x][y]) || blocked(t[1][x][y]);
			}
		// the gate tiles are a passage, but the flood must not leave through it
		boolean[][] barrier = new boolean[64][64];
		for (int x = 0; x < 64; x++)
			for (int y = 0; y < 64; y++)
				barrier[x][y] = core[x][y] || gate(BX + x, BY + y);
		// the wall's caps and diagonal joints have no blocked core under them: their pieces block the edges
		for (MapCodec.Loc l : locs)
			if ((l.id == WALL0 && l.plane == 0 || l.id == WALL1 && l.plane == 1) && !gate(BX + l.x, BY + l.y))
				barrier[l.x][l.y] = true;
		for (int[] s : SEAL_FACES)
			barrier[s[0] - BX][s[1] - BY] = true;

		/* flood the interior from the plaza */
		boolean[][] inside = new boolean[64][64];
		ArrayDeque<int[]> q = new ArrayDeque<>();
		q.add(new int[] { 3164 - BX, 3480 - BY });
		inside[3164 - BX][3480 - BY] = true;
		while (!q.isEmpty()) {
			int[] p = q.poll();
			for (int[] d : new int[][] { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 } }) {
				int nx = p[0] + d[0], ny = p[1] + d[1];
				if (nx < 0 || ny < 0 || nx > 63 || ny > 63 || inside[nx][ny] || barrier[nx][ny])
					continue;
				inside[nx][ny] = true;
				q.add(new int[] { nx, ny });
			}
		}
		int count = 0, edge = 0;
		for (int x = 0; x < 64; x++)
			for (int y = 0; y < 64; y++)
				if (inside[x][y]) {
					count++;
					if (x == 0 || y == 0 || x == 63 || y == 63)
						edge++;
				}
		if (System.getenv("AFK_DEBUG") != null)
			for (int y = 63; y >= 0; y--) {
				StringBuilder sb = new StringBuilder((BY + y) + " ");
				for (int x = 0; x < 64; x++)
					sb.append(inside[x][y] ? '.' : core[x][y] ? 'X' : barrier[x][y] ? 'G' : ' ');
				System.out.println(sb);
			}
		System.out.println("interior tiles: " + count + " (touching the region edge: " + edge + ")");
		if (edge > 0 || count < 1500 || count > 2800)
			throw new IllegalStateException("the interior leaked or shrank: " + count + " tiles, " + edge + " on the region edge");

		/* wipe */
		int removed = 0;
		for (Iterator<MapCodec.Loc> it = locs.iterator(); it.hasNext(); ) {
			MapCodec.Loc l = it.next();
			int wx = BX + l.x, wy = BY + l.y;
			boolean tunnel = l.id == 16529 || l.id == 16530;
			boolean gateWall = gate(wx, wy) && l.plane == 0 && l.id != GATE_A && l.id != GATE_B;
			boolean sealPiece = sealTile(wx, wy) && (l.id == WALL0 || l.id == WALL1) && l.plane <= 1;
			// the bulge's pillars that stood off-centre of the gate (re-added framing it below)
			boolean oldPillar = l.plane == 0 && (l.id == PILLAR_OUT && wx == 3140 && wy == 3486 || l.id == PILLAR_IN && wx == 3142 && wy == 3485);
			// every minimap icon marker in the region goes (inside the walls, on them, and the two just outside)
			boolean icon = l.type == 22 && icons.computeIfAbsent(l.id, id -> mapIcon(defs.get(id), pk));
			// named decorations hung on the wall's faces (the clan banners along the south / east wall, round 5)
			boolean wallDecor = l.type >= 4 && l.type <= 8 && l.plane <= 1 && touchesCore(core, l.x, l.y)
				&& named.computeIfAbsent(l.id, id -> named(defs.get(id), pk));
			// the clan hall entrance's arched wall (20980) on the south-east wall's inner face: with the portal gone it showed
			// straight through to the courtyard outside; plain wall faces replace it below (round 6)
			boolean clanArch = l.id == CLAN_ARCH && l.plane <= 1 && wx == 3186 && wy >= 3471 && wy <= 3473;
			boolean remove = tunnel || gateWall || sealPiece || icon || oldPillar || wallDecor || clanArch;
			if (!remove && inside[l.x][l.y]) {
				boolean floor = l.plane <= 1 && (l.type == 22
					|| (l.type == 10 || l.type == 11) && slabs.computeIfAbsent(l.id, id -> slab(defs.get(id), pk)));
				// the GE's minimap icons are invisible type-22 markers with a map area (op 82): they go too, the
				// Sanctuary gets its own icons (user 2026-11-21: "remove the minimap icons of this region")
				if (floor && icons.computeIfAbsent(l.id, id -> mapIcon(defs.get(id), pk)))
					floor = false;
				boolean ours = l.id == GATE_A || l.id == GATE_B || l.id == WALL0 || l.id == WALL1;
				// the wall's own pieces stay; anything NAMED against it (the clan hall portal, clan banners and recruitment
				// boards in the south-east corner, round 5) is GE furniture and goes
				boolean wallPiece = (l.type <= 3 || l.type == 9 || l.type == 10 || l.type == 11) && touchesCore(core, l.x, l.y)
					&& !named.computeIfAbsent(l.id, id -> named(defs.get(id), pk));
				remove = !floor && !(ours && touchesCore(core, l.x, l.y)) && !wallPiece;
			}
			if (remove) {
				it.remove();
				removed++;
			}
		}

		/* seals + gate */
		int added = 0;
		for (int[] s : SEAL_FACES) {
			added += add(locs, WALL0, 0, s[0], s[1], 0, s[2]);
			added += add(locs, WALL1, 1, s[0], s[1], 0, s[2]);
		}
		added += add(locs, GATE_A, 0, GATE_FACE_X, GATE_Y0, 0, 2);
		added += add(locs, GATE_B, 0, GATE_FACE_X, GATE_Y1, 0, 2);
		for (int y = 3471; y <= 3473; y++) {
			added += add(locs, WALL0, 0, 3186, y, 0, 2);
			added += add(locs, WALL1, 1, 3186, y, 0, 2);
		}
		added += add(locs, PILLAR_OUT, 0, 3140, 3487, 10, 2);
		added += add(locs, PILLAR_IN, 0, 3142, 3487, 10, 0);

		locs.sort(Comparator.<MapCodec.Loc>comparingInt(l -> l.id).thenComparingInt(l -> l.plane << 12 | l.x << 6 | l.y));
		byte[] newTerrain = MapCodec.encodeTerrain(terrain, true);
		byte[] newLocs = MapCodec.encodeLocs(locs);
		MapCodec.decodeTerrain(newTerrain, false); // must read back before anything is stored
		MapCodec.decodeLocs(newLocs);
		System.out.println("locs " + before + " -> " + locs.size() + " (removed " + removed + ", added " + added + ")");
		if (Arrays.equals(newTerrain, files[0]) && Arrays.equals(newLocs, files[1])) {
			store.close();
			System.out.println("RESULT afk region: 0 change(s)");
			return;
		}
		files[0] = newTerrain;
		files[1] = newLocs;
		Container c = new Container(ar.getCompression(), -1);
		byte[] raw = SpliceItemOption.joinChunks(Arrays.asList(files));
		c.compress(raw, null);
		store.getStorage().store(5, REGION, c.data);
		FileData[] fd = new FileData[files.length];
		for (int i = 0; i < fd.length; i++) {
			fd[i] = new FileData();
			fd[i].setId(i);
		}
		ar.setFileData(fd);
		ar.setCrc(c.crc);
		ar.setRevision(ar.getRevision() + 1);
		ar.setCompressedSize(c.data.length);
		ar.setDecompressedSize(raw.length);
		IndexData id = maps.toIndexData();
		Container ic = new Container(maps.getCompression(), -1);
		ic.compress(id.writeIndexData(), null);
		store.getStorage().store(255, 5, ic.data);
		maps.setCrc(ic.crc);
		store.close();

		Store check = new Store(new File(a[1]));
		check.load();
		Archive ca = check.findIndex(5).getArchive(REGION);
		ArchiveFiles cf = ca.getFiles(check.getStorage().loadArchive(ca));
		if (!Arrays.equals(cf.findFile(0).getContents(), files[0]) || !Arrays.equals(cf.findFile(1).getContents(), files[1]))
			throw new IllegalStateException("region " + REGION + " differs after write");
		MapCodec.decodeTerrain(cf.findFile(0).getContents(), false);
		System.out.println("RESULT afk region: 1 change(s); region " + REGION + " verified, " + MapCodec.decodeLocs(cf.findFile(1).getContents()).size() + " locs");
	}

	/** a loc with a real name (op 2 other than "null") */
	static boolean named(byte[] def, DefRewriter.ParamKinds pk) {
		if (def == null)
			return false;
		for (byte[] seg : DefRewriter.segments("obj", def, DefRewriter.IDENTITY, pk))
			if ((seg[0] & 0xff) == 2)
				return !new String(seg, 1, seg.length - 2, java.nio.charset.StandardCharsets.ISO_8859_1).equals("null");
		return false;
	}

	/** a loc that draws a minimap icon (op 82 map area, or the old op 60 map function) */
	static boolean mapIcon(byte[] def, DefRewriter.ParamKinds pk) {
		if (def == null)
			return false;
		for (byte[] seg : DefRewriter.segments("obj", def, DefRewriter.IDENTITY, pk)) {
			int op = seg[0] & 0xff;
			if (op == 82 || op == 60)
				return true;
		}
		return false;
	}

	/** the GE's paving: a non-solid loc with no name (op 17, no op 2) */
	static boolean slab(byte[] def, DefRewriter.ParamKinds pk) {
		if (def == null)
			return false;
		boolean named = false, nonSolid = false;
		for (byte[] seg : DefRewriter.segments("obj", def, DefRewriter.IDENTITY, pk)) {
			int op = seg[0] & 0xff;
			if (op == 2)
				named = !new String(seg, 1, seg.length - 2, java.nio.charset.StandardCharsets.ISO_8859_1).equals("null");
			if (op == 17)
				nonSolid = true;
		}
		return nonSolid && !named;
	}

	static int add(List<MapCodec.Loc> locs, int id, int plane, int wx, int wy, int type, int rot) {
		int x = wx - BX, y = wy - BY;
		for (MapCodec.Loc l : locs)
			if (l.id == id && l.plane == plane && l.x == x && l.y == y && l.type == type && l.rotation == rot)
				return 0;
		locs.add(new MapCodec.Loc(id, plane, x, y, type, rot));
		return 1;
	}

	static boolean touchesCore(boolean[][] core, int x, int y) {
		for (int dx = -1; dx <= 1; dx++)
			for (int dy = -1; dy <= 1; dy++) {
				int nx = x + dx, ny = y + dy;
				if (nx >= 0 && ny >= 0 && nx < 64 && ny < 64 && core[nx][ny])
					return true;
			}
		return false;
	}

	static boolean blocked(MapCodec.Tile tile) {
		return tile.settings > 0 && (tile.settings & 1) != 0;
	}

	/**
	 * The tile's settings opcode is written only when 'S' is in its opcode order, and settings 0 can't be written (op 49
	 * is an overlay opcode): a tile left with no flags loses the opcode, a tile gaining one gets it.
	 */
	static void setBlocked(MapCodec.Tile tile, boolean on) {
		int s = Math.max(0, tile.settings);
		s = on ? s | 1 : s & ~1;
		boolean has = tile.order.contains((int) 'S');
		if (s == 0) {
			tile.settings = -1;
			if (has)
				tile.order.remove(Integer.valueOf('S'));
		} else {
			tile.settings = s;
			if (!has)
				tile.order.add((int) 'S');
		}
	}
}
