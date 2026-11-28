import net.runelite.cache.fs.Store;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.IntUnaryOperator;

/**
 * Stage 64 (user 2026-11-21): the Karn AFK Sanctuary in the Grand Exchange plaza. Every record is a recoloured copy of an
 * existing one (models, animations and sizes are the base's unless noted):
 * <ul>
 * <li>objects 63320-63333: the fourteen skilling stations (see {@link #LOCS}), 63334 the Fallen Astral Core (animated
 * Crashed Star 41021 at 2.25x, 4 x 4 tiles), 63335 Sanctuary portal (home) / 63336 Edgeville portal (GE) from the
 * Zamorak Portal 4388, 63337 Sanctuary brazier (Burning brazier 28818), 63338 / 63339 Sanctuary gate (the studded castle
 * Large doors 71 / 72, model 639, the west-wall entrance of stage 65), 63340 Sanctuary lamppost (Lamppost 22570), 63341 AFK Leaderboard (Karn
 * Scoreboard 65471).</li>
 * <li>npcs: 30269 AFK Master (Mage of Zamorak 2582: Talk-to / Trade / AFK-time / Travel), 30270 Crimson Wisp (the Wisp
 * pet 12157).</li>
 * <li>items 42816-42828: Karn AFK tokens (stackable), AFK skiller scroll, AFK fortune scroll, Five Seals entry pass, AFK
 * mystery box, Karn AFK cape, Crimson Wisp (pet item) and six coloured boxing gloves (from 7671).</li>
 * </ul>
 * Stage 61 runs after this one and gives the items their own bank placeholders. Item stats, equip slots and
 * tradeability are server data (item_info.json). Object ids stay below 65536. Idempotent.
 * Usage: PatchKarnAfk apply &lt;cache241&gt;
 */
public final class PatchKarnAfk {

	private PatchKarnAfk() {
	}

	static int hsl(int h, int s, int l) {
		return PatchFiveSealsArt.hsl(h, s, l);
	}

	/* ---------------------------------------------------------------- looks */

	/** dark tones -> crimson, light trims -> gold */
	static int karn(int c) {
		int l = c & 127;
		return l >= 72 ? hsl(8, 6, Math.min(110, l)) : hsl(0, 7, Math.max(4, l * 7 / 10));
	}

	/** mid / light tones -> gold, darks -> charcoal */
	static int gilded(int c) {
		int l = c & 127;
		return l >= 40 ? hsl(8, 6, Math.min(115, l + 10)) : hsl(0, 0, Math.max(3, l * 6 / 10));
	}

	/** everything deep crimson, the lightest crests pale red (the pool, the pass) */
	static int blood(int c) {
		int l = c & 127;
		return l >= 90 ? hsl(0, 6, 60) : hsl(0, 7, Math.max(3, l / 2 + 4));
	}

	/** hot: the molten vein / the core (orange-gold glow over crimson) */
	static int molten(int c) {
		int l = c & 127;
		return l >= 50 ? hsl(6, 7, Math.min(100, l + 20)) : hsl(0, 7, Math.max(6, l));
	}

	static IntUnaryOperator glove(int h, int s, int dl) {
		return c -> {
			int l = c & 127;
			if (l < 20)
				return c; // the dark lining stays
			return hsl(h, s, Math.max(4, Math.min(122, l + dl)));
		};
	}

	static final IntUnaryOperator KEEP = c -> c;

	/* ---------------------------------------------------------------- objects */

