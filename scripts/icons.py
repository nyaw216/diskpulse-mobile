#!/usr/bin/env python3
"""Convert Lucide SVGs to Android VectorDrawables (app/src/main/res/drawable/ic_<name>.xml).

Icons come from the npm package lucide-static, version 1.96.0 (https://lucide.dev, ISC license).

    npm pack lucide-static@1.96.0       # then unpack the .tgz
    python scripts/icons.py <unpacked>/package/icons

The stroke is white so that Compose can tint each icon. Standard library only.
"""

from __future__ import annotations

import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

OUT = Path(__file__).resolve().parents[1] / "app" / "src" / "main" / "res" / "drawable"

ICONS = """
sparkles hard-drive images layout-grid gauge history settings circle-help ellipsis-vertical
arrow-left chevron-down chevron-right chevron-up check x search trash-2 lock lock-open
folder folder-open folder-lock file file-text file-archive file-video file-image file-audio
package package-check package-x archive archive-restore play pause volume-2 volume-x
maximize columns-2 rotate-ccw refresh-cw triangle-alert circle-check circle-minus
circle-alert info shield-check external-link thermometer battery-low battery-charging power
clock calendar smartphone memory-stick usb message-circle message-square send download copy
camera monitor-play scroll-text sun moon sun-moon languages bell arrow-down-wide-narrow
list-filter list-checks heart zap layers database sticker mic music film image hand recycle
eye plus circle circle-dot gamepad-2 cpu box loader-circle undo-2 map-pin app-window
key-round badge-check
""".split()

# Names that Lucide has since renamed. The drawable keeps the name on the left.
RENAMED = {
    "history": "rotate-ccw-clock",
    "circle-help": "circle-question-mark",
    "trash-2": "trash",
    "file-video": "file-play",
    "file-audio": "file-headphone",
    "archive-restore": "archive-arrow-up",
    "triangle-alert": "triangle-exclamation-point",
    "circle-alert": "circle-exclamation-point",
    "music": "eighth-notes",
}

# One path token: a command letter or a number.
NUMBER = re.compile(r"[+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?")
SEPARATOR = re.compile(r"[\s,]*")


def fmt(value: float) -> str:
    text = f"{value:.4f}".rstrip("0").rstrip(".")
    return "0" if text in ("", "-0") else text


def normalize_path(data: str) -> str:
    """Rewrite SVG path data with every number separated.

    SVG lets arc flags run into the next number ("a1 1 0 011 1"); Android's
    parser reads that as a single number, so the flags are split out here.
    """
    out: list[str] = []
    command, index, pos = "", 0, SEPARATOR.match(data).end()
    while pos < len(data):
        if data[pos].isalpha():
            command, index = data[pos], 0
            if command not in "MmLlHhVvCcSsQqTtAaZz":
                raise ValueError(f"unknown path command {command!r} in {data!r}")
            out.append(command)
            pos += 1
        elif command in "aA" and index % 7 in (3, 4):
            if data[pos] not in "01":
                raise ValueError(f"bad arc flag in {data!r}")
            out.append(data[pos])
            index += 1
            pos += 1
        else:
            match = NUMBER.match(data, pos)
            if not match:
                raise ValueError(f"bad path data at {pos} in {data!r}")
            out.append(match.group())
            index += 1
            pos = match.end()
        pos = SEPARATOR.match(data, pos).end()
    text = ""
    for token in out:
        if token.isalpha():
            text += token
        else:
            text += token if not text or text[-1].isalpha() else " " + token
    return text


def ellipse(cx: float, cy: float, rx: float, ry: float) -> str:
    arc = f"A{fmt(rx)} {fmt(ry)} 0 1 0 "
    return f"M{fmt(cx - rx)} {fmt(cy)}{arc}{fmt(cx + rx)} {fmt(cy)}{arc}{fmt(cx - rx)} {fmt(cy)}Z"


