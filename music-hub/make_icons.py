#!/usr/bin/env python3
import os

out = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'res', 'drawable')
os.makedirs(out, exist_ok=True)
W = '#FFFFFFFF'


def s(d, w='2.0'):
    return (
        f'<path android:strokeColor="{W}" android:strokeWidth="{w}" '
        f'android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{d}"/>'
    )


def f(d, c=W):
    return f'<path android:fillColor="{c}" android:pathData="{d}"/>'


def write(name, body, size='24'):
    with open(os.path.join(out, name), 'w', encoding='utf-8') as fp:
        fp.write(
            '<vector xmlns:android="http://schemas.android.com/apk/res/android" '
            f'android:width="{size}dp" android:height="{size}dp" '
            f'android:viewportWidth="24" android:viewportHeight="24">{body}</vector>\n'
        )


# Original app icon: emerald rounded square with 3 ascending soundwave bars.
with open(os.path.join(out, 'ic_app.xml'), 'w', encoding='utf-8') as fp:
    fp.write(
        '<vector xmlns:android="http://schemas.android.com/apk/res/android" '
        'android:width="48dp" android:height="48dp" '
        'android:viewportWidth="48" android:viewportHeight="48">'
        '<path android:fillColor="#FF18C964" '
        'android:pathData="M12,2h24c5.52,0 10,4.48 10,10v24c0,5.52 -4.48,10 -10,10H12c-5.52,0 -10,-4.48 -10,-10V12C2,6.48 6.48,2 12,2z"/>'
        '<path android:fillColor="#FFFFFFFF" '
        'android:pathData="M13,21h4v13h-4zM22,14h4v20h-4zM31,18h4v16h-4z"/>'
        '</vector>\n'
    )

write('ic_home.xml', s('M3 10.5L12 3l9 7.5V20a1 1 0 0 1-1 1h-5.5v-6.5h-5V21H4a1 1 0 0 1-1-1z'))
write('ic_search.xml', s('M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM20.5 20.5l-4.2-4.2'))
write('ic_library.xml', s('M5 4v16M10 4v16M15 4l5 16'))
write('ic_usb.xml', s('M12 3v14M12 3l-3 3M12 3l3 3M12 11l-4 2v2M12 9l4 2v2M7 15h2v2H7z') + f('M10.5 19a1.5 1.5 0 1 0 3 0 1.5 1.5 0 0 0-3 0z'))
write('ic_waves.xml', s('M5 10v4M9.5 7v10M14.5 5v14M19 9v6', '2.3'))
write('ic_ytmusic.xml', s('M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18z') + f('M10 8.5l6 3.5-6 3.5z'))
write('ic_play.xml', f('M7 4.5l13 7.5-13 7.5z'))
write('ic_pause.xml', f('M6.5 4h4v16h-4zM13.5 4h4v16h-4z'))
write('ic_prev.xml', f('M18.5 5v14L8.5 12zM5.5 5h2.5v14H5.5z'))
write('ic_next.xml', f('M5.5 5v14L15.5 12zM16 5h2.5v14H16z'))
write('ic_shuffle.xml', s('M3 7h4l10 10h4M3 17h4l3-3M14 10l3-3h4M18.5 4.5L21 7l-2.5 2.5M18.5 14.5L21 17l-2.5 2.5'))
write('ic_repeat.xml', s('M17 3l3 3-3 3M4 11V9a3 3 0 0 1 3-3h13M7 21l-3-3 3-3M20 13v2a3 3 0 0 1-3 3H4'))
write('ic_repeat_one.xml', s('M17 3l3 3-3 3M4 11V9a3 3 0 0 1 3-3h13M7 21l-3-3 3-3M20 13v2a3 3 0 0 1-3 3H4M11 10.5l1.5-1v5'))
write('ic_queue.xml', s('M4 6h16M4 11h11M4 16h9M17 14v6M17 14l4 1.5'))
write('ic_down.xml', s('M6 9l6 6 6-6', '2.3'))
write('ic_back.xml', s('M15 6l-6 6 6 6', '2.3'))
write('ic_heart.xml', s('M12 20s-7-4.5-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.5-7 10-7 10z'))
write('ic_heart_fill.xml', f('M12 20s-7-4.5-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.5-7 10-7 10z'))
write('ic_folder.xml', s('M3 6.5h6l2 2.5h10v9.5H3z'))
write('ic_disc.xml', s('M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 14.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5z'))
write('ic_note.xml', s('M9 17.5V5.5l10-2v12M9 17.5a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0zM19 15.5a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0z'))
write('ic_stat_music.xml', f('M9 17.5V5.5l10-2v12M9 17.5a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0z'))
print('Generated', len(os.listdir(out)), 'drawables')
