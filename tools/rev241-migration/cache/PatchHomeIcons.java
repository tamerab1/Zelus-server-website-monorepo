import net.runelite.cache.fs.*;
import net.runelite.cache.index.IndexData;

import java.io.File;
import java.util.*;

/**
 * Stage 70 (user 2026-11-28: "for the home map can we also add minimap icons according to the correct areas? like shop
 * area, slayer, soultree, gambling and etc"): OSRS minimap icons on the home (region 12342), one per area, each an
 * invisible marker loc carrying the map area (opcode 82) in the exact shape of OSRS's own markers (op 73, op 82, the
 * invisible ground model 1105 as type 22; a model-less marker never shows). The home already has its bank ($) and furnace
 * icons. Markers 63342-63358 (stage 67) are reused where the area matches; the rest are new ids from {@link #FIRST_NEW}.
 * A tile holds one ground decoration (type 22), so a marker never goes on a tile that already has one: it moves to the
 * nearest free neighbour. After the home map stage (PatchRegionMap, region 12342). Idempotent.
 * Usage: PatchHomeIcons apply &lt;cache241&gt;
 */
public final class PatchHomeIcons {

	private PatchHomeIcons() {
	}

	static final int REGION = 12342, BASE_X = 3072, BASE_Y = 3456;
	static final int FIRST_NEW = 63359;

	/** {area id, world x, world y, what} */
	static final Object[][] ICONS = {
		{ 53, 3104, 3486, "Slayer masters" },
		{ 0, 3092, 3511, "the shop hall (general stores)" },
		{ 1, 3088, 3513, "the melee / ranged / magic stores" },
		{ 22, 3097, 3510, "Zahur the herbalist" },
		{ 84, 3123, 3471, "the gambling zone" },
		{ 59, 3079, 3484, "the Soulbound Sanctuary (Reliquary of Souls, Soul Tree)" },
		{ 10, 3115, 3484, "the Karn Upgrader, Workbench and Perk Master" },
		{ 680, 3115, 3500, "The Five Seals lobby" },
		{ 697, 3079, 3472, "the Pit (tournaments)" },
		{ 86, 3102, 3505, "the AFK Sanctuary portal and AFK Master" },
		{ 58, 3086, 3500, "Karn Teleports" },
		{ 66, 3087, 3504, "the Achievement Master" },
	};

	/** existing island markers by area (stage 67) */
	static final Map<Integer, Integer> REUSE = Map.of(84, 63345, 10, 63355, 58, 63358);

	static byte[] markerDef(int area) {
		return new byte[] { 73, 82, (byte) (area >> 8), (byte) area, 6, 1, 0, 0, 4, 0x51, 22, 0 };
	}

	public static void main(String[] a) throws Exception {
		if (a.length != 2 || !a[0].equals("apply"))
			throw new IllegalArgumentException("apply <cache241>");
		Store store = new Store(new File(a[1]));
		store.load();
		int changed = 0;

		/* marker defs: reuse the island's where the area matches, new ids for the rest */
		Map<Integer, byte[]> locDefs = RoundTripDefs.files(store, PatchColosseum.LOC_GROUP);
		Map<Integer, Integer> markerOf = new TreeMap<>();
		Map<Integer, byte[]> put = new TreeMap<>();
		int next = FIRST_NEW;
		for (Object[] icon : ICONS) {
			int area = (Integer) icon[0];
			if (markerOf.containsKey(area))
				continue;
			Integer reuse = REUSE.get(area);
			if (reuse != null) {
				if (!Arrays.equals(locDefs.get(reuse), markerDef(area)))
					throw new IllegalStateException("marker " + reuse + " is not area " + area + ": run stage 67 first");
				markerOf.put(area, reuse);
				continue;
			}
			int id = next++;
			byte[] have = locDefs.get(id), def = markerDef(area);
			if (have != null && !Arrays.equals(have, def) && !(have.length == 12 && have[0] == 73 && have[1] == 82))
				throw new IllegalStateException("object " + id + " is already something else");
			if (!Arrays.equals(have, def))
				put.put(id, def);
			markerOf.put(area, id);
		}
		if (!put.isEmpty())
			changed += PatchCustoms27.putConfigs(store, PatchColosseum.LOC_GROUP, put);

		/* the home square: drop our markers (re-run), then place each on a free ground-decoration tile */
		Index maps = store.findIndex(5);
		Archive ar = maps.getArchive(REGION);
		ArchiveFiles af = ar.getFiles(store.getStorage().loadArchive(ar));
		byte[][] files = new byte[af.getFiles().size()][];
		for (int i = 0; i < files.length; i++)
			files[i] = af.findFile(i).getContents();
		List<MapCodec.Loc> locs = MapCodec.decodeLocs(files[1]);
		Set<Integer> ours = new HashSet<>(markerOf.values());
		locs.removeIf(l -> ours.contains(l.id) && l.type == 22 && l.plane == 0);
		Set<Integer> decor = new HashSet<>();
		for (MapCodec.Loc l : locs)
			if (l.type == 22 && l.plane == 0)
				decor.add(l.x << 6 | l.y);
		for (Object[] icon : ICONS) {
			int x = (Integer) icon[1] - BASE_X, y = (Integer) icon[2] - BASE_Y;
			// nearest free tile, rings of radius 0..4 (paving is often a ground decoration on every tile of an area)
			int[] spot = null;
			for (int r = 0; r <= 4 && spot == null; r++)
				for (int dx = -r; dx <= r && spot == null; dx++)
					for (int dy = -r; dy <= r && spot == null; dy++) {
						if (Math.max(Math.abs(dx), Math.abs(dy)) != r)
							continue;
						int px = x + dx, py = y + dy;
						if (px >= 0 && py >= 0 && px < 64 && py < 64 && !decor.contains(px << 6 | py))
							spot = new int[] { px, py };
					}
			if (spot == null)
				throw new IllegalStateException("no free tile near " + icon[1] + "," + icon[2] + " for " + icon[3]);
			decor.add(spot[0] << 6 | spot[1]);
			if (spot[0] != x || spot[1] != y)
				System.out.println("  " + icon[3] + ": " + icon[1] + "," + icon[2] + " has ground decoration, icon at " + (BASE_X + spot[0]) + "," + (BASE_Y + spot[1]));
			locs.add(new MapCodec.Loc(markerOf.get((Integer) icon[0]), 0, spot[0], spot[1], 22, 0));
		}
		locs.sort(Comparator.<MapCodec.Loc>comparingInt(l -> l.id).thenComparingInt(l -> l.plane << 12 | l.x << 6 | l.y));
		byte[] newLocs = MapCodec.encodeLocs(locs);
		MapCodec.decodeLocs(newLocs);
		if (!Arrays.equals(newLocs, files[1])) {
			files[1] = newLocs;
			changed += PatchAfkPark.write(store, maps, REGION, files);
			IndexData id = maps.toIndexData();
			Container ic = new Container(maps.getCompression(), -1);
			ic.compress(id.writeIndexData(), null);
			store.getStorage().store(255, 5, ic.data);
			maps.setCrc(ic.crc);
		}
		store.close();

		Store check = new Store(new File(a[1]));
		check.load();
		Archive ca = check.findIndex(5).getArchive(REGION);
		ArchiveFiles cf = ca.getFiles(check.getStorage().loadArchive(ca));
		if (!Arrays.equals(cf.findFile(1).getContents(), newLocs))
			throw new IllegalStateException("region " + REGION + " differs after write");
		check.close();
		System.out.println("RESULT home icons: " + changed + " change(s); " + ICONS.length + " icons, markers " + markerOf);
	}
}
