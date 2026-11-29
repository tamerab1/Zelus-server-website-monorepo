import net.runelite.cache.definitions.ModelDefinition;

import javax.imageio.ImageIO;
import java.io.File;
import java.nio.file.Files;
import java.util.HashMap;

// The Karn Casino's Dice and Mines machines (user 2026-11-29, Roat Pkz's slot-style cabinets as the reference): built from
// code with flat vertex colours only -- no textures (117HD's material buffer is ~20 B from its cap, see the AFK island
// notes), so the signs are 3D block letters and the screen icons are coloured quads.
//   - a dark plinth and a charcoal cabinet (1 x 1 tile), a screen on the front (-z = south at rotation 0) framed in steel;
//   - a slanted cyan control deck in front of the screen with a green and a red button;
//   - on top: "MINES" in cyan block letters + a cyan gem, or "DICE" in white block letters + a white die;
//   - the screen: Mines = a 3 x 3 grid of gems (cyan rhombi) and bursts (orange / yellow); Dice = two white dice with pips
//     over a red / green bar.
// Model ids 62900 (Mines) / 62901 (Dice); cache stage 71 (PatchCasinoIsland) writes them with objects 63381 / 63382.
// Encoded as type 3 (footer -3, like the AFK board): the rev 241 client misread these as type 2 and crashed in map loading.
// Usage: preview <outDir> | export <assets/casino>
public class BuildCasinoMachines {
    static final int MINES_MODEL = 62900, DICE_MODEL = 62901;
    static short hsl(int h, int s, int l) {
        return BuildChampionshipBoard.hsl(h, s, l);
    }

    static final short BLACK = hsl(0, 0, 14), BLACK_L = hsl(0, 0, 22), PLINTH = hsl(0, 0, 30), STEEL = hsl(38, 1, 62),
            SCREEN = hsl(39, 5, 14), DECK = hsl(32, 4, 88), GREEN = hsl(21, 7, 52), RED = hsl(0, 7, 46),
            CYAN = hsl(32, 7, 72), CYAN_D = hsl(33, 7, 48), CYAN_L = hsl(31, 5, 100), ORANGE = hsl(5, 7, 58),
            YELLOW = hsl(10, 7, 86), WHITE = hsl(0, 0, 122), WHITE_D = hsl(0, 0, 96), PIP = hsl(0, 0, 8);

    // ---- geometry on top of BuildChampionshipBoard's builder (verts / faces / prio / facing) ----
    static void reset() {
        BuildChampionshipBoard.verts.clear();
        BuildChampionshipBoard.faces.clear();
        BuildChampionshipBoard.texTris.clear();
        BuildChampionshipBoard.prio = 0;
        BuildChampionshipBoard.facing = new double[]{1, 0, 0};
    }

    static void box(int x0, int x1, int y0, int y1, int z0, int z1, short c) {
        BuildChampionshipBoard.box(x0, x1, y0, y1, z0, z1, c);
    }

    /** a flat convex polygon in the plane z, points {x, y}, seen from -z (the front) */
    static void front(int z, int[][] xy, short c) {
        double[] keep = BuildChampionshipBoard.facing;
        BuildChampionshipBoard.facing = new double[]{0, 0, -1};
        int[] ids = new int[xy.length];
        for (int i = 0; i < xy.length; i++)
            ids[i] = BuildChampionshipBoard.v(xy[i][0], xy[i][1], z);
        for (int i = 1; i + 1 < xy.length; i++)
            BuildChampionshipBoard.tri(ids[0], ids[i], ids[i + 1], c);
        BuildChampionshipBoard.facing = keep;
    }

    static void rect(int z, int x0, int y0, int x1, int y1, short c) {
        front(z, new int[][]{{x0, y0}, {x1, y0}, {x1, y1}, {x0, y1}}, c);
    }

    static void rhombus(int z, int cx, int cy, int rx, int ry, short c) {
        front(z, new int[][]{{cx, cy - ry}, {cx + rx, cy}, {cx, cy + ry}, {cx - rx, cy}}, c);
    }

