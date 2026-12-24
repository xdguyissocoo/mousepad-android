import com.antigem.chessbot.core.*;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class ColorStats {
  static PixelImage load(String p) throws Exception {
    BufferedImage bi=ImageIO.read(new File(p));
    return new PixelImage(bi.getWidth(), bi.getHeight(), bi.getRGB(0,0,bi.getWidth(),bi.getHeight(),null,0,bi.getWidth()));
  }
  static char[][] parse(String fen) {
    char[][] g=new char[8][8]; String[] rows=fen.split(" ")[0].split("/");
    for (int r=0;r<8;r++){int c=0; for(char ch:rows[r].toCharArray()){ if(Character.isDigit(ch)){for(int k=0;k<ch-'0';k++)g[r][c++]='.';} else g[r][c++]=ch; }} return g;
  }
  public static void main(String[] a) throws Exception {
    String dir="tools/testdata";
    List<String[]> rows=Files.readAllLines(Paths.get(dir,"manifest.tsv")).stream().filter(s->!s.trim().isEmpty()).map(s->s.split("\t")).collect(java.util.stream.Collectors.toList());
    Map<String,List<Float>> w=new HashMap<>(), b=new HashMap<>();
    int tw=0, tb=0, fw=0, fb=0;
    for(String[] m:rows){
      PixelImage img=load(dir+"/"+m[0]);
      BoardRect r=new BoardRect(Integer.parseInt(m[3]),Integer.parseInt(m[4]),Integer.parseInt(m[5]),0);
      char[][] chess=parse(m[7]); boolean bw="1".equals(m[6]);
      String theme=m[1];
      w.computeIfAbsent(theme,k->new ArrayList<>()); b.computeIfAbsent(theme,k->new ArrayList<>());
      for(int rr=0;rr<8;rr++)for(int cc=0;cc<8;cc++){
        char ch=chess[rr][cc]; if(ch=='.')continue;
        int sr = bw ? rr : 7-rr, sc = bw ? cc : 7-cc;
        SquareSampler.Tile t=SquareSampler.sample(img,r,sr,sc);
        boolean isW=Character.isUpperCase(ch);
        if(isW){w.get(theme).add(t.colorScore); tw++;} else {b.get(theme).add(t.colorScore); tb++;}
        if((isW && t.colorScore < -5) || (!isW && t.colorScore > -5))
          System.out.printf("OUTLIER %-24s %c%s score=%6.1f p75=%6.1f bf=%.2f bg=%.0f delta=%.0f mass=%.2f%n", m[0], ch, (char)('a'+cc)+""+(8-rr), t.colorScore, t.p75diff, t.brightFrac, t.bgLum, t.delta, t.fgMass);
      }
    }
    for(String theme:w.keySet()){
      List<Float> wl=w.get(theme), bl=b.get(theme);
      Collections.sort(wl); Collections.sort(bl);
      System.out.printf(Locale.US,"%-13s W min=%7.1f p05=%7.1f | B p95=%7.1f max=%7.1f | gap=%.1f%n",theme,wl.get(0),wl.get((int)(0.05*wl.size())),bl.get((int)(0.95*(bl.size()-1))),bl.get(bl.size()-1),wl.get(0)-bl.get(bl.size()-1));
    }
    List<Float> allW=new ArrayList<>(), allB=new ArrayList<>();
    for(List<Float> l:w.values())allW.addAll(l); for(List<Float> l:b.values())allB.addAll(l);
    for(float thr=-80;thr<=60;thr+=10){
      int e=0; for(float v:allW) if(v<=thr)e++; for(float v:allB) if(v>thr)e++;
      System.out.printf("thr=%5.0f errors=%d/%d (%.2f%%)%n",thr,e,allW.size()+allB.size(),100.0*e/(allW.size()+allB.size()));
    }
  }
}
