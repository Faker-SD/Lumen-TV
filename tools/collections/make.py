#!/usr/bin/env python3
"""The collections Lumen starts with (Discover, Platform Streaming, Genres, Decades): their list and their covers.

Writes collections/start.json and collections/<cover>.jpg into the TV's and the phone's assets. The covers are drawn
here: colours, shapes and an icon of Google's Material Icons (Apache 2.0), the title in Archivo (OFL). No service's
logo and no film's picture is in them. Run again after changing anything:

    python3 tools/collections/make.py MaterialIcons-Regular.otf icons.dart Archivo-ExtraBold.ttf
"""
import json, math, os, re, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..')
OUT = [os.path.join(ROOT, 'launcher/src/main/assets/collections'), os.path.join(ROOT, 'mobile/assets/collections')]
W, H, S = 640, 360, 2


def src(kind, sort='popularity.desc', **f):
    return {'provider': 'tmdb', 'mediaType': 'TV' if kind == 'tv' else 'MOVIE', 'title': '', 'sortBy': sort, 'filters': f}


def both(**f):
    return [src('movie', **f), src('tv', **f)]


NEW, TOP = 'primary_release_date.desc', 'vote_average.desc'
DISCOVER = [
    ('latest-movies', 'Latest Movies', 'local_movies', '#ff6a3d', '#8a1c4a', [src('movie', NEW, voteCountGte=50)]),
    ('latest-shows', 'Latest Shows', 'live_tv', '#2bb7da', '#1b3a8f', [src('tv', NEW, voteCountGte=20)]),
    ('trending-movies', 'Trending Movies', 'local_fire_department', '#ffb02e', '#c2341d', [src('movie')]),
    ('trending-shows', 'Trending Shows', 'trending_up', '#4fd08a', '#0f5b5c', [src('tv')]),
    ('top-movies', 'Top Rated Movies', 'star', '#f7c948', '#7a4b0c', [src('movie', TOP, voteCountGte=2000)]),
    ('top-shows', 'Top Rated Shows', 'emoji_events', '#b48cff', '#3c2388', [src('tv', TOP, voteCountGte=500)]),
]


def service(cid, name, a, b, ids, kinds=('movie', 'tv')):
    return (cid, name, None, a, b, [src(k, withWatchProviders=ids, watchRegion='{region}') for k in kinds])


SERVICES = [
    service('netflix', 'Netflix', '#c4161c', '#1a0506', '8|1796'),
    service('max', 'HBO Max', '#5a3df0', '#0a0b2e', '1899|384'),
    service('prime', 'Prime Video', '#1f9be8', '#0b2142', '9|119'),
    service('apple', 'Apple TV+', '#8b8f99', '#0c0d10', '350'),
    service('disney', 'Disney+', '#1f6fe0', '#071042', '337'),
    service('hulu', 'Hulu', '#22d07a', '#04261a', '15'),
    service('peacock', 'Peacock', '#e2b33c', '#1a1a1c', '386|387'),
    service('paramount', 'Paramount+', '#1c62ff', '#06164f', '531|2303|2616'),
    service('crunchyroll', 'Crunchyroll', '#ff8a2b', '#4a1a02', '283', ('tv',)),
]


def genre(cid, name, icon, a, b, movie, tv):
    return (cid, name, icon, a, b, ([src('movie', withGenres=movie, voteCountGte=50)] if movie else []) + ([src('tv', withGenres=tv, voteCountGte=20)] if tv else []))


GENRES = [
    genre('action', 'Action', 'bolt', '#ff5a36', '#5c0d12', '28', '10759'),
    genre('adventure', 'Adventure', 'explore', '#9ac43c', '#24471b', '12', '10759'),
    genre('animation', 'Animation', 'brush', '#ff7ab8', '#4b2a8c', '16', '16'),
    ('anime', 'Anime', 'auto_awesome', '#5ee0d0', '#3b2a9a', [src('tv', withGenres='16', withOriginalLanguage='ja', voteCountGte=20), src('movie', withGenres='16', withOriginalLanguage='ja', voteCountGte=50)]),
    genre('comedy', 'Comedy', 'sentiment_very_satisfied', '#ffd23f', '#c2570c', '35', '35'),
    genre('crime', 'Crime', 'fingerprint', '#c9a05a', '#2b1c10', '80', '80'),
    genre('documentary', 'Documentary', 'public', '#3fa7d6', '#12324a', '99', '99'),
    genre('drama', 'Drama', 'theater_comedy', '#c05fd0', '#34104c', '18', '18'),
    genre('family', 'Family', 'family_restroom', '#ff9f5a', '#a12a5e', '10751', '10751'),
    genre('fantasy', 'Fantasy', 'castle', '#8f7bff', '#1c1c5e', '14', '10765'),
    genre('history', 'History', 'account_balance', '#d8b37a', '#4e2f18', '36', None),
    genre('horror', 'Horror', 'nights_stay', '#a01b2c', '#080609', '27', None),
    genre('mystery', 'Mystery', 'search', '#4a7f9c', '#0f1c2c', '9648', '9648'),
    genre('romance', 'Romance', 'favorite', '#ff6f91', '#7a1743', '10749', None),
    genre('scifi', 'Sci-Fi', 'rocket_launch', '#35c9ff', '#1a1464', '878', '10765'),
    genre('thriller', 'Thriller', 'visibility', '#7f8a99', '#0c1016', '53', None),
]


def decade(y, a, b, icon):
    lo, hi = f'{y}-01-01', f'{y + 9}-12-31'
    return (f'decade-{y}', f'{y}s', icon, a, b, [src('movie', releaseDateGte=lo, releaseDateLte=hi, voteCountGte=200), src('tv', releaseDateGte=lo, releaseDateLte=hi, voteCountGte=60)])


