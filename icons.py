#!/usr/bin/env python3
"""Writes Car OS icons as iOS-style continuous-curvature squircle gradient vector drawables."""
import math

note = 'M9 18V5l11-2v13M9 18a3 3 0 1 1-6 0 3 3 0 0 1 6 0zM20 16a3 3 0 1 1-6 0 3 3 0 0 1 6 0z'
cloud = 'M7 15a4.5 4.5 0 0 1 .4-9A6 6 0 0 1 19 8a3.6 3.6 0 0 1-.6 7z'
sun = 'M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM12 2v3M12 19v3M2 12h3M19 12h3M5 5l2 2M17 17l2 2M5 19l2-2M17 7l2-2'

line = {
    'music': note,
    'cloud': cloud,
    'sun': sun,
    'moon': 'M20 14a8.5 8.5 0 1 1-10-10 7 7 0 0 0 10 10z',
    'video': 'M3 5h18v14H3zM10 9l5 3-5 3z',
    'phone': 'M6 3h4l1.5 5-2.5 2a12 12 0 0 0 5 5l2-2.5 5 1.5v4a2 2 0 0 1-2 2A16 16 0 0 1 4 5a2 2 0 0 1 2-2z',
    'pump': 'M5 21V5a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v16M3 21h14M8 7h4v4H8zM15 11h2a2 2 0 0 1 2 2v3a1.5 1.5 0 0 0 3 0V9l-3-3',
    'apps': 'M4 4h6v6H4zM14 4h6v6h-6zM4 14h6v6H4zM14 14h6v6h-6z',
    'close': 'M6 6l12 12M18 6L6 18',
    'paper': 'M6 3h9l4 4v14H6zM14 3v5h5M9 13h7M9 17h5',
    'clock': 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3 2',
    'park': 'M4 4h16v16H4zM10 17V7h3a3 3 0 0 1 0 6h-3',
    'bluetooth': 'M7 7l10 10-5 4V3l5 4L7 17',
    'car': 'M5 16v-4l2-5h10l2 5v4zM5 12h14M7 16v3M17 16v3M8 14h.01M16 14h.01',
    'web': 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18',
    'files': 'M3 6h6l2 3h10v11H3z',
    'pin': 'M12 21s7-6.2 7-11.5A7 7 0 0 0 5 9.5C5 14.8 12 21 12 21zM12 7v5M9.5 9.5h5',
    'store': 'M5 3l14 9-14 9zM5 3l9 12.2M5 21l9-12.2',
    'radio': 'M4 9h16v11H4zM6 9l11-5M8 16a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3zM13 13h4M13 16h4',
    'settings': 'M4 7h9M17 7h3M4 17h3M11 17h9M15 9a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM9 19a2 2 0 1 0 0-4 2 2 0 0 0 0 4z',
    'eq': 'M5 21v-7M5 10V3M12 21v-9M12 8V3M19 21v-5M19 12V3M2 14h6M9 8h6M16 16h6',
    'terminal': 'M3 5h18v14H3zM7 9l3 3-3 3M12 15h5',
    'fog': 'M4 6h12M7 10h13M4 14h14M8 18h11',
    'rain': cloud + 'M9 18l-1 3M13 18l-1 3M17 18l-1 3',
    'storm': cloud + 'M13 14l-3 4h4l-3 4',
    'snow': cloud + 'M9 18v3M13 18v3M17 18v3M7.7 19.5h2.6M11.7 19.5h2.6M15.7 19.5h2.6',
    'plus': 'M12 5v14M5 12h14',
    'wind': 'M3 9h11a3 3 0 1 0-3-3M3 13h15a3 3 0 1 1-3 3M3 17h7',
    'hot': 'M10 14V5a2 2 0 1 1 4 0v9a4 4 0 1 1-4 0zM12 9v8',
    'offline': 'M15.5 11.2a3.5 3.5 0 0 0-6.2-2.1M13 5.2V4M17.2 6.8l.9-.9M18.8 11H20M6.5 18.2h10a3.6 3.6 0 0 0 .5-7.1 5.2 5.2 0 0 0-10-.6 3.9 3.9 0 0 0-.5 7.7z',
    'auto': 'M10 17H3V5h18v4M14 12h6v9h-6zM16.5 18.5h1',
    'aqi': 'M3 8.5h11a2.5 2.5 0 1 0-2.5-2.5M3 13h15a2.5 2.5 0 1 1-2.5 2.5M3 17.5h8.5',
}

