import com.antigem.chessbot.core.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public class VisionTest {
    static PixelImage load(String path) throws Exception {
        BufferedImage bi = ImageIO.read(new File(path));
        int w = bi.getWidth(), h = bi.getHeight();
        int[] px = bi.getRGB(0, 0, w, h, null, 0, w);
        return new PixelImage(w, h, px);
    }

    static char[][] parsePlacement(String fen) {
        char[][] g = new char[8][8];
        String[] rows = fen.split(" ")[0].split("/");
        for (int r = 0; r < 8; r++) {
            int c = 0;
            for (char ch : rows[r].toCharArray()) {
                if (Character.isDigit(ch)) { for (int k = 0; k < ch - '0'; k++) g[r][c++] = '.'; }
                else g[r][c++] = ch;
            }
        }
        return g;
    }

    static int diff(char[][] a, char[][] b) {
        int n = 0;
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) if (a[r][c] != b[r][c]) n++;
        return n;
    }

    public static void main(String[] args) throws Exception {
        String dir = args[0];
        List<String[]> rows = Files.readAllLines(Paths.get(dir, "manifest.tsv")).stream()
                .filter(s -> !s.trim().isEmpty()).map(s -> s.split("\t")).collect(java.util.stream.Collectors.toList());
        Map<String, PixelImage> imgs = new HashMap<>();
        Map<String, String[]> meta = new HashMap<>();
        Map<String, PieceClassifier> cal = new HashMap<>();
        int total = 0, totalSquaresWrong = 0, totalImagesPerfect = 0, invalidFens = 0;
        long tBootstrap = 0, tClassify = 0; int nBoot = 0, nClass = 0;
        for (String[] m : rows) {
            imgs.put(m[0], load(dir + "/" + m[0]));
            meta.put(m[0], m);
        }
        for (String[] m : rows) {
            String fn = m[0], theme = m[1], kind = m[2];
            int tl = Integer.parseInt(m[3]), tt = Integer.parseInt(m[4]), ts = Integer.parseInt(m[5]);
            PixelImage img = imgs.get(fn);
            if ("start".equals(kind)) {
                long t0 = System.currentTimeMillis();
                BoardRect r = BoardDetector.locate(img);
                long t1 = System.currentTimeMillis();
                String det = r == null ? "NONE" : String.format("%.1f,%.1f s=%.1f score=%.0f", r.left, r.top, r.side, r.score);
                System.out.printf("[%s] %s truth=(%d,%d,s=%d) detected=%s (%dms)%n", theme, fn, tl, tt, ts, det, t1 - t0);
                if (r == null) { System.out.println("  DETECT FAIL"); continue; }
                PieceClassifier pc = new PieceClassifier();
                long b0 = System.currentTimeMillis();
                PieceClassifier.BootstrapResult br = pc.bootstrap(img, r);
                long b1 = System.currentTimeMillis();
                tBootstrap += b1 - b0; nBoot++;
                System.out.printf("  bootstrap ok=%s bottomWhite=%s reason=%s (%dms) boardErr=(%.1f,%.1f,%.1f)%n",
                        br.ok, br.bottomIsWhite, br.reason, b1 - b0, r.left - tl, r.top - tt, r.side - ts);
                if (!br.ok && System.getProperty("chessbot.fallback") != null) {
                    BoardRect truth = new BoardRect(tl, tt, ts, 0);
                    br = pc.bootstrap(img, truth);
                    System.out.println("  fallback bootstrap ok=" + br.ok + " reason=" + br.reason);
                }
                if (br.ok) {
                    cal.put(theme, pc);
                    byte[] blob = pc.exportBytes();
                    PieceClassifier pc2 = new PieceClassifier();
                    boolean imp = pc2.importBytes(blob);
                    if (!imp) System.out.println("  SERIALIZATION FAIL");
                    else cal.put(theme, pc2);
                }
            }
        }
        for (String[] m : rows) {
            String fn = m[0], theme = m[1], kind = m[2];
            if ("start".equals(kind)) continue;
            int tl = Integer.parseInt(m[3]), tt = Integer.parseInt(m[4]), ts = Integer.parseInt(m[5]);
            boolean bottomWhite = "1".equals(m[6]);
            String truthFen = m[7];
            PieceClassifier pc = cal.get(theme);
            PixelImage img = imgs.get(fn);
            if (pc == null) { System.out.println("[" + theme + "] " + fn + " NO CALIBRATION"); total++; continue; }
            BoardRect r = BoardDetector.locate(img);
            if (r == null) { System.out.println("[" + theme + "] " + fn + " DETECT FAIL"); total++; continue; }
            long t0 = System.nanoTime();
            PieceClassifier.Classification c = pc.classify(img, r);
            long t1 = System.nanoTime();
            tClassify += (t1 - t0) / 1000000; nClass++;
            char[][] got = FenBuilder.toChessGrid(c.grid, bottomWhite);
            char[][] exp = parsePlacement(truthFen);
            int wrong = diff(got, exp);
            total++; totalSquaresWrong += wrong; if (wrong == 0) totalImagesPerfect++;
            String side = truthFen.split(" ")[1];
            String fen = FenBuilder.buildFen(got, "w".equals(side));
            String err = FenBuilder.placementError(got);
            boolean detBad = Math.abs(r.left - tl) > 6 || Math.abs(r.top - tt) > 6 || Math.abs(r.side - ts) > 6;
            System.out.printf("[%s] %s wrong=%d occ=%d lowConf=%d avg=%.3f max=%.3f cls=%dms boardErr=(%.1f,%.1f,%.1f)%s%s%n",
                    theme, fn, wrong, c.occupied, c.lowConfidence, c.avgCost, c.maxCost, (t1 - t0) / 1000000,
                    r.left - tl, r.top - tt, r.side - ts, detBad ? "  BOARD_OFF" : "", err != null ? "  INVALID:" + err : "");
            if (wrong > 0) {
                StringBuilder sb = new StringBuilder();
                for (int rr = 0; rr < 8; rr++) for (int cc = 0; cc < 8; cc++) if (got[rr][cc] != exp[rr][cc])
                    sb.append(" ").append((char) ('a' + cc)).append(8 - rr).append(":").append(exp[rr][cc]).append("->").append(got[rr][cc]);
                System.out.println("    diffs:" + sb);
                if (System.getProperty("chessbot.debug") != null) System.out.println("    debug: " + c.debug);
            }
            if (err == null) {
                ChessRules.PositionStatus ps = ChessRules.validate(fen, "w".equals(side));
                if (!ps.valid) { invalidFens++; System.out.println("    FEN invalid: " + fen + " :: " + ps.error); }
            }
        }
        System.out.printf(Locale.US, "SUMMARY images perfect %d/%d, squares wrong %d/%d (%.2f%%), invalidFens=%d, avgBootstrap=%dms, avgClassify=%dms%n",
                totalImagesPerfect, total, totalSquaresWrong, total * 64, 100.0 * (total * 64 - totalSquaresWrong) / (total * 64),
                invalidFens, nBoot > 0 ? tBootstrap / nBoot : 0, nClass > 0 ? tClassify / nClass : 0);
    }
}
