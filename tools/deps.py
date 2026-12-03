#!/usr/bin/env python3
"""
Fetches the libraries the app is built with (tools/deps.txt), and everything they need, from
Google's Maven repository and Maven Central, into launcher/libs/: one .jar each (an .aar's
classes.jar taken out). No Gradle: each POM is read for its dependencies, the newest version
asked for wins, test and optional ones are left out.

    python3 tools/deps.py
"""
import io
import os
import re
import sys
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'launcher', 'libs')
REPOS = ['https://dl.google.com/android/maven2', 'https://repo1.maven.org/maven2', 'https://jitpack.io']
NS = '{http://maven.apache.org/POM/4.0.0}'
# annotations and build-time checkers: nothing of them runs on the TV
SKIP = {'org.checkerframework', 'com.google.errorprone', 'com.google.j2objc', 'org.jspecify', 'org.jetbrains:annotations'}


def fetch(path):
    for r in REPOS:
        # JitPack builds a library the first time it's asked for: it may take a few tries
        for _ in range(4 if 'jitpack' in r and path.startswith('com/github/') else 1):
            try:
                with urllib.request.urlopen(r + '/' + path, timeout=180) as f:
                    return f.read()
            except urllib.error.HTTPError as e:
                if e.code == 404 and not ('jitpack' in r and path.startswith('com/github/')) or path.endswith('.aar'):
                    break
                import time
                time.sleep(15)
            except Exception:
                if 'jitpack' not in r:
                    break
                import time
                time.sleep(5)
    return None


def vkey(v):
    return [int(x) if x.isdigit() else x for x in re.split(r'[.\-]', v)]


def newer(a, b):
    try:
        return vkey(a) > vkey(b)
    except TypeError:
        return a > b


poms = {}


def pom(g, a, v):
    key = (g, a, v)
    if key not in poms:
        data = fetch('%s/%s/%s/%s-%s.pom' % (g.replace('.', '/'), a, v, a, v))
        poms[key] = ET.fromstring(data) if data else None
    return poms[key]


def props(root):
    out = {}
    p = root.find(NS + 'properties')
    if p is not None:
        for c in p:
            out[c.tag.replace(NS, '')] = (c.text or '').strip()
    v = root.findtext(NS + 'version') or root.findtext(NS + 'parent/' + NS + 'version')
    if v:
        out['project.version'] = v.strip()
    return out


def deps_of(g, a, v):
    root = pom(g, a, v)
    if root is None:
        return []
    pr = props(root)
    # versions a parent manages (Guava's, Kotlin's BOMs)
    managed = {}
    parent = root.find(NS + 'parent')
    if parent is not None:
        pg, pa, pv = (parent.findtext(NS + x) for x in ('groupId', 'artifactId', 'version'))
        proot = pom(pg, pa, pv)
        if proot is not None:
            pr = {**props(proot), **pr}
            for d in proot.iter(NS + 'dependency'):
                managed[(d.findtext(NS + 'groupId'), d.findtext(NS + 'artifactId'))] = d.findtext(NS + 'version')
    out = []
    ds = root.find(NS + 'dependencies')
    for d in (ds if ds is not None else []):
        dg, da = d.findtext(NS + 'groupId'), d.findtext(NS + 'artifactId')
        dv = d.findtext(NS + 'version') or managed.get((dg, da)) or ''
        scope = d.findtext(NS + 'scope') or 'compile'
        if scope in ('test', 'provided', 'system') or (d.findtext(NS + 'optional') or '') == 'true':
            continue
        dv = re.sub(r'\$\{([^}]+)\}', lambda m: pr.get(m.group(1), ''), dv).strip('[]() ')
        dv = dv.split(',')[0]
        if dg and da and dv:
            out.append((dg, da, dv))
    return out


def main():
    want = {}
    todo = []
    for line in open(os.path.join(ROOT, 'tools', 'deps.txt')):
        line = line.split('#')[0].strip()
        if line:
            g, a, v = line.split(':')
            todo.append((g, a, v))
    while todo:
        g, a, v = todo.pop()
        if any(g.startswith(s) or g + ':' + a == s for s in SKIP):
            continue
        if (g, a) in want and not newer(v, want[(g, a)]):
            continue
        want[(g, a)] = v
        todo.extend(deps_of(g, a, v))
    import shutil
    if os.path.isdir(OUT):
        shutil.rmtree(OUT)
    os.makedirs(os.path.join(OUT, 'res'))
    packages = []
    for (g, a), v in sorted(want.items()):
        base = '%s/%s/%s/%s-%s' % (g.replace('.', '/'), a, v, a, v)
        aar = fetch(base + '.aar')
        name = '%s-%s.jar' % (a, v)
        if aar:
            with zipfile.ZipFile(io.BytesIO(aar)) as z:
                if 'classes.jar' not in z.namelist():
                    continue
                data = z.read('classes.jar')
                # a library with resources of its own: they're built in with the app's, and its
                # R class made for it (build.sh, aapt2 --extra-packages)
                res = [n for n in z.namelist() if n.startswith('res/') and not n.endswith('/')]
                if res:
                    m = re.search(rb'package="([^"]+)"', z.read('AndroidManifest.xml'))
                    if m:
                        packages.append(m.group(1).decode())
                        d = os.path.join(OUT, 'res', a)
                        for n in res:
                            to = os.path.join(d, n)
                            os.makedirs(os.path.dirname(to), exist_ok=True)
                            with open(to, 'wb') as f:
                                f.write(z.read(n))
                        print('   (resources of %s, R for %s)' % (a, m.group(1).decode()))
        else:
            data = fetch(base + '.jar')
            if data is None:
                print('missing: %s:%s:%s' % (g, a, v))
                continue
        with open(os.path.join(OUT, name), 'wb') as f:
            f.write(data)
        print('%s:%s:%s' % (g, a, v))
    with open(os.path.join(OUT, 'packages.txt'), 'w') as f:
        f.write(':'.join(packages))


if __name__ == '__main__':
    sys.exit(main())
