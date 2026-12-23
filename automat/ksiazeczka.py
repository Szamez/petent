"""Wniosek o prawo jazdy jest w Dzienniku Ustaw wydrukowany bokiem, po dwie strony na kartce. Rozkładamy go na cztery strony A4."""
import sys, pypdf
from pypdf import Transformation as T
OBSZARY = [(0, 412, 752, 68, 548), (1, 50, 406, 48, 546), (1, 408, 764, 48, 546), (0, 64, 376, 68, 548)]   # strona, x0, x1, góra, dół w punktach

def rozloz(we, wy):
    r = pypdf.PdfReader(we); w = pypdf.PdfWriter()
    for p in r.pages: p.rotate(90); p.transfer_rotation_to_content()
    for s, x0, x1, g, d in OBSZARY:
        q = pypdf.PdfReader(we).pages[s]; q.rotate(90); q.transfer_rotation_to_content(); H = float(q.mediabox.height)
        k = min(555/(x1-x0), 800/(d-g)); n = pypdf.PageObject.create_blank_page(width=595.28, height=841.89)
        q.cropbox = q.mediabox = pypdf.generic.RectangleObject([x0, H-d, x1, H-g])
        n.merge_transformed_page(q, T().translate(-x0, -(H-g)).scale(k).translate((595.28-k*(x1-x0))/2, 821), expand=False); w.add_page(n)
    w.write(wy)

if __name__ == "__main__": rozloz(*sys.argv[1:3])
