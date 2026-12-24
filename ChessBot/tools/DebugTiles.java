import com.antigem.chessbot.core.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class DebugTiles {
  public static void main(String[] a) throws Exception {
    String dir = "tools/testdata";
    for (String[] m : Files.readAllLines(Paths.get(dir, "manifest.tsv")).stream().map(s->s.split("\t")).collect(java.util.stream.Collectors.toList())) {
      if (!m[2].equals("start")) continue;
      BufferedImage bi = ImageIO.read(new File(dir + "/" + m[0]));
      PixelImage img = new PixelImage(bi.getWidth(), bi.getHeight(), bi.getRGB(0,0,bi.getWidth(),bi.getHeight(),null,0,bi.getWidth()));
      BoardRect r = new BoardRect(Integer.parseInt(m[3]), Integer.parseInt(m[4]), Integer.parseInt(m[5]), 0);
      System.out.println("== " + m[1]);
      float[][] stats = new float[64][3];
      for (int row=0; row<8; row++) {
        StringBuilder sb = new StringBuilder();
        for (int col=0; col<8; col++) {
          SquareSampler.Tile t = SquareSampler.sample(img, r, row, col);
          stats[row*8+col] = new float[]{t.fgMass, t.delta, t.fgLum};
          sb.append(String.format("%s[%d] m=%.2f d=%+.0f bg=%.0f fg=%.0f | ", (row<2?"b":(row>5?"w":".")), (row+col)&1, t.fgMass, t.delta, t.bgLum, t.fgLum));
        }
        System.out.println(sb);
      }
      for (int p=0;p<2;p++) {
        float wd=0; int wn=0, bd=0, bn=0;
        for (int row : new int[]{0,1}) for (int col=0; col<8; col++) if (((row+col)&1)==p) { bd += stats[row*8+col][1]; bn++; }
        for (int row : new int[]{6,7}) for (int col=0; col<8; col++) if (((row+col)&1)==p) { wd += stats[row*8+col][1]; wn++; }
        System.out.println("  parity " + p + ": blackDelta=" + (bd/bn) + " whiteDelta=" + (wd/wn));
      }
    }
  }
}
