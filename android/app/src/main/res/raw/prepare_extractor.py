"""Warm the bundled engine without reading a URL or contacting a website."""
import hashlib
import os
import sys

# Only the installed, app-private zipapp goes on the import path.
sys.path[0] = sys.argv.pop(1)
sys.argv[0] = sys.path[0]
import yt_dlp
from yt_dlp.extractor import gen_extractor_classes, get_info_extractor

# Generic pages ask every extractor to find embedded media. Calling that method
# on a lazy class imports its full site module, even when the only implementation
# is the default empty search. verify-download.py checks this index against the
# bundled classes and their inherited methods. Other engine versions run unchanged.
ENGINE = '72dc239eb5d7706361f166198753981d5353ef2d44672d0a5034a57ce595b26d'
EMBED_HANDLERS = frozenset("""
ACast AENetworks AENetworksCollection AENetworksShow APA AdobeTVVideo Ant1NewsGrEmbed Anvato Aparat
ArcPublishing Art19 Art19Show ArteTVEmbed BBC BBCCoUk Bandcamp Bandlab BandlabPlaylist Biography
BitChute Bitmovin Blogger BoxCastVideo BrightcoveLegacy BrightcoveNew BunnyCdn CamtasiaEmbed
CloudflareStream CloudyCDN CondeNast CrooksAndLiars DBTV DacastPlaylist DacastVOD DailyMail
Dailymotion DailymotionPlaylist DetikEmbed Digiteka DrTuber ERTWebtvEmbed ElementorEmbed Embedly
Expressen Facebook FoxNews GediDigital GetCourseRuPlayer GlomexEmbed GoogleDrive HTML5MediaEmbed
HistoryPlayer HistoryTopic HuffPost IGN IndavideoEmbed Instagram Ivi JStream JWPlatform Joj Kaltura
Libsyn Loom MLB Maariv MainStreaming MangomoloLive MangomoloVideo MediaStream MediaWorksNZVOD
Medialaan Mediaset MediasetShow Mediasite MegaTVComEmbed Megaphone MuseAI Mux NBCNews
NBCSportsVPlayer NYTimes Nest NestClip Nexx NexxEmbed Odnoklassniki Omnyfm OmnyfmPlaylist Panopto
PeerTube Piksel PlyrEmbed PornHub QuotedHTML RCSEmbeds RaiCultura RaiNews RedTube RtlNl RudoVideo
Rumble RumbleEmbed Rutube Ruutu SBS SenateISVP SeznamZpravy SibnetEmbed Simplecast SlidesLive
Smotrim SmotrimLive SoundcloudEmbed SportBox SproutVideo Streaks Streamable Substack
TNAFlixNetworkEmbed TV24UAVideo TVC TVOpenGrEmbed TVPEmbed Teachable TedEmbed ThePlatform
TheWeatherChannel ThreeQSDN TikTok Tube8 TuneInEmbed Tvigle TwentyMinuten Txxx UDNEmbed Ustream
VHXEmbed VK VODPlatform Vbox7 Vevo Vice Viddler Videa VideoPress Vidly Vidyard ViewLiftEmbed Vimeo
VimeoEvent VimeoOndemand Viously Viqeo Visir Vocaroo VoxMedia WashingtonPost WebcasterFeed WimTV
Wistia WistiaChannel WistiaPlaylist WordpressMiniAudioPlayerEmbed WordpressPlaylistEmbed
XHamsterEmbed YapFiles YouPorn Youtube Zapiks Zype
""".split())


