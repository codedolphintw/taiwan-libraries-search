#!/usr/bin/env python3
"""Compile every Regex literal in the app's Kotlin sources with ICU4C, the
engine Android's java.util.regex uses, so Android-only regex errors show up
before the APK reaches a phone. Needs libicui18n (any version) on Linux.
Usage: python3 tools/icu_regex_check.py [src_dir]   (exit 1 on any failure)"""
import ctypes, ctypes.util, glob, os, re, sys

def load_icu():
    libs = sorted(glob.glob('/usr/lib/*/libicui18n.so.*') + glob.glob('/usr/lib/libicui18n.so.*'))
    if not libs:
        sys.exit('libicui18n not found')
    lib = ctypes.CDLL(libs[0])
    ver = re.search(r'\.so\.(\d+)', libs[0]).group(1)
    for name in ('uregex_open_' + ver, 'uregex_open'):
        if hasattr(lib, name):
            op = getattr(lib, name); break
    close = getattr(lib, 'uregex_close_' + ver, None) or lib.uregex_close
    uc = ctypes.CDLL(glob.glob(os.path.dirname(libs[0]) + '/libicuuc.so.' + ver)[0])
    errname = getattr(uc, 'u_errorName_' + ver)
    errname.restype = ctypes.c_char_p
    op.restype = ctypes.c_void_p
    return op, close, errname

class UParseError(ctypes.Structure):
    _fields_ = [('line', ctypes.c_int32), ('offset', ctypes.c_int32),
                ('pre', ctypes.c_uint16 * 16), ('post', ctypes.c_uint16 * 16)]

def icu_compile(pat, flags=0):
    op, close, errname = ICU
    u16 = pat.encode('utf-16-le')
    buf = ctypes.create_string_buffer(u16)
    pe = UParseError(); st = ctypes.c_int(0)
    h = op(buf, len(u16) // 2, flags, ctypes.byref(pe), ctypes.byref(st))
    if h:
        close(ctypes.c_void_p(h))
    return None if st.value <= 0 else f'{errname(st.value).decode()} at offset {pe.offset}'

def kotlin_unescape(s):
    return re.sub(r'\\(u[0-9a-fA-F]{4}|.)', lambda m: {'n': '\n', 't': '\t', 'r': '\r', 'b': '\b'}.get(
        m.group(1), chr(int(m.group(1)[1:], 16)) if m.group(1)[0] == 'u' and len(m.group(1)) == 5 else m.group(1)), s)

LIT = re.compile(r'"""(.*?)"""|"((?:[^"\\\n]|\\.)*)"', re.S)

def extract(src):
    """Yield (line, pattern) for each Regex(...) whose first argument is a string literal or literals joined by +."""
    for m in re.finditer(r'\b(?:Regex|col)\(\s*', src):
        i = m.end(); parts = []
        while True:
            lm = LIT.match(src, i)
            if not lm:
                break
            parts.append(lm.group(1) if lm.group(1) is not None else kotlin_unescape(lm.group(2)))
            j = lm.end()
            nm = re.compile(r'\s*\+\s*').match(src, j)
            if nm and LIT.match(src, nm.end()):
                i = nm.end(); continue
            break
        if parts:
            yield src.count('\n', 0, m.start()) + 1, ''.join(parts)

if __name__ == '__main__':
    root = sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(__file__), '..', 'app', 'src', 'main')
    ICU = load_icu()
    bad = n = 0
    for f in sorted(glob.glob(os.path.join(root, '**', '*.kt'), recursive=True)):
        for line, pat in extract(open(f, encoding='utf-8').read()):
            n += 1
            err = icu_compile(pat)
            if err:
                bad += 1
                print(f'FAIL {os.path.basename(f)}:{line}: {err}\n     {pat}')
    print(f'{n} patterns checked with ICU, {bad} failed')
    sys.exit(1 if bad else 0)
else:
    ICU = load_icu()
