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
import time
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
    subprocess.run(["ffmpeg", "-v", "error", "-i", str(source), "-map", "0:v", "-map", "0:a",
                    "-c", "copy", "-f", "dash", "-use_template", "1", "-use_timeline", "1",
                    "split.mpd"], check=True, cwd=root)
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
            quick = "b[ext=mp4]/b/bv[ext=mp4]+ba[ext=m4a]/bv+ba/bv"
            for mode, route, options in [
                ("quick", "fixture.mp4", ["-f", quick]),
                ("page", "post.html", ["-f", quick]),
                ("hd", "post.html", ["-f", "bv*+ba/b/bv", "-S", "res:720,ext:mp4:m4a"]),
                ("split", "split.mpd", ["-f", quick]),
                ("m4a", "post.html", ["-f", "ba[ext=m4a]/ba/b", "-x", "--audio-format", "m4a"]),
                ("mp3", "post.html", ["-f", "ba[ext=mp3]/ba/b", "-x", "--audio-format", "mp3"]),
            ]:
                folder = root / mode
                folder.mkdir()
                receipt = folder / "finished.json"
                command = [sys.executable, str(engine), "--ignore-config", "--cache-dir", str(root / "cache"),
                           "--continue", "--no-playlist", "--playlist-end", "1", "--match-filter", "!is_live",
                           "--abort-on-unavailable-fragments", "--concurrent-fragments", "3", "--fragment-retries", "3", "--newline",
                           "--progress-delta", "0.5", "--progress-template",
                           "download:VYD|%(progress.downloaded_bytes)s|%(progress.total_bytes,progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s|%(info.vcodec)s|%(info.acodec)s|%(info.title).120s",
                           "--print-to-file", "after_move:%(filepath)j", str(receipt),
                           "-o", str(folder / "%(title).100B [%(id).32B].%(ext)s"), *options,
                           f"http://127.0.0.1:{server.server_port}/{route}"]
                start = time.perf_counter()
                result = subprocess.run(command, check=True, stdout=subprocess.PIPE, text=True)
                elapsed = time.perf_counter() - start
                assert "VYD|" in result.stdout, result.stdout
                output = Path(json.loads(receipt.read_text(encoding="utf-8")))
                assert output.parent == folder and output.is_file()
                probe = subprocess.check_output(["ffprobe", "-v", "error", "-show_streams", "-of", "json", str(output)])
                kinds = {s["codec_type"] for s in json.loads(probe)["streams"]}
                if mode in ("m4a", "mp3"):
                    assert kinds == {"audio"} and output.suffix == "." + mode
                elif mode == "split":
                    assert kinds == {"audio", "video"} and "[Merger]" in result.stdout
                else:
                    assert output.read_bytes() == original and kinds == {"audio", "video"}
                print(f"Verified {mode} from {route} in {elapsed:.2f}s")
            output = root / "interrupted.mp4"
            output.with_suffix(".mp4.part").write_bytes(original[:prefix_size])
            subprocess.run([sys.executable, str(engine), "--ignore-config", "--continue", "-o", str(output),
                            f"http://127.0.0.1:{server.server_port}/fixture.mp4"], check=True)
            assert resumed.is_set() and output.read_bytes() == original
            print("Verified resume from the saved offset and byte-identical completed video")
        finally:
            server.shutdown()
