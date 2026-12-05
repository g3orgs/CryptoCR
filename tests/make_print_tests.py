"""Create A4 QR density probes with synthetic, non-secret 694-character frames."""

import hashlib
import zlib
from pathlib import Path

from reportlab.graphics.barcode import qrencoder
from reportlab.lib.pagesizes import A4
from reportlab.pdfgen import canvas


ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "output" / "pdf"
ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:"
BYTE_COUNT = 432
FRAME_CHARS = 694


def base45(data: bytes) -> str:
    result = []
    for pos in range(0, len(data), 2):
        value = data[pos]
        if pos + 1 < len(data):
            value = value * 256 + data[pos + 1]
            result.extend((ALPHABET[value % 45], ALPHABET[(value // 45) % 45], ALPHABET[value // 2025]))
        else:
            result.extend((ALPHABET[value % 45], ALPHABET[value // 45]))
    return "".join(result)


def make_frames(count: int) -> list[str]:
    # This is a print/scan probe, deliberately NOT a valid encrypted CQR1 backup.
    blob = hashlib.shake_256(f"CryptoQR print test {count}".encode()).digest(count * BYTE_COUNT)
    archive_id = hashlib.sha256(blob).digest()[:8].hex().upper()
    frames = []
    for index in range(count):
        group = index // 6
        local_index = index % 6
        group_count = min(6, count - group * 6)
        shard = blob[index * BYTE_COUNT : (index + 1) * BYTE_COUNT]
        prefix = f"CQR1{archive_id}{group:04X}{local_index:X}{group_count:X}0{len(blob):08X}"
        assert len(prefix) == 35
        crc = zlib.crc32(prefix.encode("ascii") + shard)
        frame = f"{prefix}{crc:08X}{base45(shard)}END"
        assert len(frame) == FRAME_CHARS
        frames.append(frame)
    return frames


def qr_matrix(frame: str) -> list[list[bool]]:
    qr = qrencoder.QRCode(20, qrencoder.QRErrorCorrectLevel.Q)
    qr.addData(frame)
    assert len(qr.dataList) == 1 and qr.dataList[0].mode == 0x2, "not QR alphanumeric mode"
    qr.make()
    assert qr.getModuleCount() == 97, "wrong QR version"
    return qr.modules


def draw_matrix(pdf: canvas.Canvas, matrix: list[list[bool]], x: float, y: float, size: float) -> None:
    # The four-module quiet zone is included in size and remains white.
    module = size / 105
    pdf.setFillColorRGB(0, 0, 0)
    for row_index, row in enumerate(matrix):
        run_start = None
        for col_index in range(98):
            dark = bool(row[col_index]) if col_index < 97 else False
            if dark and run_start is None:
                run_start = col_index
            elif not dark and run_start is not None:
                pdf.rect(
                    x + (run_start + 4) * module,
                    y + (4 + 96 - row_index) * module,
                    (col_index - run_start) * module,
                    module,
                    stroke=0,
                    fill=1,
                )
                run_start = None


def make_pdf(count: int) -> Path:
    frames = make_frames(count)
    columns, rows = (2, 4) if count == 8 else (3, 4)
    page_width, page_height = A4
    margin_x = 25
    top = 83
    bottom = 53
    cell_width = (page_width - 2 * margin_x) / columns
    cell_height = (page_height - top - bottom) / rows
    code_size = min(cell_width - 20, cell_height - 25)
    assert code_size > 145  # about 51 mm including the quiet zone

    OUTPUT.mkdir(parents=True, exist_ok=True)
    target = OUTPUT / f"CryptoQR_Drucktest_{count}_Codes_A4.pdf"
    pdf = canvas.Canvas(str(target), pagesize=A4, pageCompression=1)
    pdf.setTitle(f"CryptoQR Drucktest - {count} QR-Codes auf A4")
    pdf.setAuthor("CryptoQR")
    pdf.setFont("Helvetica-Bold", 16)
    pdf.drawString(margin_x, page_height - 30, f"CryptoQR  |  Drucktest: {count} Codes auf A4")
    pdf.setFont("Helvetica", 9)
    pdf.drawString(margin_x, page_height - 47, "Bei 100% drucken  |  Schwarz auf Weiss  |  Keine echten Zugangsdaten")
    pdf.drawString(margin_x, page_height - 61, f"QR Version 20, Fehlerkorrektur Q, {FRAME_CHARS} Zeichen je Code")

    for index, frame in enumerate(frames):
        row, col = divmod(index, columns)
        cell_left = margin_x + col * cell_width
        cell_top = page_height - top - row * cell_height
        x = cell_left + (cell_width - code_size) / 2
        y = cell_top - code_size - 3
        draw_matrix(pdf, qr_matrix(frame), x, y, code_size)
        pdf.setFont("Helvetica-Bold", 9)
        label = f"TEST {index + 1:02d}/{count:02d}  |  Gruppe {index // 6 + 1}, Block {index % 6 + 1}"
        pdf.drawCentredString(cell_left + cell_width / 2, y - 11, label)

    pdf.setFont("Helvetica", 8)
    pdf.drawString(margin_x, 31, "Jeder ausgelesene Text beginnt mit CQR1 und endet mit END. Diese Seite ist nur ein Scan-Test.")
    pdf.drawString(margin_x, 19, f"QR-Flaeche inkl. Weissrand: {code_size * 25.4 / 72:.1f} mm  |  {count} von {count} Testcodes")
    pdf.showPage()
    pdf.save()
    return target


def main() -> None:
    assert base45(b"AB") == "BB8"
    assert base45(b"Hello!!") == "%69 VD92EX0"
    for count in (8, 10, 12):
        path = make_pdf(count)
        print(path)


if __name__ == "__main__":
    main()
