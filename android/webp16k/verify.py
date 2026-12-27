"""Build and verify the 16 KB libwebp dependencies used by Vydrop's Android FFmpeg."""
import argparse
import hashlib
import io
import re
import shutil
import subprocess
import tarfile
import tempfile
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
SOURCE = "https://storage.googleapis.com/downloads.webmproject.org/releases/webp/libwebp-1.6.0.tar.gz"
DIGEST = "e4ab7009bf0629fd11982d4c2aa83964cf244cffba7347ecd39019a9e38c4564"
ABIS = {"arm64-v8a": 183, "x86_64": 62}
TARGETS = ["sharpyuv", "webp", "webpdecoder", "webpdemux", "libwebpmux"]
LIBS = ["libsharpyuv.so", "libwebp.so", "libwebpdecoder.so", "libwebpdemux.so", "libwebpmux.so"]
SYSTEM = {"libm.so", "libc.so", "libdl.so"}
LICENSES = ROOT.parent / "app/src/main/assets/libwebp"


def build(work, sdk, ndk):
    archive = work / "libwebp-1.6.0.tar.gz"
    urllib.request.urlretrieve(SOURCE, archive)
    if hashlib.sha256(archive.read_bytes()).hexdigest() != DIGEST:
        raise ValueError("Source digest mismatch")
    with tarfile.open(archive) as src:
        src.extractall(work, filter="data")
    source = work / "libwebp-1.6.0"
    tools = sdk / "cmake/3.22.1/bin"
    cmake = tools / "cmake.exe"
    disable = "ANIM_UTILS CWEBP DWEBP GIF2WEBP IMG2WEBP VWEBP WEBPINFO WEBPMUX EXTRAS"
    for abi in ABIS:
        out = work / abi
        subprocess.run([cmake, "-G", "Ninja", "-S", source, "-B", out,
                        f"-DCMAKE_TOOLCHAIN_FILE={ndk}/build/cmake/android.toolchain.cmake",
                        f"-DCMAKE_MAKE_PROGRAM={tools}/ninja.exe", f"-DANDROID_ABI={abi}",
                        "-DANDROID_PLATFORM=android-29", "-DCMAKE_BUILD_TYPE=Release",
                        "-DBUILD_SHARED_LIBS=ON", "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384,-s",
                        *[f"-DWEBP_BUILD_{feature}=OFF" for feature in disable.split()]], check=True)
        subprocess.run([cmake, "--build", out, "--parallel", "2", "--target", *TARGETS], check=True)


def inspect(readelf, data):
    report = subprocess.check_output([readelf, "-W", "-l", "-d", "--dyn-symbols", "-"],
                                     input=data).decode("utf-8", errors="replace")
    loads = []
    imports, exports = set(), set()
    for line in report.splitlines():
        cols = line.split()
        if cols[:1] == ["LOAD"]:
            loads.append(tuple(int(x, 16) for x in (cols[1], cols[2], cols[-1])))
        if len(cols) >= 8 and cols[4] in ("GLOBAL", "WEAK") and cols[5] in ("DEFAULT", "PROTECTED"):
            (imports if cols[6] == "UND" else exports).add(cols[7].split("@")[0])
    soname = re.findall(r"\(SONAME\).*?\[(.*?)\]", report)
    needed = set(re.findall(r"\(NEEDED\).*?\[(.*?)\]", report))
    return soname, loads, needed, imports, exports


def check(folder, apk, ndk):
    readelf = ndk / "toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-readelf.exe"
    with zipfile.ZipFile(apk) as package:
        for abi, machine in ABIS.items():
            with zipfile.ZipFile(io.BytesIO(package.read(f"lib/{abi}/libffmpeg.zip.so"))) as payload:
                exports = {}
                replacements = {}
                for name in LIBS:
                    binary = (folder / abi / name).read_bytes()
                    if binary[:6] != b"\x7fELF\x02\x01" or int.from_bytes(binary[18:20], "little") != machine:
                        raise ValueError(f"Wrong architecture for {abi}/{name}")
                    soname, loads, needed, imports, symbols = inspect(readelf, binary)
                    if soname != [name] or needed.difference(LIBS).difference(SYSTEM):
                        raise ValueError(f"Unexpected dependencies or SONAME in {abi}/{name}")
                    if not loads or any(n < 16384 or (p - v) % 16384 for p, v, n in loads):
                        raise ValueError(f"Wrong alignment for {abi}/{name}")
                    exports[name] = symbols
                    replacements[name] = (needed, imports)
                    print(abi, name, hashlib.sha256(binary).hexdigest(), "PT_LOAD",
                          min(n for p, v, n in loads), "NEEDED", *sorted(needed))
                # Inspect each real ELF, skipping FFmpeg's symlink entries. Use the
                # actual DT_NEEDED edges rather than a union of every export in the APK.
                consumers = 0
                for entry in payload.namelist():
                    name = Path(entry).name
                    if name in LIBS:
                        needed, imports = replacements[name]
                    else:
                        binary = payload.read(entry)
                        if not binary.startswith(b"\x7fELF"):
                            continue
                        _, _, needed, imports, _ = inspect(readelf, binary)
                    dependencies = needed.intersection(LIBS)
                    if not dependencies:
                        continue
                    available = set().union(*(exports[dep] for dep in dependencies))
                    used = {s for s in imports if s.startswith(("WebP", "SharpYuv", "VP8"))}
                    if used - available:
                        raise ValueError(f"{abi}/{name} missing symbols {used - available}")
                    print(abi, name, "uses", len(used), "WebP symbols from", *sorted(dependencies))
                    if name not in LIBS and used:
                        consumers += 1
                if not consumers:
                    raise ValueError(f"No FFmpeg WebP imports found in {abi}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("sdk", type=Path, help="Windows Android SDK directory")
    parser.add_argument("apk", type=Path, help="Vydrop universal APK carrying FFmpeg")
    parser.add_argument("--rebuild", action="store_true", help="Build, verify, then replace vendored copies")
    args = parser.parse_args()
    sdk = args.sdk.resolve()
    ndk = sdk / "ndk/30.0.14904198"
    if not args.rebuild:
        check(ROOT, args.apk, ndk)
        return
    with tempfile.TemporaryDirectory(prefix="webp-") as scratch:
        work = Path(scratch)
        build(work, sdk, ndk)
        check(work, args.apk, ndk)
        for abi in ABIS:
            (ROOT / abi).mkdir(exist_ok=True)
            for name in LIBS:
                shutil.copyfile(work / abi / name, ROOT / abi / name)
        LICENSES.mkdir(parents=True, exist_ok=True)
        for name in ("COPYING", "PATENTS"):
            shutil.copyfile(work / "libwebp-1.6.0" / name, LICENSES / name)


if __name__ == "__main__":
    main()
