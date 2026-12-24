import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Launch 2026-12-24 (user: "the blackjack table has the zelus title, change it to karn"): re-renders the Blackjack
 * Table felt (object 65522, textures 255-260 -> sprites 24576-24581) exactly as .dev/cache-restore-tool
 * BuildBlackjackTable.paintFelt drew it -- same seed, colours and layout -- with KARN in the crest instead of ZELUS.
 * Writes png/24576.png .. png/24581.png (128 x 128, <= 254 colours) for stage 73 PatchKarnBlackjackFelt.
 * Usage: java RenderKarnFelt.java &lt;outDir&gt;
 */
public final class RenderKarnFelt {

	static final String CREST = "KARN";
	static final int GX = 3, GZ = 2, TILE_PX = 128, CELL = 120, U0 = -180, V0 = -110, C = 104, S = 4, FIRST_SPRITE = 24576;
	static final Color FELT_EDGE = new Color(0x0b1d48), FELT_MID = new Color(0x12306e), FELT_HI = new Color(0x1d48a0);
	static final Color GOLD_C = new Color(0xeab84a), GOLD_LC = new Color(0xffdc7a), GOLD_DC = new Color(0xa8761a);
	static final Color RUG_GOLD_L = new Color(0xffd970), RUG_GOLD_D = new Color(0x9c6f12), INK = new Color(0x1a1206);

	public static void main(String[] a) throws Exception {
		File out = new File(a[0], "png");
		out.mkdirs();
		int wpx = GX * TILE_PX, hpx = GZ * TILE_PX;
		BufferedImage felt = paintFelt(wpx * S, hpx * S);
		ImageIO.write(felt, "png", new File(a[0], "felt_4x_preview.png"));
		Image scaled = felt.getScaledInstance(wpx, hpx, Image.SCALE_AREA_AVERAGING);
		BufferedImage small = new BufferedImage(wpx, hpx, BufferedImage.TYPE_INT_RGB);
		Graphics2D sg = small.createGraphics();
		sg.drawImage(scaled, 0, 0, null);
		sg.dispose();
		ImageIO.write(small, "png", new File(a[0], "felt_preview.png"));
		for (int t = 0; t < GX * GZ; t++) {
			int ox = (t % GX) * TILE_PX, oy = (t / GX) * TILE_PX;
			int[] q = quantize(small.getRGB(ox, oy, TILE_PX, TILE_PX, null, 0, TILE_PX));
			BufferedImage tile = new BufferedImage(TILE_PX, TILE_PX, BufferedImage.TYPE_INT_RGB);
			tile.setRGB(0, 0, TILE_PX, TILE_PX, q, 0, TILE_PX);
			ImageIO.write(tile, "png", new File(out, (FIRST_SPRITE + t) + ".png"));
		}
		System.out.println("wrote sprites " + FIRST_SPRITE + "-" + (FIRST_SPRITE + GX * GZ - 1) + " to " + out);
	}

	static double px(double u, int w) {
		return (u - U0) * w / (GX * CELL);
	}

	static double py(double v, int h) {
		return (v - V0) * h / (GZ * CELL);
	}

	static BufferedImage paintFelt(int w, int h) {
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		double k = (double) w / (GX * CELL);
		g.setPaint(new RadialGradientPaint((float) px(0, w), (float) py(0, h), (float) (200 * k),
			new float[]{0f, 0.55f, 1f}, new Color[]{FELT_HI, FELT_MID, FELT_EDGE}));
		g.fillRect(0, 0, w, h);
		Random rnd = new Random(21);
		for (int i = 0; i < w * h / 40; i++) {
			int x = rnd.nextInt(w), y = rnd.nextInt(h);
			g.setColor(rnd.nextBoolean() ? new Color(255, 255, 255, 7) : new Color(0, 0, 0, 14));
			g.fillRect(x, y, 2, 2);
		}
		double cx = px(0, w), cy = py(-C, h);
		g.setColor(GOLD_C);
		g.setStroke(new BasicStroke((float) (3.2 * k)));
		g.draw(new Ellipse2D.Double(cx - 154 * k, cy - 200 * k, 308 * k, 400 * k));
		g.setStroke(new BasicStroke((float) (1.6 * k)));
		g.setColor(GOLD_DC);
		g.draw(new Ellipse2D.Double(cx - 146 * k, cy - 192 * k, 292 * k, 384 * k));
		for (int s = 0; s < 5; s++) {
			double t = Math.PI * (s + 1) / 6;
			double u = 122 * Math.cos(t), v = 160 * Math.sin(t) - C;
			double sx = px(u, w), sy = py(v, h), r = 16 * k;
			g.setColor(new Color(0x0e2659));
			g.fill(new Ellipse2D.Double(sx - r, sy - r, 2 * r, 2 * r));
			g.setColor(GOLD_C);
			g.setStroke(new BasicStroke((float) (3.0 * k)));
			g.draw(new Ellipse2D.Double(sx - r, sy - r, 2 * r, 2 * r));
			g.setStroke(new BasicStroke((float) (1.4 * k)));
			g.setColor(GOLD_DC);
			double r2 = r - 5 * k;
			g.draw(new Ellipse2D.Double(sx - r2, sy - r2, 2 * r2, 2 * r2));
		}
		double ex = px(0, w);
		diamond(g, ex, py(-50, h), 15 * k);
		drawGoldText(g, CREST, new Font("Serif", Font.BOLD, (int) (36 * k)), (int) ex, (int) py(-4, h));
		g.dispose();
		return img;
	}

