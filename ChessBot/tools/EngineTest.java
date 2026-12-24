import com.antigem.chessbot.core.*;
import java.io.File;
public class EngineTest {
  public static void main(String[] a) throws Exception {
    StockfishEngine e = new StockfishEngine();
    e.start(new File("/data/user/0/ai.antigem/files/usr/tmp/sf16/stockfish/stockfish-android-armv8"), null);
    String[] fens = {
      "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
      "r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 3 3",
      "6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1"
    };
    for (String fen : fens) {
      StockfishEngine.RawResult r = e.analyze(fen, 400);
      MoveInfo m = ChessRules.decodeBestMove(fen, fen.contains(" w "), r.bestMove, r.mate, r.mateIn, r.cp, r.depth, r.pvUci, r.thinkMs);
      System.out.println("best=" + r.bestMove + " depth=" + r.depth + " cp=" + r.cp + " mate=" + r.mate + "/" + r.mateIn
        + " pv=" + r.pvUci + " | SAN=" + (m == null ? "INVALID" : m.san + " from=" + m.from + " to=" + m.to + " score=" + m.scoreText + " pvSan=" + m.pvSan));
    }
    e.stop();
  }
}
