"""Checks the PDFs written by PrintRedirectTest. Not needed to use the mod."""
import sys
from pathlib import Path
import pymupdf

root = Path(sys.argv[1])
doc = pymupdf.open(root / 'stampa-orizzontale.pdf')
assert len(doc) == 2, len(doc)
for number, page in enumerate(doc, 1):
    assert abs(page.rect.width - 842) < 1 and abs(page.rect.height - 595) < 1, page.rect
    assert page.rotation == 0
    # The red frame drawn around the imageable area must fill the landscape page, i.e. not be turned.
    frame = next(d for d in page.get_drawings() if d['color'] and d['color'][0] > .9 and d['rect'].width > 500)
    assert abs(frame['rect'].x0 - 28.35) < 2 and abs(frame['rect'].width - (842 - 56.7)) < 3, frame['rect']
    assert abs(frame['rect'].height - (595 - 56.7)) < 3, frame['rect']
    page.get_pixmap(matrix=pymupdf.Matrix(.4, .4)).save(root / f'stampa-orizzontale-{number}.png')
portrait = pymupdf.open(root / 'stampa-verticale.pdf')
assert abs(portrait[0].rect.width - 595) < 1 and abs(portrait[0].rect.height - 842) < 1
print('PASS print to PDF: 2 landscape A4 pages, drawing not rotated; portrait job unchanged')
