#!/usr/bin/env python3
#
# SPDX-FileCopyrightText: 2027 sameer745288
# SPDX-License-Identifier: Apache-2.0
#
"""Turns the artwork into the files that the apps and the recovery draw it from.

  artwork/generate.py [--fonts DIR]

Run it again only after changing jupiter.svg, the name or the letters below. The build uses the
written files and never runs this. DIR holds the Liberation Sans fonts for the name.
"""

import argparse
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

HERE = Path(__file__).resolve().parent
TOP = HERE.parents[2]
sys.path.insert(0, str(TOP / 'external/fonttools/Lib'))

from fontTools.pens.transformPen import TransformPen  # noqa: E402
from fontTools.pens.svgPathPen import SVGPathPen  # noqa: E402
from fontTools.ttLib import TTFont  # noqa: E402
from fontTools.varLib import instancer  # noqa: E402

SVG = '{http://www.w3.org/2000/svg}'
# From light to dark. The files hold the position in this list, never a color.
TONES = ['#d0f3f5', '#a6dfe4', '#8acbd3', '#71b7c1', '#579fa9', '#408691', '#2e707b', '#195560',
         '#103e49']
# Printable ASCII, the middle dot, the apostrophe and the ellipsis
LETTERS = [*range(0x20, 0x7f), 0xb7, 0x2019, 0x2026]
FLEX = 'external/roboto-flex-fonts/RobotoFlex-Regular.ttf'
MONO = 'frameworks/base/data/fonts/DroidSansMono.ttf'
FONTS = [
    ('text', FLEX, {'wght': 490, 'opsz': 16}),
    ('strong', FLEX, {'wght': 600, 'opsz': 17}),
    ('title', FLEX, {'wght': 640, 'opsz': 32}),
    ('mono', MONO, None),
]


def number(value):
    return f'{value:.2f}'.rstrip('0').rstrip('.').replace('-0.', '-.').lstrip('0') or '0'


def jupiter():
    """One line for each shape: layer, tone, opacity, line width or 0 to fill, round ends, path.

    The layers are the rear half of the ring, the planet, its spot and the front half of the ring.
    """
    rear, planet, front = ET.parse(HERE / 'jupiter.svg').getroot().find(f'{SVG}g')
    lines = []

    def add(layer, element):
        get = element.get
        if element.tag == f'{SVG}ellipse':
            rx, ry = get('rx'), get('ry')
            path = f'M-{rx} 0A{rx} {ry} 0 0 1 {rx} 0A{rx} {ry} 0 0 1 -{rx} 0Z'
        else:
            path = get('d')
        line = get('fill') in (None, 'none')
        color = get('stroke') if line else get('fill')
        if color.startswith('url'):
            return  # The shading is drawn in code
        lines.append(' '.join([layer, str(TONES.index(color)), number(float(get('opacity', 1))),
                               get('stroke-width') if line else '0',
                               '1' if get('stroke-linecap') == 'round' else '0', path]))

    for layer, group in (('r', rear), ('p', planet), ('f', front)):
        for element in group:
            if element.tag == f'{SVG}g':
                assert element.get('transform') == 'translate(-38 42) rotate(4)'
                for child in element:
                    add('s', child)
            else:
                add(layer, element)
    return lines


def letter_path(glyphs, name, transform):
    pen = SVGPathPen(glyphs, ntos=number)
    glyphs[name].draw(TransformPen(pen, transform))
    return pen.getCommands()


def name(fonts):
    """The name as shapes: 36 high letters that are 172 wide, and the small raised word."""
    words = [('LineageOS', 'LiberationSans-Bold.ttf', 36, -1.6, 0, 36, 172),
             ('Enhanced', 'LiberationSans-BoldItalic.ttf', 15, 0, 175, 15, 66)]
    paths = []
    for text, file, size, spacing, left, baseline, width in words:
        font = TTFont(fonts / file)
        glyphs, cmap = font.getGlyphSet(), font.getBestCmap()
        scale = size / font['head'].unitsPerEm
        steps = [glyphs[cmap[ord(c)]].width * scale + spacing for c in text]
        stretch = width / sum(steps)
        x, path = left, ''
        for c, step in zip(text, steps):
            path += letter_path(glyphs, cmap[ord(c)],
                                (scale * stretch, 0, 0, -scale, x, baseline))
            x += step * stretch
        paths.append(path)
    return paths


def letters():
    """For each font its name, then for each letter its code, width and path, 1000 units high."""
    lines = []
    for font_name, file, axes in FONTS:
        font = TTFont(TOP / file)
        if axes:
            limits = {axis.axisTag: axis.defaultValue for axis in font['fvar'].axes}
            font = instancer.instantiateVariableFont(font, {**limits, **axes})
        glyphs, cmap = font.getGlyphSet(), font.getBestCmap()
        scale = 1000 / font['head'].unitsPerEm
        lines.append(f'font {font_name}')
        for code in LETTERS:
            if code not in cmap:
                continue
            path = letter_path(glyphs, cmap[code], (scale, 0, 0, -scale, 0, 0))
            path = re.sub(r'-?\d*\.\d+', lambda m: str(round(float(m[0]))), path)
            lines.append(f'{code} {round(glyphs[cmap[code]].width * scale)} {path}'.rstrip())
    return lines


def write(path, text):
    path.write_text(text)
    print(f'{path.relative_to(HERE.parent)}: {len(text)} bytes')


def main():
    parser = argparse.ArgumentParser(description=__doc__.split('\n')[0])
    parser.add_argument('--fonts', type=Path, default=Path('/usr/share/fonts/truetype'))
    words = name(parser.parse_args().fonts)

    write(HERE / 'res/raw/lineage_enhanced_jupiter.txt', '\n'.join(jupiter()) + '\n')
    write(HERE.parent / 'recovery/name.txt', '\n'.join(words) + '\n')
    write(HERE.parent / 'recovery/letters.txt', '\n'.join(letters()) + '\n')
    shapes = '\n'.join(
        f'    <path\n        android:fillColor="#000000"\n        android:pathData="{path}" />'
        for path in words)
    write(HERE / 'res/drawable/lineage_enhanced_name.xml', f'''<?xml version="1.0" encoding="utf-8"?>
<!--
     SPDX-FileCopyrightText: 2027 sameer745288
     SPDX-License-Identifier: Apache-2.0
-->
<!-- Written by artwork/generate.py -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="241dp"
    android:height="45dp"
    android:viewportWidth="241"
    android:viewportHeight="45">
{shapes}
</vector>
''')


if __name__ == '__main__':
    main()
