#!/usr/bin/env python3
"""
Downloads verified Termux PRoot packages (proot, libtalloc, libandroid-shmem),
patches ELF .dynstr entries in-place so Android's Bionic linker resolves
sibling libraries from nativeLibraryDir ($ORIGIN) without changing PT_LOAD
16 KB page alignment, and writes them to app/src/main/jniLibs/<abi>/.
"""

import hashlib
import os
import shutil
import struct
import subprocess
import tempfile
import urllib.request

TERMUX_BASE = "https://packages.termux.dev/apt/termux-main"

ARCH_MAP = {
    "aarch64": "arm64-v8a",
    "x86_64": "x86_64",
    "arm": "armeabi-v7a",
}

PACKAGES = {
    "aarch64": {
        "proot": (
            "pool/main/p/proot/proot_5.1.107.105_aarch64.deb",
            "da329490a50b9708d3be17357013cb3cd1c20b84c1849b51d437cb19ea2b1439",
        ),
        "libtalloc": (
            "pool/main/libt/libtalloc/libtalloc_2.6.0_aarch64.deb",
            "9e1a28ccd53d96cf3f45ee51275b006f642cada4ee551dc38a1a96d4978d753d",
        ),
        "libandroid-shmem": (
            "pool/main/liba/libandroid-shmem/libandroid-shmem_0.7_aarch64.deb",
            "0da3a24d558b93c92bcf8d611e0826a99ff96e396b148e6cdf33b47c47c57ff6",
        ),
    },
    "x86_64": {
        "proot": (
            "pool/main/p/proot/proot_5.1.107.105_x86_64.deb",
            "34ffe5451db21351365202c4932b0713d668628c34aad4a04046fe2dacc9e388",
        ),
        "libtalloc": (
            "pool/main/libt/libtalloc/libtalloc_2.6.0_x86_64.deb",
            "55769ac31bb6ff4ac4ef3df9e12d4d78a48ac788047d3b45581bdcf577c93fff",
        ),
        "libandroid-shmem": (
            "pool/main/liba/libandroid-shmem/libandroid-shmem_0.7_x86_64.deb",
            "ffa9e4c87467b158b148d0ff92dda796aa038276c2075af3269cdcdb06f25797",
        ),
    },
    "arm": {
        "proot": (
            "pool/main/p/proot/proot_5.1.107.105_arm.deb",
            "6f09d7c90c516b1d83a4260fa7cb6735d3b80bb672b2a7a94cecb2f72382d72e",
        ),
        "libtalloc": (
            "pool/main/libt/libtalloc/libtalloc_2.6.0_arm.deb",
            "4d158f3035a909f68ee3fe52533101b9437d3ee780382c54f5e4128ee66e96dc",
        ),
        "libandroid-shmem": (
            "pool/main/liba/libandroid-shmem/libandroid-shmem_0.7_arm.deb",
            "5832fd11dca9be2a288dd8fbc2b2799b289c812c7a8764f1f8234c425aa64ce5",
        ),
    },
}


def find_dynstr_range(elf_bytes: bytes) -> tuple[int, int]:
    if elf_bytes[:4] != b"\x7fELF":
        raise ValueError("Not an ELF file")
    ei_class = elf_bytes[4]
    ei_data = elf_bytes[5]
    if ei_data != 1:
        raise ValueError("Only little-endian ELF is supported")
    if ei_class == 2:
        e_shoff = struct.unpack_from("<Q", elf_bytes, 40)[0]
        e_shentsize, e_shnum, e_shstrndx = struct.unpack_from("<HHH", elf_bytes, 58)
        sh_fmt = "<IIQQQQIIQQ"
    elif ei_class == 1:
        e_shoff = struct.unpack_from("<I", elf_bytes, 32)[0]
        e_shentsize, e_shnum, e_shstrndx = struct.unpack_from("<HHH", elf_bytes, 46)
        sh_fmt = "<IIIIIIIIII"
    else:
        raise ValueError(f"Unsupported ELF class: {ei_class}")

    def read_sh(idx: int) -> tuple[int, int, int]:
        off = e_shoff + idx * e_shentsize
        fields = struct.unpack_from(sh_fmt, elf_bytes, off)
        return fields[0], fields[4], fields[5]

    _, shstr_off, shstr_size = read_sh(e_shstrndx)
    shstr = elf_bytes[shstr_off : shstr_off + shstr_size]
    for i in range(e_shnum):
        name_off, sec_off, sec_size = read_sh(i)
        name_end = shstr.find(b"\x00", name_off)
        name = shstr[name_off:name_end].decode("ascii", errors="replace")
        if name == ".dynstr":
            return sec_off, sec_size
    raise RuntimeError(".dynstr section not found")


