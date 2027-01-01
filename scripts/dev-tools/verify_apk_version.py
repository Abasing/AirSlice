#!/usr/bin/env python3
"""Parse an APK's binary AndroidManifest.xml for versionCode / versionName.

Pure-python AXML parser: walks the chunk chain, reads the string pool, maps
attribute string indices through the RES_XML_RESOURCE_MAP and extracts the
manifest element's versionCode (0x0101021B, inline int) and versionName
(0x0101021C, string-pool reference). Works for both UTF-8 and UTF-16 pools.
"""
import struct
import sys
import zipfile

STRING_POOL = 0x0001
RESOURCE_MAP = 0x0180
START_ELEMENT = 0x0102

ATTR_VERSION_CODE = 0x0101021B
ATTR_VERSION_NAME = 0x0101021C
ATTR_COMPILE_SDK = 0x01010572
ATTR_MIN_SDK = 0x0101020C
ATTR_TARGET_SDK = 0x01010270

TYPE_INT = 0x10
TYPE_STRING = 0x03


def read_string_pool(data, off):
    ctype, hdr_size, size = struct.unpack_from('<HHI', data, off)
    assert ctype == STRING_POOL, f'expected string pool at {off:#x}, got {ctype:#x}'
    str_count, _style_count, flags = struct.unpack_from('<III', data, off + 8)
    strings_start, _styles_start = struct.unpack_from('<II', data, off + 20)
    utf8 = bool(flags & 0x100)
    offsets = struct.unpack_from(f'<{str_count}I', data, off + hdr_size)
    strings = []
    base = off + strings_start
    for o in offsets:
        p = base + o
        if utf8:
            n = data[p]
            if n & 0x80:
                n = ((n & 0x7F) << 8) | data[p + 1]
                p += 2
            else:
                p += 1
            s = data[p:p + n].decode('utf-8', 'replace')
        else:
            n = struct.unpack_from('<H', data, p)[0]
            if n & 0x8000:
                n = ((n & 0x7FFF) << 16) | struct.unpack_from('<H', data, p + 2)[0]
                p += 4
            else:
                p += 2
            s = data[p:p + 2 * n].decode('utf-16-le', 'replace')
        strings.append(s)
    return strings


def parse_axml(data):
    strings, resmap, elements = None, [], []
    off = 8  # skip the RES_XML_TYPE file header
    while off + 8 <= len(data):
        ctype, hdr_size, size = struct.unpack_from('<HHI', data, off)
        if ctype == STRING_POOL:
            strings = read_string_pool(data, off)
        elif ctype == RESOURCE_MAP:
            n = (size - hdr_size) // 4
            resmap = struct.unpack_from(f'<{n}I', data, off + hdr_size)
        elif ctype == START_ELEMENT:
            (_t, _h, _s, _line, _comment, _ns, name,
             attr_start, attr_size, attr_count,
             _id_i, _class_i, _style_i) = struct.unpack_from('<HHIIIIIHHHHHH', data, off)
            # attributes live after the 16-byte node header + attrExt prologue;
            # try both base conventions and keep the one that validates
            for base in (off + attr_start, off + 16 + attr_start):
                if base + attr_count * attr_size > off + size:
                    continue
                ok = True
                for i in range(attr_count):
                    a_name = struct.unpack_from('<I', data, base + i * attr_size + 4)[0]
                    if a_name == 0xFFFFFFFF or a_name >= (len(strings) if strings else 1 << 30):
                        ok = False
                        break
                if ok:
                    attrs = []
                    for i in range(attr_count):
                        a_ns, a_name, a_raw, _sz, _r0, a_type, a_data = \
                            struct.unpack_from('<IIIHBBI', data, base + i * attr_size)
                        attrs.append((a_name, a_raw, a_type, a_data))
                    elements.append((name, attrs))
                    break
        if size <= 0:
            break
        off += size
    return strings, resmap, elements


WANT = {
    'versionCode': ATTR_VERSION_CODE,
    'versionName': ATTR_VERSION_NAME,
    'compileSdkVersion': ATTR_COMPILE_SDK,
    'minSdkVersion': ATTR_MIN_SDK,
    'targetSdkVersion': ATTR_TARGET_SDK,
}


def main(apk_path):
    with zipfile.ZipFile(apk_path) as zf:
        axml = zf.read('AndroidManifest.xml')
    strings, resmap, elements = parse_axml(axml)
    assert elements, 'no start elements parsed'
    name, attrs = elements[0]  # first element is <manifest>
    label_of = {rid: label for label, rid in WANT.items()}
    print('manifest:', strings[name] if strings and name < len(strings) else '?')
    for a_name, a_raw, a_type, a_data in attrs:
        rid = resmap[a_name] if a_name < len(resmap) else None
        label = label_of.get(rid)
        if not label:
            continue
        if a_type == TYPE_INT:
            v = a_data
        elif a_type == TYPE_STRING and strings is not None:
            v = strings[a_data]
        else:
            v = f'(type={a_type:#x} data={a_data:#x})'
        print(f'  {label}: {v}')


if __name__ == '__main__':
    main(sys.argv[1])
