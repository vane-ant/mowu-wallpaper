import os, subprocess, math
from PIL import Image

P = os.path.dirname(os.path.abspath(__file__)) + '/..'
TMP = '/tmp/icon_work'
os.makedirs(TMP, exist_ok=True)

def poly(pts, fill, extra=''):
    s = ' '.join(f'{x:.1f},{y:.1f}' for x, y in pts)
    return f'<polygon points="{s}" fill="{fill}" {extra}/>'

# ---- geometry (1024 canvas) ----
cx, cy = 500, 400
hw, hh = 200, 70          # top diamond half width / half height
H = 210                   # prism height
A = (cx, cy - hh)         # top
B = (cx + hw, cy)         # right
C = (cx, cy + hh)         # bottom
D = (cx - hw, cy)         # left
D2 = (D[0], D[1] + H)
C2 = (C[0], C[1] + H)
B2 = (B[0], B[1] + H)

def edge_top(t):   return (cx + hw * t, cy + hh - hh * t)      # C -> B (front-right top edge)
def left_edge(t):  # D -> C
    x = D[0] + (C[0] - D[0]) * t
    y = D[1] + (C[1] - D[1]) * t
    return (x, y)

win1 = [edge_top(0.12), edge_top(0.88), (edge_top(0.88)[0], edge_top(0.88)[1] + 108),
        (edge_top(0.12)[0], edge_top(0.12)[1] + 108)]
win2 = [edge_top(0.17), edge_top(0.83), (edge_top(0.83)[0], edge_top(0.83)[1] + 26),
        (edge_top(0.17)[0], edge_top(0.17)[1] + 26)]
awning = [edge_top(0.03), edge_top(0.97),
          (edge_top(0.97)[0], edge_top(0.97)[1] + 26), (edge_top(0.03)[0], edge_top(0.03)[1] + 26)]
# window mullions (thin dark strips on the same face)
mul1 = [edge_top(0.36), edge_top(0.40), (edge_top(0.40)[0], edge_top(0.40)[1] + 108),
        (edge_top(0.36)[0], edge_top(0.36)[1] + 108)]
mul2 = [edge_top(0.62), edge_top(0.66), (edge_top(0.66)[0], edge_top(0.66)[1] + 108),
        (edge_top(0.62)[0], edge_top(0.62)[1] + 108)]

# door on left face (lower part)
d1 = left_edge(0.30); d2 = left_edge(0.62)
door = [(d1[0], d1[1] + 70), (d2[0], d2[1] + 70), (d2[0], d2[1] + H - 20), (d1[0], d1[1] + H - 20)]

# small floating cubes
def iso_cube(ox, oy, w, h, fill_base, fill_left, fill_right):
    a = (ox, oy - w * 0.4)
    b = (ox + w, oy)
    c = (ox, oy + w * 0.4)
    d = (ox - w, oy)
    c2 = (c[0], c[1] + h)
    d2 = (d[0], d[1] + h)
    b2 = (b[0], b[1] + h)
    return [
        poly([d, c, c2, d2], fill_left),
        poly([c, b, b2, c2], fill_right),
        poly([a, b, c, d], fill_base),
    ]

glyph = []
glyph.append('<ellipse cx="500" cy="712" rx="290" ry="46" fill="#000000" opacity="0.55" filter="url(#blur20)"/>')
glyph.append('<ellipse cx="620" cy="700" rx="150" ry="26" fill="#FFB55E" opacity="0.22" filter="url(#blur20)"/>')
# glow behind floating cubes
glyph.append('<circle cx="800" cy="290" r="120" fill="#8FD6C8" opacity="0.20" filter="url(#blur20)"/>')
# house
glyph.append(poly([D, C, C2, D2], 'url(#left)'))
glyph.append(poly([C, B, B2, C2], 'url(#right)'))
glyph.append(poly([A, B, C, D], 'url(#top)'))
# mint awning + warm window bands (kept strictly on the front-right face)
glyph.append(poly(awning, '#8FD6C8', 'opacity="0.95"'))
glyph.append(poly(win1, 'url(#window)', 'opacity="0.95"'))
glyph.append(poly(win2, 'url(#window)', 'opacity="0.55"'))
glyph.append(poly(mul1, '#B98A4E', 'opacity="0.35"'))
glyph.append(poly(mul2, '#B98A4E', 'opacity="0.35"'))
# door
glyph.append(poly(door, '#22303A', 'opacity="0.9"'))
glyph.append(poly([(door[0][0], door[0][1] + (door[3][1]-door[0][1])*0.45),
                   (door[1][0], door[1][1] + (door[2][1]-door[1][1])*0.45),
                   door[2], door[3]], '#3B4C56', 'opacity="0.5"'))
# mint roof edge
glyph.append(poly([A, B, C, D], 'none', 'stroke="#9FE3D5" stroke-width="11" stroke-opacity="0.95" stroke-linejoin="round"'))
# bottom rim light
glyph.append('<path d="M %0.1f %0.1f L %0.1f %0.1f L %0.1f %0.1f" fill="none" stroke="#8FD6C8" stroke-width="7" stroke-opacity="0.30" stroke-linejoin="round"/>' % (D2[0], D2[1], C2[0], C2[1], B2[0], B2[1]))
# floating cubes
glyph += iso_cube(792, 292, 56, 58, 'url(#mintTop)', '#5FB9AB', '#7ED2C2')
glyph += iso_cube(884, 352, 36, 36, 'url(#mintTop)', '#5FB9AB', '#7ED2C2')

