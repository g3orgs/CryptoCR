"""Generate the public, encrypted single-code demo for the German and English guides."""

import hashlib
import secrets
import zlib
from pathlib import Path

from PIL import Image
import reportlab
from reportlab.lib import colors
from reportlab.lib.pagesizes import A4
from reportlab.pdfgen import canvas
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont

from cqr2_vectors import encode
from make_print_tests import BYTE_COUNT, base45, draw_matrix, qr_matrix

OUTPUT = Path(__file__).resolve().parents[1] / "Doku" / "demo"
PASSWORD = "Hallo-CryptoQR"
MESSAGE = "Hallo von CryptoQR!\nDu hast diesen Text aus einem QR-Code entschlüsselt."


def demo_frame():
    case = dict(name="readme_demo", file_name="", data=MESSAGE.encode("utf-8"),
                password=PASSWORD, salt=secrets.token_bytes(16), nonce=secrets.token_bytes(12))
    archive = bytes.fromhex(encode(case)["archive_hex"])
    assert len(archive) <= BYTE_COUNT
    shard = archive + secrets.token_bytes(BYTE_COUNT - len(archive))
    archive_id = hashlib.sha256(archive).digest()[:8].hex().upper()
    prefix = f"CQR2{archive_id}0000010{len(archive):08X}"
    crc = zlib.crc32(prefix.encode("ascii") + shard)
    return f"{prefix}{crc:08X}{base45(shard)}END"


def save_png(matrix):
    # Integer scale and an opaque white quiet zone also work on dark README backgrounds.
    size = len(matrix) + 8
    image = Image.new("1", (size, size), 1)
    for y, row in enumerate(matrix, 4):
        for x, dark in enumerate(row, 4):
            if dark:
                image.putpixel((x, y), 0)
    image.resize((size * 8, size * 8), Image.Resampling.NEAREST).save(OUTPUT / "CryptoQR-Demo.png")


def save_pdf(matrix):
    fonts = Path(reportlab.__file__).parent / "fonts"
    pdfmetrics.registerFont(TTFont("Vera", str(fonts / "Vera.ttf")))
    pdfmetrics.registerFont(TTFont("Vera-Bold", str(fonts / "VeraBd.ttf")))
    pdf = canvas.Canvas(str(OUTPUT / "CryptoQR-Demo.pdf"), pagesize=A4, pageCompression=1)
    pdf.setTitle("CryptoQR | Verschlüsselte Textdemo")
    pdf.setAuthor("CryptoQR")
    width, height = A4
    ink = colors.HexColor("#183430")
    teal = colors.HexColor("#12685E")
    pdf.setFillColor(teal)
    pdf.setFont("Vera-Bold", 14)
    pdf.drawString(48, height - 58, "CryptoQR")
    pdf.setFillColor(ink)
    pdf.setFont("Vera-Bold", 27)
    pdf.drawString(48, height - 111, "Einen Demotext entschlüsseln")
    pdf.setFont("Vera", 13)
    pdf.drawString(48, height - 145, "Öffne in CryptoQR ab Version 0.9.0 die Ansicht Entschlüsseln.")
    pdf.drawString(48, height - 166, "Scanne den Code oder öffne diese Seite über PDF oder Bilder wählen.")

    code_size = 294
    draw_matrix(pdf, matrix, (width - code_size) / 2, 332, code_size)
    pdf.setFillColor(ink)
    pdf.setFont("Vera", 13)
    pdf.drawCentredString(width / 2, 291, "Öffentliches Demo-Kennwort")
    pdf.setFont("Vera-Bold", 24)
    pdf.drawCentredString(width / 2, 257, PASSWORD)
    pdf.setFont("Vera", 12)
    pdf.drawCentredString(width / 2, 210, "Nach der Kennworteingabe erscheint der Text im Editor.")
    pdf.drawCentredString(width / 2, 191, "Dort kannst du ihn kopieren oder als Textdatei exportieren.")

    pdf.setStrokeColor(colors.HexColor("#ADC7C2"))
    pdf.line(48, 84, width - 48, 84)
    pdf.setFillColor(teal)
    pdf.setFont("Vera-Bold", 10)
    pdf.drawString(48, 58, "CQR2  /  Argon2id  /  AES-256-GCM")
    url = "https://github.com/g3orgs/CryptoCR"
    pdf.setFont("Vera", 10)
    pdf.drawRightString(width - 48, 58, "github.com/g3orgs/CryptoCR")
    pdf.linkURL(url, (width - 195, 53, width - 48, 71), relative=0)
    pdf.save()


if __name__ == "__main__":
    OUTPUT.mkdir(parents=True, exist_ok=True)
    matrix = qr_matrix(demo_frame())
    save_png(matrix)
    save_pdf(matrix)
