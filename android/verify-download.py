"""Local transfer smoke test using the actual extractor from the built APK."""
import functools
import hashlib
import http.server
import io
import inspect
import json
import os
from pathlib import Path
import shlex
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
        # Release resource optimization shortens paths. Match the bundled engine by content.
        digest = "72dc239eb5d7706361f166198753981d5353ef2d44672d0a5034a57ce595b26d"
        candidates = (archive.read(item) for item in archive.infolist()
                      if item.filename.startswith("res/") and item.file_size > 1_000_000)
        matches = [data for data in candidates if hashlib.sha256(data).hexdigest() == digest]
        assert len(matches) == 1, "Expected exactly one verified yt-dlp resource"
        engine.write_bytes(matches[0])
        script = Path(__file__).parent / "app/src/main/res/raw/prepare_extractor.py"
        warmup = script.read_text(encoding="utf-8")
        assert any(archive.read(item).replace(b"\r\n", b"\n") == warmup.encode()
                   for item in archive.infolist() if item.filename.startswith("res/")
                   and len(warmup) <= item.file_size <= len(warmup) + warmup.count("\n")), "Outdated startup script"
        abis = {name.split("/")[1] for name in archive.namelist() if name.startswith("lib/")}
        expected = {"arm64-v8a"} if "--arm64" in sys.argv else {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}
        assert abis == expected, abis
        for abi in abis:
            for filename in ("libpython.so", "libpython.zip.so", "libffmpeg.so", "libffmpeg.zip.so", "libqjs.so"):
                assert archive.getinfo(f"lib/{abi}/{filename}").file_size > 0
            if abi in ("arm64-v8a", "x86_64"):
                libraries = list((Path(__file__).parent / "webp16k" / abi).glob("*.so"))
                assert len(libraries) == 5, abi
                with zipfile.ZipFile(io.BytesIO(archive.read(f"lib/{abi}/libffmpeg.zip.so"))) as payload:
                    assert payload.getinfo("usr/lib/libavformat.so").external_attr >> 28 == 10, "Lost symlink metadata"
                    for library in libraries:
                        assert payload.read("usr/lib/" + library.name) == library.read_bytes(), library
                print(f"Verified five replacement libraries inside {abi} FFmpeg")
    # Rebuild the embedded-media index from the actual classes, including inherited overrides.
    # This runs only here. Loading 1,700+ site handlers on every download is expensive on a phone.
    sys.path.insert(0, str(engine))
    from yt_dlp.extractor import gen_extractor_classes
    from yt_dlp.extractor.common import InfoExtractor
    def handles_embeds(cls):
        return cls._EMBED_REGEX or any(
            inspect.getattr_static(cls, method) is not inspect.getattr_static(InfoExtractor, method)
            for method in ("extract_from_webpage", "_extract_from_webpage", "_extract_embed_urls"))
    registry = gen_extractor_classes()
    handlers = {ie.ie_key() for ie in registry if handles_embeds(ie.real_class)}
    sys.path.pop(0)
    index = set(warmup.split('EMBED_HANDLERS = frozenset("""', 1)[1].split('"""', 1)[0].split())
    assert digest in warmup and handlers == index, sorted(handlers ^ index)
    print(f"Verified {len(handlers)} embed handlers, skipping {len(registry) - len(handlers)} empty handler lookups")
    source = root / "fixture.mp4"
    subprocess.run(["ffmpeg", "-v", "error", "-f", "lavfi", "-i", "color=red:s=96x64:r=12",
                    "-f", "lavfi", "-i", "sine=frequency=440", "-t", "1", "-c:v", "mpeg4",
                    "-c:a", "aac", str(source)], check=True)

    def playable(path, video=True, audio=True):
        # Mirror MediaValidation.decodeArgs with the host FFmpeg on synthetic media.
        cmd = ["ffmpeg", "-nostdin", "-v", "error", "-xerror", "-protocol_whitelist", "file",
               "-threads", "2", "-i", str(path)]
        if video:
            cmd.extend(["-map", "0:V:0", "-vf", "scale=32:32"])
        if audio:
            cmd.extend(["-map", "0:a:0"])
        return subprocess.run(cmd + ["-t", "1", "-abort_on", "empty_output_stream", "-f", "null", "-"],
                              stderr=subprocess.PIPE, timeout=15).returncode == 0

    (root / "junk.mp4").write_bytes(b"junk!")
    subprocess.run(["ffmpeg", "-v", "error", "-i", str(source), "-an", "-c:v", "copy",
                    str(root / "silent.mp4")], check=True)
    subprocess.run(["ffmpeg", "-v", "error", "-i", str(source), "-frames:v", "1",
                    str(root / "cover.jpg")], check=True)
    subprocess.run(["ffmpeg", "-v", "error", "-i", str(source), "-i", str(root / "cover.jpg"),
                    "-map", "0:a", "-map", "1:v", "-c", "copy", "-disposition:v:0", "attached_pic",
                    str(root / "cover-only.mp4")], check=True)
    assert playable(source) and not playable(root / "junk.mp4")
    assert playable(root / "silent.mp4", audio=False) and not playable(root / "silent.mp4")
    assert playable(root / "cover-only.mp4", video=False) and not playable(root / "cover-only.mp4")
    print("Verified video, silent, missing audio, cover-only and five-byte media checks")
    (root / "post.html").write_text('<title>Share fixture</title><video controls poster="https://example.org/cover.jpg" src="fixture.mp4"></video>')
    subprocess.run(["ffmpeg", "-v", "error", "-i", str(source), "-map", "0:v", "-map", "0:a",
                    "-c", "copy", "-f", "dash", "-use_template", "1", "-use_timeline", "1",
                    "split.mpd"], check=True, cwd=root)
    original = source.read_bytes()
    os.utime(source, (946684800, 946684800))
    prefix_size = len(original) // 2
    resumed = threading.Event()
    requests = []

    class MediaHandler(http.server.SimpleHTTPRequestHandler):
        def do_GET(self):
            requests.append((self.path, time.perf_counter()))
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
                ("immediate", "post.html", ["-f", "bv*+ba/b/bv", "-S", "res:720,ext:mp4:m4a"]),
                ("preloaded", "post.html", ["-f", "bv*+ba/b/bv", "-S", "res:720,ext:mp4:m4a"]),
                ("split", "split.mpd", ["-f", quick]),
                ("m4a", "post.html", ["-f", "ba[ext=m4a]/ba/b", "-x", "--audio-format", "m4a"]),
                ("mp3", "post.html", ["-f", "ba[ext=mp3]/ba/b", "-x", "--audio-format", "mp3"]),
            ]:
                folder = root / mode
                folder.mkdir()
                receipt = folder / "finished.json"
                command = [sys.executable, str(engine), "--ignore-config", "--no-mtime", "--cache-dir", str(root / "cache"),
                           "--no-plugin-dirs", "--extractor-retries", "1", "--socket-timeout", "10",
                           "--extractor-args", "youtube:player_skip=initial_data",
                           "--continue", "--no-playlist", "--playlist-end", "1", "--match-filter", "!is_live",
                           "--abort-on-unavailable-fragments", "--concurrent-fragments", "3", "--fragment-retries", "3", "--newline",
                           "--print", "before_dl:VYD_IMAGE|%(thumbnail)j", "--no-quiet", "--no-simulate",
                           "--progress-delta", "0.5", "--progress-template",
                           "download:VYD|%(progress.downloaded_bytes)s|%(progress.total_bytes,progress.total_bytes_estimate)s|%(progress.speed)s|%(progress.eta)s|%(info.vcodec)s|%(info.acodec)s|%(info.title).120s",
                           "--print-to-file", "after_move:%(filepath)j", str(receipt),
                           "--print-to-file", "before_dl:%(acodec)s", str(folder / "source-audio.txt"),
                           "-o", str(folder / "%(title).100B [%(id).32B].%(ext)s"), *options,
                           f"http://127.0.0.1:{server.server_port}/{route}"]
                started = time.time()
                requests.clear()
                start = time.perf_counter()
                if mode not in ("hd", "quick"):
                    process = subprocess.Popen([sys.executable, "-B", "-u", "-c", warmup, str(engine), "--ignore-config", "--no-plugin-dirs",
                                                "--config-locations", "-"], text=True, stdin=subprocess.PIPE,
                                               stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
                    if mode == "preloaded":
                        assert "Reading options from STDIN" in process.stdout.readline()
                        assert not requests, "Preloading must not contact a media source"
                        start = time.perf_counter()
                    stdout = process.communicate(shlex.join(command[2:]), timeout=40)[0]
                    assert process.returncode == 0, stdout
                else:
                    stdout = subprocess.run(command, check=True, stdout=subprocess.PIPE, text=True).stdout
                elapsed = time.perf_counter() - start
                if mode in ("hd", "immediate", "preloaded"):
                    media_request = next(when for path, when in requests if path == "/fixture.mp4")
                    print(f"{mode} time to first video request: {media_request - start:.2f}s")
                assert "VYD|" in stdout, stdout
                if route == "post.html":
                    assert [path for path, _ in requests] == ["/post.html", "/fixture.mp4"], requests
                    marker = 'VYD_IMAGE|"https://example.org/cover.jpg"'
                    assert stdout.count(marker) == 1 and stdout.index(marker) < stdout.index("VYD|"), stdout
                    print(f"Verified artwork metadata before transfer for {mode}")
                output = Path(json.loads(receipt.read_text(encoding="utf-8")))
                assert (folder / "source-audio.txt").is_file()
                assert output.parent == folder and output.is_file()
                assert output.stat().st_mtime >= started - 2, "Download inherited the server date"
                probe = subprocess.check_output(["ffprobe", "-v", "error", "-show_streams", "-of", "json", str(output)])
                kinds = {s["codec_type"] for s in json.loads(probe)["streams"]}
                if mode in ("m4a", "mp3"):
                    assert kinds == {"audio"} and output.suffix == "." + mode
                elif mode == "split":
                    assert kinds == {"audio", "video"} and "[Merger]" in stdout
                else:
                    assert output.read_bytes() == original and kinds == {"audio", "video"}
                print(f"Verified {mode} from {route} in {elapsed:.2f}s")
            # Inspect, choose a real stream, and reuse its metadata. No second page lookup.
            base = f"http://127.0.0.1:{server.server_port}"
            command = [sys.executable, str(engine), "--ignore-config", "--no-plugin-dirs", "--no-playlist",
                       "--playlist-end", "1", "--no-warnings"]
            inspected = json.loads(subprocess.check_output([*command, "-J", base + "/post.html"]))
            for field in ("requested_downloads", "requested_formats", "requested_subtitles", "_filename", "filepath",
                          "filename", "__files_to_move"):
                inspected.pop(field, None)
            (root / "sample.vtt").write_text("WEBVTT\n\n00:00.000 --> 00:00.800\nTest\n",encoding="utf8")
            inspected["subtitles"] = {"en":[{"url":base + "/sample.vtt","ext":"vtt"}]}
            snapshot = root / "snapshot.json"
            snapshot.write_text(json.dumps(inspected), encoding="utf8")
            requests.clear()
            subprocess.run([*command,"--load-info-json",str(snapshot),"-f",inspected["formats"][0]["format_id"],
                            "--write-subs","--sub-langs","^en$","--sub-format","srt/vtt/ass/ttml",
                            "--embed-subs","--remux-video","mkv","--merge-output-format","mkv",
                            "-o",str(root / "selected.%(ext)s")],check=True,timeout=35)
            assert [path for path,_ in requests].count("/post.html")==0
            probe = json.loads(subprocess.check_output(["ffprobe","-v","error","-show_streams","-of","json",
                                                       str(root / "selected.mkv")]))
            assert {s["codec_type"] for s in probe["streams"]} == {"audio","video","subtitle"}
            print("Verified explicit format, no second page lookup, and embedded subtitles")
            cut = root / "short.mp4"
            subprocess.run(["ffmpeg","-nostdin","-v","error","-y","-protocol_whitelist","file",
                            "-ss","0.250","-i",str(source),"-t","0.500","-map","0:V:0","-map","0:a:0?",
                            "-map_metadata","-1","-map_chapters","-1","-c:v","libx264","-threads","2",
                            "-vf","scale=trunc(iw/2)*2:trunc(ih/2)*2","-pix_fmt","yuv420p","-preset","veryfast",
                            "-crf","20","-c:a","aac","-b:a","160k","-movflags","+faststart",str(cut)], check=True)
            metadata = json.loads(subprocess.check_output(["ffprobe","-v","error","-show_format","-of","json",str(cut)]))
            assert playable(cut) and abs(float(metadata["format"]["duration"]) - .5) < .1
            assert source.read_bytes() == original
            print("Verified Android clip has both tracks, requested duration and unchanged source")
            for ext,codec in (("m4a","aac"),("mp3","libmp3lame")):
                art = root / ("art." + ext)
                subprocess.run(["ffmpeg","-nostdin","-v","error","-y","-protocol_whitelist","file","-i",str(source),
                                "-protocol_whitelist","file","-i",str(root/"cover.jpg"),"-map","0:a:0","-map_metadata","0",
                                "-c:a",codec,"-b:a","128k","-map","1:v:0","-c:v","copy","-disposition:v:0","attached_pic",
                                str(art)],check=True)
                tracks = json.loads(subprocess.check_output(["ffprobe","-v","error","-show_streams","-of","json",str(art)]))["streams"]
                assert any(t["codec_type"] == "audio" and int(t["bit_rate"]) > 0 for t in tracks)
                assert any(t["disposition"]["attached_pic"] for t in tracks)
                print(f"Verified {ext} bitrate conversion with attached artwork")
            # Same-resolution H.264 and VP9 renditions plus a higher-resolution AV1 track.
            # A source can use MP4 for all three, so checking only the container misses this bug.
            formats = []
            for codec, size, name in [("libx264", "96x64", "avc1.4d401f"),
                                       ("libvpx-vp9", "96x64", "vp09.00.10.08"),
                                       ("libaom-av1", "128x72", "av01.0.05M.08")]:
                path = root / f"{codec}.mp4"
                subprocess.run(["ffmpeg", "-v", "error", "-i", str(source), "-s", size, "-c:v", codec,
                                "-threads", "2", "-c:a", "copy", str(path)], check=True)
                w, h = map(int, size.split("x"))
                formats.append(dict(format_id=codec, vcodec=name, acodec="mp4a.40.2", width=w, height=h,
                                    ext="mp4", url=f"http://127.0.0.1:{server.server_port}/{path.name}"))
            info = root / "formats.json"
            info.write_text(json.dumps(dict(id="clip", title="Local choices", formats=formats,
                                            extractor="generic", webpage_url=formats[0]["url"])))
            choices = [sys.executable, str(engine), "--ignore-config", "--no-plugin-dirs",
                       "--load-info-json", str(info), "--print", "format_id"]
            old = subprocess.check_output([*choices, "-f", "bv*+ba/b/bv"], text=True).strip()
            # Scale the device's resolution limit down to the tiny test renditions.
            best = ["-f", "bv*[vcodec~='^(avc|h264)'][height>=720]+ba[ext=m4a]/bv*+ba[ext=m4a]/bv*+ba/b/bv", "--format-sort-force",
                    "-S", "res:64,vcodec:h264,acodec:aac,ext:mp4:m4a"]
            selected = subprocess.check_output([*choices, *best], text=True).strip()
            assert old == "libaom-av1" and selected == "libx264", (old, selected)
            print(f"Best on limited hardware: {old} -> {selected}")
            info.write_text(json.dumps(dict(id="clip", title="Audio and video tracks", extractor="generic",
                    webpage_url=formats[0]["url"], formats=[
                        dict(formats[0], acodec="none", width=1920, height=1080),
                        dict(formats[1], acodec="none", width=3840, height=2160),
                        dict(format_id="opus", vcodec="none", acodec="opus", ext="webm", url=formats[0]["url"]),
                        dict(format_id="aac", vcodec="none", acodec="mp4a.40.2", ext="m4a", url=formats[1]["url"])])))
            uhd = [*best[:-1], best[-1].replace("res:64", "res:2160")]
            split = subprocess.check_output([*choices, *uhd], text=True).strip()
            assert split == "libx264+aac", split
            print("Best selects H.264 video and AAC audio when offered separate streams")
            fallback = root / "converted.mp4"
            subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-protocol_whitelist", "file",
                            "-threads", "2", "-i", str(root / "libaom-av1.mp4"), "-map", "0:V:0", "-map", "0:a:0?",
                            "-map_metadata", "-1", "-c:v", "libx264", "-threads", "2", "-preset", "veryfast",
                            "-crf", "20", "-profile:v", "main", "-pix_fmt", "yuv420p", "-fpsmax", "30",
                            "-vf", "scale='min(iw,if(gte(iw,ih),1920,1080))':'min(ih,if(gte(iw,ih),1080,1920))'"
                                   ":force_original_aspect_ratio=decrease:force_divisible_by=2",
                            "-c:a", "copy", "-movflags", "+faststart", str(fallback)], check=True)
            for video in (root / f"{selected}.mp4", fallback):
                tracks = json.loads(subprocess.check_output(["ffprobe", "-v", "error", "-show_streams",
                                                             "-of", "json", str(video)]))["streams"]
                assert {track["codec_name"] for track in tracks} == {"h264", "aac"}
                rgb = subprocess.check_output(["ffmpeg", "-v", "error", "-i", str(video), "-frames:v", "1",
                                               "-vf", "scale=1:1", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"])
                assert len(rgb) == 3 and rgb[0] > 200 and max(rgb[1:]) < 40, rgb
                print(f"Verified visible red frame and H.264/AAC in {video.name}")
            output = root / "interrupted.mp4"
            output.with_suffix(".mp4.part").write_bytes(original[:prefix_size])
            subprocess.run([sys.executable, str(engine), "--ignore-config", "--continue", "-o", str(output),
                            f"http://127.0.0.1:{server.server_port}/fixture.mp4"], check=True)
            assert resumed.is_set() and output.read_bytes() == original
            print("Verified resume from the saved offset and byte-identical completed video")
        finally:
            server.shutdown()
