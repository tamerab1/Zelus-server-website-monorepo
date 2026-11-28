import net.runelite.cache.definitions.InterfaceDefinition;
import net.runelite.cache.definitions.loaders.InterfaceLoader;

import java.io.File;

/**
 * Extends the exported Perks window (assets/karn_ui/interface_1151) in place (user 2026-11-21: "add a scroll option in
 * the perk inspector window" and the 6th active slot at Perk Tree level 100). RestylePerks rebuilds 1151 from the 231
 * cache and the export may differ, so this edits the export instead of re-running the restyle:
 * <ul>
 * <li>865-871: the 6th equipped slot, copies of slot 5's seven parts (75-81, parent 40); the six slots are re-spaced
 * across the equipped panel.</li>
 * <li>872: the inspector's scroll layer (copy of the list's 115, parent 637) over the old Now / Next lines (647 / 648,
 * hidden), 873 its scrollbar (copy of 116), 874 the inspector text inside the layer (copy of 647, top-aligned).</li>
 * </ul>
 * Server: PerkHub SLOT6 / DESC_SCROLL / DESC_BAR / DESC_TEXT. Idempotent (the copies are re-made from their sources).
 * Usage: ExtendPerks1151 &lt;assets/karn_ui&gt;
 */
public final class ExtendPerks1151 {

	private ExtendPerks1151() {
	}

	static final int SLOT6 = 865, DESC_SCROLL = 872, DESC_BAR = 873, DESC_TEXT = 874, LAST_ORIGINAL = 864, DESC_TEXT_H = 400;

	public static void main(String[] a) throws Exception {
		File dir = new File(a[0], "interface_1151");
		RestyleKarnUi2.G g = RestyleKarnUi2.loadDir(dir, 1151);
		g.c.tailMap(LAST_ORIGINAL, false).clear();
		g.raw.keySet().removeIf(k -> k > LAST_ORIGINAL);
		if (g.c.lastKey() != LAST_ORIGINAL)
			throw new IllegalStateException("1151 should end at " + LAST_ORIGINAL + ", ends at " + g.c.lastKey());
		for (int i = 0; i < 7; i++)
			copy(g, 75 + i, SLOT6 + i, -1);
		copy(g, 115, DESC_SCROLL, 637);
		copy(g, 116, DESC_BAR, 637);
		copy(g, 647, DESC_TEXT, DESC_SCROLL);

		// six equipped slots (RestylePerks' maths, six centres)
		int[] eq = RestylePerks.box(965, 235, 1550, 425, 0, 0);
		int[] cx = { 1020, 1116, 1212, 1308, 1404, 1500 };
		for (int k = 0; k < 6; k++) {
			int b = k < 5 ? 47 + k * 7 : SLOT6, x = RestylePerks.gx(cx[k]) - eq[0] - 17, y = RestylePerks.gy(340) - eq[1] - 17;
			g.pos(b, x, y, 34, 34);
			g.pos(b + 1, x, y, 34, 1).pos(b + 2, x, y, 1, 34);
			g.pos(b + 3, x, y, 34, 34);
			g.pos(b + 4, x + 1, y + 1, 32, 32);
			g.pos(b + 5, x - 4, y + 36, 42, 11);
			g.pos(b + 6, x + 2, y + 6, 29, 22);
		}

		// the scrolling inspector text
		int[] in = RestylePerks.box(965, 512, 1550, 905, 0, 0);
		int[] sc = RestylePerks.box(995, 706, 1480, 815, in[0], in[1]);
		g.pos(DESC_SCROLL, sc[0], sc[1], sc[2], sc[3]);
		g.d(DESC_SCROLL).scrollHeight = DESC_TEXT_H;
		g.pos(DESC_BAR, sc[0] + sc[2] + 1, sc[1], 16, sc[3]);
		g.pos(DESC_TEXT, 0, 0, sc[2] - 2, DESC_TEXT_H);
		g.colour(DESC_TEXT, RestylePerks.TEXT).font(DESC_TEXT, 494).align(DESC_TEXT, 0, 0);
		g.d(DESC_TEXT).lineHeight = 12;
		g.hide(647, 648);
		g.show(DESC_SCROLL, DESC_BAR, DESC_TEXT); // 647 is hidden after the first run: its copy must not be
		RestyleKarnUi2.write(g, new File(a[0]));
	}

	static InterfaceDefinition copy(RestyleKarnUi2.G g, int src, int id, int parent) throws Exception {
		InterfaceDefinition d = new InterfaceLoader().load(g.group << 16 | id, BuildBondsInterface.encodeIf3(g.d(src)));
		if (parent >= 0)
			d.parentId = g.group << 16 | parent;
		g.c.put(id, d);
		return d;
	}
}
