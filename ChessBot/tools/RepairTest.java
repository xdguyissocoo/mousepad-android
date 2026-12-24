import com.antigem.chessbot.core.*;
import java.util.*;
public class RepairTest {
  public static void main(String[] a) {
    String base="rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1";
    char[][] g=parse(base.split(" ")[0]); float[] c=new float[64]; Arrays.fill(c,0.2f);
    // corrupt black king to Q, make white pawn on e4 into P b4, add stray white king on d5
    char[][] s=FenBuilder.toChessGrid(g,true); // inverted for white bottom screen
    // work in screen coords: white bottom
    char[][] screen=toScreen(base.split(" ")[0]);
    screen[7][4]='R'; // white king -> R
    c[7*8+4]=1.5f;
    c[4*8+4]=1.8f;
    screen[4][4]='K'; // extra king
    long t=System.currentTimeMillis();
    ChessRules.RepairResult r=ChessRules.repairScreenGrid(screen,c,true,false);
    System.out.println("e1="+r.grid[7][4]+" e4="+r.grid[4][4]); System.out.println("valid="+r.status.valid+" repairs="+r.repairs+" fen="+r.fen+" ms="+(System.currentTimeMillis()-t));
  }
  static char[][] parse(String f) {
    char[][] g=new char[8][8]; String[] rows=f.split("/");
    for(int r=0;r<8;r++){int col=0;for(char ch:rows[r].toCharArray()){if(Character.isDigit(ch)){for(int k=0;k<ch-'0';k++)g[r][col++]='.';}else g[r][col++]=ch;}}return g;
  }
  static char[][] toScreen(String f) {
    char[][] c=parse(f); char[][] s=new char[8][8];
    for(int r=0;r<8;r++)for(int col=0;col<8;col++)s[7-r][7-col]=c[r][col];
    return s;
  }
}
