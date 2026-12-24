package com.antigem.chessbot.core;

/** Final answer shown to the user for one analysed position. */
public final class MoveInfo {
    public String fen;
    public String uci;          // e.g. g1f3 or e7e8q
    public String san;          // e.g. Nf3, O-O, exd8=Q+
    public String from;         // e1
    public String to;           // g1
    public String promotion;    // "", "q", "r", "b", "n"
    public String scoreText;    // "+0.35", "-1.20", "M4"
    public boolean mate;
    public int mateIn;          // positive = we mate, negative = opponent mates
    public int cp;              // centipawns, side-to-move (user) point of view
    public int depth;
    public String pvSan = "";   // best line in SAN
    public String pvUci = "";
    public long thinkMs;
    public boolean userIsWhite;
    public boolean bottomIsWhite;
    public String gameOverText; // non-null if the position is already over (no move)
}
