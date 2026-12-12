"""Notula Mac 0.2.15: ikon app Mac dari logo HP "Titik dan baris" (app/src/main/res/drawable/ic_launcher_*.xml).

Latar putih, titik rekam merah #E5484D, tiga baris catatan #111111; koordinat sama dengan vektor Android (viewport 108),
zona aman 66 di tengah dipetakan ke kotak membulat 824 px gaya ikon macOS. Jalankan: python3 make_icon.py
Hasil: notula-1024.png, notula.icns (di folder ini) dan ../src/main/resources/notula-icon.png (ikon jendela).
"""
import os
from PIL import Image, ImageDraw, ImageFilter

HERE = os.path.dirname(os.path.abspath(__file__))
SS = 4  # supersampling agar tepi halus
N = 1024 * SS
RED = (0xE5, 0x48, 0x4D, 255)
INK = (0x11, 0x11, 0x11, 255)

img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
box0, box = 100 * SS, 824 * SS
radius = 185 * SS

# Bayangan lembut seperti ikon macOS.
shadow = Image.new("RGBA", (N, N), (0, 0, 0, 0))
ImageDraw.Draw(shadow).rounded_rectangle([box0, box0 + 12 * SS, box0 + box, box0 + box + 12 * SS], radius, fill=(0, 0, 0, 70))
img = Image.alpha_composite(img, shadow.filter(ImageFilter.GaussianBlur(14 * SS)))
d = ImageDraw.Draw(img)
d.rounded_rectangle([box0, box0, box0 + box, box0 + box], radius, fill=(255, 255, 255, 255), outline=(0xEC, 0xEA, 0xE6, 255), width=2 * SS)

# Viewport Android 108; zona aman 21..87 (66) mengisi kotak 824.
scale = box / 66.0
def p(x, y):
    return (box0 + (x - 21) * scale, box0 + (y - 21) * scale)

def bar(x0, y0, x1, y1):
    a, b = p(x0 - 3.2, y0), p(x1 + 3.2, y1)
    d.rounded_rectangle([a[0], a[1], b[0], b[1]], 3.2 * scale, fill=INK)

c = p(39.6, 42.8)
r = 6.4 * scale
d.ellipse([c[0] - r, c[1] - r, c[0] + r, c[1] + r], fill=RED)
bar(54, 39.6, 71.6, 46)
bar(36.4, 54, 71.6, 60.4)
bar(36.4, 66.8, 58.8, 73.2)

out = img.resize((1024, 1024), Image.LANCZOS)
out.save(os.path.join(HERE, "notula-1024.png"))
out.save(os.path.join(HERE, "notula.icns"), sizes=[(16, 16), (32, 32), (64, 64), (128, 128), (256, 256), (512, 512), (1024, 1024)])
out.resize((512, 512), Image.LANCZOS).save(os.path.join(HERE, "..", "src", "main", "resources", "notula-icon.png"))
print("ok")
