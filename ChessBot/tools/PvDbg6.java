import com.github.bhlangonijr.chesslib.*;
import com.github.bhlangonijr.chesslib.move.*;
public class PvDbg6 {
  static class S extends MoveList { static String of(Board b, Move m) throws Exception { return encodeToSan(b,m); } }
  public static void main(String[] a) throws Exception {
    String fen="rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1";
    Board b=new Board(); b.loadFromFen(fen); b.setSideToMove(Side.BLACK);
    for(Move m:b.legalMoves()) if(m.toString().equals("e7e5")) {
      System.out.println("san="+S.of(b,m));
      Board c=new Board(); c.loadFromFen(fen); c.setSideToMove(Side.BLACK);
      c.doMove(m); System.out.println("OK "+c.getFen());
    }
  }
}
