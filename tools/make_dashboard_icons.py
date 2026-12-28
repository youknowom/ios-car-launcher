"""Generate original, iOS-inspired dashboard artwork for Android VectorDrawable."""
from pathlib import Path
import math

ROOT = Path(__file__).resolve().parents[1] / "res" / "drawable"


def contour(radius, exponent=4.5, count=80):
    points = []
    for i in range(count):
        angle = 2 * math.pi * i / count
        x, y = math.cos(angle), math.sin(angle)
        points.append((24 + radius * math.copysign(abs(x) ** (2 / exponent), x),
                       24 + radius * math.copysign(abs(y) ** (2 / exponent), y)))
    return polygon(points)


def polygon(points):
    return "M" + " L".join("%.2f %.2f" % point for point in points) + " Z"


def circle(x, y, r):
    return "M%.2f %.2f a%.2f %.2f 0 1 0 0 %.2f a%.2f %.2f 0 1 0 0 -%.2f Z" % (
        x, y-r, r, r, 2*r, r, r, 2*r)


def gear(teeth, outer, inner):
    points = []
    for i in range(teeth * 4):
        angle = 2 * math.pi * i / (teeth * 4) - math.pi / 2
        r = outer if i % 4 in (1, 2) else inner
        points.append((24 + r * math.cos(angle), 24 + r * math.sin(angle)))
    return polygon(points)


def solid(path, color, even=False):
    rule = ' android:fillType="evenOdd"' if even else ""
    return '<path android:fillColor="%s"%s android:pathData="%s"/>\n' % (color, rule, path)


def line(path, color, width):
    return ('<path android:fillColor="#00000000" android:strokeColor="%s" '
            'android:strokeWidth="%s" android:strokeLineCap="round" '
            'android:strokeLineJoin="round" android:pathData="%s"/>\n') % (color, width, path)


def gradient(path, top, bottom, even=False):
    rule = ' android:fillType="evenOdd"' if even else ""
    return ('<path%s android:pathData="%s"><aapt:attr name="android:fillColor">'
            '<gradient android:type="linear" android:startX="16" android:startY="4" '
            'android:endX="32" android:endY="44" android:startColor="%s" '
            'android:endColor="%s"/></aapt:attr></path>\n') % (rule, path, top, bottom)


colors = {
    "radio": ("#FFFF6578", "#FFF52D26"),
    "light": ("#FFFFD34D", "#FFF1A000"),
    "dark": ("#FF304B72", "#FF0B172A"),
    "settings": ("#FFB2B6BF", "#FF626A78"),
    "mute": ("#FF48DC6A", "#FF13AE46"),
    "park": ("#FF27C5F3", "#FF0566D9"),
    "fuel": ("#FFFF7446", "#FFF13020"),
}


def artwork(name):
    if name == "settings":
        return (
            solid(circle(24, 24, 19), "#70434A57")
            + gradient(gear(18, 17.2, 15.3) + circle(24, 24, 11.5),
                       "#FFF5F6F8", "#FF9BA2AD", True)
            + line(circle(24, 24, 13.1), "#FF69717D", 0.8)
            + gradient(gear(10, 9.8, 8.2) + circle(24, 24, 4.5),
                       "#FFE9ECF0", "#FF9AA2AF", True)
            + solid(circle(24, 24, 3.2), "#FF687281")
            + solid(circle(23.3, 23.2, 1.1), "#FFBFC5CE")
        )
    if name == "light":
        bulb = "M24 9 C15 9 11 18 15.5 25.5 Q20 30 20 33 H28 Q28 30 32.5 25.5 C37 18 33 9 24 9 Z"
        return (gradient(bulb, "#FFFFFFFF", "#FFFFEAB2")
                + line("M18 19 Q18 14 23 13", "#FFFFFFFF", 1.8)
                + solid("M20 35 H28 V37 H20 Z M21 39 H27 Q26 42 24 42 Q22 42 21 39 Z", "#FFFFF6DB"))
    if name == "dark":
        moon = "M31 9 C18 10 11 20 15 30 C19 40 32 42 39 32 C27 36 18 24 24 14 Q27 10 31 9 Z"
        return gradient(moon, "#FFFFFFFF", "#FFC9D8ED")
    if name == "radio":
        return (line("M17 12 Q10 19 17 26 M12 8 Q2 19 12 30 M31 12 Q38 19 31 26 M36 8 Q46 19 36 30", "#FFFFF5F3", 2)
                + solid(circle(24, 18, 3.5), "#FFFFFFFF")
                + line("M23 23 L16 37 L24 34 L32 37 L25 23 M19 31 H29", "#FFFFFFFF", 2.2))
    paths = {
        "mute": "M10 20 H16 L24 13 V35 L16 28 H10 Z",
        "park": "M15 10 H26 Q35 10 35 20 Q35 29 26 29 H20 V38 H15 Z M20 15 V24 H26 Q30 24 30 20 Q30 15 26 15 Z",
        "fuel": "M12 10 H28 V36 H31 V39 H9 V36 H12 Z M16 14 V22 H24 V14 Z M29 13 L36 19 V31 Q36 34 34 34 Q31 34 31 30 V25 H28 V22 H33 V30 Q33 32 34 31 V20 L28 15 Z",
    }
    result = gradient(paths[name], "#FFFFFFFF", "#FFE3EBF5", name in ("park", "fuel"))
    if name == "mute":
        result += line("M29 18 Q35 24 29 30 M33 13 Q44 24 33 35", "#FFFFFFFF", 2.5)
    return result


for name, (top, bottom) in colors.items():
    xml = ('<vector xmlns:android="http://schemas.android.com/apk/res/android" '
           'xmlns:aapt="http://schemas.android.com/aapt" android:width="48dp" '
           'android:height="48dp" android:viewportWidth="48" android:viewportHeight="48">\n')
    xml += gradient(contour(22), top, bottom)
    xml += line(contour(21.6), "#33FFFFFF", 0.65)
    xml += artwork(name) + "</vector>\n"
    (ROOT / ("ic_dash_" + name + ".xml")).write_text(xml, encoding="utf-8")
