import com.antigem.chessbot.core.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
public class Quick {
  static PixelImage load(String path) throws Exception {
    BufferedImage bi = ImageIO.read(new File(path));
    return new PixelImage(bi.getWidth(), bi.getHeight(), bi.getRGB(0,0,bi.getWidth(),bi.getHeight(),null,0,bi.getWidth()));
  }
  public static void main(String[] a) throws Exception {
    PixelImage start = load("tools/testdata/cc_brown_start.png");
    BoardRect r0 = BoardDetector.locate(start);
    PieceClassifier pc = new PieceClassifier();
    System.out.println(pc.bootstrap(start, r0).ok + " rect=" + r0);
    byte[] blob = pc.exportBytes();
    PieceClassifier pc2 = new PieceClassifier();
    System.out.println("import=" + pc2.importBytes(blob) + " bytes=" + blob.length);
    pc = pc2;
    PixelImage img = load("tools/testdata/cc_brown_pos2.png");
    BoardRect r = BoardDetector.locate(img);
    System.out.println("rect=" + r);
    PieceClassifier.Classification c = pc.classify(img, r);
    for (int i=0;i<8;i++) { StringBuilder sb=new StringBuilder(); for(int j=0;j<8;j++) sb.append(c.grid[i][j]); System.out.println("screen "+sb); }
    char[][] ch = FenBuilder.toChessGrid(c.grid, false);
    for (int i=0;i<8;i++) { StringBuilder sb=new StringBuilder(); for(int j=0;j<8;j++) sb.append(ch[i][j]); System.out.println("chess  "+sb); }
    char[][] tr = FenBuilder.toChessGrid(c.grid, true);
    for (int i=0;i<8;i++) { StringBuilder sb=new StringBuilder(); for(int j=0;j<8;j++) sb.append(tr[i][j]); System.out.println("as-if-white-bottom "+sb); }
  }
}
