"""Draws invented landscapes for the sample photos and videos. Coordinates are 0..1, so one scene fits any size."""
import math

from PIL import Image, ImageDraw, ImageFilter

# sky top, sky bottom, sun, then the layers from far to near
SKIES = {
    "noon": ((58, 134, 214), (196, 228, 247), (255, 250, 224)),
    "morning": ((112, 160, 214), (255, 222, 178), (255, 244, 205)),
    "dusk": ((58, 54, 120), (250, 138, 104), (255, 214, 140)),
    "rose": ((116, 92, 160), (255, 184, 176), (255, 236, 200)),
    "night": ((10, 16, 42), (54, 64, 118), (238, 240, 222)),
}
LAND = {
    "noon": ((126, 166, 190), (76, 132, 110), (46, 100, 62), (32, 74, 44)),
    "morning": ((170, 164, 178), (116, 130, 120), (78, 104, 74), (50, 76, 48)),
    "dusk": ((150, 92, 130), (104, 62, 108), (62, 40, 82), (34, 24, 54)),
    "rose": ((182, 132, 158), (128, 92, 130), (84, 66, 104), (48, 42, 72)),
    "night": ((44, 54, 98), (30, 38, 74), (18, 24, 52), (10, 14, 32)),
}
WATER = {"noon": (34, 124, 168), "morning": (110, 150, 172), "dusk": (92, 62, 116), "rose": (128, 108, 152), "night": (16, 26, 62)}


def mix(a, b, t):
    return tuple(int(x + (y - x) * t) for x, y in zip(a, b))


def scene(rng):
    hour = rng.choice(["noon", "noon", "morning", "dusk", "rose", "night"])
    kind = rng.choice(["peaks", "peaks", "sea", "sea", "town", "meadow", "balloons", "food"])
    return {
        "hour": hour, "kind": kind, "sun": (rng.uniform(.18, .82), rng.uniform(.14, .34)),
        "ridges": [[(rng.uniform(1.2, 2.6) * 2 ** n, rng.uniform(0, 6.3), .5 ** n) for n in range(5)] for _ in range(4)],
        "clouds": [(rng.random(), rng.uniform(.06, .36), rng.uniform(.06, .15)) for _ in range(4)],
        "specks": [(rng.random(), rng.random(), rng.random()) for _ in range(260)],
        "blocks": [(rng.uniform(.045, .1), rng.uniform(.18, .5), rng.random()) for _ in range(26)],
        "balloons": [(rng.uniform(.1, .9), rng.uniform(.12, .5), rng.uniform(.05, .11), rng.randrange(4)) for _ in range(5)],
        "table": rng.choice([(222, 196, 160), (74, 92, 104), (206, 214, 214), (150, 92, 62)]),
    }


def height(waves, x, sharp):
    return sum(size * (1 - 2 * abs(math.sin(freq * x * math.pi + phase)) if sharp else math.sin(freq * x * math.pi + phase))
               for freq, phase, size in waves) / 1.9


