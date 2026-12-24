"""Run with the isolated Bilibili adapter environment; no SDK code is vendored."""
import asyncio
import importlib.util
import os
from pathlib import Path
import sys
import unittest
from unittest.mock import AsyncMock, patch

try:
    import bilibili_api
except ImportError:
    raise unittest.SkipTest('Bilibili SDK is installed only in the isolated adapter environment')

path = Path(__file__).resolve().parents[2] / 'tools/bilibili-api/catalog.py'
spec = importlib.util.spec_from_file_location('bili_catalog_test_module', path)
catalog = importlib.util.module_from_spec(spec)
spec.loader.exec_module(catalog)


class CatalogTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        catalog._cache.clear(); catalog._pending.clear()

    async def test_reference_formats_and_redirect_boundary(self):
        for value, expected in [('ss73077', ('ss', 73077)), ('ep:123', ('ep', 123)), ('md305846190', ('md', 305846190)),
              ('https://www.bilibili.com/bangumi/play/ss73077?from=search', ('ss', 73077)),
              ('https://www.bilibili.com/bangumi/media/md305846190/', ('md', 305846190)), ('season_id=123', ('ss', 123))]:
            self.assertEqual(catalog.reference(value), expected)
        for url in ['http://127.0.0.1/ss123', 'https://bilibili.com.evil.test/ss123', 'https://user:pass@www.bilibili.com/ss123',
                    'https://www.bilibili.com:9999/ss123', 'file:///ss123']:
            self.assertFalse(catalog.trusted_url(url)); self.assertIsNone(catalog.reference(url))

    async def test_fallback_cached_singleflight_and_failure_not_empty(self):
        calls = 0
        async def fallback(*args):
            nonlocal calls
            calls += 1; await asyncio.sleep(.01)
            return [{'seasonId': 73077, 'title': '迷途之子!!!!!'}]
        with patch.object(catalog, 'native', AsyncMock(return_value=([], False, False))), patch.object(catalog, 'external', side_effect=fallback):
            results = await asyncio.gather(*(catalog.discover('迷途之子', 1, None) for _ in range(8)))
            self.assertEqual(calls, 1); self.assertTrue(all(r['items'][0]['seasonId'] == 73077 for r in results))
            await catalog.discover('迷途之子', 1, None); self.assertEqual(calls, 1)
        with patch.object(catalog, 'native', AsyncMock(return_value=([], False, False))), patch.object(catalog, 'external', AsyncMock(side_effect=OSError)):
            with self.assertRaises(catalog.CatalogError):await catalog.discover('断网', 1, None)
            self.assertNotIn(('断网', 1), catalog._cache)

    async def test_id_bypasses_search_and_native_results_bypass_fallback(self):
        with patch.object(catalog, 'resolve', AsyncMock(return_value={'seasonId': 1, 'title': '影片', '_aliases': []})), patch.object(catalog, 'native') as native:
            result = await catalog.discover('ss1', 1, None)
            self.assertNotIn('_aliases', result['items'][0]); native.assert_not_called()
        with patch.object(catalog, 'native', AsyncMock(return_value=([{'seasonId': 2}], True, False))), patch.object(catalog, 'external') as external:
            result = await catalog.discover('原生搜索', 1, None)
            self.assertTrue(result['more']); external.assert_not_called()

    async def test_candidate_identity_and_title(self):
        self.assertTrue(catalog.matches({'title': '迷途之子!!!!!'}, '迷途之子'))
        self.assertFalse(catalog.matches({'title': '少女乐队的呐喊'}, '迷途之子'))
        self.assertEqual(catalog.refs_in_text('https://www.bilibili.com/bangumi/play/ss73077 以及 https://www.bilibili.com/bangumi/media/md123'), [('ss', 73077), ('md', 123)])
        self.assertEqual(catalog.positive('73077'), 73077)
        self.assertEqual(catalog.positive(True), 0)
