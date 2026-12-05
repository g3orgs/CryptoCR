"""Make an unencrypted CQD1 print/scan test from any UTF-8 text file."""

import argparse
import hashlib
import zlib
from pathlib import Path

from reportlab.lib.pagesizes import A4
from reportlab.pdfgen import canvas
import segno

from make_print_tests import base45, draw_matrix


ROOT = Path(__file__).resolve().parents[1]
SHARD_BYTES = 432


def qr_matrix(frame: str) -> list[list[bool]]:
    # A fixed mask also makes different encoders produce the same QR matrix.
    qr = segno.make(frame, version=20, error="q", mode="alphanumeric",
                    micro=False, boost_error=False, mask=1)
    assert qr.version == 20 and qr.error == "Q"
    return [[bool(value) for value in row] for row in qr.matrix]


def make_frames(data: bytes) -> list[str]:
    data.decode("utf-8", errors="strict")
    if not 1 <= len(data) <= 1_000_000:
        raise ValueError("Demo text must contain 1 to 1,000,000 UTF-8 bytes")
    count = (len(data) + SHARD_BYTES - 1) // SHARD_BYTES
    archive_id = hashlib.sha256(data).digest()[:8].hex().upper()
    frames = []
    for position in range(count):
        group, index = divmod(position, 6)
        group_size = min(6, count - group * 6)
        chunk = data[position * SHARD_BYTES:(position + 1) * SHARD_BYTES]
        if len(chunk) < SHARD_BYTES:
            padding = bytearray()
            counter = 0
            while len(padding) < SHARD_BYTES - len(chunk):
                padding.extend(hashlib.sha256(data + counter.to_bytes(4, "big")).digest())
                counter += 1
            chunk += padding[:SHARD_BYTES - len(chunk)]
        prefix = f"CQD1{archive_id}{group:04X}{index:X}{group_size:X}0{len(data):08X}"
        crc = zlib.crc32(prefix.encode("ascii") + chunk)
        frame = f"{prefix}{crc:08X}{base45(chunk)}END"
        assert len(frame) == 694
        frames.append(frame)
    return frames


def make_pdf(data: bytes, target: Path, per_page: int = 8) -> Path:
    if per_page not in (6, 8, 10, 12):
        raise ValueError("per_page must be 6, 8, 10, or 12")
    frames = make_frames(data)
    if len(frames) > per_page * 3:
        raise ValueError("demo printout is limited to three A4 pages")
    columns, rows = (2, 4) if per_page in (6, 8) else (3, 4)
    page_width, page_height = A4
    margin_x, top, bottom = 25, 83, 53
    cell_width = (page_width - 2 * margin_x) / columns
    cell_height = (page_height - top - bottom) / rows
    code_size = min(cell_width - 20, cell_height - 25)
    target.parent.mkdir(parents=True, exist_ok=True)
    pdf = canvas.Canvas(str(target), pagesize=A4, pageCompression=1)
    pdf.setTitle("CryptoQR CQD1 Demotest - unverschluesselt")
    page_count = (len(frames) + per_page - 1) // per_page
    short_hash = hashlib.sha256(data).hexdigest()[:16].upper()

    for page in range(page_count):
        pdf.setFont("Helvetica-Bold", 15)
        pdf.drawString(margin_x, page_height - 30, "CryptoQR | Klartext-Demotest")
        pdf.setFont("Helvetica", 9)
        pdf.drawString(margin_x, page_height - 47, "Bei 100% auf A4 drucken | Keine echten Zugangsdaten")
        pdf.drawString(margin_x, page_height - 61,
                       f"Seite {page + 1}/{page_count} | {len(frames)} Codes | SHA-256 Anfang: {short_hash}")
        for slot in range(per_page):
            position = page * per_page + slot
            if position >= len(frames):
                break
            row, col = divmod(slot, columns)
            cell_left = margin_x + col * cell_width
            cell_top = page_height - top - row * cell_height
            x = cell_left + (cell_width - code_size) / 2
            y = cell_top - code_size - 3
            draw_matrix(pdf, qr_matrix(frames[position]), x, y, code_size)
            pdf.setFont("Helvetica-Bold", 9)
            pdf.drawCentredString(cell_left + cell_width / 2, y - 11,
                                  f"DEMO {position + 1:02d}/{len(frames):02d}")
        pdf.setFont("Helvetica", 8)
        pdf.drawString(margin_x, 31, "Mit CryptoQR Android 0.2.0 scannen. Reihenfolge ist egal.")
        pdf.drawString(margin_x, 19, "CQD1 ist unverschluesselter Testtext, kein Passwort-Backup.")
        pdf.showPage()
    pdf.save()
    return target


def sample_text() -> bytes:
    lines = ["CryptoQR-Demodatei: Druck, Scan und bytegenaue Wiederherstellung.\n"]
    index = 1
    while len("".join(lines).encode("utf-8")) <= 3100:
        lines.append(f"Eintrag {index:02d} | Dienst: beispiel-{index:02d}.invalid | "
                     f"Benutzer: test-{index:02d} | Kennwort: NUR-DEMO-{index:02d}-ABC123 | Ende.\n")
        index += 1
    result = "".join(lines).encode("utf-8")
    assert 7 * SHARD_BYTES < len(result) <= 8 * SHARD_BYTES
    return result


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input", type=Path, help="existing UTF-8 text file")
    parser.add_argument("--output", type=Path,
                        default=ROOT / "output/pdf/CryptoQR_Demo_8_Codes_A4.pdf")
    parser.add_argument("--codes-per-page", type=int, default=8, choices=(6, 8, 10, 12))
    args = parser.parse_args()
    if args.input:
        data = args.input.read_bytes()
    else:
        data = sample_text()
        sample_path = ROOT / "output/demo/CryptoQR_Demo_Original.txt"
        sample_path.parent.mkdir(parents=True, exist_ok=True)
        sample_path.write_bytes(data)
        print(sample_path)
    print(make_pdf(data, args.output, args.codes_per_page))
    print(f"{len(data)} bytes, {len(make_frames(data))} codes, SHA-256 {hashlib.sha256(data).hexdigest()}")


if __name__ == "__main__":
    main()