def render(picture, size, shift=(0, 0), t=0.0):
    """`t` runs 0..1 over one loop of a video; everything that moves returns to its place at 1."""
    w, h = size[0] * 2, size[1] * 2
    dx, dy = shift[0] / size[0], shift[1] / size[1]
    top, bottom, sun = SKIES[picture["hour"]]
    if picture["kind"] == "food":
        image = food(picture, w, h, dx, dy, t)
        return image.resize(size, Image.LANCZOS)
    sky = Image.linear_gradient("L").resize((w, h))
    image = Image.composite(Image.new("RGB", (w, h), bottom), Image.new("RGB", (w, h), top), sky.point(lambda v: min(255, int(v * 1.7))))
    draw = ImageDraw.Draw(image, "RGBA")
    X, Y = lambda x: (x + dx) * w, lambda y: (y + dy) * h
    night = picture["hour"] == "night"
    if night:
        for x, y, s in picture["specks"]:
            r = 1 + s * 2.4
            draw.ellipse((X(x) - r, Y(y * .6) - r, X(x) + r, Y(y * .6) + r), fill=(255, 255, 255, int(90 + 150 * s)))
    sx, sy = picture["sun"]
    r = min(w, h) * .062
    if not night:
        glow = Image.radial_gradient("L").resize((int(r * 11),) * 2).point(lambda v: int(max(0, 178 - v) * .8))
        image.paste(Image.new("RGB", glow.size, sun), (int(X(sx) - glow.width / 2), int(Y(sy) - glow.height / 2)), glow)
    draw.ellipse((X(sx) - r, Y(sy) - r, X(sx) + r, Y(sy) + r), fill=sun)
    if not night:
        for x, y, s in picture["clouds"]:
            x = (x + .08 * math.sin(2 * math.pi * t)) % 1.1
            for ox, oy, k in ((-.9, .1, .55), (-.35, -.18, .8), (.35, -.05, .7), (.95, .12, .5)):
                draw.ellipse((X(x + ox * s) - k * s * w * .6, Y(y) + oy * s * w - k * s * w * .22, X(x + ox * s) + k * s * w * .6, Y(y) + oy * s * w + k * s * w * .22), fill=(255, 255, 255, 120))
    land, kind = LAND[picture["hour"]], picture["kind"]

    def ridge(n, base, amp, fill, sharp=True):
        line = [(x * w / 160, Y(base - amp * height(picture["ridges"][n], x / 160 - dx, sharp))) for x in range(161)]
        draw.polygon([(0, h), *line, (w, h)], fill=fill)

    if kind in ("peaks", "balloons", "meadow"):
        ridge(0, .56, .13, land[0])
        ridge(1, .68, .10, land[1])
        ridge(2, .80, .05, land[2], sharp=False)
        ridge(3, .92, .035, land[3], sharp=False)
        near = [(236, 200, 74), (240, 240, 236), (222, 92, 112)] if kind == "meadow" else [mix(land[3], (255, 255, 255), .12), mix(land[3], (0, 0, 0), .3)]
        for i, (x, y, s) in enumerate(picture["specks"]):
            k = (2 + 9 * s * y) * w / 2400 * (1.7 if kind == "meadow" else 1)
            draw.ellipse((X(x) - k, Y(.86 + .14 * y) - k, X(x) + k, Y(.86 + .14 * y) + k), fill=near[i % len(near)])
    if kind == "balloons":
        for i, (x, y, s, c) in enumerate(picture["balloons"]):
            y += .025 * math.sin(2 * math.pi * (t + i / 5))
            k, a, b = s * min(w, h) * .9, *[((226, 72, 66), (250, 220, 120)), ((40, 112, 178), (240, 240, 240)), ((238, 158, 44), (150, 60, 110)), ((44, 146, 120), (252, 240, 210))][c]
            draw.polygon([(X(x) - k * .55, Y(y) + k * .7), (X(x) + k * .55, Y(y) + k * .7), (X(x) + k * .16, Y(y) + k * 1.5), (X(x) - k * .16, Y(y) + k * 1.5)], fill=a)
            draw.ellipse((X(x) - k, Y(y) - k, X(x) + k, Y(y) + k), fill=a)
            draw.ellipse((X(x) - k * .55, Y(y) - k, X(x) + k * .55, Y(y) + k), fill=b)
            draw.ellipse((X(x) - k * .2, Y(y) - k, X(x) + k * .2, Y(y) + k), fill=a)
            draw.rectangle((X(x) - k * .17, Y(y) + k * 1.6, X(x) + k * .17, Y(y) + k * 1.86), fill=(96, 62, 40))
    if kind == "sea":
        ridge(0, .60, .06, land[0])
        water = WATER[picture["hour"]]
        draw.rectangle((0, Y(.62), w, h), fill=water)
        for x, y, s in picture["specks"]:
            along = 1 - abs(x - sx) * 1.6
            long = w * (.01 + .05 * s) * (.4 + y)
            x += .02 * math.sin(2 * math.pi * (t + s))
            draw.rectangle((X(x) - long, Y(.63 + .36 * y), X(x) + long, Y(.63 + .36 * y) + 2 + 5 * y), fill=(*mix(water, sun, .75 if along > .5 else .3), int(90 + 110 * s)))
        bx, by, k = .5 + .1 * math.sin(2 * math.pi * t), .70, min(w, h) * .07
        draw.polygon([(X(bx) - k * 1.2, Y(by)), (X(bx) + k * 1.2, Y(by)), (X(bx) + k * .7, Y(by) + k * .45), (X(bx) - k * .8, Y(by) + k * .45)], fill=(120, 56, 40))
        draw.polygon([(X(bx), Y(by) - k * .1), (X(bx), Y(by) - k * 2.2), (X(bx) + k * 1.1, Y(by) - k * .1)], fill=(250, 246, 236))
        draw.polygon([(X(bx) - k * .1, Y(by) - k * .1), (X(bx) - k * .1, Y(by) - k * 1.8), (X(bx) - k * .9, Y(by) - k * .1)], fill=(232, 120, 84))
    if kind == "town":
        ridge(0, .62, .06, land[0])
        for near in (0, 1):
            x = -.03
            for i, (wide, tall, s) in enumerate(picture["blocks"][near * 13:near * 13 + 13]):
                wide, tall = wide * (1 + .3 * near), tall * (1 - .35 * near)
                fill = mix(land[1 + near], land[2 + near], s)
                draw.rectangle((X(x), Y(.96 - tall), X(x + wide) - 3, h), fill=fill)
                rows, columns = int(tall * 22), max(2, int(wide * 46))
                for row in range(rows):
                    for column in range(columns):
                        lit = math.sin(i * 7.1 + row * 3.3 + column * 5.7 + near) > (.1 if night or picture["hour"] == "dusk" else .8)
                        cx, cy = x + wide * (column + .3) / columns, .975 - tall + row * .042
                        if cy < .97:
                            draw.rectangle((X(cx), Y(cy), X(cx) + w * wide / columns * .42, Y(cy + .017)), fill=(255, 220, 130) if lit else mix(fill, (255, 255, 255), .1))
                x += wide
        draw.rectangle((0, Y(.96), w, h + 1), fill=land[3])
    return image.resize(size, Image.LANCZOS)