    // ---- 5 x 7 block letters ----
    static final java.util.Map<Character, String[]> FONT = new HashMap<>();

    static {
        FONT.put('M', new String[]{"10001", "11011", "10101", "10101", "10001", "10001", "10001"});
        FONT.put('I', new String[]{"11111", "00100", "00100", "00100", "00100", "00100", "11111"});
        FONT.put('N', new String[]{"10001", "11001", "10101", "10011", "10001", "10001", "10001"});
        FONT.put('E', new String[]{"11111", "10000", "10000", "11110", "10000", "10000", "11111"});
        FONT.put('S', new String[]{"01111", "10000", "10000", "01110", "00001", "00001", "11110"});
        FONT.put('D', new String[]{"11110", "10001", "10001", "10001", "10001", "10001", "11110"});
        FONT.put('C', new String[]{"01111", "10000", "10000", "10000", "10000", "10000", "01111"});
    }

    /** block letters centred on x 0, bottom at y `base`, `px` units per pixel, `depth` thick around z `zc` (runs merged) */
    static void sign(String word, int base, int px, int depth, int zc, short c) {
        int w = word.length() * 6 - 1;
        int x0 = -w * px / 2;
        for (int li = 0; li < word.length(); li++) {
            String[] g = FONT.get(word.charAt(li));
            for (int row = 0; row < 7; row++) {
                String r = g[row];
                int col = 0;
                while (col < 5) {
                    if (r.charAt(col) != '1') {
                        col++;
                        continue;
                    }
                    int end = col;
                    while (end + 1 < 5 && r.charAt(end + 1) == '1')
                        end++;
                    int ax = x0 + (li * 6 + col) * px, bx = x0 + (li * 6 + end + 1) * px;
                    int ay = base - (7 - row) * px, by = base - (6 - row) * px;
                    box(ax, bx, by, ay, zc - depth / 2, zc + depth / 2, c);
                    col = end + 1;
                }
            }
        }
    }

    /** the shared cabinet; returns nothing, the screen face is at z -45 between x -40..40, y -150..-285 */
    static void cabinet() {
        box(-62, 62, 0, -24, -60, 60, PLINTH);                     // plinth
        box(-54, 54, -24, -300, -44, 52, BLACK);                   // body
        box(-56, 56, -300, -318, -50, 56, BLACK_L);                // top cap
        // the slanted control deck: a wedge from the body front, top face tilted toward the player
        int a = BuildChampionshipBoard.v(-54, -110, -44), b = BuildChampionshipBoard.v(54, -110, -44);
        int c = BuildChampionshipBoard.v(54, -130, -44), d = BuildChampionshipBoard.v(-54, -130, -44);
        int e = BuildChampionshipBoard.v(-54, -112, -84), f = BuildChampionshipBoard.v(54, -112, -84);
        double[] keep = BuildChampionshipBoard.facing;
        BuildChampionshipBoard.facing = new double[]{0, -1, -0.5};
        BuildChampionshipBoard.quad(d, c, f, e, DECK);              // the deck's top (tilted)
        BuildChampionshipBoard.facing = new double[]{0, 0.3, -1};
        BuildChampionshipBoard.quad(a, b, f, e, BLACK);              // its underside / front lip
        BuildChampionshipBoard.facing = new double[]{-1, 0, 0};
        BuildChampionshipBoard.tri(a, d, e, BLACK);
        BuildChampionshipBoard.facing = new double[]{1, 0, 0};
        BuildChampionshipBoard.tri(b, f, c, BLACK);
        BuildChampionshipBoard.facing = keep;
        BuildChampionshipBoard.prio = 1;
        box(-34, -10, -126, -136, -74, -54, GREEN);                 // the buttons on the deck
        box(10, 34, -126, -136, -74, -54, RED);
        // the screen bezel and the screen
        rect(-45, -46, -142, 46, -292, STEEL);
        BuildChampionshipBoard.prio = 2;
        rect(-46, -40, -148, 40, -286, SCREEN);
        BuildChampionshipBoard.prio = 3;
    }

