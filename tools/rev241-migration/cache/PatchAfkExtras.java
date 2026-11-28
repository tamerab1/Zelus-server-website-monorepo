import net.runelite.cache.fs.Store;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * Stage 68 (user 2026-11-28): the AFK Master's outfit and the AFK Partyhat.
 * <ul>
 * <li><b>The AFK Master</b> (npc 30269, stage 64's Mage of Zamorak copy): "wear the evil chicken outfit with the afk cape
 * and bloodbark gauntlets". A man (stand 808 / walk of the Man 3106) in the Evil chicken head / wings / legs / feet, the
 * Karn AFK cape and Bloodbark gauntlets. The chicken pieces and the cape recolour their models at item level and
 * collide (10471 -> 4 on the head and legs but -> 20 on the wings, 103 -> 0 on the feet but -> 20 on the wings, the
 * cape's 127 is also in the head), so each piece is a baked copy with its own recolour (BakeModelRecolorRetexture,
 * assets/afk_master): 51403 head, 51404-51406 wings, 51407 legs, 51408 feet, 51409 cape, 51410 chathead; the gauntlets
 * (41736) have none. The npc's own recolours from stage 64 go.</li>
 * <li>The island's exit portal 63336 is renamed "Home portal" (was "Edgeville portal").</li>
 * <li><b>The AFK Partyhat</b> (item 42829, AFK Token Shop, 500,000 tokens): the Karn Partyhat (42594) shape and models
 * with its texture 226 swapped for texture 278 (first free id under the GPU limit of 512; 520 broke under GPU) = sprite 25333 (assets/afk_partyhat, build_afk_partyhat.py: a midnight
 * sky, violet / teal aurora ribbons, gold stars), scrolling like the other textured partyhats (01 01 02). No note, its
 * own bank placeholder 64643 (a copy of the Abyssal whip's, kept in assets/item_placeholders.txt for stage 61).</li>
 * </ul>
 * After 64, before 61 (which keeps the placeholder link). Idempotent. Usage: PatchAfkExtras apply &lt;cache241&gt; &lt;assets dir&gt;
 */
public final class PatchAfkExtras {

	private PatchAfkExtras() {
	}

	static final int NPC = 30269, MAN = 3106, EXIT_PORTAL = 63336;
	static final int HEAD = 51403, WINGS = 51404, WINGS_ARMS = 51405, WINGS_3 = 51406, LEGS = 51407, FEET = 51408, CAPE = 51409,
		CHATHEAD = 51410, GAUNTLETS = 41736;
	static final int HAT = 42829, HAT_PH = 64643, KARN_HAT = 42594, KARN_TEX = 226, SPRITE = 25333,
		// under 512: the GPU plugin's texture animation table (TextureManager.TEXTURE_COUNT) stops there, so 520 broke under GPU
		TEX = 278;
	static final byte[] TEX_ANIM = { 1, 1, 2 }; // like the Starwoven / Galaxy partyhats

	public static void main(String[] a) throws Exception {
		if (a.length != 3 || !a[0].equals("apply"))
			throw new IllegalArgumentException("apply <cache241> <assets>");
		File assets = new File(a[2]);
		Store dst = new Store(new File(a[1]));
		dst.load();
		DefRewriter.ParamKinds pk = DefRewriter.paramKinds(RoundTripDefs.files(dst, 11));
		int changed = 0;

		/* the baked outfit models */
		for (int m = HEAD; m <= CHATHEAD; m++)
			changed += PatchSolarmane.putSingle(dst, 7, m, Files.readAllBytes(new File(assets, "afk_master/" + m + ".dat").toPath())) ? 1 : 0;

		/* the AFK Master: a man in the outfit */
		Map<Integer, byte[]> npcs = RoundTripDefs.files(dst, 9);
		byte[] man = npcs.get(MAN), cur = npcs.get(NPC);
		if (man == null || cur == null || !new String(cur, StandardCharsets.ISO_8859_1).contains("AFK Master"))
			throw new IllegalStateException("npc " + MAN + " or the AFK Master " + NPC + " missing");
		byte[] stand = PatchKeeperOutfit.seg("npc", man, pk, 13), walk = PatchKeeperOutfit.seg("npc", man, pk, 17);
		List<Integer> models = List.of(HEAD, WINGS, WINGS_ARMS, WINGS_3, GAUNTLETS, LEGS, FEET, CAPE);
		ByteArrayOutputStream b = new ByteArrayOutputStream();
		for (byte[] s : DefRewriter.segments("npc", cur, DefRewriter.IDENTITY, pk)) {
			int op = s[0] & 0xff;
			if (op == 0)
				break;
			if (op == 61 || op == 62 || op == 40 || op == 41 || (op >= 13 && op <= 17))
				continue; // replaced below
			b.writeBytes(s);
		}
		b.write(61);
		b.write(models.size());
		for (int m : models)
			PatchKeeperOutfit.i32(b, m);
		b.write(62);
		b.write(1);
		PatchKeeperOutfit.i32(b, CHATHEAD);
		if (stand != null)
			b.writeBytes(stand);
		if (walk != null)
			b.writeBytes(walk);
		b.write(0);
		byte[] npcDef = b.toByteArray();
		if (!Arrays.equals(npcDef, cur))
			changed += PatchCustoms27.putConfigs(dst, 9, new TreeMap<>(Map.of(NPC, npcDef)));

		/* the Sanctuary's exit portal on the island: "Edgeville portal" -> "Home portal" (user 2026-11-28) */
		Map<Integer, byte[]> locDefs = RoundTripDefs.files(dst, PatchColosseum.LOC_GROUP);
		byte[] portal = locDefs.get(EXIT_PORTAL);
		if (portal == null)
			throw new IllegalStateException("object " + EXIT_PORTAL + " missing");
		ByteArrayOutputStream pb = new ByteArrayOutputStream();
		for (byte[] s : DefRewriter.segments("obj", portal, DefRewriter.IDENTITY, pk)) {
			int op = s[0] & 0xff;
			if (op == 0)
				break;
			if (op == 2) {
				String was = new String(s, 1, s.length - 2, StandardCharsets.ISO_8859_1);
				if (!was.equals("Edgeville portal") && !was.equals("Home portal"))
					throw new IllegalStateException("object " + EXIT_PORTAL + " is '" + was + "', not the Sanctuary portal");
				pb.write(2);
				pb.writeBytes("Home portal".getBytes(StandardCharsets.ISO_8859_1));
				pb.write(0);
				continue;
			}
			pb.writeBytes(s);
		}
		pb.write(0);
		byte[] portalDef = pb.toByteArray();
		if (!Arrays.equals(portalDef, portal))
			changed += PatchCustoms27.putConfigs(dst, PatchColosseum.LOC_GROUP, new TreeMap<>(Map.of(EXIT_PORTAL, portalDef)));

		/* the partyhat's texture */
		changed += PatchSolarmane.putSingle(dst, 8, SPRITE, BuildBinary241.pngSprite(new File(assets, "afk_partyhat/png/" + SPRITE + ".png").toPath())) ? 1 : 0;
		String[] tl = Files.readAllLines(new File(assets, "afk_partyhat/textures.txt").toPath()).get(0).trim().split(" ");
		int avg = Integer.parseInt(tl[2]);
		byte[] rec = { (byte) (SPRITE >> 8), (byte) SPRITE, (byte) (avg >> 8), (byte) avg, TEX_ANIM[0], TEX_ANIM[1], TEX_ANIM[2] };
		Map<Integer, byte[]> tex = PatchSolarmane.textures(dst);
		byte[] oldTex = tex.get(TEX);
		if (oldTex != null && (oldTex[0] != rec[0] || oldTex[1] != rec[1]))
			throw new IllegalStateException("texture " + TEX + " is taken by something else");
		if (!Arrays.equals(oldTex, rec))
			changed += PatchCustoms27.putTextures(dst, new TreeMap<>(Map.of(TEX, rec)));

		// the first build of this stage put the partyhat texture at 520 (past the GPU plugin's 512): drop that leftover. 117HD
		// makes one 80-byte material per texture in a 64 KB uniform block, and the extra entry pushed it over (shaders failed to link)
		tex = PatchSolarmane.textures(dst);
		byte[] stale = tex.get(520);
		if (stale != null && ((stale[0] & 0xff) << 8 | stale[1] & 0xff) == SPRITE) {
			net.runelite.cache.fs.Archive ta = dst.findIndex(9).getArchive(0);
			net.runelite.cache.index.FileData[] tfd = ta.getFileData();
			List<byte[]> chunks = SpliceItemOption.splitChunks(ta.decompress(dst.getStorage().loadArchive(ta)), tfd.length);
			TreeMap<Integer, byte[]> files = new TreeMap<>();
			for (int i = 0; i < tfd.length; i++)
				if (tfd[i].getId() != 520)
					files.put(tfd[i].getId(), chunks.get(i));
			PatchCustoms27.writeGroup(dst, 9, 0, files);
			changed++;
		}

		/* the AFK Partyhat + its placeholder */
		Map<Integer, byte[]> items = RoundTripDefs.files(dst, 10);
		byte[] karn = items.get(KARN_HAT);
		String karnName = karn == null ? "" : new String(karn, StandardCharsets.ISO_8859_1);
		// "Zelus Partyhat" in a full rebuild: the Zelus -> Karn rename (stage 27) runs last
		if (karn == null || !(karnName.contains("Karn Partyhat") || karnName.contains("Zelus Partyhat")))
			throw new IllegalStateException("the Karn Partyhat " + KARN_HAT + " is missing");
		byte[] have = items.get(HAT), havePh = items.get(HAT_PH);
		if (have != null && !new String(have, StandardCharsets.ISO_8859_1).contains("AFK Partyhat"))
			throw new IllegalStateException("item " + HAT + " is taken by something else");
		ByteArrayOutputStream h = new ByteArrayOutputStream();
		boolean retextured = false;
		for (byte[] s : DefRewriter.segments("item", karn, DefRewriter.IDENTITY, pk)) {
			int op = s[0] & 0xff;
			if (op == 0)
				break;
			if (op == 97 || op == 98 || op == 148 || op == 149 || op == 2)
				continue; // no note, its own placeholder (below), its own name
			if (op == 41) {
				retextured = true;
				writeRetexture(h);
				continue;
			}
			h.writeBytes(s);
		}
		h.write(2);
		h.writeBytes("AFK Partyhat".getBytes(StandardCharsets.ISO_8859_1));
		h.write(0);
		if (!retextured)
			writeRetexture(h);
		h.write(0);
		byte[] hat = PatchItemFixes.with148(h.toByteArray(), HAT_PH, pk);

		int whipPh = PatchItemFixes.info(items.get(4151), pk).ph;
		byte[] phTemplate = items.get(whipPh);
		if (phTemplate == null)
			throw new IllegalStateException("the Abyssal whip's placeholder is missing");
		if (havePh != null && PatchItemFixes.info(havePh, pk).ph != HAT)
			throw new IllegalStateException("placeholder id " + HAT_PH + " is taken by something else");
		byte[] ph = PatchItemFixes.with148(phTemplate, HAT, pk);
		Map<Integer, byte[]> putItems = new TreeMap<>();
		if (!Arrays.equals(hat, have))
			putItems.put(HAT, hat);
		if (!Arrays.equals(ph, havePh))
			putItems.put(HAT_PH, ph);
		if (!putItems.isEmpty())
			changed += PatchCustoms27.putConfigs(dst, 10, putItems);

		dst.close();
		System.out.println("RESULT afk extras: " + changed + " change(s); AFK Master outfit " + models + " chathead " + CHATHEAD
			+ ", AFK Partyhat " + HAT + " (texture " + TEX + " / sprite " + SPRITE + ", placeholder " + HAT_PH + ")");
	}

	/** op 41: the Karn Partyhat's texture 226 -> 520 */
	static void writeRetexture(ByteArrayOutputStream h) {
		h.write(41);
		h.write(1);
		h.write(KARN_TEX >> 8);
		h.write(KARN_TEX & 0xff);
		h.write(TEX >> 8);
		h.write(TEX & 0xff);
	}
}