def rect(x: float, y: float, w: float, h: float, rx: float, ry: float) -> str:
    rx, ry = min(rx, w / 2), min(ry, h / 2)
    if rx <= 0 or ry <= 0:
        return f"M{fmt(x)} {fmt(y)}H{fmt(x + w)}V{fmt(y + h)}H{fmt(x)}Z"

    def corner(cx: float, cy: float) -> str:
        return f"A{fmt(rx)} {fmt(ry)} 0 0 1 {fmt(cx)} {fmt(cy)}"

    return (
        f"M{fmt(x + rx)} {fmt(y)}H{fmt(x + w - rx)}{corner(x + w, y + ry)}"
        f"V{fmt(y + h - ry)}{corner(x + w - rx, y + h)}"
        f"H{fmt(x + rx)}{corner(x, y + h - ry)}"
        f"V{fmt(y + ry)}{corner(x + rx, y)}Z"
    )


def path_data(element: ET.Element) -> str:
    tag = element.tag.rsplit("}", 1)[-1]
    if element.get("transform") is not None:
        raise ValueError(f"<{tag}> has a transform, which is not supported")

    def num(name: str) -> float:
        return float(element.get(name, "0"))

    if tag == "path":
        # A leading "m" stays as it is: Android starts at 0,0, so it is absolute there too,
        # and the pairs after it remain relative lines (writing "M" would break them).
        return normalize_path(element.get("d", ""))
    if tag == "circle":
        return ellipse(num("cx"), num("cy"), num("r"), num("r"))
    if tag == "ellipse":
        return ellipse(num("cx"), num("cy"), num("rx"), num("ry"))
    if tag == "rect":
        rx = element.get("rx", element.get("ry", "0"))
        ry = element.get("ry", rx)
        return rect(num("x"), num("y"), num("width"), num("height"), float(rx), float(ry))
    if tag == "line":
        return f"M{fmt(num('x1'))} {fmt(num('y1'))}L{fmt(num('x2'))} {fmt(num('y2'))}"
    if tag in ("polyline", "polygon"):
        values = [float(v) for v in NUMBER.findall(element.get("points", ""))]
        if len(values) < 4 or len(values) % 2:
            raise ValueError(f"<{tag}> has bad points")
        points = [f"{fmt(x)} {fmt(y)}" for x, y in zip(values[::2], values[1::2])]
        return "M" + "L".join(points) + ("Z" if tag == "polygon" else "")
    raise ValueError(f"unsupported element <{tag}>")


def convert(svg: str) -> str:
    root = ET.fromstring(svg)
    if root.get("viewBox") != "0 0 24 24":
        raise ValueError(f"unexpected viewBox {root.get('viewBox')!r}")
    paths = ""
    for child in root:
        # Lucide fills a few tiny dots; without the fill they can render with a pinhole.
        fill = child.get("fill")
        if fill not in (None, "none", "currentColor"):
            raise ValueError(f"unexpected fill {fill!r}")
        paths += (
            "    <path\n"
            f'        android:pathData="{path_data(child)}"\n'
            + ('        android:fillColor="#FFFFFFFF"\n' if fill == "currentColor" else "")
            + '        android:strokeColor="#FFFFFFFF"\n'
            '        android:strokeLineCap="round"\n'
            '        android:strokeLineJoin="round"\n'
            '        android:strokeWidth="2" />\n'
        )
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="24dp"\n'
        '    android:height="24dp"\n'
        '    android:viewportWidth="24"\n'
        '    android:viewportHeight="24">\n'
        f"{paths}</vector>\n"
    )


def main() -> int:
    if len(sys.argv) != 2:
        print("usage: icons.py <folder with Lucide SVGs>", file=sys.stderr)
        return 2
    source = Path(sys.argv[1])
    files = {name: source / f"{RENAMED.get(name, name)}.svg" for name in ICONS}
    missing = [str(path) for path in files.values() if not path.is_file()]
    if missing:
        print("missing SVGs:", *missing, sep="\n  ", file=sys.stderr)
        return 1
    # Convert everything before writing, so a bad SVG leaves the drawables untouched.
    drawables = {name: convert(path.read_text(encoding="utf-8")) for name, path in files.items()}
    OUT.mkdir(parents=True, exist_ok=True)
    for name, xml in drawables.items():
        (OUT / f"ic_{name.replace('-', '_')}.xml").write_text(xml, encoding="utf-8", newline="\n")
    print(f"{len(drawables)} icons written to {OUT}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
