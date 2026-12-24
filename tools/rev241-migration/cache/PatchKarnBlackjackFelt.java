import net.runelite.cache.fs.Archive;
import net.runelite.cache.fs.Store;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Stage 73 of the rev 241 cache build (launch 2026-12-24, user: "the blackjack table has the zelus title, change it to
 * karn"): the Blackjack Table felt (object 65522, model 65349, textures 255-260) is sprites 24576-24581, which still
 * carried the old ZELUS crest. They are replaced by assets/karn_blackjack/png (RenderKarnFelt: the identical felt
 * with KARN). Only existing 128 x 128 sprites are replaced, nothing is added. Idempotent.
 * Usage: PatchKarnBlackjackFelt apply|dump &lt;cache241&gt; &lt;assets/karn_blackjack&gt;
 */
public final class PatchKarnBlackjackFelt {

	private PatchKarnBlackjackFelt() {
	}

	static final int FIRST = 24576, COUNT = 6;

	public static void main(String[] a) throws Exception {
		if (a.length != 3 || !(a[0].equals("apply") || a[0].equals("dump")))
			throw new IllegalArgumentException("apply|dump <cache241> <assets/karn_blackjack>");
		Store dst = new Store(new File(a[1]));
		dst.load();
		int changed = 0;
		for (int id = FIRST; id < FIRST + COUNT; id++) {
			Archive ar = dst.findIndex(8).getArchive(id);
			if (ar == null)
				throw new IllegalStateException("sprite " + id + " missing: not the Blackjack Table felt");
			SpriteCodec.Group old = SpriteCodec.decode(ar.decompress(dst.getStorage().loadArchive(ar)));
			SpriteCodec.Frame f = old.frames.get(0);
			if (old.frames.size() != 1 || f.width != 128 || f.height != 128)
				throw new IllegalStateException("sprite " + id + " is not a 128x128 felt tile");
			if (a[0].equals("dump")) {
				BufferedImage im = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
				im.setRGB(0, 0, 128, 128, f.argb(old.palette), 0, 128);
				new File(a[2], "current").mkdirs();
				ImageIO.write(im, "png", new File(a[2], "current/" + id + ".png"));
				continue;
			}
			if (PatchSolarmane.putSingle(dst, 8, id, BuildBinary241.pngSprite(new File(a[2], "png/" + id + ".png").toPath())))
				changed++;
		}
		dst.close();
		System.out.println("RESULT karn blackjack felt: " + changed + " change(s); sprites " + FIRST + "-" + (FIRST + COUNT - 1)
			+ (a[0].equals("dump") ? " (dumped to current/)" : ""));
	}
}
