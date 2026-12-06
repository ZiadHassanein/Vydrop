"""Local transfer smoke test using the actual extractor from the built APK."""
import functools
import hashlib
import http.server
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import threading
import zipfile

apk = Path(sys.argv[1]).resolve()
with tempfile.TemporaryDirectory() as tmp:
    root = Path(tmp)
    engine = root / "yt-dlp"
    with zipfile.ZipFile(apk) as archive:
        engine.write_bytes(archive.read("res/raw/ytdlp"))
        for abi in ("arm64-v8a", "armeabi-v7a", "x86", "x86_64"):
            for filename in ("libpython.so", "libpython.zip.so", "libffmpeg.so", "libffmpeg.zip.so", "libqjs.so"):
                assert archive.getinfo(f"lib/{abi}/{filename}").file_size > 0
    assert hashlib.sha256(engine.read_bytes()).hexdigest() == "72dc239eb5d7706361f166198753981d5353ef2d44672d0a5034a57ce595b26d"
    source = root / "fixture.mp4"
    subprocess.run(["ffmpeg", "-v", "error", "-f", "lavfi", "-i", "color=red:s=96x64:r=12",
                    "-f", "lavfi", "-i", "sine=frequency=440", "-t", "1", "-c:v", "mpeg4",
                    "-c:a", "aac", str(source)], check=True)
    (root / "post.html").write_text('<title>Share fixture</title><video controls src="fixture.mp4"></video>')
    original = source.read_bytes()
    prefix_size = len(original) // 2
    resumed = threading.Event()

    class MediaHandler(http.server.SimpleHTTPRequestHandler):
        def do_GET(self):
            if self.path == "/fixture.mp4" and self.headers.get("Range") == f"bytes={prefix_size}-":
                self.send_response(206)
                self.send_header("Content-Type", "video/mp4")
                self.send_header("Content-Length", str(len(original) - prefix_size))
                self.send_header("Content-Range", f"bytes {prefix_size}-{len(original) - 1}/{len(original)}")
                self.end_headers()
                self.wfile.write(original[prefix_size:])
                resumed.set()
            else:
                super().do_GET()

    handler = functools.partial(MediaHandler, directory=tmp)
    with http.server.ThreadingHTTPServer(("127.0.0.1", 0), handler) as server:
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            for route in ("fixture.mp4", "post.html"):
                output = root / (route + "-saved.mp4")
                subprocess.run([sys.executable, str(engine), "--ignore-config", "--no-playlist", "--playlist-end", "1",
                                "--match-filter", "!is_live", "-f", "bv[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv+ba/b",
                                "-o", str(output), f"http://127.0.0.1:{server.server_port}/{route}"], check=True)
                assert source.read_bytes() == output.read_bytes()
                probe = subprocess.check_output(["ffprobe", "-v", "error", "-show_streams", "-of", "json", str(output)])
                assert {s["codec_type"] for s in json.loads(probe)["streams"]} == {"audio", "video"}
                print("Verified audio and video from", route)
            output = root / "interrupted.mp4"
            output.with_suffix(".mp4.part").write_bytes(original[:prefix_size])
            subprocess.run([sys.executable, str(engine), "--ignore-config", "--continue", "-o", str(output),
                            f"http://127.0.0.1:{server.server_port}/fixture.mp4"], check=True)
            assert resumed.is_set() and output.read_bytes() == original
            print("Verified resume from the saved offset and byte-identical completed video")
        finally:
            server.shutdown()