	/** {id, base, name, option, look (0 karn 1 gilded 2 blood 3 molten 4 keep), scale (128 = 1x), sizeX, sizeY (0 = base)} */
	static final Object[][] LOCS = {
		{ 63320, 63307, "Crimson Elder Tree", "Chop", 4, 176, 0, 0 },
		{ 63321, 63309, "Molten Astral Vein", "Mine", 3, 176, 0, 0 },
		{ 63322, 2019, "Sanguine Abyssal Pool", "Fish", 2, 128, 0, 0 },
		{ 63323, 631, "Gilded Relic Stall", "Steal-from", 0, 128, 0, 0 },
		{ 63324, 27978, "Sovereign Soul Altar", "Bind", 0, 104, 0, 0 },
		{ 63325, 13142, "Crimson Balance Beam", "Balance", 0, 128, 0, 0 },
		{ 63326, 114, "Infernal Hearth Range", "Cook", 0, 128, 0, 0 },
		{ 63327, 14889, "Gilded Spinning Wheel", "Spin", 1, 128, 0, 0 },
		{ 63328, 34019, "Bloodfruit Tree", "Harvest", 2, 128, 0, 0 },
		{ 63329, 4099, "Eternal Ember Pyre", "Tend", 0, 128, 0, 0 },
		{ 63330, 298, "Enchanted Flax Bale", "Fletch", 1, 128, 0, 0 },
		{ 63331, 692, "Alchemical Cauldron", "Brew", 0, 150, 0, 0 },
		{ 63332, 9346, "Astral Bird Snare", "Hunt", 1, 230, 0, 0 },
		{ 63333, 28564, "Royal Anvil", "Smith", 1, 140, 0, 0 },
		{ 63334, 41021, "Fallen Astral Core", "Siphon", 3, 288, 4, 4 },
		{ 63335, 4388, "Sanctuary portal", "Enter", 0, 128, 0, 0 },
		{ 63336, 4388, "Edgeville portal", "Enter", 1, 128, 0, 0 },
		{ 63337, 28818, "Sanctuary brazier", "", 0, 128, 0, 0 },
		// round 5 (user: "make a quality gate not a boring one"): the castle Large doors, crimson with gold fittings; stage 65
		// hangs the pair in the west wall's bulge where the Edgeville path arrives
		{ 63338, 71, "Sanctuary gate", "Open", 0, 128, 0, 0 },      // the studded castle door 639 (72 = its mirror)
		{ 63339, 72, "Sanctuary gate", "Open", 0, 128, 0, 0 },
		{ 63340, 22570, "Sanctuary lamppost", "", 1, 128, 0, 0 },
		// 63341 AFK Leaderboard: its own board (stage 66 PatchAfkBoard), no longer the Karn Scoreboard clone
	};

	/* ---------------------------------------------------------------- items */

	/** {id, base, name, look, iop1 (null = keep the base's), stackable} */
	static final Object[][] ITEMS = {
		{ 42816, 24777, "Karn AFK tokens", 1, "", true },
		{ 42817, 608, "AFK skiller scroll", 0, "Read", false },
		{ 42818, 608, "AFK fortune scroll", 1, "Read", false },
		{ 42819, 608, "Five Seals entry pass", 2, "Read", false },
		{ 42820, 6829, "AFK mystery box", 0, "Open", false },
		{ 42821, 22114, "Karn AFK cape", 0, null, false },
		{ 42822, 28246, "Crimson Wisp", 0, null, false },
		{ 42823, 7671, "Red boxing gloves", 10, null, false },
		{ 42824, 7671, "Gold boxing gloves", 11, null, false },
		{ 42825, 7671, "Black boxing gloves", 12, null, false },
		{ 42826, 7671, "White boxing gloves", 13, null, false },
		{ 42827, 7671, "Cyan boxing gloves", 14, null, false },
		{ 42828, 7671, "Pink boxing gloves", 15, null, false },
	};

	static IntUnaryOperator look(int k) {
		return switch (k) {
			case 0 -> PatchKarnAfk::karn;
			case 1 -> PatchKarnAfk::gilded;
			case 2 -> PatchKarnAfk::blood;
			case 3 -> PatchKarnAfk::molten;
			case 10 -> glove(0, 7, 0);       // red
			case 11 -> glove(8, 6, 14);      // gold
			case 12 -> glove(0, 0, -40);     // black
			case 13 -> glove(0, 0, 55);      // white
			case 14 -> glove(32, 6, 10);     // cyan
			case 15 -> glove(60, 5, 30);     // pink
			default -> KEEP;
		};
	}

	static final int MASTER = 30269, MASTER_BASE = 2582, WISP = 30270, WISP_BASE = 12157;