solid = {
    'maps': 'M12 2.5l7.5 18.5-7.5-4.2L4.5 21z',
    'prev': 'M19.5 4.5v15L8 12zM4.5 4.5h3v15h-3z',
    'next': 'M4.5 4.5v15L16 12zM16.5 4.5h3v15h-3z',
    'play': 'M6.5 3.5l14 8.5-14 8.5z',
    'pause': 'M6 4h4.2v16H6zM13.8 4H18v16h-4.2z',
}

speaker = 'M3 9v6h4l5 5V4L7 9z'

# iOS-style vertical gradient pairs: (light top, saturated bottom)
GRAD = {
    'maps':      ('#FF34C759', '#FF34C759'),  # green
    'pin':       ('#FF34C759', '#FF34C759'),  # green
    'auto':      ('#FF58D4E8', '#FF1D9EB3'),  # teal-blue
    'music':     ('#FFFF5E7E', '#FFF51E4A'),  # pink
    'prev':      ('#FFFF5E7E', '#FFF51E4A'),  # pink
    'play':      ('#FFFF5E7E', '#FFF51E4A'),  # pink
    'pause':     ('#FFFF5E7E', '#FFF51E4A'),  # pink
    'next':      ('#FFFF5E7E', '#FFF51E4A'),  # pink
    'video':     ('#FFFF6961', '#FFE62920'),  # red
    'radio':     ('#FFFFB340', '#FFF07F00'),  # orange
    'pump':      ('#FFFFB340', '#FFF07F00'),  # orange
    'park':      ('#FF007AFF', '#FF007AFF'),  # blue
    'clock':     ('#FFFFFFFF', '#FFF2F2F7'),  # clock face
    'paper':     ('#FFFFB340', '#FFF07F00'),  # orange
    'car':       ('#FF007AFF', '#FF007AFF'),  # blue
    'bluetooth': ('#FF007AFF', '#FF007AFF'),  # blue
    'sound':     ('#FF34C759', '#FF34C759'),  # green
    'muted':     ('#FF5A5A5E', '#FF2C2C2E'),  # dark slate (pops on red muted tile)
    'moon':      ('#FF7D7AFF', '#FF4B49C6'),  # indigo/purple
    'sun':       ('#FFFFC233', '#FFFF8800'),  # warm orange
    'apps':      ('#FF48484A', '#FF3A3A3C'),  # indigo/purple
    'close':     ('#FFFF6961', '#FFE62920'),  # red
    'plus':      ('#FF34C759', '#FF34C759'),  # green
    'settings':  ('#FFAEAEB2', '#FF6E6E73'),  # cool gray
    'eq':        ('#FFAEAEB2', '#FF6E6E73'),  # cool gray
    'terminal':  ('#FF5A5A5E', '#FF2C2C2E'),  # dark slate
    'phone':     ('#FF34C759', '#FF34C759'),  # green
    'web':       ('#FF007AFF', '#FF007AFF'),  # blue
    'files':     ('#FF64D2FF', '#FF0A93E6'),  # sky blue
    'store':     ('#FF007AFF', '#FF007AFF'),  # blue
    'cloud':     ('#FF64D2FF', '#FF0A93E6'),  # sky blue
    'rain':      ('#FF007AFF', '#FF007AFF'),  # blue
    'storm':     ('#FF7D7AFF', '#FF4B49C6'),  # indigo/purple
    'snow':      ('#FF70D7FF', '#FF1898D6'),  # cyan-blue
    'fog':       ('#FF5AC8FA', '#FF2497B3'),  # cool teal
    'wind':      ('#FF58D4E8', '#FF1D9EB3'),  # teal
    'hot':       ('#FFFF6961', '#FFE62920'),  # red
    'offline':   ('#FF64D2FF', '#FF1E90E6'),  # sky blue
    'aqi':       ('#FF34C759', '#FF34C759'),  # green
}

