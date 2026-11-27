#!/usr/bin/env python3
"""
Gives the app a new name, package and GitHub home, in one go:

    python tools/rebrand.py --name "Lumen" --package app.lumen.tv --owner TU_USUARIO --repo lumen-tv

  --name     what the TV shows (app name, splash, texts in every language)
  --package  the Android package (a new one installs beside the old app, with its own settings)
  --owner    your GitHub user or organisation, --repo the repository: updates come from its releases

It reads the current values from launcher/.../Brand.java and AndroidManifest.xml, so it can be run
again later with other values. Only the user-visible name changes in texts: class names, the
phone page's X-Aura header and settings files keep theirs, so nothing already saved breaks.
"""
import argparse
import os
import re
import shutil
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MAIN = os.path.join(ROOT, 'launcher', 'src', 'main')
TEXT_EXT = ('.java', '.xml', '.ps1', '.bat', '.html', '.properties', '.md')


def read(p):
    with open(p, encoding='utf-8') as f:
        return f.read()


def write(p, s):
    with open(p, 'w', encoding='utf-8', newline='') as f:
        f.write(s)


def brand_file():
    for d, _, fs in os.walk(os.path.join(MAIN, 'java')):
        if 'Brand.java' in fs:
            return os.path.join(d, 'Brand.java')
    sys.exit('Brand.java not found')


def current():
    b = read(brand_file())
    name = re.search(r'NAME = "([^"]*)"', b).group(1)
    owner = re.search(r'OWNER = "([^"]*)"', b).group(1)
    repo = re.search(r'REPO = "([^"]*)"', b).group(1)
    pkg = re.search(r'package="([^"]+)"', read(os.path.join(MAIN, 'AndroidManifest.xml'))).group(1)
    return name, pkg, owner, repo


def name_in(text, old, new):
    """The user-visible name, as a whole word; never the X-<name> header the phone pages send, nor a
    resource's own name (name="Aura", @style/Aura), which the manifest and code refer to."""
    return re.sub(r'(?<![-\w/])(?<!name=")%s\b' % re.escape(old), new, text)


def java_literals(src, old, new):
    """Replaces the name inside string literals only (comments, identifiers and chars untouched)."""
    out, i, n = [], 0, len(src)
    while i < n:
        c = src[i]
        if src.startswith('//', i):
            j = src.find('\n', i)
            j = n if j < 0 else j
            out.append(src[i:j]); i = j
        elif src.startswith('/*', i):
            j = src.find('*/', i + 2)
            j = n if j < 0 else j + 2
            out.append(src[i:j]); i = j
        elif c == "'":
            j = i + 1
            while j < n and src[j] != "'":
                j += 2 if src[j] == '\\' else 1
            out.append(src[i:j + 1]); i = j + 1
        elif c == '"':
            j = i + 1
            while j < n and src[j] != '"':
                j += 2 if src[j] == '\\' else 1
            out.append(name_in(src[i:j + 1], old, new)); i = j + 1
        else:
            out.append(c); i += 1
    return ''.join(out)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--name', required=True)
    ap.add_argument('--package', required=True)
    ap.add_argument('--owner', required=True)
    ap.add_argument('--repo', required=True)
    a = ap.parse_args()
    if not re.match(r'^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$', a.package):
        sys.exit('The package must look like app.name.tv (lower case, dots)')
    old_name, old_pkg, old_owner, old_repo = current()
    print('from %s (%s, %s/%s) to %s (%s, %s/%s)' % (old_name, old_pkg, old_owner, old_repo, a.name, a.package, a.owner, a.repo))
    old_path, new_path = old_pkg.replace('.', os.sep), a.package.replace('.', os.sep)
    old_win, new_win = old_pkg.replace('.', '\\'), a.package.replace('.', '\\')
    old_apk, new_apk = old_name.replace(' ', ''), a.name.replace(' ', '')
    me = os.path.abspath(__file__)

    # 1. the package, everywhere it's written (sources, manifest, tests, scripts)
    for top in ('launcher', 'tests', 'tools'):
        for d, dirs, fs in os.walk(os.path.join(ROOT, top)):
            dirs[:] = [x for x in dirs if x not in ('build', 'target', '.git')]
            for f in fs:
                p = os.path.join(d, f)
                if not f.endswith(TEXT_EXT) or os.path.abspath(p) == me:
                    continue
                s = read(p)
                t = s.replace(old_pkg, a.package).replace(old_win, new_win).replace(old_pkg.replace('.', '/'), a.package.replace('.', '/'))
                if f == 'build.ps1' or f == 'test.ps1':
                    t = re.sub(r'\b%s(Test)?\.apk\b' % re.escape(old_apk), lambda m: new_apk + (m.group(1) or '') + '.apk', t)
                if t != s:
                    write(p, t)

    # 2. the source folders follow the package
    for base in (os.path.join(MAIN, 'java'), os.path.join(ROOT, 'tests', 'src', 'test', 'java'),
                 os.path.join(ROOT, 'tests', 'src', 'test', 'resources')):
        src, dst = os.path.join(base, old_path), os.path.join(base, new_path)
        if os.path.isdir(src) and src != dst:
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            shutil.move(src, dst)
            # empty parents left behind
            p = os.path.dirname(src)
            while p != base and os.path.isdir(p) and not os.listdir(p):
                os.rmdir(p)
                p = os.path.dirname(p)

    # 3. the name people see: every language's texts, the phone pages, Java's string literals
    if old_name != a.name:
        for d in os.listdir(os.path.join(MAIN, 'res')):
            for f in ('strings.xml', 'values.xml'):
                p = os.path.join(MAIN, 'res', d, f)
                if os.path.isfile(p):
                    write(p, name_in(read(p), old_name, a.name))
        for d, _, fs in os.walk(os.path.join(MAIN, 'assets')):
            for f in fs:
                if f.endswith('.html'):
                    p = os.path.join(d, f)
                    write(p, name_in(read(p), old_name, a.name))
        for top in (os.path.join(MAIN, 'java'), os.path.join(ROOT, 'tests', 'src')):
            for d, _, fs in os.walk(top):
                for f in fs:
                    if f.endswith('.java') and f != 'Brand.java':
                        p = os.path.join(d, f)
                        s = read(p)
                        t = java_literals(s, old_name, a.name)
                        if t != s:
                            write(p, t)

    # 4. Brand.java: the name and the GitHub home updates come from
    p = brand_file()
    s = read(p)
    s = re.sub(r'NAME = "[^"]*"', 'NAME = "%s"' % a.name, s)
    s = re.sub(r'OWNER = "[^"]*"', 'OWNER = "%s"' % a.owner, s)
    s = re.sub(r'REPO = "[^"]*"', 'REPO = "%s"' % a.repo, s)
    write(p, s)
    print('done. Build with tools/build.ps1; the APK is launcher/%s.apk' % new_apk)


if __name__ == '__main__':
    main()
