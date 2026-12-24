package com.antigem.chessbot.core;

/** Location of the 8x8 chess board on the captured screen, in capture pixels. */
public final class BoardRect {
    public final double left;
    public final double top;
    public final double side;
    public final double score;

    public BoardRect(double left, double top, double side, double score) {
        this.left = left;
        this.top = top;
        this.side = side;
        this.score = score;
    }

    public double cell() { return side / 8.0; }
    public double centerX(int col) { return left + (col + 0.5) * cell(); }
    public double centerY(int row) { return top + (row + 0.5) * cell(); }
    public int right() { return (int) Math.round(left + side); }
    public int bottom() { return (int) Math.round(top + side); }
    public int leftInt() { return (int) Math.round(left); }
    public int topInt() { return (int) Math.round(top); }

    @Override public String toString() {
        return "BoardRect(" + left + "," + top + " side=" + side + " score=" + score + ")";
    }
}
