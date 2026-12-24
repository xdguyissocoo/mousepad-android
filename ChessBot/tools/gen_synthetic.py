#!/usr/bin/env python3
"""Generates realistic synthetic phone screenshots of chess apps for offline vision tests."""
import json, os, random, sys, io
import chess
import chess.pgn
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.abspath(__file__))
PIECES = "/data/user/0/ai.antigem/files/usr/tmp/pieces"
OUT = os.path.join(ROOT, "testdata")
os.makedirs(OUT, exist_ok=True)

PICS = "KQRBNP"
def load_pieces(set_name, size):
    d = {}
    for color in "wb":
        for p in PICS:
            im = Image.open(os.path.join(PIECES, set_name, color + p + ".png")).convert("RGBA")
            if im.size != (size, size):
                im = im.resize((size, size), Image.LANCZOS)
            d[color + p] = im
    return d

def hexrgb(h):
    h = h.lstrip('#'); return tuple(int(h[i:i+2], 16) for i in (0, 2, 4))

def blend(c1, c2, a):
    return tuple(int(round(c1[i] * (1 - a) + c2[i] * a)) for i in range(3))

def square_to_screen(sq, bottom_white):
    f = chess.square_file(sq); r = chess.square_rank(sq)  # r 0..7 (rank1..8)
    if bottom_white:
        return (8 - r - 1, f)
    return (r, 7 - f)

