"""Offline checks. Run python -B verify-instagram.py path/to/the/bundled/engine.pyz."""
import hashlib
import io
import json
from contextlib import redirect_stderr, redirect_stdout
from pathlib import Path
import sys
from unittest.mock import patch

engine = Path(sys.argv[1]).resolve()
script = Path(__file__).parent / 'app/src/main/res/raw/prepare_extractor.py'
source = script.read_text(encoding='utf-8')
digest = hashlib.sha256(engine.read_bytes()).hexdigest()
if f"ENGINE = '{digest}'" not in source:
    raise SystemExit('Use the pinned Vydrop extractor')

sys.path.insert(0, str(engine))
import yt_dlp
from yt_dlp.extractor import get_info_extractor

with patch.object(yt_dlp, 'main'), patch.object(sys, 'argv', ['-c', str(engine)]):
    exec(compile(source, str(script), 'exec'), {})

url = 'https://www.instagram.com/p/Test1_Ph0t0/?utm_source=ig_web_copy_link'
best = 'https://s.example.cdninstagram.com/large.jpg?token=example'
other = 'https://s.example.fbcdn.net/second.jpg'
clip = 'https://s.example.cdninstagram.com/clip.mp4'
lookup = ['--extractor-args', 'instagram:vydrop_photo=1']
image = {'pk': '123', 'media_type': 1, 'image_versions2': {'candidates': [
    {'url': 'https://s.example.cdninstagram.com/small.jpg', 'width': 320, 'height': 400},
    {'url': best, 'width': 1080, 'height': 1350},
    {'url': 'https://cdninstagram.com.invalid/image.jpg', 'width': 2000, 'height': 2000},
    {'url': 'https://user@s.example.fbcdn.net/photo.jpg', 'width': 2100, 'height': 2100},
]}}
second = dict(image, pk='124', image_versions2={'candidates': [{'url': other}]})
video = dict(image, pk='125', media_type=2, video_versions=[{'url': clip, 'width': 640, 'height': 480}])


def run(product, *args, index=None, error=None, playlist=False):
    # Exercise the real logged-out HTML parser and CLI with a synthetic public response.
    data = {'xig_polaris_media': {'if_not_gated_logged_out': product}}
    inner = ['RelayPrefetchedStreamCache', '', '', [{'__bbox': {'result': {'data': data}}}]]
    public = {'require': [['Synthetic', '', '', [{'__bbox': {'require': [inner]}}]]]}
    html = '<script data-sjs>' + json.dumps(public) + '</script>'
    post = url if index is None else f'{url}&img_index={index}'
    stdout, stderr = io.StringIO(), io.StringIO()
    instagram = get_info_extractor('Instagram').real_class
    with patch('socket.socket.connect', side_effect=AssertionError('Unexpected network request')), \
            patch.object(instagram, '_real_initialize', lambda self: None), \
            patch.object(instagram, '_can_impersonate', False), \
            patch.object(instagram, '_download_json', return_value={}), \
            patch.object(instagram, '_download_webpage_handle', return_value=(html, type('Response', (), {'url': post}))), \
            redirect_stdout(stdout), redirect_stderr(stderr):
        try:
            yt_dlp.main(['--ignore-config', '--no-plugin-dirs', '--no-cache-dir', '--no-warnings',
                         '--dump-single-json', '--skip-download',
                         '--yes-playlist' if playlist else '--no-playlist',
                         '--playlist-end', '100' if playlist else '1', *args, post])
        except SystemExit as status:
            if error:
                assert status.code and error in stderr.getvalue(), stderr.getvalue()
                return
            assert not status.code, stderr.getvalue()
            return json.loads(stdout.getvalue())
    raise AssertionError('Missing CLI exit status')


run(image, '-f', 'b[ext=mp4]/b/bv', error='VYDROP_INSTAGRAM_PHOTO')
run(image, '-f', 'ba/b', '-x', error='VYDROP_INSTAGRAM_PHOTO')
single = run(image, *lookup)
assert single['vydrop_photo_url'] == single['url'] == best
assert single['width'] == 1080 and single['height'] == 1350
assert run(video)['url'] == clip
run(video, *lookup, error='VYDROP_INSTAGRAM_NO_PHOTO')
run(dict(video, media_type=1), *lookup, error='VYDROP_INSTAGRAM_NO_PHOTO')
run(dict(video, video_versions=[]), error='There is no video in this post')
run(dict(image, image_versions2={}), error='There is no video in this post')
run(dict(image, media_type=None), error='There is no video in this post')
run(None, error='Instagram sent an empty media response')
photos = {'pk': '126', 'media_type': 8, 'carousel_media': [image, second]}
run(photos, error='VYDROP_INSTAGRAM_PHOTO')
assert run(photos, *lookup)['vydrop_photo_url'] == best
assert run(photos, *lookup, index=2)['vydrop_photo_url'] == other
mixed = dict(photos, carousel_media=[image, video, second])
assert run(mixed)['url'] == clip
assert [i['url'] for i in run(mixed, playlist=True)['entries']] == [clip]
assert run(mixed, *lookup, index=3)['vydrop_photo_url'] == other
run(mixed, *lookup, index=2, error='VYDROP_INSTAGRAM_NO_PHOTO')
run(mixed, *lookup, index=4, error='VYDROP_INSTAGRAM_NO_PHOTO')
print('PASS: Instagram photo metadata, video, mixed and photo carousels, missing and unavailable media')
