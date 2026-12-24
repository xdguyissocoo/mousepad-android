import com.antigem.chessbot.core.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
public class Quick2 {
  static PixelImage load(String path) throws Exception {
    BufferedImage bi = ImageIO.read(new File(path));
    return new PixelImage(bi.getWidth(), bi.getHeight(), bi.getRGB(0,0,bi.getWidth(),bi.getHeight(),null,0,bi.getWidth()));
  }
  public static void main(String[] a) throws Exception {
    String theme = a[0], file = a[1];
    int row = Integer.parseInt(a[2]), col = Integer.parseInt(a[3]);
    PixelImage start = load("tools/testdata/" + theme + "_start.png");
    BoardRect r0 = BoardDetector.locate(start);
    PieceClassifier pc = new PieceClassifier();
    System.out.println(pc.bootstrap(start, r0).ok + " rect=" + r0);
    PixelImage img = load("tools/testdata/" + file);
    BoardRect r = BoardDetector.locate(img);
    System.out.println(pc.debugCosts(img, r, row, col));
  }
}