    static ModelDefinition mines() {
        reset();
        cabinet();
        // a 3 x 3 grid: gems and bursts, Roat's layout (gem, burst, gem / burst, gem, gem / gem, burst, gem)
        boolean[] burst = {false, true, false, true, false, false, false, true, false};
        for (int r = 0; r < 3; r++)
            for (int col = 0; col < 3; col++) {
                int cx = -24 + col * 24, cy = -262 + r * 44;
                rect(-47, cx - 11, cy - 20, cx + 11, cy + 20, hsl(39, 4, 24));
                BuildChampionshipBoard.prio = 4;
                if (burst[r * 3 + col]) {
                    rhombus(-48, cx, cy, 10, 16, ORANGE);
                    rhombus(-48, cx, cy, 14, 8, ORANGE);
                    BuildChampionshipBoard.prio = 5;
                    rhombus(-49, cx, cy, 5, 8, YELLOW);
                } else {
                    rhombus(-48, cx, cy, 9, 14, CYAN);
                    BuildChampionshipBoard.prio = 5;
                    rhombus(-49, cx - 2, cy - 4, 3, 5, CYAN_L);
                }
                BuildChampionshipBoard.prio = 3;
            }
        // the sign and a gem on top
        BuildChampionshipBoard.prio = 0;
        sign("MINES", -322, 7, 14, 0, CYAN);
        int gy = -420, gx = 0;
        // an octahedron gem
        int top = BuildChampionshipBoard.v(gx, gy - 30, 0), bot = BuildChampionshipBoard.v(gx, gy + 22, 0);
        int[] ring = {BuildChampionshipBoard.v(gx - 24, gy, 0), BuildChampionshipBoard.v(gx, gy, -24),
                BuildChampionshipBoard.v(gx + 24, gy, 0), BuildChampionshipBoard.v(gx, gy, 24)};
        for (int i = 0; i < 4; i++) {
            int p = ring[i], q = ring[(i + 1) % 4];
            int[] P = BuildChampionshipBoard.verts.get(p), Q = BuildChampionshipBoard.verts.get(q);
            double mx = (P[0] + Q[0]) / 2.0, mz = (P[2] + Q[2]) / 2.0;
            BuildChampionshipBoard.facing = new double[]{mx, -1, mz};
            BuildChampionshipBoard.tri(top, p, q, i % 2 == 0 ? CYAN_L : CYAN);
            BuildChampionshipBoard.facing = new double[]{mx, 1, mz};
            BuildChampionshipBoard.tri(bot, q, p, i % 2 == 0 ? CYAN : CYAN_D);
        }
        box(-4, 4, -330, gy + 22, -4, 4, STEEL); // its stand
        return done(MINES_MODEL);
    }

    static void die(int cx, int cy, int s, int z, int pips) {
        BuildChampionshipBoard.prio = 4;
        rect(z, cx - s, cy - s, cx + s, cy + s, WHITE);
        BuildChampionshipBoard.prio = 5;
        int r = Math.max(2, s / 4), o = s / 2;
        int[][] spots = switch (pips) {
            case 1 -> new int[][]{{0, 0}};
            case 2 -> new int[][]{{-o, -o}, {o, o}};
            case 3 -> new int[][]{{-o, -o}, {0, 0}, {o, o}};
            case 4 -> new int[][]{{-o, -o}, {o, -o}, {-o, o}, {o, o}};
            case 5 -> new int[][]{{-o, -o}, {o, -o}, {0, 0}, {-o, o}, {o, o}};
            default -> new int[][]{{-o, -o}, {o, -o}, {-o, 0}, {o, 0}, {-o, o}, {o, o}};
        };
        for (int[] sp : spots)
            rect(z - 1, cx + sp[0] - r, cy + sp[1] - r, cx + sp[0] + r, cy + sp[1] + r, PIP);
        BuildChampionshipBoard.prio = 3;
    }

