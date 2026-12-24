import com.github.bhlangonijr.chesslib.*;
import com.github.bhlangonijr.chesslib.move.*;
public class PvDbg4 {
  public static void main(String[] a) throws Exception {
    String fen="rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1";
    Board b=new Board(); b.loadFromFen(fen);
    System.out.println("after load fen="+b.getFen()+" side="+b.getSideToMove()+" e7="+b.getPiece(Square.E7));
    b.setSideToMove(Side.BLACK);
    System.out.println("after set fen="+b.getFen()+" side="+b.getSideToMove()+" e7="+b.getPiece(Square.E7));
    for(Move m:b.legalMoves()) if(m.toString().equals("e7e5")) {
      System.out.println("m="+m+" from="+m.getFrom()+" to="+m.getTo()+" promo="+m.getPromotion());
      b.doMove(m); System.out.println("OK "+b.getFen());
    }
  }
}
