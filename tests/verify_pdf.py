"""Checks exported fixtures independently with two PDF readers. Not needed to use the mod."""
import sys
from pathlib import Path
import pymupdf
from pypdf import PdfReader

root = Path(sys.argv[1])
reader = PdfReader(root / 'ordine-a4.pdf')
assert len(reader.pages) == 3
assert [item['/Title'] for item in reader.outline] == [
    'MAPPA C - prima', 'MAPPA A - seconda', 'MAPPA B - terza'
]
doc = pymupdf.open(root / 'ordine-a4.pdf')
for page, color in zip(doc, [(1, 0, 0), (0, 0, 1), (0, .69804, 0)]):
    assert abs(page.rect.width - 842) < .1
    assert abs(page.rect.height - 595) < .1
    assert not page.get_images(), 'Vector output must not be flattened to an image'
    drawings = page.get_drawings()
    border = next(d for d in drawings if d['color'] is not None)
    assert all(abs(x-y) < .002 for x, y in zip(border['color'], color))
    assert abs(border['rect'].x0 - (10*72/25.4+1)) < .2
    assert abs(border['rect'].y0 - (10*72/25.4+1)) < .2
    page.get_pixmap(matrix=pymupdf.Matrix(.8,.8)).save(root / f'preview-{page.number+1}.png')
letter = pymupdf.open(root / 'verticale-letter.pdf')
assert len(letter) == 1
assert list(letter[0].rect) == [0, 0, 612, 792]
print('PASS independent PDF validation: count, order, A4/Letter sizes, margins, vector rendering')
