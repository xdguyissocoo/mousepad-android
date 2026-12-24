import com.antigem.chessbot.core.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class DetTest {
  public static void main(String[] a) throws Exception {
    String dir = a.length > 0 ? a[0] : "tools/testdata";
    List<String[]> rows = Files.readAllLines(Paths.get(dir, "manifest.tsv")).stream().filter(s -> !s.trim().isEmpty()).map(s -> s.split("\t")).collect(java.util.stream.Collectors.toList());
    int n = 0, bad = 0, fail = 0; long ms = 0;
    for (String[] m : rows) {
      BufferedImage bi = ImageIO.read(new File(dir + "/" + m[0]));
      PixelImage img = new PixelImage(bi.getWidth(), bi.getHeight(), bi.getRGB(0, 0, bi.getWidth(), bi.getHeight(), null, 0, bi.getWidth()));
      int tl = Integer.parseInt(m[3]), tt = Integer.parseInt(m[4]), ts = Integer.parseInt(m[5]);
      long t0 = System.currentTimeMillis();
      BoardRect r = BoardDetector.locate(img);
      long dt = System.currentTimeMillis() - t0; ms += dt; n++;
      if (r == null) { fail++; System.out.println("FAIL " + m[0] + " truth=(" + tl + "," + tt + "," + ts + ") " + dt + "ms"); continue; }
      double ex = r.left - tl, ey = r.top - tt, es = r.side - ts;
      boolean ok = Math.abs(ex) <= 1.5 && Math.abs(ey) <= 1.5 && Math.abs(es) <= 1.5;
      if (!ok) bad++;
      System.out.printf(Locale.US, "%s %-28s truth=(%d,%d,%d) got=(%.1f,%.1f,%.1f) err=(%+.1f,%+.1f,%+.1f) score=%.0f %dms%n",
          ok ? "ok  " : "BAD ", m[0], tl, tt, ts, r.left, r.top, r.side, ex, ey, es, r.score, dt);
    }
    System.out.printf(Locale.US, "DET SUMMARY: %d images, ok=%d bad=%d fail=%d, avg=%dms%n", n, n - bad - fail, bad, fail, ms / n);
  }
}
