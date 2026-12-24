"""Bilibili song metadata -> the existing, separately installed LDDC bridge.

Never fetch a client-supplied URL or use the uploader as the singer. LDDC source
code and credentials remain outside the public application and API response.
"""
import hashlib
import json
import re
import threading

import cm_bilibili
import cm_db
import cm_lddc

_slots = threading.BoundedSemaphore(2)
_quality_tag = re.compile(r'[【\[]\s*(?:4K|8K|1080P|MV|PV|Hi[- ]?Res|无损|高音质|高品质|高清|中字)[^】\]]*[】\]]', re.I)


def _query(resource, title, artist):
    name = str(resource.get('partTitle') or resource.get('name') or '')
    name = _quality_tag.sub('', name).strip()
    singer = ''
    wrapped = re.fullmatch(r'\s*(.{1,100}?)\s*《([^》]{1,200})》\s*', name)
    split = re.fullmatch(r'\s*(.{1,100}?)\s+[-–—]\s+(.{1,200})\s*', name)
    if wrapped or split:
        singer, name = (wrapped or split).groups()
    # Explicit matching corrections are bounded metadata, never a transport URL.
    return (title.strip() if title is not None else name)[:200], (artist.strip() if artist is not None else singer)[:100]


def lyrics(ident, title=None, artist=None):
    if not isinstance(ident, str) or not cm_bilibili.ID.fullmatch(ident):
        raise cm_bilibili.Error(400, 'invalid_input', '需要有效的哔哩哔哩歌曲 ID')
    if any(value is not None and (not isinstance(value, str) or len(value) > maximum)
           for value, maximum in ((title, 200), (artist, 100))):
        raise cm_bilibili.Error(400, 'invalid_input', '歌词匹配信息过长')
    if not cm_lddc.enabled():
        raise cm_bilibili.Error(503, 'lyrics_provider_unavailable', '服务尚未配置 LDDC 歌词匹配')
    key = 'bili-lyrics:v1:' + ident + ':' + hashlib.sha256(
        json.dumps([title, artist], ensure_ascii=False).encode()).hexdigest()
    cached = cm_db.cache_get(key)
    if cached:
        return json.loads(cached)
    if not _slots.acquire(blocking=False):
        raise cm_bilibili.Error(503, 'lyrics_busy', '歌词匹配繁忙，请稍后重试')
    try:
        resource = cm_bilibili.detail(ident)['resource']
        name, singer = _query(resource, title, artist)
        if not name:
            raise cm_bilibili.Error(400, 'invalid_input', '请填写用于匹配的歌曲名称')
        meta = {'name': name, 'artists': [singer] if singer else [], 'album': '',
                'duration': int(resource.get('durationMs') or 0)}
        result = cm_lddc.fetch(meta, allow_line=False, timeout=6)
        if not result:
            result = cm_lddc.fetch(meta, allow_line=True, timeout=6)
        if not result or not result.get('lines'):
            # The existing bridge deliberately conflates no match and provider failures.
            # Do not turn that uncertainty into a cached assertion that lyrics do not exist.
            return {'id': ident, 'lines': [], 'source': 'none', 'wordLevel': False,
                    'status': 'unconfirmed', 'retryable': True,
                    'message': 'LDDC 暂未取得经复核的歌词，可重试或修改歌名与歌手'}
        result = {**result, 'id': ident, 'isYrc': False, 'status': 'matched', 'retryable': False,
                  'query': {'title': name, 'artist': singer, 'durationMs': meta['duration']}}
        result['lines'] = cm_lddc.finalize_lines(result['lines'])
        cm_db.cache_set(key, json.dumps(result, ensure_ascii=False), 3600)
        return result
    finally:
        _slots.release()
