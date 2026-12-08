import re, sys, os
src, out = sys.argv[1], sys.argv[2]
for f in sorted(os.listdir(src)):
    if not f.endswith('.svg'): continue
    s = open(os.path.join(src, f)).read()
    paths = []
    for m in re.finditer(r'<(path|circle|rect)\b([^>]*)/?>', s):
        tag, attrs = m.group(1), m.group(2)
        a = dict(re.findall(r'([\w-]+)="([^"]*)"', attrs))
        if a.get('fill') == 'none': continue
        if tag == 'path': d = a['d']
        elif tag == 'circle':
            cx, cy, r = float(a['cx']), float(a['cy']), float(a['r'])
            d = f"M{cx-r},{cy}a{r},{r} 0 1,0 {2*r},0a{r},{r} 0 1,0 {-2*r},0z"
        else:
            x, y, w, h = float(a.get('x', 0)), float(a.get('y', 0)), float(a['width']), float(a['height'])
            d = f"M{x},{y}h{w}v{h}h{-w}z"
        paths.append(d)
    name = 'mi_' + f[:-4]
    body = ''.join(f'\n    <path android:fillColor="#FFFFFFFF" android:pathData="{d}"/>' for d in paths)
    open(os.path.join(out, name + '.xml'), 'w').write(f'<?xml version="1.0" encoding="utf-8"?>\n<!-- Material Icons (Round), Google, Apache License 2.0 -->\n<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">{body}\n</vector>\n')
    print(name, len(paths))