def render(board, set_name, light, dark, bottom_white, width=1080, height=2400,
           side=None, left=None, top=None, last_move=None, highlight=True,
           ui_bg="#312E2B", coords=True, style="dark", select_sq=None, check_sq=None,
           eval_bar=False, noise=0.0):
    rng = random.Random(hash((board.fen(), set_name, width)) & 0xffffffff)
    cell = side // 8
    side = cell * 8
    img = Image.new("RGB", (width, height), hexrgb(ui_bg))
    dr = ImageDraw.Draw(img, "RGBA")
    # phone/app chrome
    dr.rectangle([0, 0, width, 90], fill=(0, 0, 0, 255) if style == "dark" else (245, 246, 248, 255))
    dr.text((36, 36), "9:41", fill=(255, 255, 255, 230) if style == "dark" else (30, 30, 30, 255))
    # top player bar
    dr.rounded_rectangle([40, top - 150, width - 40, top - 34], radius=18,
                         fill=(38, 36, 33, 255) if style == "dark" else (255, 255, 255, 255))
    dr.ellipse([64, top - 130, 144, top - 50], fill=(88, 101, 242, 255))
    dr.text((165, top - 110), "Opponent  (1842)", fill=(230, 230, 230, 255) if style == "dark" else (30, 30, 30, 255))
    dr.rounded_rectangle([width - 190, top - 120, width - 64, top - 62], radius=10, fill=(70, 68, 64, 255) if style == "dark" else (230, 232, 236, 255))
    # bottom player bar
    by = top + side + 34
    dr.rounded_rectangle([40, by, width - 40, by + 116], radius=18,
                         fill=(38, 36, 33, 255) if style == "dark" else (255, 255, 255, 255))
    dr.ellipse([64, by + 18, 144, by + 98], fill=(129, 182, 76, 255))
    dr.text((165, by + 40), "You  (1200)", fill=(230, 230, 230, 255) if style == "dark" else (30, 30, 30, 255))
    dr.rounded_rectangle([width - 190, by + 28, width - 64, by + 86], radius=10, fill=(70, 68, 64, 255) if style == "dark" else (230, 232, 236, 255))
    # lower action bar
    ay = min(height - 170, by + 190)
    for i in range(5):
        cx = 108 + i * 216
        dr.ellipse([cx - 34, ay, cx + 34, ay + 68], fill=(54, 52, 48, 255) if style == "dark" else (235, 237, 242, 255))

    lc, dc = hexrgb(light), hexrgb(dark)
    hl = (255, 255, 51)

    # board shadow
    dr.rounded_rectangle([left - 6, top - 6, left + side + 6, top + side + 6], radius=6, fill=(0, 0, 0, 70))
    for r in range(8):
        for c in range(8):
            base = lc if ((r + c) % 2 == 0) else dc
            if highlight and last_move:
                a = chess.square(chess.square_file(last_move.from_square), chess.square_rank(last_move.from_square))
                b = chess.square(chess.square_file(last_move.to_square), chess.square_rank(last_move.to_square))
                if (r, c) in (square_to_screen(a, bottom_white), square_to_screen(b, bottom_white)):
                    base = blend(base, hl, 0.42)
            if select_sq is not None and (r, c) == square_to_screen(select_sq, bottom_white):
                base = blend(base, (255, 255, 51), 0.50)
            x0, y0 = left + c * cell, top + r * cell
            dr.rectangle([x0, y0, x0 + cell + 1, y0 + cell + 1], fill=base + (255,))
            # check square radial red (drawn after pieces below, keep simple glow)
    # pieces
    pieces = load_pieces(set_name, max(48, int(round(cell * 1.0))))
    for r in range(8):
        for c in range(8):
            file = c if bottom_white else 7 - c
            rank = (8 - r) if bottom_white else (r + 1)
            p = board.piece_at(chess.square(file, rank - 1))
            if p is None: continue
            key = ("w" if p.color == chess.WHITE else "b") + p.symbol().upper()
            im = pieces[key]
            # chess.com-style pieces fill the full cell; wiki pieces have their own padding
            x0 = left + c * cell; y0 = top + r * cell
            img.paste(im, (x0, y0), im)
    # check glow
    if check_sq is not None:
        cr, cc = square_to_screen(check_sq, bottom_white)
        cx = left + cc * cell + cell // 2; cy = top + cr * cell + cell // 2
        for rad, alpha in [(cell // 2, 60), (int(cell * 0.38), 90), (int(cell * 0.25), 130)]:
            dr.ellipse([cx - rad, cy - rad, cx + rad, cy + rad], fill=(255, 40, 40, alpha), outline=None)
    # coordinates (chess.com style)
    if coords:
        fnt_col = tuple(int(v) for v in blend(lc, dc, 0.35))
        for i in range(8):
            # files on bottom row, every other column gets contrasting color
            c = i
            col = lc if ((7 + c) % 2 == 1) else dc
            txtcol = dc if ((7 + c) % 2 == 1) else lc
            dr.text((left + c * cell + cell - 17, top + 7 * cell + cell - 22), "abcdefgh"[c if bottom_white else 7 - c], fill=txtcol + (255,))
            r = i
            colr = lc if ((r + 0) % 2 == 1) else dc
            txtcolr = dc if ((r + 0) % 2 == 1) else lc
            dr.text((left + 7, top + r * cell + 6), str(8 - r if bottom_white else r + 1), fill=txtcolr + (255,))
    if eval_bar:
        dr.rectangle([8, top, 30, top + side], fill=(240, 240, 240, 255))
        dr.rectangle([8, top + int(side * 0.45), 30, top + side], fill=(45, 45, 45, 255))
    if noise > 0:
        # light sensor noise
        px = img.load()
        for _ in range(int(width * height * noise * 0.03)):
            x = rng.randrange(width); y = rng.randrange(height)
            r0, g0, b0 = px[x, y]
            d = rng.randint(-noise, noise)
            px[x, y] = (max(0, min(255, r0 + d)), max(0, min(255, g0 + d)), max(0, min(255, b0 + d)))
    return img

THEMES = {
    "cc_green": dict(set="cc_neo", light="#EBECD0", dark="#739552", ui_bg="#312E2B", style="dark", piece_scale=1.0),
    "cc_brown": dict(set="cc_classic", light="#F0D9B5", dark="#B58863", ui_bg="#312E2B", style="dark", piece_scale=1.0),
    "wiki_brown": dict(set="wikipedia", light="#F0D9B5", dark="#B58863", ui_bg="#161512", style="dark", piece_scale=0.94),
    "wiki_blue": dict(set="wikipedia", light="#DEE3E6", dark="#8CA2AD", ui_bg="#161512", style="dark", piece_scale=0.94),
    "alpha_green": dict(set="alpha", light="#E8EDD0", dark="#7A9B57", ui_bg="#262421", style="dark", piece_scale=0.95),
    "uscf_gray": dict(set="uscf", light="#D9D9D9", dark="#8A8A8A", ui_bg="#222426", style="dark", piece_scale=0.95),
}

def random_positions(n, seed=7):
    rng = random.Random(seed)
    out = []
    for g in range(n):
        game = chess.pgn.Game()
        board = game.board()
        moves = []
        # random legal opening-ish playout up to 30-90 plies, occasionally stop
        plies = rng.randint(8, 110)
        for i in range(plies):
            legal = list(board.legal_moves)
            if not legal: break
            # prefer captures/checks sometimes for realistic busy positions
            mv = rng.choice(legal)
            moves.append(mv)
            board.push(mv)
        if board.is_game_over(): board.pop()
        out.append((board.copy(stack=False), moves[-1] if moves else None))
    return out

def main():
    labels = {}
    positions = random_positions(10)
    for theme, cfg in THEMES.items():
        # starting position
        b = chess.Board()
        side = 1000 if theme not in ("wiki_brown", "alpha_green") else 920
        side = side // 8 * 8
        left = (1080 - side) // 2
        top = 560
        if theme == "cc_green":  # variant with smaller board and a different offset
            im = render(b, cfg["set"], cfg["light"], cfg["dark"], True, side=side, left=left, top=top,
                        ui_bg=cfg["ui_bg"], style=cfg["style"])
        else:
            im = render(b, cfg["set"], cfg["light"], cfg["dark"], True, side=side, left=left, top=top,
                        ui_bg=cfg["ui_bg"], style=cfg["style"])
        fn = f"{theme}_start.png"; im.save(os.path.join(OUT, fn))
        labels[fn] = dict(theme=theme, fen=b.fen(), board=[left, top, side], bottom_white=True, start=True)
        # midgame positions
        for i, (board, last) in enumerate(positions):
            bottom_white = (i % 3 != 2)  # mostly white at bottom, every third flipped
            # random board placement / size
            side = [1000, 976, 952, 1000][i % 4]
            left = (1080 - side) // 2
            if i % 4 == 1: left = max(8, left - 12)
            top = [520, 600, 660, 560][i % 4]
            if top + side > 2300: top = 2300 - side
            # last move highlight: only if last move made by side that just moved; fine
            im = render(board, cfg["set"], cfg["light"], cfg["dark"], bottom_white,
                        width=1080, height=2400, side=side, left=left, top=top,
                        last_move=last, highlight=(i % 2 == 0), ui_bg=cfg["ui_bg"], style=cfg["style"],
                        coords=True, eval_bar=(i % 5 == 0), noise=0)
            fn = f"{theme}_pos{i}.png"; im.save(os.path.join(OUT, fn))
            labels[fn] = dict(theme=theme, fen=board.fen(), board=[left, top, side], bottom_white=bottom_white,
                              start=False, last_move=last.uci() if last else None)
    with open(os.path.join(OUT, "labels.json"), "w") as f:
        json.dump(labels, f, indent=1)
    with open(os.path.join(OUT, "manifest.tsv"), "w") as f:
        for fn, m in labels.items():
            f.write("\t".join([fn, m["theme"], "start" if m["start"] else "pos", *map(str, m["board"]),
                                "1" if m["bottom_white"] else "0", m["fen"], m.get("last_move") or "-"]) + "\n")
    print("generated", len(labels), "images in", OUT)

if __name__ == "__main__":
    main()