def instagram_posts():
    """Keep images out of video selection and expose a real photo only on request."""
    from urllib.parse import parse_qs, urlsplit
    from yt_dlp.utils import ExtractorError, int_or_none

    instagram = get_info_extractor('Instagram').real_class
    extract = instagram._real_extract
    product = instagram._extract_product

    def photo(item):
        # Instagram supplies preview images for videos too. Never save one as a post.
        if (item.get('media_type') not in (1, '1') or item.get('is_video')
                or item.get('video_versions') or item.get('video_dash_manifest')):
            return None
        images = item.get('image_versions2')
        candidates = images.get('candidates') if isinstance(images, dict) else None
        best = None
        if not isinstance(candidates, list):
            return None
        for image in candidates:
            url = image.get('url') if isinstance(image, dict) else None
            if not isinstance(url, str) or len(url) > 8192 or not url.startswith('https://'):
                continue
            try:
                address = urlsplit(url)
                host = address.hostname or ''
                if (address.netloc.lower() not in (host, host + ':443')
                        or not address.path.strip('/') or '#' in url
                        or not host.endswith(('.cdninstagram.com', '.fbcdn.net'))):
                    continue
            except ValueError:
                continue
            width = max(0, int_or_none(image.get('width')) or 0)
            height = max(0, int_or_none(image.get('height')) or 0)
            if best is None or width * height > best[0]:
                best = (width * height, url, width, height)
        return best

    def post(self, url):
        # The upstream extractor strips the query before parsing the product.
        query = parse_qs(urlsplit(url).query, keep_blank_values=True)
        self._vydrop_index = query.get('img_index', [None])[0]
        return extract(self, url)

    def media(self, product_info, *args, **kwargs):
        result = product(self, product_info, *args, **kwargs)
        root = product_info[0] if isinstance(product_info, list) else product_info
        carousel = result.get('_type') == 'playlist'
        items = [i for i in root['carousel_media'] if isinstance(i, dict)] if carousel else [root]
        entries = result['entries'] if carousel else [result]
        videos = [entry for entry in entries if entry.get('formats')]
        if self._configuration_arg('vydrop_photo') == ['1']:
            # This is a metadata lookup. Android validates and saves the image.
            if not (self.get_param('skip_download') and self.get_param('dump_single_json')):
                raise ExtractorError('VYDROP_INSTAGRAM_NO_PHOTO', expected=True)
            index = getattr(self, '_vydrop_index', None)
            for pos, (item, entry) in enumerate(zip(items, entries), 1):
                if entry.get('formats') or (index is not None and index != str(pos)):
                    continue
                selected = photo(item)
                if selected:
                    _, url, width, height = selected
                    return {
                        'id': entry.get('id') or result.get('id') or kwargs.get('video_id'),
                        'title': 'Instagram photo',
                        'vydrop_photo_url': url,
                        'formats': [{'url': url, 'width': width, 'height': height, 'acodec': 'none'}],
                    }
            raise ExtractorError('VYDROP_INSTAGRAM_NO_PHOTO', expected=True)
        if videos and carousel:
            # Filter before --playlist-end 1, even if the cover slide is an image.
            if self.get_param('noplaylist'):
                return videos[0]
            result['entries'] = videos
        elif not videos and items and all(photo(item) for item in items):
            raise ExtractorError('VYDROP_INSTAGRAM_PHOTO', expected=True)
        return result

    instagram._real_extract = post
    instagram._extract_product = media


def index_embeds():
    digest = hashlib.sha256()
    with open(sys.path[0], 'rb') as source:
        for block in iter(lambda: source.read(131072), b''):
            digest.update(block)
    if digest.hexdigest() != ENGINE:
        return
    instagram_posts()
    from yt_dlp.extractor.lazy_extractors import LazyLoadExtractor

    def embeds(cls, downloader, url, webpage):
        if cls.ie_key() not in EMBED_HANDLERS:
            return iter(())
        return cls.real_class.extract_from_webpage(downloader, url, webpage)

    # URL matching and explicit extraction still use the complete registry.
    LazyLoadExtractor.extract_from_webpage = classmethod(embeds)


def ready():
    return os.name == 'posix' and select.select([sys.stdin], [], [], 0)[0]


try:
    import select
    index_embeds()
    # Import common handlers locally while idle. Stop as soon as Android sends
    # options through the pipe, including an immediate tap on Download.
    for key in ('Youtube', 'Instagram', 'TikTok', 'Generic', 'HTML5MediaEmbed', 'Facebook', 'Twitter', 'Vimeo'):
        if ready():
            break
        get_info_extractor(key).real_class
    for index, extractor in enumerate(gen_extractor_classes()):
        if index % 16 == 0 and ready():
            break
        extractor._match_valid_url('')
except (AttributeError, ImportError, KeyError, OSError, ValueError):
    pass

yt_dlp.main()
