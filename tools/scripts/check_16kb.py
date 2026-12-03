"""Confere se as bibliotecas nativas de um APK estão alinhadas a 16 KB (Android 15+).

Uso: python check_16kb.py app-debug.apk
Para cada lib/<abi>/*.so lê os segmentos LOAD do ELF e exige p_align >= 16384.
"""
import struct
import sys
import zipfile

PAGE = 16 * 1024


def load_alignments(data: bytes):
    if data[:4] != b"\x7fELF":
        return None
    is64 = data[4] == 2
    endian = "<" if data[5] == 1 else ">"
    if is64:
        phoff, = struct.unpack_from(endian + "Q", data, 0x20)
        phentsize, phnum = struct.unpack_from(endian + "HH", data, 0x36)
    else:
        phoff, = struct.unpack_from(endian + "I", data, 0x1C)
        phentsize, phnum = struct.unpack_from(endian + "HH", data, 0x2A)
    aligns = []
    for i in range(phnum):
        off = phoff + i * phentsize
        p_type, = struct.unpack_from(endian + "I", data, off)
        if p_type != 1:  # PT_LOAD
            continue
        align = struct.unpack_from(endian + "Q", data, off + 0x30)[0] if is64 else struct.unpack_from(endian + "I", data, off + 0x1C)[0]
        aligns.append(align)
    return aligns


def data_offset(apk: str, info: zipfile.ZipInfo) -> int:
    """Posição dos dados no APK (lê o cabeçalho local: o 'extra' local difere do central)."""
    with open(apk, "rb") as fh:
        fh.seek(info.header_offset)
        header = fh.read(30)
        name_len, extra_len = struct.unpack_from("<HH", header, 26)
    return info.header_offset + 30 + name_len + extra_len


def main(apk: str) -> int:
    bad = 0
    with zipfile.ZipFile(apk) as z:
        for info in z.infolist():
            if not info.filename.endswith(".so") or "/arm64-v8a/" not in info.filename:
                continue
            aligns = load_alignments(z.read(info))
            ok = aligns is not None and all(a >= PAGE for a in aligns)
            zip_ok = info.compress_type != zipfile.ZIP_STORED or data_offset(apk, info) % PAGE == 0
            status = "OK " if ok and zip_ok else "RUIM"
            bad += 0 if ok and zip_ok else 1
            print(f"{status} {info.filename}  LOAD={sorted(set(aligns or []))}  {'stored' if info.compress_type == zipfile.ZIP_STORED else 'deflated'}")
    print(f"\n{bad} biblioteca(s) fora do alinhamento de 16 KB")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
