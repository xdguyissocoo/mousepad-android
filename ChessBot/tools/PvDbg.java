import com.github.bhlangonijr.chesslib.*;
import com.github.bhlangonijr.chesslib.move.*;
import com.antigem.chessbot.core.*;
public class PvDbg {
  public static void main(String[] a) throws Exception {
    String fen="rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1";
    System.out.println("formatPv=["+ChessRules.formatPv(fen,false,"e7e5 g1f3",6)+"]");
    Board b=new Board(); b.loadFromFen(fen); b.setSideToMove(Side.BLACK);
    for(Move m:b.legalMoves()) if(m.toString().equals("e7e5")) {
      System.out.println("move="+m+" san="+com.antigem.chessbot.core.ChessRules.decodeBestMove(fen,false,"e7e5",false,0,0,1,"e7e5 g1f3",100).pvSan);
      b.doMove(m); System.out.println("after "+b.getFen());
    }
  }
}