W = '#FFFFFFFF'


def squircle_path(cx=24.0, cy=24.0, r=22.0, n=4.5, steps=56):
    """Generates a smooth continuous-curvature superellipse squircle path."""
    pts = []
    for i in range(steps):
        t = 2.0 * math.pi * i / steps
        ct, st = math.cos(t), math.sin(t)
        x = cx + r * math.copysign(abs(ct) ** (2.0 / n), ct)
        y = cy + r * math.copysign(abs(st) ** (2.0 / n), st)
        pts.append(f'{x:.2f},{y:.2f}')
    return 'M' + 'L'.join(pts) + 'Z'


SQUIRCLE = squircle_path(r=22.0)
INNER_RIM = squircle_path(r=21.2)


def stroke(d):
    return (
        f'<path android:strokeColor="{W}" android:strokeWidth="2.0" '
        f'android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{d}"/>'
    )


def fill(d):
    return f'<path android:fillColor="{W}" android:pathData="{d}"/>'


out = {k: stroke(v) for k, v in line.items()} | {k: fill(v) for k, v in solid.items()}
out['clock'] = '<path android:strokeColor="#FF1C1C1E" android:strokeWidth="2" android:strokeLineCap="round" android:pathData="M12 5v7l4 3"/><path android:strokeColor="#FFFF9500" android:strokeWidth="1.2" android:strokeLineCap="round" android:pathData="M12 12l-4 5"/>'
out['sound'] = fill(speaker) + stroke('M16 8.5a5 5 0 0 1 0 7M19 6a9 9 0 0 1 0 12')
out['muted'] = fill(speaker) + stroke('M16 9l6 6M22 9l-6 6')

for k, glyph in out.items():
    top, bot = GRAD.get(k, ('#FF007AFF', '#FF007AFF'))
    xml = (
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" '
        'xmlns:aapt="http://schemas.android.com/aapt" '
        'android:width="48dp" android:height="48dp" '
        'android:viewportWidth="48" android:viewportHeight="48">'
        f'<path android:pathData="{SQUIRCLE}">'
        '<aapt:attr name="android:fillColor">'
        '<gradient android:type="linear" android:startX="24" android:startY="2" '
        f'android:endX="24" android:endY="46" android:startColor="{top}" android:endColor="{bot}"/>'
        '</aapt:attr></path>'
        # White glyph at ~55% of the 44x44 squircle tile (24 * 1.01 = 24.24).
        f'<group android:translateX="11.88" android:translateY="11.88" '
        f'android:scaleX="1.01" android:scaleY="1.01">{glyph}</group>'
        '</vector>\n'
    )
    with open(f'res/drawable/ic_{k}.xml', 'w', encoding='utf-8') as f:
        f.write(xml)

# Monochrome notification icon (required by Android status bar).
with open('res/drawable/ic_stat_nav.xml', 'w', encoding='utf-8') as f:
    f.write(
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" '
        'android:width="24dp" android:height="24dp" '
        'android:viewportWidth="24" android:viewportHeight="24">'
        '<path android:fillColor="#FFFFFFFF" android:pathData="M12 2.5l7.5 18.5-7.5-4.2L4.5 21z"/>'
        '</vector>\n'
    )

print(len(out), 'gradient squircle icons + ic_stat_nav')