    static ModelDefinition dice() {
        reset();
        cabinet();
        die(-16, -238, 16, -47, 5);
        die(18, -206, 14, -47, 3);
        // the red / green bar
        rect(-47, -34, -166, 8, -158, RED);
        rect(-47, 8, -166, 34, -158, GREEN);
        BuildChampionshipBoard.prio = 0;
        sign("DICE", -322, 8, 14, 0, WHITE);
        // a white die on top (a cube with pips on its front and top)
        box(-22, 22, -384, -428, -22, 22, WHITE_D);
        BuildChampionshipBoard.prio = 1;
        int z = -23;
        for (int[] sp : new int[][]{{-10, -416}, {0, -406}, {10, -396}})
            rect(z, sp[0] - 4, sp[1] - 4, sp[0] + 4, sp[1] + 4, PIP);
        BuildChampionshipBoard.prio = 0;
        return done(DICE_MODEL);
    }

    static ModelDefinition done(int id) {
        ModelDefinition d = BuildChampionshipBoard.toDefinition();
        d.id = id;
        return d;
    }

    // ------------------------------------------------------------------ casino decor (2026-11-29, round 4)
    // User: "the fp tiles look broken in hd ... the ground looks boring, same as the afk zone ... add more things in the
    // sides". Map floors blend their colours across tile corners in 117HD, so every crisp pattern (lane checker, marble
    // walkways) is a flat ground-decoration model per tile instead; the decor is low-poly vertex colour like the machines.
    static final int FLOOR_RED = 62902, FLOOR_GOLD = 62903, FLOOR_WHITE = 62904, FLOOR_BLACK = 62905, ROPE_X = 62906,
            ROPE_POST = 62907, PALM = 62908, TABLE = 62909, STOOL = 62910, BAR = 62911, SHELF = 62912, ROPE_Z = 62913,
            LANE_RAIL = 62914;

    static final short GOLD = hsl(8, 6, 66), GOLD_D = hsl(7, 6, 46), IRON = hsl(0, 0, 24), ROPE = hsl(0, 7, 38),
            CARPET = hsl(0, 7, 32), WOOD = hsl(5, 4, 24), WOOD_L = hsl(6, 4, 34), TERRACOTTA = hsl(4, 5, 58),
            TRUNK = hsl(6, 4, 36), LEAF = hsl(18, 6, 44), LEAF_D = hsl(19, 6, 32), MARBLE_W = hsl(0, 0, 100),
            MARBLE_B = hsl(0, 0, 22), FLOOR_R = hsl(0, 6, 30), FLOOR_G = hsl(8, 5, 56); // round 5: muted (user: too loud)

    /** a flat convex polygon in the plane y (points {x, z}), seen from above */
    static void flat(int y, int[][] xz, short c) {
        double[] keep = BuildChampionshipBoard.facing;
        BuildChampionshipBoard.facing = new double[]{0, -1, 0};
        int[] ids = new int[xz.length];
        for (int i = 0; i < xz.length; i++)
            ids[i] = BuildChampionshipBoard.v(xz[i][0], y, xz[i][1]);
        for (int i = 1; i + 1 < xz.length; i++)
            BuildChampionshipBoard.tri(ids[0], ids[i], ids[i + 1], c);
        BuildChampionshipBoard.facing = keep;
    }

