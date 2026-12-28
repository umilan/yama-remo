#!/usr/bin/env python3
"""Finds calls in the built app that Android 4.2 (API 17) doesn't have.

The app is compiled against API 23, so javac can bind a call to a method or constructor that
only exists on newer Android (e.g. LinearLayout.LayoutParams(LinearLayout.LayoutParams), API 19)
and the tablet crashes with NoSuchMethodError. This reads every Methodref/Fieldref to android.*
in build/obj and looks it up (with superclasses) in the Android 4.2 framework jar.

Usage: tools/api-check.py <android-all-4.2.2.jar> [build/obj]
The jar: repo1.maven.org/maven2/org/robolectric/android-all/4.2.2_r1.2-robolectric-r1/
"""
import os, struct, sys, zipfile

def parse(data):
    """-> (this, super, interfaces, members set of (name, desc), refs list of (kind, cls, name, desc))"""
    p = 10
    n = struct.unpack('>H', data[8:10])[0]
    cp = [None] * n
    i = 1
    while i < n:
        t = data[p]
        if t == 1:
            ln = struct.unpack('>H', data[p+1:p+3])[0]
            cp[i] = ('utf8', data[p+3:p+3+ln].decode('utf-8', 'replace')); p += 3 + ln
        elif t in (3, 4):
            p += 5
        elif t in (5, 6):
            p += 9; i += 1
        elif t in (7, 8, 16, 19, 20):
            cp[i] = ('ref1', struct.unpack('>H', data[p+1:p+3])[0], t); p += 3
        elif t in (9, 10, 11, 12, 17, 18):
            a, b = struct.unpack('>HH', data[p+1:p+5]); cp[i] = ('ref2', a, b, t); p += 5
        elif t == 15:
            p += 4
        else:
            raise ValueError('bad tag %d' % t)
        i += 1
    u = lambda k: cp[k][1]
    cls = lambda k: u(cp[k][1])
    this, sup = struct.unpack('>HH', data[p+2:p+6]); p += 6
    ni = struct.unpack('>H', data[p:p+2])[0]; p += 2
    ifs = [cls(struct.unpack('>H', data[p+2*k:p+2*k+2])[0]) for k in range(ni)]; p += 2 * ni
    members = set()
    for _ in range(2):  # fields, then methods
        cnt = struct.unpack('>H', data[p:p+2])[0]; p += 2
        for _ in range(cnt):
            _, nm, ds, ac = struct.unpack('>HHHH', data[p:p+8]); p += 8
            members.add((u(nm), u(ds)))
            for _ in range(ac):
                ln = struct.unpack('>I', data[p+2:p+6])[0]; p += 6 + ln
    refs = []
    for e in cp:
        if e and e[0] == 'ref2' and e[3] in (9, 10, 11):
            nt = cp[e[2]]
            refs.append((e[3], cls(e[1]), u(nt[1]), u(nt[2])))
    return cls(this), (cls(sup) if sup else None), ifs, members, refs

def main():
    jar = zipfile.ZipFile(sys.argv[1])
    obj = sys.argv[2] if len(sys.argv) > 2 else 'build/obj'
    names = set(jar.namelist())
    cache = {}
    def info(c):
        if c not in cache:
            f = c + '.class'
            cache[c] = parse(jar.read(f)) if f in names else None
        return cache[c]
    OBJECT = {'equals', 'hashCode', 'toString', 'getClass', 'notify', 'notifyAll', 'wait', 'clone', 'finalize'}
    def has(c, name, desc, field):
        seen, todo = set(), [c]
        while todo:
            k = todo.pop()
            if k in seen or k is None: continue
            seen.add(k)
            if k == 'java/lang/Object':
                if name in OBJECT: return True
                continue
            if k.startswith('java/') or k.startswith('javax/') or k.startswith('org/'):
                return True  # a core-library superclass: can't check it here
            i = info(k)
            if i is None: return False
            if any(m[0] == name and (field or m[1] == desc) for m in i[3]): return True
            if name == '<init>': return False  # constructors aren't inherited
            todo.append(i[1]); todo.extend(i[2])
        return False
    bad = set()
    for root, _, files in os.walk(obj):
        for fn in files:
            if not fn.endswith('.class'): continue
            src = os.path.relpath(os.path.join(root, fn), obj)
            for kind, c, name, desc in parse(open(os.path.join(root, fn), 'rb').read())[4]:
                if not c.startswith('android/'): continue
                if info(c) is None and not c.startswith('android/support'):
                    bad.add((src.split('$')[0], c.replace('/', '.'), '(class missing)', '')); continue
                if not has(c, name, desc, kind == 9):
                    bad.add((src.split('$')[0], c.replace('/', '.'), name, desc))
    for b in sorted(bad): print('NOT ON 4.2: %s -> %s.%s %s' % b)
    print('%d call(s) missing on Android 4.2' % len(bad))
    sys.exit(1 if bad else 0)

main()