	static void diamond(Graphics2D g, double cx, double cy, double r) {
		Polygon outer = new Polygon(new int[]{(int) cx, (int) (cx + r), (int) cx, (int) (cx - r)},
			new int[]{(int) (cy - r), (int) cy, (int) (cy + r), (int) cy}, 4);
		g.setPaint(new GradientPaint(0, (float) (cy - r), GOLD_LC, 0, (float) (cy + r), GOLD_DC));
		g.fill(outer);
		g.setColor(new Color(0x2a1d06));
		g.setStroke(new BasicStroke((float) (r / 8)));
		g.draw(outer);
		double r2 = r * 0.45;
		g.setColor(new Color(0x0e1a36));
		g.fill(new Polygon(new int[]{(int) cx, (int) (cx + r2), (int) cx, (int) (cx - r2)},
			new int[]{(int) (cy - r2), (int) cy, (int) (cy + r2), (int) cy}, 4));
	}

	static void drawGoldText(Graphics2D g, String text, Font font, int cx, int baseline) {
		g.setFont(font);
		FontMetrics fm = g.getFontMetrics();
		int x = cx - fm.stringWidth(text) / 2;
		Shape outline = font.createGlyphVector(g.getFontRenderContext(), text).getOutline(x, baseline);
		g.setStroke(new BasicStroke(font.getSize() / 7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(INK);
		g.translate(font.getSize() / 30, font.getSize() / 22);
		g.draw(outline);
		g.fill(outline);
		g.translate(-font.getSize() / 30, -font.getSize() / 22);
		g.draw(outline);
		Rectangle b = outline.getBounds();
		g.setPaint(new GradientPaint(0, b.y, RUG_GOLD_L, 0, b.y + b.height, RUG_GOLD_D));
		g.fill(outline);
		g.setStroke(new BasicStroke(font.getSize() / 40f));
		g.setColor(new Color(255, 236, 170, 120));
		g.draw(outline);
	}

	/** Median cut to at most 254 colours (sprites: index 0 is transparent), as BuildChampionshipBoard.quantize. */
	static int[] quantize(int[] px) {
		List<int[]> boxes = new ArrayList<>();
		int[] all = new int[px.length];
		for (int i = 0; i < px.length; i++) all[i] = px[i] & 0xffffff;
		boxes.add(all);
		while (boxes.size() < 254) {
			int best = -1, bestRange = 0, bestCh = 0;
			for (int b = 0; b < boxes.size(); b++) {
				int[] box = boxes.get(b);
				if (box.length < 2) continue;
				for (int ch = 0; ch < 3; ch++) {
					int lo = 255, hi = 0;
					for (int c : box) {
						int v = c >> (16 - ch * 8) & 0xff;
						lo = Math.min(lo, v);
						hi = Math.max(hi, v);
					}
					if (hi - lo > bestRange) { bestRange = hi - lo; best = b; bestCh = ch; }
				}
			}
			if (best < 0 || bestRange == 0) break;
			int[] box = boxes.remove(best);
			final int sh = 16 - bestCh * 8;
			Integer[] boxed = new Integer[box.length];
			for (int i = 0; i < box.length; i++) boxed[i] = box[i];
			java.util.Arrays.sort(boxed, (p, q) -> (p >> sh & 0xff) - (q >> sh & 0xff));
			int mid = boxed.length / 2;
			int[] lo = new int[mid], hi = new int[boxed.length - mid];
			for (int i = 0; i < mid; i++) lo[i] = boxed[i];
			for (int i = mid; i < boxed.length; i++) hi[i - mid] = boxed[i];
			boxes.add(lo);
			boxes.add(hi);
		}
		List<int[]> pal = new ArrayList<>();
		for (int[] box : boxes) {
			long r = 0, g = 0, b = 0;
			for (int c : box) { r += c >> 16 & 0xff; g += c >> 8 & 0xff; b += c & 0xff; }
			int n = Math.max(1, box.length);
			int rgb = (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
			pal.add(new int[]{rgb == 0 ? 1 : rgb});
		}
		int[] outPx = new int[px.length];
		for (int i = 0; i < px.length; i++) {
			int c = px[i] & 0xffffff, bestD = Integer.MAX_VALUE, bestC = 1;
			for (int[] p : pal) {
				int dr = (c >> 16 & 0xff) - (p[0] >> 16 & 0xff), dg = (c >> 8 & 0xff) - (p[0] >> 8 & 0xff), db = (c & 0xff) - (p[0] & 0xff);
				int d = dr * dr + dg * dg + db * db;
				if (d < bestD) { bestD = d; bestC = p[0]; }
			}
			outPx[i] = bestC;
		}
		return outPx;
	}
}
