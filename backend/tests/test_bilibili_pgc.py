"""PGC playback contracts use fixture media and the harness's temporary database."""
import copy
import os
import time
import unittest
from unittest.mock import patch

import test_music_service as harness
import cm_bilibili as bili
import cm_bilibili_pgc as pgc

CONFIG = {'CM_BILIBILI_BASE': 'http://127.0.0.1:3202', 'CM_BILIBILI_PLAYBACK': '1'}
MEDIA = 'https://upos-hz-mirrorakam.akamaized.net/fixture.m4s'


def track(qn, codec='avc1.640028', width=1920, height=1080):
    return {'id': qn, 'codecs': codec, 'baseUrl': MEDIA, 'bandwidth': qn * 10000,
            'width': width, 'height': height, 'frame_rate': '24000/1001',
            'SegmentBase': {'Initialization': '0-99', 'indexRange': '100-200'}}


RAW = {'dash': {'duration': 8400, 'video': [track(80), track(120, width=3840, height=2160),
                track(125, 'hvc1.2.4.L153', 3840, 2160)], 'audio': [track(30280, 'mp4a.40.2')]},
       'accept_quality': [125, 120, 80], 'accept_description': ['HDR', '4K', '1080P'], 'is_preview': False}


class PgcTests(unittest.TestCase):
    setUp = harness.MusicServiceTests.setUp
    _cleanup = harness.MusicServiceTests._cleanup
    call = harness.MusicServiceTests.call
    account = harness.MusicServiceTests.account
    operation = harness.MusicServiceTests.operation

    def test_anonymous_and_restricted_accounts_cannot_resolve(self):
        uid, token = self.account('openid music.play')
        with patch.dict(os.environ, CONFIG), patch.object(bili, '_call') as upstream:
            self.assertEqual(self.call('POST', '/bilibili/v1/playback.bangumi.resolve', {'epId': 1})[0], 401)
            with patch.object(bili, 'authorized', return_value=False):
                self.assertEqual(self.operation('playback.bangumi.resolve', {'epId': 1}, bearer=token, provider='bilibili')[0], 403)
            upstream.assert_not_called()

    def test_quality_filter_and_highest_resolution_selection(self):
        uid, token = self.account('openid music.play')
        with patch.dict(os.environ, CONFIG), patch.object(bili, '_call', return_value=RAW):
            status, result = self.operation('playback.bangumi.qualities', {'epId': 1}, bearer=token, provider='bilibili')
            self.assertEqual(status, 200)
            self.assertEqual([q['quality'] for q in result['levels']], [120, 80])
            self.assertNotIn(MEDIA, str(result))
            status, result = self.operation('playback.bangumi.resolve', {'epId': 1}, bearer=token, provider='bilibili')
            self.assertEqual((status, result['quality'], result['format']), (200, 120, 'dash'))
            manifest = bili._tickets[result['url'].rsplit('/', 1)[1]]
            self.assertEqual(manifest.uid, uid)
            self.assertNotIn(MEDIA.encode(), manifest.manifest)
            self.assertIn(b'PT8400.000S', manifest.manifest)
            self.assertTrue(any(t.max_size == 32 * 1024**3 for t in bili._tickets.values() if t.uid == uid))
            self.assertTrue(any(t.max_size == 1024**3 and t.mime == 'audio/mp4' for t in bili._tickets.values() if t.uid == uid))
            status, result = self.operation('playback.bangumi.resolve', {'epId': 1, 'quality': 80}, bearer=token, provider='bilibili')
            self.assertEqual((status, result['quality']), (200, 80))
            status, result = self.operation('playback.bangumi.qualities', {'epId': 1, 'maxWidth': 1920, 'maxHeight': 1080}, bearer=token, provider='bilibili')
            self.assertEqual([q['quality'] for q in result['levels']], [80])

    def test_preview_drm_unavailable_quality_and_invalid_inputs(self):
        uid, token = self.account('openid music.play')
        with patch.dict(os.environ, CONFIG):
            for flags, code in [({'is_preview': True}, 'bilibili_preview_only'), ({'is_drm': True}, 'bilibili_drm_unsupported')]:
                raw = dict(copy.deepcopy(RAW), **flags)
                with patch.object(bili, '_call', return_value=raw):
                    status, result = self.operation('playback.bangumi.resolve', {'epId': 100 + len(flags)}, bearer=token, provider='bilibili')
                    self.assertEqual((status, result['code']), (403, code))
            with patch.object(bili, '_call', return_value=RAW):
                for body in [{'epId': '1'}, {'epId': True}, {'epId': 0}, {'epId': 4, 'quality': True},
                             {'epId': 4, 'quality': 999}, {'epId': 4, 'codecs': ['bogus']}]:
                    self.assertEqual(self.operation('playback.bangumi.resolve', body, bearer=token, provider='bilibili')[0], 400)

    def test_media_range_accepts_pgc_size_but_keeps_ugc_limit(self):
        response = type('Response', (), {'status': 206, 'headers': {'Content-Range': f'bytes 0-15/{2 * 1024**3}', 'Content-Length': '16'}})()
        self.assertEqual(bili._media_headers(response, 'bytes=0-15', False, 32 * 1024**3), (206, 16, f'bytes 0-15/{2 * 1024**3}'))
        with self.assertRaises(bili.Error):
            bili._media_headers(response, 'bytes=0-15', False, 1024**3)
        class Handler:
            head_only = False
            headers = {}
        token = 'test-expired-ticket'
        bili._tickets[token] = bili.Ticket(1, time.monotonic() - 1, 'video/mp4')
        with self.assertRaises(bili.Error) as raised:
            bili.stream(Handler(), token)
        self.assertEqual(raised.exception.code, 'bilibili_media_expired')

    def test_region_failure_stays_a_region_failure(self):
        uid, token = self.account('openid music.play')
        with patch.dict(os.environ, CONFIG), patch.object(bili, '_call', side_effect=bili.Error(403, 'bilibili_region_restricted', '地区不可观看')):
            status, result = self.operation('playback.bangumi.resolve', {'epId': 8}, bearer=token, provider='bilibili')
            self.assertEqual((status, result['code']), (403, 'bilibili_region_restricted'))
