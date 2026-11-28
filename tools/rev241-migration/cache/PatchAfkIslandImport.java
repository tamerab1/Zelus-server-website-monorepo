import net.runelite.cache.fs.*;
import net.runelite.cache.index.IndexData;

import java.io.File;
import java.nio.file.Files;
import java.util.*;

/**
 * Stage 69 (user 2026-11-28: "i just updated the map with rspsi, pack it to the server"): the AFK Sanctuary island
 * (region 4937) as the user's own RSPSi edit of stage 67's build, assets/afk_island/updatedafk.dat (terrain) +
 * updatedafkobj.dat (locs). RSPSi had the rev 241 cache open, so the ids are already rev 241 ids: no manifest. Its
 * export differs from the 241 group in two ways, both handled here:
 * <ul>
 * <li>terrain in the 231 grammar (no extra-layer trailer): written back with the 241 trailer (0 layers);</li>
 * <li>a loc id delta over 32767 is written as a 4-byte int (00 00 b9 13 = 47379), not the 241 chain of 32767s.</li>
 * </ul>
 * Only file 0 / 1 of the group change; lighting and the eight sea squares stay stage 67's. After 67 (which it
 * overrides for this one square). Idempotent. Usage: PatchAfkIslandImport apply|diff &lt;cache241&gt; &lt;assets/afk_island&gt;
 */
public final class PatchAfkIslandImport {

	private PatchAfkIslandImport() {
	}

	static final int REGION = PatchAfkPark.REGION;

	/** RSPSi's loc file: classic smarts, except an id delta over 32767 = 00 00 + u16 (a 4-byte int) */
	static List<MapCodec.Loc> readRspsiLocs(byte[] b) {
		List<MapCodec.Loc> locs = new ArrayList<>();
		int[] pos = { 0 };
		int id = -1;
		while (true) {
			int delta;
			if (pos[0] + 4 <= b.length && b[pos[0]] == 0 && b[pos[0] + 1] == 0 && pos[0] + 2 < b.length - 1) {
				delta = (b[pos[0]] & 0xff) << 24 | (b[pos[0] + 1] & 0xff) << 16 | (b[pos[0] + 2] & 0xff) << 8 | b[pos[0] + 3] & 0xff;
				pos[0] += 4;
			} else
				delta = smart(b, pos);
			if (delta == 0)
				break;
			id += delta;
			int p = 0, pd;
			while ((pd = smart(b, pos)) != 0) {
				p += pd - 1;
				int attr = b[pos[0]++] & 0xff;
				locs.add(new MapCodec.Loc(id, p >> 12 & 3, p >> 6 & 63, p & 63, attr >> 2, attr & 3));
			}
		}
		if (pos[0] != b.length)
			throw new IllegalStateException("rspsi locs: " + (b.length - pos[0]) + " bytes left over");
		return locs;
	}

	static int smart(byte[] b, int[] pos) {
		int p = b[pos[0]] & 0xff;
		if (p < 128)
			return b[pos[0]++] & 0xff;
		int v = ((b[pos[0]] & 0xff) << 8 | b[pos[0] + 1] & 0xff) - 0x8000;
		pos[0] += 2;
		return v;
	}

