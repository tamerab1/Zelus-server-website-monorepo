import net.runelite.cache.fs.*;
import net.runelite.cache.index.IndexData;

import java.io.File;
import java.nio.file.Files;
import java.util.*;

/**
 * Stage 72 (user 2026-11-29: "saved 2 new files ... this is updated gambling map please add it to the server"): the
 * Karn Casino island (region 5706) as the user's own RSPSi edit of stage 71's build, assets/casino_island/land.dat
 * (terrain) + obj.dat (locs). Same RSPSi export quirks as stage 69 (PatchAfkIslandImport): 231 terrain grammar, a loc id
 * delta over 32767 as a 4-byte int. Only file 0 / 1 of the group change; lighting and the eight sea squares stay stage
 * 71's. After 71. Idempotent. Usage: PatchCasinoImport apply|diff &lt;cache241&gt; &lt;assets/casino_island&gt;
 */
public final class PatchCasinoImport {

	private PatchCasinoImport() {
	}

	static final int REGION = PatchCasinoIsland.REGION, BASE_X = PatchCasinoIsland.BASE_X, BASE_Y = PatchCasinoIsland.BASE_Y;

	/*
	 * Minimap icons (user 2026-11-29: "add mini icons to this map that match the areas"): invisible ground markers (op 82
	 * map area only, PatchHomeIcons.markerDef). {marker object, map area}: bank $ 5, transport 58, coins 84 (the stage-67
	 * ones) + our own for minigame flag 61, star 45, gem 24, beer 33, guide 56.
	 */
	static final int MK_BANK = 63357, MK_PORTAL = 63358, MK_COINS = 63345, MK_FLAG = 63403, MK_STAR = 63404, MK_GEM = 63405,
		MK_BEER = 63406, MK_GUIDE = 63407;
	static final int[][] NEW_MARKERS = { { MK_FLAG, 61 }, { MK_STAR, 45 }, { MK_GEM, 24 }, { MK_BEER, 33 }, { MK_GUIDE, 56 } };
	static final java.util.Set<Integer> ALL_MARKERS = java.util.Set.of(MK_BANK, MK_PORTAL, MK_COINS, MK_FLAG, MK_STAR, MK_GEM, MK_BEER, MK_GUIDE);
	static final int BANK_CHEST = 14886, INN_BAR = 6152, BAR_PUMPS = 4273;

	/** the icons: one per bank chest / bar / portal where they stand in the edit, fixed spots for the halls */
	static void markers(List<MapCodec.Loc> locs) {
		// the south-west room is the players' dice room now (user 2026-11-29): the Blue Moon Inn bar and pumps go
		locs.removeIf(l -> l.plane == 0 && (l.id == INN_BAR || l.id == BAR_PUMPS) && l.x <= 24 && l.y <= 19);
		locs.removeIf(l -> ALL_MARKERS.contains(l.id));
		List<MapCodec.Loc> mk = new ArrayList<>();
		boolean bar = false;
		for (MapCodec.Loc l : locs) {
			if (l.plane != 0)
				continue;
			if (l.id == BANK_CHEST || l.id == PatchAfkPark.BANK_CHEST)
				mk.add(new MapCodec.Loc(MK_BANK, 0, l.x, l.y, 22, 0));
			else if (l.id == PatchCasinoIsland.EXIT_PORTAL)
				mk.add(new MapCodec.Loc(MK_PORTAL, 0, l.x, l.y, 22, 0));
			else if (l.id == INN_BAR && !bar) {
				mk.add(new MapCodec.Loc(MK_BEER, 0, l.x, l.y, 22, 0));
				bar = true;
			}
		}
		mk.add(new MapCodec.Loc(MK_FLAG, 0, 16, 32, 22, 0));  // the flower poker hall's middle aisle
		mk.add(new MapCodec.Loc(MK_STAR, 0, 15, 12, 22, 0));  // the players' dice room (55x2 / Dice Duel stations)
		mk.add(new MapCodec.Loc(MK_STAR, 0, 42, 24, 22, 0));  // between the Dice machine rows
		mk.add(new MapCodec.Loc(MK_GEM, 0, 51, 24, 22, 0));   // between the Mines machine rows
		mk.add(new MapCodec.Loc(MK_COINS, 0, 46, 41, 22, 0)); // between the Blackjack tables
		mk.add(new MapCodec.Loc(MK_GUIDE, 0, 29, 17, 22, 0)); // the Casino Host
		// a tile holds one ground decoration: move a marker off a tile that already has one (rugs, floor pieces)
		Set<Integer> decor = new HashSet<>();
		for (MapCodec.Loc l : locs)
			if (l.type == 22 && l.plane == 0)
				decor.add(l.x << 6 | l.y);
		for (MapCodec.Loc m : mk) {
			MapCodec.Loc at = null;
			for (int r = 0; r <= 8 && at == null; r++)
				for (int dx = -r; dx <= r && at == null; dx++)
					for (int dy = -r; dy <= r && at == null; dy++) {
						int x = m.x + dx, y = m.y + dy;
						if (x >= 0 && y >= 0 && x < 64 && y < 64 && !decor.contains(x << 6 | y))
							at = new MapCodec.Loc(m.id, 0, x, y, 22, 0);
					}
			if (at == null)
				throw new IllegalStateException("no free tile for marker " + m.id + " near " + m.x + "," + m.y);
			decor.add(at.x << 6 | at.y);
			locs.add(at);
		}
	}

