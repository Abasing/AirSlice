import struct, sys, zipfile

apk = sys.argv[1]
bad, checked = [], 0
with zipfile.ZipFile(apk) as zf:
    for name in sorted(zf.namelist()):
        if not (name.startswith('lib/') and name.endswith('.so')):
            continue
        data = zf.read(name)
        checked += 1
        if len(data) < 64 or data[:4] != b'\x7fELF':
            bad.append((name, 'not an ELF file'))
            continue
        ei_class = data[4]
        if ei_class == 2:  # ELF64
            phoff = struct.unpack_from('<Q', data, 0x20)[0]
            phentsize = struct.unpack_from('<H', data, 0x36)[0]
            phnum = struct.unpack_from('<H', data, 0x38)[0]
            fmt = '<IIQQQQQQ'
        else:  # ELF32
            phoff = struct.unpack_from('<I', data, 0x1C)[0]
            phentsize = struct.unpack_from('<H', data, 0x2A)[0]
            phnum = struct.unpack_from('<H', data, 0x2C)[0]
            fmt = '<IIIIIIII'
        for i in range(phnum):
            off = phoff + i * phentsize
            if off + struct.calcsize(fmt) > len(data):
                bad.append((name, 'truncated program header'))
                break
            fields = struct.unpack_from(fmt, data, off)
            p_type, p_align = fields[0], fields[-1]
            if p_type == 1 and p_align < 16384:  # PT_LOAD
                bad.append((name, 'PT_LOAD alignment 0x%x < 0x4000' % p_align))
                break
print(f'Checked {checked} native libraries for 16 KB page-size alignment.')
if bad:
    for name, why in bad:
        print(f'  NOT 16 KB-ALIGNED: {name} ({why})')
    sys.exit(1)
print('PASS: all native libraries are 16 KB-aligned.')