    static int[][] ngon(int r, int n) {
        int[][] p = new int[n][];
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n + Math.PI / n;
            p[i] = new int[]{(int) Math.round(Math.cos(a) * r), (int) Math.round(Math.sin(a) * r)};
        }
        return p;
    }

    /** a floor tile: one flat square covering the whole tile, just above the ground */
    static ModelDefinition floor(int id, short c) {
        reset();
        flat(-2, new int[][]{{-64, -64}, {64, -64}, {64, 64}, {-64, 64}}, c);
        return done(id);
    }

    /** a rope post (iron, gold cap and foot) with, unless postOnly, a red rope to the next post 2 tiles east / north */
    static ModelDefinition rope(int id, int dir) {
        reset();
        box(-14, 14, 0, -6, -14, 14, GOLD_D);
        box(-5, 5, -6, -74, -5, 5, IRON);
        box(-9, 9, -74, -88, -9, 9, GOLD);
        if (dir == 1) { // along +x: two sagging segments
            box(8, 128, -66, -60, -3, 3, ROPE);
            box(128, 248, -60, -66, -3, 3, ROPE);
        } else if (dir == 2) { // along +z
            box(-3, 3, -66, -60, 8, 128, ROPE);
            box(-3, 3, -60, -66, 128, 248, ROPE);
        }
        return done(id);
    }

    static ModelDefinition palm() {
        reset();
        box(-28, 28, 0, -44, -28, 28, TERRACOTTA);
        box(-32, 32, -44, -52, -32, 32, GOLD);
        box(-24, 24, -52, -54, -24, 24, hsl(6, 4, 18)); // soil
        box(-6, 6, -54, -170, -6, 6, TRUNK);
        // eight fronds: a long blade from the top of the trunk, drooping outward, seen from both sides
        for (int i = 0; i < 8; i++) {
            double a = Math.PI * 2 * i / 8 + 0.2;
            double cx = Math.cos(a), cz = Math.sin(a), px = -cz, pz = cx;
            int r = i % 2 == 0 ? 110 : 85;
            int x0 = 0, z0 = 0, y0 = -170;
            int xm = (int) (cx * r * 0.55), zm = (int) (cz * r * 0.55), ym = -186;
            int x1 = (int) (cx * r), z1 = (int) (cz * r), y1 = -128;
            int w = 16;
            int a1 = BuildChampionshipBoard.v(x0, y0, z0);
            int b1 = BuildChampionshipBoard.v((int) (xm + px * w), ym, (int) (zm + pz * w));
            int c1 = BuildChampionshipBoard.v(x1, y1, z1);
            int d1 = BuildChampionshipBoard.v((int) (xm - px * w), ym, (int) (zm - pz * w));
            for (int side : new int[]{-1, 1}) {
                BuildChampionshipBoard.facing = new double[]{0, side, 0};
                BuildChampionshipBoard.quad(a1, b1, c1, d1, side < 0 ? LEAF : LEAF_D);
            }
        }
        BuildChampionshipBoard.facing = new double[]{1, 0, 0};
        return done(PALM);
    }

    static ModelDefinition table() {
        reset();
        box(-26, 26, 0, -6, -26, 26, IRON);
        box(-5, 5, -6, -74, -5, 5, IRON);
        // an octagonal top: gold rim, black felt inlay
        int[][] rim = ngon(48, 8), felt = ngon(40, 8);
        flat(-80, rim, GOLD);
        BuildChampionshipBoard.prio = 1;
        flat(-81, felt, hsl(39, 4, 16));
        BuildChampionshipBoard.prio = 0;
        // the rim's sides
        for (int i = 0; i < 8; i++) {
            int[] p = rim[i], q = rim[(i + 1) % 8];
            int a = BuildChampionshipBoard.v(p[0], -74, p[1]), b = BuildChampionshipBoard.v(q[0], -74, q[1]);
            int c = BuildChampionshipBoard.v(q[0], -80, q[1]), d = BuildChampionshipBoard.v(p[0], -80, p[1]);
            BuildChampionshipBoard.facing = new double[]{(p[0] + q[0]) / 2.0, 0, (p[1] + q[1]) / 2.0};
            BuildChampionshipBoard.quad(a, b, c, d, GOLD_D);
        }
        BuildChampionshipBoard.facing = new double[]{1, 0, 0};
        return done(TABLE);
    }

    static ModelDefinition stool() {
        reset();
        box(-14, 14, 0, -4, -14, 14, IRON);
        box(-3, 3, -4, -46, -3, 3, IRON);
        flat(-54, ngon(20, 8), CARPET);
        box(-18, 18, -46, -54, -18, 18, GOLD_D);
        return done(STOOL);
    }

    /** a bar counter segment (1 x 1, runs along x): dark wood, a gold kick strip, a black marble top */
    static ModelDefinition bar() {
        reset();
        box(-64, 64, 0, -96, -36, 36, WOOD);
        BuildChampionshipBoard.prio = 1;
        box(-64, 64, -10, -16, -38, -36, GOLD);
        box(-64, 64, -80, -86, -38, -36, GOLD);
        BuildChampionshipBoard.prio = 0;
        box(-64, 64, -96, -104, -46, 46, MARBLE_B);
        return done(BAR);
    }

    /** the back bar (1 x 1, against the north side of its tile): shelves of coloured bottles */
    static ModelDefinition shelf() {
        reset();
        box(-64, 64, 0, -230, 34, 60, WOOD);
        short[] glass = {hsl(21, 6, 40), hsl(0, 6, 40), hsl(10, 6, 60), hsl(32, 5, 60), hsl(42, 5, 40)};
        int k = 0;
        for (int sy : new int[]{-80, -140, -200}) {
            box(-62, 62, sy, sy - 6, 4, 34, WOOD_L);
            for (int bx = -54; bx <= 50; bx += 18) {
                short g = glass[k++ % glass.length];
                box(bx, bx + 10, sy - 6, sy - 40, 12, 22, g);
                box(bx + 3, bx + 7, sy - 40, sy - 50, 15, 19, g);
            }
        }
        return done(SHELF);
    }

    /**
     * The flower-poker lane divider (round 5; the Jagex railing was taller than a player and hid the second row): a low brass
     * rail with slim black posts, 7 tiles long along +x on the north edge of its tile (the line between the two rows).
     */
    static ModelDefinition laneRail() {
        reset();
        int z = 64;
        for (int x = -64; x <= 7 * 128 - 64; x += 64) {
            box(x - 3, x + 3, 0, -46, z - 3, z + 3, IRON);
            box(x - 5, x + 5, -46, -52, z - 5, z + 5, GOLD);
        }
        box(-64, 7 * 128 - 64, -40, -46, z - 2, z + 2, GOLD);
        box(-64, 7 * 128 - 64, -18, -21, z - 2, z + 2, GOLD_D);
        return done(LANE_RAIL);
    }

    static ModelDefinition[] decor() {
        return new ModelDefinition[]{floor(FLOOR_RED, FLOOR_R), floor(FLOOR_GOLD, FLOOR_G), floor(FLOOR_WHITE, MARBLE_W),
                floor(FLOOR_BLACK, MARBLE_B), rope(ROPE_X, 1), rope(ROPE_POST, 0), rope(ROPE_Z, 2), palm(), table(), stool(),
                bar(), shelf(), laneRail()};
    }

    public static void main(String[] args) throws Exception {
        File out = new File(args[1]);
        out.mkdirs();
        java.util.List<ModelDefinition> all = new java.util.ArrayList<>(java.util.List.of(mines(), dice()));
        all.addAll(java.util.List.of(decor()));
        ModelDefinition[] models = all.toArray(new ModelDefinition[0]);
        for (ModelDefinition m : models) {
            System.out.println("model " + m.id + ": " + m.vertexCount + " vertices, " + m.faceCount + " faces");
            if (args[0].equals("preview")) {
                for (double[] view : new double[][]{{0, -25}, {30, -25}, {180, -25}})
                    ImageIO.write(BuildChampionshipBoard.preview(m, new HashMap<>(), view[0], view[1]), "png",
                            new File(out, "machine_" + m.id + "_" + (int) view[0] + ".png"));
            } else if (args[0].equals("export")) {
                Files.write(new File(out, "model_" + m.id + ".dat").toPath(), ModelType3Encoder.encode(m));
            }
        }
    }
}
