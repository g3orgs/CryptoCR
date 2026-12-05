"""Render the Material 3 inspired CryptoQR Android proposal as ordinary PNGs."""

from pathlib import Path
from PIL import Image, ImageDraw, ImageFont


HERE = Path(__file__).resolve().parent
W, H = 720, 1500
FONT = "/usr/share/fonts/truetype/liberation/LiberationSans-Regular.ttf"
BOLD = "/usr/share/fonts/truetype/liberation/LiberationSans-Bold.ttf"

BG = "#F8F7FD"
SURFACE = "#FFFFFF"
TEXT = "#211E29"
MUTED = "#686473"
PRIMARY = "#5A4AA8"
LAVENDER = "#EAE4FA"
MINT = "#E2F2EC"
EDGE = "#26232D"


def font(size: int, bold: bool = False) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(BOLD if bold else FONT, size)


def base() -> tuple[Image.Image, ImageDraw.ImageDraw]:
    image = Image.new("RGB", (W, H), "#EAE8F0")
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((14, 8, 706, 1492), radius=76, fill=EDGE)
    draw.rounded_rectangle((22, 16, 698, 1484), radius=68, fill=BG)
    draw.text((70, 54), "9:41", font=font(24, True), fill=TEXT)
    draw.text((553, 54), "●  5G", font=font(22, True), fill=TEXT)
    draw.rounded_rectangle((648, 58, 671, 75), radius=3, outline=TEXT, width=2)
    draw.rectangle((672, 63, 675, 70), fill=TEXT)
    draw.rounded_rectangle((302, 1446, 418, 1455), radius=5, fill=TEXT)
    return image, draw


def arrow(draw: ImageDraw.ImageDraw, x: int, y: int, color: str = MUTED) -> None:
    draw.line((x, y + 24, x + 34, y - 10), fill=color, width=5, joint="curve")
    draw.line((x + 12, y - 10, x + 34, y - 10, x + 34, y + 12),
              fill=color, width=5, joint="curve")


def back(draw: ImageDraw.ImageDraw) -> None:
    draw.line((112, 132, 80, 160, 112, 188), fill=TEXT, width=6, joint="curve")


def lock(draw: ImageDraw.ImageDraw, x: int, y: int, color: str = PRIMARY) -> None:
    draw.arc((x + 14, y + 4, x + 54, y + 48), 180, 360, fill=color, width=6)
    draw.rounded_rectangle((x + 9, y + 32, x + 59, y + 67), radius=9,
                           outline=color, width=6)
    draw.ellipse((x + 31, y + 44, x + 38, y + 51), fill=color)


def scan(draw: ImageDraw.ImageDraw, x: int, y: int, color: str = PRIMARY) -> None:
    for sx, sy, dx, dy in ((0, 0, 1, 1), (64, 0, -1, 1),
                          (0, 64, 1, -1), (64, 64, -1, -1)):
        draw.line((x + sx, y + sy, x + sx + dx * 19, y + sy), fill=color, width=6)
        draw.line((x + sx, y + sy, x + sx, y + sy + dy * 19), fill=color, width=6)
    draw.line((x + 13, y + 32, x + 51, y + 32), fill=color, width=6)


def file_icon(draw: ImageDraw.ImageDraw, x: int, y: int, color: str = PRIMARY) -> None:
    draw.rounded_rectangle((x, y, x + 56, y + 68), radius=6, outline=color, width=5)
    draw.line((x + 11, y + 23, x + 45, y + 23), fill=color, width=4)
    draw.line((x + 11, y + 36, x + 45, y + 36), fill=color, width=4)
    draw.line((x + 11, y + 49, x + 35, y + 49), fill=color, width=4)


def camera_icon(draw: ImageDraw.ImageDraw, x: int, y: int, color: str) -> None:
    draw.rounded_rectangle((x, y + 9, x + 54, y + 46), radius=8,
                           outline=color, width=5)
    draw.ellipse((x + 20, y + 18, x + 36, y + 34), outline=color, width=4)
    draw.line((x + 10, y + 9, x + 18, y + 2, x + 39, y + 2, x + 45, y + 9),
              fill=color, width=5, joint="curve")


def button(draw: ImageDraw.ImageDraw, box: tuple[int, int, int, int],
           label: str, primary: bool = True, icon: str | None = None) -> None:
    fill = PRIMARY if primary else SURFACE
    ink = SURFACE if primary else TEXT
    draw.rounded_rectangle(box, radius=30, fill=fill)
    x0, y0, x1, y1 = box
    label_font = font(28, True)
    width = draw.textbbox((0, 0), label, font=label_font)[2]
    icon_width = (80 if icon == "file" else 60) if icon else 0
    start = x0 + (x1 - x0 - width - icon_width) // 2
    if icon == "camera":
        camera_icon(draw, start, y0 + 29, ink)
    elif icon == "file":
        file_icon(draw, start + 5, y0 + 17, ink)
    draw.text((start + icon_width, y0 + 30), label, font=label_font, fill=ink)


