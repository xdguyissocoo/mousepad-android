import com.github.bhlangonijr.chesslib.*;
import com.github.bhlangonijr.chesslib.move.*;
import java.util.*;
public class PvDbg3 {
  static class S extends MoveList { static String of(Board b, Move m) throws Exception { return encodeToSan(b,m); } }
  public static void main(String[] a) throws Exception {
    String fen="rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1";
    String pvUci="e7e5 g1f3 b8c6";
    Board board = new Board(); board.loadFromFen(fen); board.setSideToMove(Side.BLACK);
    String[] parts = pvUci.trim().split("\\s+");
    StringBuilder sb = new StringBuilder(); int n = 0;
    for (String u : parts) {
      if (n >= 6) break;
      if (u.length() < 4) break;
      Move chosen = null;
      for (Move m : board.legalMoves()) { if (m.toString().equals(u)) { chosen = m; break; } }
      System.out.println("u="+u+" chosen="+chosen);
      if (chosen == null) break;
      String san = S.of(board, chosen);
      if (sb.length() > 0) sb.append(' ');
      sb.append(san);
      board.doMove(chosen); n++;
    }
    System.out.println("result=["+sb+"]");
  }
}