DECADES = [
    decade(2020, '#ff5f8f', '#4a1c9c', 'stream'), decade(2010, '#38b6ff', '#123a8c', 'smartphone'), decade(2000, '#55d6a0', '#0d4f58', 'album'),
    decade(1990, '#ffb13d', '#8a2a7a', 'videogame_asset'), decade(1980, '#ff4fd0', '#2a1270', 'radio'), decade(1970, '#f2913d', '#6b2a12', 'brightness_7'),
    decade(1960, '#e8d05a', '#2f6b52', 'local_florist'),
    ('decade-classic', 'Before 1960', 'theaters', '#b9b4a6', '#24221e', [src('movie', releaseDateLte='1959-12-31', voteCountGte=100)]),
]
ALL = [('discover', 'Discover', DISCOVER), ('streaming', 'Platform Streaming', SERVICES), ('genres', 'Genres', GENRES), ('decades', 'Decades', DECADES)]


def rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))


def ground(a, b, seed):
    """The two colours across, with soft lights of the first: no edges, so it also stands behind a whole screen."""
    small = Image.new('RGB', (W // 4, H // 4))
    px = small.load()
    a, b = rgb(a), rgb(b)
    cx, cy = (0.72 + 0.1 * math.sin(seed), 0.34 + 0.12 * math.cos(seed * 1.7))
    for y in range(small.height):
        for x in range(small.width):
            u, v = x / small.width, y / small.height
            d = math.hypot((u - cx) * 1.25, v - cy)
            t = max(0.0, min(1.0, 1.12 - d * 1.25))
            t = t * t * (3 - 2 * t)
            px[x, y] = tuple(round(b[i] + (a[i] - b[i]) * t) for i in range(3))
    return small.resize((W * S, H * S), Image.BICUBIC)


def cover(name, icon, a, b, seed, icons, codes, face):
    im = ground(a, b, seed).convert('RGBA')
    over = Image.new('RGBA', im.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(over)
    if icon:
        f = ImageFont.truetype(icons, 270 * S)
        g = Image.new('RGBA', (330 * S, 330 * S), (0, 0, 0, 0))
        ImageDraw.Draw(g).text((165 * S, 165 * S), chr(codes[icon]), font=f, fill=(255, 255, 255, 235), anchor='mm')
        g = g.rotate(-9, resample=Image.BICUBIC)
        shade = Image.new('RGBA', g.size, (0, 0, 0, 0))
        shade.putalpha(g.getchannel('A').point(lambda v: v * 90 // 255))
        x, y = 335 * S, -5 * S
        over.alpha_composite(shade.filter(ImageFilter.GaussianBlur(14 * S)), (x, y + 12 * S))
        # faint, so the title leads
        g.putalpha(g.getchannel('A').point(lambda v: v * 92 // 255))
        over.alpha_composite(g, (x, y))
    else:
        # a service: its name alone, large, over a few wide arcs
        for k in range(4):
            r = (150 + 95 * k) * S
            c = (int(W * S * 0.93), int(H * S * 0.12))
            d.ellipse([c[0] - r, c[1] - r, c[0] + r, c[1] + r], outline=(255, 255, 255, 34 - 6 * k), width=26 * S)
    im.alpha_composite(over)
    # dark at the foot, under the words
    foot = Image.new('L', (1, H * S))
    for y in range(H * S):
        foot.putpixel((0, y), int(150 * max(0, (y / (H * S) - 0.45) / 0.55) ** 1.3))
    im.paste(Image.new('RGBA', im.size, (0, 0, 0, 255)), (0, 0), foot.resize(im.size))
    d = ImageDraw.Draw(im)
    size = 84 if not icon else 66
    words = name.split(' ')
    lines = [name] if len(name) < 12 or len(words) == 1 else [' '.join(words[:-1]), words[-1]]
    while True:
        f = ImageFont.truetype(face, size * S)
        if max(d.textlength(t, font=f) for t in lines) <= (W - 80) * S:
            break
        size -= 2
    y = (H - 34) * S
    for t in reversed(lines):
        d.text((38 * S, y), t, font=f, fill=(255, 255, 255, 255), anchor='ls')
        y -= int(size * 1.02 * S)
    return im.convert('RGB').resize((W, H), Image.LANCZOS)


def main():
    icons, dart, face = sys.argv[1:4]
    codes = {m[1]: int(m[2], 16) for m in re.finditer(r'static const IconData (\w+) = IconData\(\s*(0x[0-9a-f]+)', open(dart).read())}
    cols, n = [], 0
    for o in OUT:
        os.makedirs(o, exist_ok=True)
    os.makedirs(os.path.join(OUT[0], 'bg'), exist_ok=True)
    for cid, title, fs in ALL:
        folders = []
        for fid, name, icon, a, b, sources in fs:
            n += 1
            im = cover(name, icon, a, b, n, icons, codes, face)
            for o in OUT:
                im.save(os.path.join(o, fid + '.jpg'), quality=84)
            # the TV's: behind the whole screen while the folder is stood on, no words
            ground(a, b, n).resize((480, 270), Image.LANCZOS).save(os.path.join(OUT[0], 'bg', fid + '.jpg'), quality=82)
            folders.append({'id': fid, 'title': name, 'tileShape': 'LANDSCAPE', 'hideTitle': True, 'coverImageUrl': 'lumen:' + fid, 'sources': sources})
        cols.append({'id': cid, 'title': title, 'folders': folders})
    for o in OUT:
        json.dump(cols, open(os.path.join(o, 'start.json'), 'w'), indent=1)
    print(n, 'folders')


main()