	public static void main(String[] a) throws Exception {
		if (a.length != 3 || !(a[0].equals("apply") || a[0].equals("diff")))
			throw new IllegalArgumentException("apply|diff <cache241> <assets/casino_island>");
		File dir = new File(a[2]);
		MapCodec.Terrain terrain = MapCodec.decodeTerrain(Files.readAllBytes(new File(dir, "land.dat").toPath()), true);
		List<MapCodec.Loc> locs = PatchAfkIslandImport.readRspsiLocs(Files.readAllBytes(new File(dir, "obj.dat").toPath()));
		markers(locs);
		locs.sort(Comparator.<MapCodec.Loc>comparingInt(l -> l.id).thenComparingInt(l -> l.plane << 12 | l.x << 6 | l.y));
		byte[] newTerrain = MapCodec.encodeTerrain(terrain, true), newLocs = MapCodec.encodeLocs(locs);
		MapCodec.decodeTerrain(newTerrain, false);
		if (MapCodec.decodeLocs(newLocs).size() != locs.size())
			throw new IllegalStateException("locs did not round-trip");

		Store store = new Store(new File(a[1]));
		store.load();
		int changed = 0;
		if (a[0].equals("apply")) { // the new marker defs
			Map<Integer, byte[]> locDefs = RoundTripDefs.files(store, PatchColosseum.LOC_GROUP);
			Map<Integer, byte[]> put = new TreeMap<>();
			for (int[] m : NEW_MARKERS) {
				byte[] def = PatchHomeIcons.markerDef(m[1]), have = locDefs.get(m[0]);
				if (have != null && !Arrays.equals(have, def) && !(have.length <= 12 && (have[0] == 82 || have[0] == 73)))
					throw new IllegalStateException("object " + m[0] + " is already something else");
				if (!Arrays.equals(have, def))
					put.put(m[0], def);
			}
			if (!put.isEmpty())
				changed += PatchCustoms27.putConfigs(store, PatchColosseum.LOC_GROUP, put);
		}
		Index maps = store.findIndex(5);
		Archive ar = maps.getArchive(REGION);
		if (ar == null)
			throw new IllegalStateException("region " + REGION + " missing: run stage 71 first");
		ArchiveFiles af = ar.getFiles(store.getStorage().loadArchive(ar));
		byte[][] files = new byte[af.getFiles().size()][];
		for (int i = 0; i < files.length; i++)
			files[i] = af.findFile(i).getContents();

		List<MapCodec.Loc> cur = MapCodec.decodeLocs(files[1]);
		Map<String, Integer> was = new TreeMap<>(), now = new TreeMap<>();
		for (MapCodec.Loc l : cur)
			was.merge(l.id + " t" + l.type, 1, Integer::sum);
		for (MapCodec.Loc l : locs)
			now.merge(l.id + " t" + l.type, 1, Integer::sum);
		MapCodec.Terrain old = MapCodec.decodeTerrain(files[0], false);
		int tiles = 0;
		for (int z = 0; z < 4; z++)
			for (int x = 0; x < 64; x++)
				for (int y = 0; y < 64; y++) {
					MapCodec.Tile p = old.planes[z][x][y], q = terrain.planes[z][x][y];
					if (p.overlay != q.overlay || p.underlay != q.underlay || p.height != q.height || p.settings != q.settings
						|| p.shape != q.shape || p.rotation != q.rotation)
						tiles++;
				}
		System.out.println("terrain tiles changed: " + tiles + "; locs " + cur.size() + " -> " + locs.size());
		Set<String> keys = new TreeSet<>(was.keySet());
		keys.addAll(now.keySet());
		for (String k : keys) {
			int w = was.getOrDefault(k, 0), n = now.getOrDefault(k, 0);
			if (w != n)
				System.out.println("  " + k + ": " + w + " -> " + n);
		}
		for (MapCodec.Loc l : locs) // where the game pieces stand now
			if (l.plane == 0 && (l.id == PatchCasinoIsland.TABLE || l.id == PatchCasinoIsland.DICE_MACHINE || l.id == PatchCasinoIsland.MINES_MACHINE
				|| l.id == PatchCasinoIsland.EXIT_PORTAL || l.id == PatchAfkPark.BANK_CHEST || l.id == PatchCasinoIsland.LANE_RAIL))
				System.out.println("  @ " + l.id + " local " + l.x + "," + l.y + " world " + (BASE_X + l.x) + "," + (BASE_Y + l.y) + " t" + l.type + " r" + l.rotation);
		if (a[0].equals("diff")) {
			store.close();
			return;
		}
		if (Arrays.equals(files[0], newTerrain) && Arrays.equals(files[1], newLocs)) {
			store.close();
			System.out.println("RESULT casino import: " + changed + " change(s)");
			return;
		}
		files[0] = newTerrain;
		files[1] = newLocs;
		changed += PatchAfkPark.write(store, maps, REGION, files);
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
		if (!Arrays.equals(cf.findFile(0).getContents(), newTerrain) || !Arrays.equals(cf.findFile(1).getContents(), newLocs))
			throw new IllegalStateException("region " + REGION + " did not read back");
		check.close();
		System.out.println("RESULT casino import: " + changed + " change(s); region " + REGION + ", " + locs.size() + " locs");
	}
}
