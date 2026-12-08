"""Generate a stand-in R.java from a res/ folder, enough for javac to check the sources."""
import os
import re
import sys

res, out = sys.argv[1], sys.argv[2]
types = {}


def add(t, n):
    types.setdefault(t, set()).add(n.replace('.', '_'))


for d in os.listdir(res):
    base = d.split('-')[0]
    p = os.path.join(res, d)
    for f in os.listdir(p):
        if base == 'values':
            txt = open(os.path.join(p, f), encoding='utf-8').read()
            for tag, name in re.findall(r'<(string|plurals|bool|color|dimen|integer|style|array|string-array)\s+name="([^"]+)"', txt):
                add({'string-array': 'array'}.get(tag, tag), name)
        else:
            add(base, os.path.splitext(f)[0])

lines = ['package app.lumen.tv;', 'public final class R {']
i = 0x7f000001
for t in sorted(types):
    lines.append('  public static final class %s {' % t)
    for n in sorted(types[t]):
        lines.append('    public static final int %s = 0x%08x;' % (n, i))
        i += 1
    lines.append('  }')
lines.append('}')
os.makedirs(os.path.dirname(out), exist_ok=True)
open(out, 'w').write('\n'.join(lines))