defs = '''
  <linearGradient id="bg" x1="0" y1="0" x2="0" y2="1">
    <stop offset="0" stop-color="#16263E"/>
    <stop offset="0.55" stop-color="#0A1422"/>
    <stop offset="1" stop-color="#05080E"/>
  </linearGradient>
  <radialGradient id="halo" cx="0.5" cy="0.42" r="0.55">
    <stop offset="0" stop-color="#8FD6C8" stop-opacity="0.30"/>
    <stop offset="0.5" stop-color="#3C7C86" stop-opacity="0.10"/>
    <stop offset="1" stop-color="#000000" stop-opacity="0"/>
  </radialGradient>
  <linearGradient id="top" x1="0" y1="0" x2="0.2" y2="1">
    <stop offset="0" stop-color="#FFFBF1"/>
    <stop offset="1" stop-color="#F0E4CB"/>
  </linearGradient>
  <linearGradient id="left" x1="0" y1="0" x2="0.6" y2="1">
    <stop offset="0" stop-color="#E7DAC0"/>
    <stop offset="1" stop-color="#CDBC9B"/>
  </linearGradient>
  <linearGradient id="right" x1="0" y1="0" x2="0.6" y2="1">
    <stop offset="0" stop-color="#CBBA97"/>
    <stop offset="1" stop-color="#A79777"/>
  </linearGradient>
  <linearGradient id="window" x1="0" y1="0" x2="1" y2="0.2">
    <stop offset="0" stop-color="#FFE3B4"/>
    <stop offset="1" stop-color="#FFB259"/>
  </linearGradient>
  <linearGradient id="mintTop" x1="0" y1="0" x2="1" y2="1">
    <stop offset="0" stop-color="#D6F8F0"/>
    <stop offset="1" stop-color="#8FD6C8"/>
  </linearGradient>
  <filter id="blur20" x="-60%" y="-60%" width="220%" height="220%">
    <feGaussianBlur stdDeviation="22"/>
  </filter>
'''

def svg_doc(inner, width=1024, height=1024):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" '
            f'viewBox="0 0 1024 1024"><defs>{defs}</defs>{inner}</svg>')

# --- full icon (legacy) ---
glyph_block = '<g transform="translate(0,16)">' + ''.join(glyph) + '</g>'
full = ('<rect width="1024" height="1024" rx="225" fill="url(#bg)"/>'
        '<rect width="1024" height="1024" rx="225" fill="url(#halo)"/>' + glyph_block)
open(TMP + '/icon.svg', 'w').write(svg_doc(full))

# --- foreground only (adaptive) ---
fg_inner = glyph_block
open(TMP + '/icon_fg.svg', 'w').write(svg_doc(fg_inner))

def render(svg, out, size):
    subprocess.run(['rsvg-convert', '-w', str(size), '-h', str(size), svg, '-o', out], check=True)

render(TMP + '/icon.svg', TMP + '/icon_1024.png', 1024)
render(TMP + '/icon_fg.svg', TMP + '/fg_1024.png', 1024)

os.makedirs(P + '/res', exist_ok=True)

# legacy launcher icons
for dpi, size in [('mdpi', 48), ('hdpi', 72), ('xhdpi', 96), ('xxhdpi', 144), ('xxxhdpi', 192)]:
    dst = f'{P}/res/mipmap-{dpi}'
    os.makedirs(dst, exist_ok=True)
    im = Image.open(TMP + '/icon_1024.png').convert('RGBA').resize((size, size), Image.LANCZOS)
    im.save(f'{dst}/ic_launcher.png')

# adaptive foreground: glyph bbox scaled to ~55% of a 108dp canvas
fg = Image.open(TMP + '/fg_1024.png').convert('RGBA')
bbox = fg.split()[3].getbbox()
glyph_im = fg.crop(bbox)
for dpi, scale in [('mdpi', 108), ('hdpi', 162), ('xhdpi', 216), ('xxhdpi', 324), ('xxxhdpi', 432)]:
    canvas = Image.new('RGBA', (scale, scale), (0, 0, 0, 0))
    target = int(scale * 0.56)
    w, h = glyph_im.size
    r = target / max(w, h)
    gw, gh = max(1, int(w * r)), max(1, int(h * r))
    g = glyph_im.resize((gw, gh), Image.LANCZOS)
    canvas.alpha_composite(g, ((scale - gw) // 2, (scale - gh) // 2))
    dst = f'{P}/res/drawable-{dpi}'
    os.makedirs(dst, exist_ok=True)
    canvas.save(f'{dst}/ic_launcher_foreground.png')

# store preview copy
os.makedirs(P + '/preview', exist_ok=True)
Image.open(TMP + '/icon_1024.png').convert('RGBA').resize((512, 512), Image.LANCZOS).save(P + '/preview/icon-512.png')
print('icons written')