	public static void main(String[] a) throws Exception {
		if (a.length != 2 || !a[0].equals("apply"))
			throw new IllegalArgumentException("apply <cache241>");
		Store dst = new Store(new File(a[1]));
		dst.load();
		DefRewriter.ParamKinds pk = DefRewriter.paramKinds(RoundTripDefs.files(dst, 11));
		int changed = 0;

		/* objects */
		Map<Integer, byte[]> locs = RoundTripDefs.files(dst, PatchColosseum.LOC_GROUP);
		Map<Integer, byte[]> putLocs = new TreeMap<>();
		for (Object[] l : LOCS) {
			int id = (Integer) l[0], base = (Integer) l[1];
			String name = (String) l[2], op = (String) l[3];
			taken(locs, id, name, "object");
			byte[] src = locs.get(base);
			if (src == null)
				throw new IllegalStateException("object " + base + " missing");
			putLocs.put(id, loc(dst, src, pk, name, op, look((Integer) l[4]), (Integer) l[5], (Integer) l[6], (Integer) l[7]));
		}
		putLocs.entrySet().removeIf(e -> Arrays.equals(e.getValue(), locs.get(e.getKey())));
		if (!putLocs.isEmpty())
			changed += PatchCustoms27.putConfigs(dst, PatchColosseum.LOC_GROUP, putLocs);

		/* npcs */
		Map<Integer, byte[]> npcs = RoundTripDefs.files(dst, 9);
		Map<Integer, byte[]> putNpcs = new TreeMap<>();
		taken(npcs, MASTER, "AFK Master", "npc");
		taken(npcs, WISP, "Crimson Wisp", "npc");
		putNpcs.put(MASTER, npc(dst, npcs.get(MASTER_BASE), pk, "AFK Master", PatchKarnAfk::karn,
			new String[] { "Talk-to", "Trade", "AFK-time", "Travel", null }));
		putNpcs.put(WISP, npc(dst, npcs.get(WISP_BASE), pk, "Crimson Wisp", PatchKarnAfk::karn, null));
		putNpcs.entrySet().removeIf(e -> Arrays.equals(e.getValue(), npcs.get(e.getKey())));
		if (!putNpcs.isEmpty())
			changed += PatchCustoms27.putConfigs(dst, 9, putNpcs);

		/* items */
		Map<Integer, byte[]> items = RoundTripDefs.files(dst, 10);
		Map<Integer, byte[]> putItems = new TreeMap<>();
		for (Object[] it : ITEMS) {
			int id = (Integer) it[0], base = (Integer) it[1];
			String name = (String) it[2];
			taken(items, id, name, "item");
			byte[] src = items.get(base);
			if (src == null)
				throw new IllegalStateException("base item " + base + " missing");
			byte[] def = PatchSealsRewards.item(dst, src, pk, name, look((Integer) it[3]), false, items.get(id));
			putItems.put(id, itemOps(def, pk, (String) it[4], (Boolean) it[5], id == 42821));
		}
		putItems.entrySet().removeIf(e -> Arrays.equals(e.getValue(), items.get(e.getKey())));
		if (!putItems.isEmpty())
			changed += PatchCustoms27.putConfigs(dst, 10, putItems);

		dst.close();
		System.out.println("RESULT karn afk: " + changed + " change(s); objects 63320-63341, npcs " + MASTER + "/" + WISP
			+ ", items 42816-42828");
	}

	static void taken(Map<Integer, byte[]> defs, int id, String name, String kind) {
		byte[] have = defs.get(id);
		if (have != null && !new String(have, StandardCharsets.ISO_8859_1).contains(name))
			throw new IllegalStateException(kind + " " + id + " is taken by something else");
	}

	/** inventory option 1 replaced (iops 2-5 kept, iop 3 optionally dropped), stackable added */
	static byte[] itemOps(byte[] def, DefRewriter.ParamKinds pk, String iop1, boolean stackable, boolean dropIop3) {
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		boolean hasStack = false;
		for (byte[] s : DefRewriter.segments("item", def, DefRewriter.IDENTITY, pk)) {
			int op = s[0] & 0xff;
			if (op == 35 && iop1 != null)
				continue;
			if (op == 37 && dropIop3) // the Mythical cape's Teleport: no handler on our cape
				continue;
			if (op == 11)
				hasStack = true;
			b.writeBytes(s);
		}
		if (iop1 != null && !iop1.isEmpty())
			PatchSealsRewards.string(b, 35, iop1);
		if (stackable && !hasStack)
			b.write(11);
		b.write(0);
		byte[] out = b.toByteArray();
		DefRewriter.rewrite("item", out, DefRewriter.IDENTITY, pk); // parses back
		return out;
	}