	public static void main(String[] a) throws Exception {
		if (a.length != 3 || !(a[0].equals("apply") || a[0].equals("diff")))
			throw new IllegalArgumentException("apply|diff <cache241> <assets/afk_island>");
		File dir = new File(a[2]);
		MapCodec.Terrain terrain = MapCodec.decodeTerrain(Files.readAllBytes(new File(dir, "updatedafk.dat").toPath()), true);
		List<MapCodec.Loc> locs = readRspsiLocs(Files.readAllBytes(new File(dir, "updatedafkobj.dat").toPath()));
		// the minimap markers follow the edit: drop them all, then one on every station / bank chest / portal where it now
		// stands (its south-west tile), and the Core's star on its landing spot (AfkSurge 1246,4703 -> marker at local 31,32)
		Set<Integer> markerIds = new HashSet<>();
		for (int[] m : PatchAfkPark.MARKER_AREAS)
			markerIds.add(m[0]);
		locs.removeIf(l -> markerIds.contains(l.id));
		// the round court stays clear for the Fallen Astral Core (user 2026-11-28: "remove the fountain from there keep this
		// clean for the astral core"): no fountain, and nothing solid on the Core's 4 x 4 (local 30-33 x 31-34)
		locs.removeIf(l -> l.id == PatchAfkPark.FOUNTAIN && l.plane == 0);
		// Agility back where stage 67 had it (user 2026-11-28: "locate it where it was before my update, and remove what i
		// added there"): the edit had replaced the balance beam (1238,4724, a ground decoration) with a Farming station at
		// 1237,4723; drop that one Farming station and put the beam back
		locs.removeIf(l -> l.id == PatchAfkPark.FARM && l.plane == 0 && l.x == 21 && l.y == 51);
		if (locs.stream().noneMatch(l -> l.id == PatchAfkPark.AGIL))
			locs.add(new MapCodec.Loc(PatchAfkPark.AGIL, 0, 22, 52, 22, 0));
		for (MapCodec.Loc l : locs)
			if (l.plane == 0 && l.type != 22 && l.x >= 30 && l.x <= 33 && l.y >= 31 && l.y <= 34)
				throw new IllegalStateException("loc " + l.id + " at local " + l.x + "," + l.y + " is on the Core's landing spot");
		List<MapCodec.Loc> markers = new ArrayList<>();
		for (MapCodec.Loc l : locs) {
			int marker = l.id >= PatchAfkPark.WC && l.id <= PatchAfkPark.SMITH ? PatchAfkPark.marker(l.id)
				: l.id == PatchAfkPark.BANK_CHEST ? PatchAfkPark.MARKER_AREAS[15][0]
				: l.id == PatchAfkPark.PORTAL_OUT ? PatchAfkPark.MARKER_AREAS[16][0] : -1;
			if (marker >= 0 && l.plane == 0)
				markers.add(new MapCodec.Loc(marker, 0, l.x, l.y, 22, 0));
		}
		markers.add(new MapCodec.Loc(PatchAfkPark.marker(PatchAfkPark.CORE), 0, 31, 32, 22, 0)); // the Core: 1246,4703 (AfkSurge)
		// a tile holds ONE ground decoration (type 22): a marker on the Agility beam's tile (the beam is type 22 too) replaced
		// the beam (user 2026-11-28: "the agility object not there"). Move any marker off a tile that already has one.
		Set<Integer> decor = new HashSet<>();
		for (MapCodec.Loc l : locs)
			if (l.type == 22 && l.plane == 0)
				decor.add(l.x << 6 | l.y);
		for (int i = 0; i < markers.size(); i++) {
			MapCodec.Loc m = markers.get(i);
			if (!decor.contains(m.x << 6 | m.y)) {
				decor.add(m.x << 6 | m.y);
				continue;
			}
			MapCodec.Loc moved = null;
			for (int[] d : new int[][] { { 1, 0 }, { -1, 0 }, { 0, 1 }, { 0, -1 }, { 1, 1 }, { -1, -1 } }) {
				int x = m.x + d[0], y = m.y + d[1];
				if (x >= 0 && y >= 0 && x < 64 && y < 64 && !decor.contains(x << 6 | y)) {
					moved = new MapCodec.Loc(m.id, 0, x, y, 22, 0);
					break;
				}
			}
			if (moved == null)
				throw new IllegalStateException("no free tile for marker " + m.id + " near " + m.x + "," + m.y);
			markers.set(i, moved);
			decor.add(moved.x << 6 | moved.y);
		}
		locs.addAll(markers);
		locs.sort(Comparator.<MapCodec.Loc>comparingInt(l -> l.id).thenComparingInt(l -> l.plane << 12 | l.x << 6 | l.y));
		byte[] newTerrain = MapCodec.encodeTerrain(terrain, true), newLocs = MapCodec.encodeLocs(locs);
		MapCodec.decodeTerrain(newTerrain, false);
		if (MapCodec.decodeLocs(newLocs).size() != locs.size())
			throw new IllegalStateException("locs did not round-trip");

		Store store = new Store(new File(a[1]));
		store.load();
		Index maps = store.findIndex(5);
		Archive ar = maps.getArchive(REGION);
		if (ar == null)
			throw new IllegalStateException("region " + REGION + " missing: run stage 67 first");
		ArchiveFiles af = ar.getFiles(store.getStorage().loadArchive(ar));
		byte[][] files = new byte[af.getFiles().size()][];
		for (int i = 0; i < files.length; i++)
			files[i] = af.findFile(i).getContents();

		/* what changed against the cache (stage 67's island) */
		List<MapCodec.Loc> cur = MapCodec.decodeLocs(files[1]);
		Set<String> was = new TreeSet<>(), now = new TreeSet<>();
		for (MapCodec.Loc l : cur)
			was.add(l.id + " @" + (PatchAfkPark.BASE_X + l.x) + "," + (PatchAfkPark.BASE_Y + l.y) + "," + l.plane + " t" + l.type + " r" + l.rotation);
		for (MapCodec.Loc l : locs)
			now.add(l.id + " @" + (PatchAfkPark.BASE_X + l.x) + "," + (PatchAfkPark.BASE_Y + l.y) + "," + l.plane + " t" + l.type + " r" + l.rotation);
		Set<String> removed = new TreeSet<>(was), added = new TreeSet<>(now);
		removed.removeAll(now);
		added.removeAll(was);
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
		removed.forEach(s -> System.out.println("  - " + s));
		added.forEach(s -> System.out.println("  + " + s));
		if (a[0].equals("diff")) {
			store.close();
			return;
		}

		if (Arrays.equals(files[0], newTerrain) && Arrays.equals(files[1], newLocs)) {
			store.close();
			System.out.println("RESULT afk island import: 0 change(s)");
			return;
		}
		files[0] = newTerrain;
		files[1] = newLocs;
		int changed = PatchAfkPark.write(store, maps, REGION, files);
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
			throw new IllegalStateException("region " + REGION + " differs after write");
		check.close();
		System.out.println("RESULT afk island import: " + changed + " change(s); region " + REGION + ", " + locs.size() + " locs");
	}
}
