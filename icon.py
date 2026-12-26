# Draws the icon for both apps and the TV home screen banner: a TV whose picture is a remote's arrow pad
from PIL import Image, ImageDraw, ImageFont
S = 1024
def mix(a, b, t): return tuple(round(x + (y - x) * t) for x, y in zip(a, b))
def blue(w, h):
    i = Image.new('RGB', (64, 64))
    i.putdata([mix((38, 84, 160), (10, 26, 56), min(1, max(0, (x * .45 + y * .85) / 82))) for y in range(64) for x in range(64)])
    return i.resize((w, h), Image.BICUBIC).convert('RGBA')
def tv(d, x, y, k):
    r = lambda *b, c, rad: d.rounded_rectangle([x + b[0] * k, y + b[1] * k, x + b[2] * k, y + b[3] * k], rad * k, fill=c)
    cream, dark = '#eaf3ff', '#0a1322'
    d.line([(x + 340 * k, y + 120 * k), (x + 512 * k, y + 270 * k), (x + 684 * k, y + 120 * k)], fill=cream, width=round(46 * k), joint='curve')
    for cx in (340, 684): d.ellipse([x + (cx - 36) * k, y + 84 * k, x + (cx + 36) * k, y + 156 * k], fill=cream)
    r(150, 250, 874, 800, c=cream, rad=120)
    r(210, 310, 814, 740, c=dark, rad=74)
    r(300, 790, 390, 880, c=cream, rad=34); r(634, 790, 724, 880, c=cream, rad=34)
    r(452, 365, 572, 685, c='#62adff', rad=40); r(352, 465, 672, 585, c='#62adff', rad=40)
    d.ellipse([x + 474 * k, y + 487 * k, x + 550 * k, y + 563 * k], fill=dark)
def icon():
    out, mask = Image.new('RGBA', (S, S)), Image.new('L', (S, S))
    ImageDraw.Draw(mask).rounded_rectangle((32, 32, 992, 992), 220, fill=255)
    out.paste(blue(S, S), (0, 0), mask)
    tv(ImageDraw.Draw(out), 72, 60, .86)
    return out
i = icon()
i.save('dist/icon-1024.png')
for a in ('phone', 'tv'): i.resize((192, 192), Image.LANCZOS).save(a + '/res/mipmap-xxhdpi/icon.png')
b = blue(1280, 720); d = ImageDraw.Draw(b)
tv(d, 70, 90, .52)
f = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 128)
d.text((620, 220), 'TV', font=f, fill='#eaf3ff'); d.text((620, 365), 'Remote', font=f, fill='#eaf3ff')
b.resize((640, 360), Image.LANCZOS).convert('RGB').save('tv/res/drawable-xhdpi/banner.png')