	static byte[] loc(Store s, byte[] src, DefRewriter.ParamKinds pk, String name, String option, IntUnaryOperator look,
		int scale, int sizeX, int sizeY) throws Exception {
		List<Integer> models = new ArrayList<>();
		for (byte[] seg : DefRewriter.segments("obj", src, DefRewriter.IDENTITY, pk)) {
			int op = seg[0] & 0xff;
			if (op == 7)
				for (int k = 0; k < (seg[1] & 0xff); k++)
					models.add(PatchFiveSealsArt.i32(seg, 2 + k * 4));
			else if (op == 6)
				for (int k = 0; k < (seg[1] & 0xff); k++)
					models.add(PatchFiveSealsArt.i32(seg, 2 + k * 5));
		}
		List<int[]> pairs = look == KEEP ? List.of() : PatchFiveSealsArt.pairs(PatchFiveSealsArt.colours(s, models), look);
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		PatchFiveSealsArt.string(b, 2, name);
		if (!option.isEmpty())
			PatchFiveSealsArt.string(b, 30, option);
		PatchFiveSealsArt.recolour(b, pairs);
		for (byte[] seg : DefRewriter.segments("obj", src, DefRewriter.IDENTITY, pk)) {
			int op = seg[0] & 0xff;
			if (op == 2 || op == 40 || op >= 30 && op <= 34 || op == 77 || op == 92 || op >= 65 && op <= 67)
				continue;                            // ours; no transforms, our scale
			if ((op == 14 && sizeX > 0) || (op == 15 && sizeY > 0))
				continue;
			b.writeBytes(seg);
		}
		if (sizeX > 0) {
			b.write(14);
			b.write(sizeX);
		}
		if (sizeY > 0) {
			b.write(15);
			b.write(sizeY);
		}
		b.write(0);
		byte[] def = b.toByteArray();
		if (scale != 128)
			def = PatchFiveSealsArt.scaled(def, scale);
		DefRewriter.rewrite("obj", def, DefRewriter.IDENTITY, pk); // parses back
		System.out.println("  object " + name + ": " + pairs.size() + " colours");
		return def;
	}

	/** {@code ops} null keeps the base's options; otherwise ops 30-34 are ours (null = none) */
	static byte[] npc(Store s, byte[] src, DefRewriter.ParamKinds pk, String name, IntUnaryOperator look, String[] ops) throws Exception {
		if (src == null)
			throw new IllegalStateException("npc base missing for " + name);
		List<Integer> models = new ArrayList<>();
		for (byte[] seg : DefRewriter.segments("npc", src, DefRewriter.IDENTITY, pk))
			if ((seg[0] & 0xff) == 61)
				for (int k = 0; k < (seg[1] & 0xff); k++)
					models.add(PatchFiveSealsArt.i32(seg, 2 + k * 4));
		List<int[]> pairs = PatchFiveSealsArt.pairs(PatchFiveSealsArt.colours(s, models), look);
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		for (byte[] seg : DefRewriter.segments("npc", src, DefRewriter.IDENTITY, pk)) {
			int op = seg[0] & 0xff;
			if (op == 2 || op == 40 || op == 106 || op == 118)
				continue;
			if (ops != null && (op >= 30 && op <= 34 || op == 95)) // our options; no combat level on the shopkeeper
				continue;
			b.writeBytes(seg);
		}
		PatchFiveSealsArt.string(b, 2, name);
		if (ops != null)
			for (int i = 0; i < ops.length; i++)
				if (ops[i] != null)
					PatchFiveSealsArt.string(b, 30 + i, ops[i]);
		PatchFiveSealsArt.recolour(b, pairs);
		b.write(0);
		byte[] out = b.toByteArray();
		DefRewriter.rewrite("npc", out, DefRewriter.IDENTITY, pk);
		System.out.println("  npc " + name + ": " + pairs.size() + " colours");
		return out;
	}
}