def patch_dynstr_inplace(src_path: str, dst_path: str, replacements: dict[str, str]) -> None:
    data = bytearray(open(src_path, "rb").read())
    off, size = find_dynstr_range(data)
    dynstr = bytes(data[off : off + size])
    for old, new in replacements.items():
        old_b = old.encode("ascii") + b"\x00"
        new_b = new.encode("ascii") + b"\x00"
        if len(new_b) > len(old_b):
            raise ValueError(f"Replacement {new!r} is longer than {old!r}")
        matches = []
        pos = 0
        while True:
            idx = dynstr.find(old_b, pos)
            if idx == -1:
                break
            if idx == 0 or dynstr[idx - 1] == 0:
                matches.append(idx)
            pos = idx + 1
        if len(matches) != 1:
            raise RuntimeError(
                f"{src_path}: expected 1 match for {old!r}, got {len(matches)}"
            )
        idx = matches[0]
        data[off + idx : off + idx + len(old_b)] = new_b + b"\x00" * (
            len(old_b) - len(new_b)
        )
        dynstr = bytes(data[off : off + size])
    os.makedirs(os.path.dirname(dst_path), exist_ok=True)
    with open(dst_path, "wb") as f:
        f.write(data)
    os.chmod(dst_path, 0o755)


def download_and_verify(rel_path: str, expected_sha256: str, dst: str) -> None:
    url = f"{TERMUX_BASE}/{rel_path}"
    urllib.request.urlretrieve(url, dst)
    actual = hashlib.sha256(open(dst, "rb").read()).hexdigest()
    if actual != expected_sha256:
        raise RuntimeError(
            f"SHA-256 mismatch for {rel_path}: expected {expected_sha256}, got {actual}"
        )


def main() -> None:
    repo_root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    out_root = os.path.join(repo_root, "app", "src", "main", "jniLibs")
    with tempfile.TemporaryDirectory() as tmp:
        for termux_arch, android_abi in ARCH_MAP.items():
            ext_dir = os.path.join(tmp, "ext", termux_arch)
            os.makedirs(ext_dir, exist_ok=True)
            for pkg_name, (rel_path, sha256) in PACKAGES[termux_arch].items():
                deb_path = os.path.join(tmp, f"{pkg_name}_{termux_arch}.deb")
                print(f"Downloading {rel_path} ...")
                download_and_verify(rel_path, sha256, deb_path)
                subprocess.check_call(["dpkg-deb", "-x", deb_path, ext_dir])

            usr = os.path.join(ext_dir, "data", "data", "com.termux", "files", "usr")
            abi_dir = os.path.join(out_root, android_abi)
            os.makedirs(abi_dir, exist_ok=True)

            patch_dynstr_inplace(
                os.path.join(usr, "bin", "proot"),
                os.path.join(abi_dir, "libproot.so"),
                {
                    "/data/data/com.termux/files/usr/lib": "$ORIGIN",
                    "libtalloc.so.2": "libtalloc.so",
                },
            )
            patch_dynstr_inplace(
                os.path.join(usr, "lib", "libtalloc.so.2.6.0"),
                os.path.join(abi_dir, "libtalloc.so"),
                {
                    "/data/data/com.termux/files/usr/lib": "$ORIGIN",
                    "libtalloc.so.2": "libtalloc.so",
                },
            )
            patch_dynstr_inplace(
                os.path.join(usr, "lib", "libandroid-shmem.so"),
                os.path.join(abi_dir, "libandroid-shmem.so"),
                {
                    "/data/data/com.termux/files/usr/lib": "$ORIGIN",
                },
            )
            loader_dst = os.path.join(abi_dir, "libproot-loader.so")
            shutil.copy2(os.path.join(usr, "libexec", "proot", "loader"), loader_dst)
            os.chmod(loader_dst, 0o755)
            print(f"Updated {abi_dir}")


if __name__ == "__main__":
    main()