def start_screen() -> Image.Image:
    image, draw = base()
    draw.rounded_rectangle((70, 128, 132, 190), radius=18, fill=PRIMARY)
    for x, y, dx, dy in ((82, 140, 1, 1), (119, 140, -1, 1),
                         (82, 177, 1, -1), (119, 177, -1, -1)):
        draw.line((x, y, x + dx * 12, y), fill=SURFACE, width=5)
        draw.line((x, y, x, y + dy * 12), fill=SURFACE, width=5)
    draw.text((150, 135), "CryptoQR", font=font(39, True), fill=TEXT)
    draw.text((70, 291), "DEIN ARCHIV AUF PAPIER", font=font(23, True), fill=PRIMARY)
    draw.text((70, 338), "Was möchtest", font=font(70, True), fill=TEXT)
    draw.text((70, 414), "du tun?", font=font(70, True), fill=TEXT)
    draw.text((70, 518), "Erstelle ein QR-Archiv oder stelle Daten", font=font(28), fill=MUTED)
    draw.text((70, 555), "aus einem Ausdruck wieder her.", font=font(28), fill=MUTED)

    for top, fill, title, caption, icon in (
        (655, LAVENDER, "Verschlüsseln", "Textdatei als geschützte", lock),
        (953, MINT, "Entschlüsseln", "QR-Codes scannen oder", scan),
    ):
        draw.rounded_rectangle((70, top, 650, top + 265), radius=48, fill=fill)
        draw.rounded_rectangle((105, top + 31, 187, top + 113), radius=24,
                               fill=SURFACE)
        icon(draw, 113, top + 40)
        arrow(draw, 586, top + 65)
        draw.text((105, top + 138), title, font=font(43, True), fill=TEXT)
        draw.text((105, top + 194), caption, font=font(27), fill=MUTED)
        draw.text((105, top + 225),
                  "QR-Seiten ausgeben" if title == "Verschlüsseln" else "eine Datei laden",
                  font=font(27), fill=MUTED)
    draw.ellipse((94, 1321, 108, 1335), outline=MUTED, width=3)
    draw.text((122, 1314), "Alles bleibt lokal auf diesem Gerät", font=font(24), fill=MUTED)
    return image


def detail_top(draw: ImageDraw.ImageDraw, title: str, step: str,
               heading: str, description: tuple[str, ...]) -> None:
    back(draw)
    draw.text((145, 128), title, font=font(37, True), fill=TEXT)
    draw.text((70, 279), step, font=font(23, True), fill=PRIMARY)
    draw.text((70, 328), heading, font=font(58, True), fill=TEXT)
    for index, line in enumerate(description):
        draw.text((70, 422 + index * 36), line, font=font(28), fill=MUTED)


def encrypt_screen() -> Image.Image:
    image, draw = base()
    detail_top(draw, "Verschlüsseln", "SCHRITT 1 VON 3", "Datei auswählen",
               ("Danach siehst du sofort, wie viele Seiten", "der Ausdruck braucht."))
    draw.text((70, 555), "Quelldatei", font=font(27, True), fill=TEXT)
    draw.rounded_rectangle((70, 602, 650, 735), radius=32, fill=SURFACE)
    draw.rounded_rectangle((101, 626, 195, 711), radius=24, fill=LAVENDER)
    file_icon(draw, 120, 636)
    draw.text((221, 631), "beispiel.txt", font=font(32, True), fill=TEXT)
    draw.text((221, 674), "3,2 KB  ·  lokal ausgewählt", font=font(25), fill=MUTED)
    button(draw, (70, 762, 650, 861), "Andere Datei wählen", False)

    draw.rounded_rectangle((70, 934, 650, 1158), radius=46, fill=LAVENDER)
    draw.text((108, 971), "DRUCKVORSCHAU", font=font(23, True), fill=PRIMARY)
    draw.text((108, 1019), "2 Seiten", font=font(58, True), fill=TEXT)
    draw.text((108, 1095), "A4  ·  8 Codes je Seite", font=font(27), fill=MUTED)
    button(draw, (70, 1268, 650, 1376), "Weiter zum Kennwort")
    return image


def decrypt_screen() -> Image.Image:
    image, draw = base()
    detail_top(draw, "Entschlüsseln", "SCHRITT 1 VON 2", "QR-Codes einlesen",
               ("Scanne den Ausdruck oder lade ein PDF", "beziehungsweise Bilder. Reihenfolge egal."))
    button(draw, (70, 606, 650, 711), "Kamera öffnen", True, "camera")
    button(draw, (70, 733, 650, 838), "PDF oder Bilder wählen", False, "file")
    draw.rounded_rectangle((70, 931, 650, 1152), radius=46, fill=MINT)
    draw.text((108, 968), "EINGELESENE CODES", font=font(23, True), fill=PRIMARY)
    draw.text((108, 1018), "0 von 8", font=font(58, True), fill=TEXT)
    draw.text((108, 1095), "Noch keine Codes gelesen", font=font(27), fill=MUTED)
    draw.text((70, 1280), "Nach dem letzten Code folgt die Eingabe", font=font(26), fill=MUTED)
    draw.text((70, 1315), "des Masterkennworts.", font=font(26), fill=MUTED)
    return image


def main() -> None:
    HERE.mkdir(parents=True, exist_ok=True)
    for name, image in (("start", start_screen()),
                        ("verschluesseln", encrypt_screen()),
                        ("entschluesseln", decrypt_screen())):
        target = HERE / f"CryptoQR_Android_{name}.png"
        image.save(target, optimize=True)
        print(target)


if __name__ == "__main__":
    main()