def food(picture, w, h, dx, dy, t):
    """A plate seen from above."""
    image = Image.new("RGB", (w, h), picture["table"])
    draw = ImageDraw.Draw(image, "RGBA")
    for i in range(9):
        draw.rectangle((0, h * i / 9, w, h * i / 9 + 3), fill=(0, 0, 0, 22))
    cx, cy, r = (.5 + dx) * w, (.52 + dy) * h, min(w, h) * .40
    shade = Image.new("L", (w, h))
    ImageDraw.Draw(shade).ellipse((cx - r, cy - r * .9, cx + r * 1.06, cy + r * 1.12), fill=110)
    image.paste(Image.new("RGB", (w, h)), mask=shade.filter(ImageFilter.GaussianBlur(r / 12)))
    for k, fill in ((1, (250, 250, 247)), (.78, (238, 238, 233)), (.76, (246, 246, 242))):
        draw.ellipse((cx - r * k, cy - r * k, cx + r * k, cy + r * k), fill=fill)
    draw.ellipse((cx - r * .52, cy - r * .5, cx + r * .3, cy + r * .32), fill=(252, 246, 226))
    for x, y, s in picture["specks"][:120]:
        a, d = x * 6.3, y ** .5 * r * .38
        k = r * .035
        draw.ellipse((cx - r * .11 + d * math.cos(a) - k * 1.7, cy - r * .09 + d * math.sin(a) - k, cx - r * .11 + d * math.cos(a) + k * 1.7, cy - r * .09 + d * math.sin(a) + k), fill=(255, 253, 244) if s > .5 else (236, 226, 200))
    draw.ellipse((cx + r * .02, cy - r * .55, cx + r * .56, cy - r * .01), fill=(255, 255, 255))
    draw.ellipse((cx + r * .19, cy - r * .38, cx + r * .39, cy - r * .18), fill=(250, 178, 40))
    for i in range(5):
        a = .5 + i * .32
        x, y, k = cx + r * .55 * math.cos(a), cy + r * .55 * math.sin(a), r * .13
        draw.ellipse((x - k, y - k, x + k, y + k), fill=(206, 58, 44))
        draw.ellipse((x - k * .7, y - k * .7, x + k * .7, y + k * .7), fill=(232, 98, 70))
    for i in range(7):
        a = 2.5 + i * .17
        x, y, k = cx + r * .56 * math.cos(a), cy + r * .56 * math.sin(a), r * .1
        draw.ellipse((x - k * 1.4, y - k * .7, x + k * 1.4, y + k * .7), fill=(74, 148, 62) if i % 2 else (112, 178, 84))
    return image


if __name__ == "__main__":  # python scripts/scenery.py contact.png : one of each, to look at
    import random
    import sys
    rng = random.Random(3)
    sheet = Image.new("RGB", (4 * 330, 5 * 250))
    for n in range(20):
        sheet.paste(render(scene(rng), (320, 240)), ((n % 4) * 330, (n // 4) * 250))
    sheet.save(sys.argv[1])
