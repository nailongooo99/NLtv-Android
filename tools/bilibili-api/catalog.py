"""Bilibili PGC catalog discovery; search engines never receive account credentials."""
import asyncio
from html import unescape
import os
import re
import time
import unicodedata
from urllib.parse import urlsplit

import httpx
from bilibili_api import bangumi, search
from bilibili_api.utils.network import Api


class CatalogError(Exception):
    pass


_cache = {}
_pending = {}


def positive(value):
    return int(value) if str(value).isdigit() and 0 < int(value) < 10**18 else 0


def clean(value):
    return unescape(re.sub(r'<[^>]*>', '', str(value or ''))).strip()[:300]


def title_key(value):
    return ''.join(c for c in unicodedata.normalize('NFKC', clean(value)).casefold() if c.isalnum())


def trusted_url(value):
    try:
        u = urlsplit(value)
        return (u.scheme in ('https', 'http') and not u.username and not u.password and u.port in (None, 443)
                and u.hostname in ('www.bilibili.com', 'bilibili.com', 'm.bilibili.com', 'b23.tv'))
    except ValueError:
        return False


def reference(value):
    raw = value.strip()
    found = re.fullmatch(r'(ss|ep|md)[: ]?([0-9]{1,18})', raw)
    if not found and re.fullmatch(r'season_id=[0-9]{1,18}', raw):
        return 'ss', positive(raw.split('=')[1])
    if not found and trusted_url(raw):
        u = urlsplit(raw)
        found = re.search(r'/(?:play/|media/)?(ss|ep|md)([0-9]{1,18})(?:/|$)', u.path)
    return (found[1], positive(found[2])) if found and positive(found[2]) else None


def refs_in_text(value):
    text = unescape(str(value or '')).replace('\\/', '/')
    refs = []
    for url in re.findall(r'https?://(?:www\.|m\.)?bilibili\.com/bangumi/(?:play/(?:ss|ep)|media/md)[0-9]{1,18}', text):
        ref = reference(url)
        if ref and ref not in refs:
            refs.append(ref)
    return refs


async def fetch(client, url):
    # Revalidate each hop; no redirects to arbitrary hosts, ports or internal addresses.
    for _ in range(4):
        if not trusted_url(url):
            raise CatalogError('unsupported_reference')
        async with client.stream('GET', url, headers={'User-Agent': 'Mozilla/5.0'}) as r:
            if r.is_redirect:
                from urllib.parse import urljoin
                url = urljoin(url, r.headers.get('location', ''))
                continue
            r.raise_for_status()
            chunks = bytearray()
            async for chunk in r.aiter_bytes():
                chunks.extend(chunk)
                if len(chunks) > 2_000_000:
                    raise CatalogError('response_too_large')
            return url, chunks.decode('utf-8', 'replace')
    raise CatalogError('too_many_redirects')


async def resolve(ref, credential):
    kind, ident = ref
    obj = bangumi.Bangumi(**{dict(ss='ssid', ep='epid', md='media_id')[kind]: ident}, credential=credential)
    result = await obj.get_meta()
    media = result.get('media') or {}
    ssid = positive(media.get('season_id')) or await obj.get_season_id()
    if not positive(ssid) or not clean(media.get('title')):
        raise CatalogError('invalid_catalog')
    aliases = [media.get(k) for k in ('title', 'org_title', 'origin_name', 'alias', 'jp_title')]
    return {'seasonId': int(ssid), 'mediaId': positive(media.get('media_id')), 'title': clean(media.get('title')),
            'cover': media.get('cover') or '', 'epSize': positive(media.get('episode_count')),
            'typeName': clean(media.get('type_name')) or '番剧',
            'url': f'https://www.bilibili.com/bangumi/play/ss{ssid}', '_aliases': aliases}


def matches(row, query):
    q = title_key(query)
    return bool(q and any(q in title_key(name) or title_key(name) in q for name in
                         [row['title'], *row.get('_aliases', [])] if title_key(name)))


def public(row):
    return {k: v for k, v in row.items() if not k.startswith('_')}


async def native(query, page, credential):
    async def one(kind):
        try:
            raw = await asyncio.wait_for(Api(**search.API['search']['web_search_by_type'], wbi=True,
                credential=credential).update_params(keyword=query, search_type=kind, page=page, page_size=20).result, 6)
            items = []
            for row in raw.get('result') or []:
                ssid = positive(row.get('season_id'))
                if not ssid:
                    continue
                items.append({'seasonId': ssid, 'mediaId': positive(row.get('media_id')),
                    'title': clean(row.get('title')), 'cover': row.get('cover') or '',
                    'epSize': positive(row.get('ep_size')), 'typeName': clean(row.get('season_type_name')) or '番剧',
                    'url': f'https://www.bilibili.com/bangumi/play/ss{ssid}'})
            return items, page < (raw.get('numPages') or page), False
        except Exception:
            return [], False, True
    groups = await asyncio.gather(one('media_bangumi'), one('media_ft'))
    items = {row['seasonId']: row for group, _, _ in groups for row in group}
    return list(items.values()), any(more for _, more, _ in groups), all(error for _, _, error in groups)


async def external(query, credential):
    endpoint = os.environ.get('CM_BILIBILI_SEARCH_BASE', '').rstrip('/')
    if not re.fullmatch(r'http://127\.0\.0\.1:[0-9]{1,5}', endpoint):
        raise CatalogError('search_unavailable')
    async with httpx.AsyncClient(timeout=8, follow_redirects=False, trust_env=False) as client:
        async def one(scope):
            r = await client.get(endpoint + '/search', params={'q': f'{query} site:bilibili.com/{scope}',
                'format': 'json', 'language': 'zh-CN', 'safesearch': 0})
            r.raise_for_status()
            if len(r.content) > 2_000_000:
                raise CatalogError('response_too_large')
            data = r.json()
            rows = data.get('results') or []
            if not rows and data.get('unresponsive_engines'):
                raise CatalogError('search_unavailable')
            return rows
        results = await asyncio.gather(one('bangumi'), one('opus'), return_exceptions=True)
        if all(isinstance(r, BaseException) for r in results):
            raise CatalogError('search_unavailable')
        references, pages = [], []
        for group in results:
            if isinstance(group, BaseException):
                continue
            for row in group[:10]:
                url = row.get('url', '')
                if trusted_url(url):
                    ref = reference(url)
                    if ref:
                        references.append(ref)
                    elif urlsplit(url).path.startswith('/opus/'):
                        pages.append(url)
                references.extend(refs_in_text(row.get('content', '')))
        # Official catalog links embedded in Bilibili posts can point to unindexed seasons.
        async def embedded(url):
            try:
                _, body = await fetch(client, url)
                return refs_in_text(body)
            except Exception:
                return []
        if not references and pages:
            for found in await asyncio.gather(*(embedded(url) for url in pages[:2])):
                references.extend(found)
        references = list(dict.fromkeys(references))[:10]
        semaphore = asyncio.Semaphore(3)
        async def verify(ref):
            async with semaphore:
                try:
                    row = await asyncio.wait_for(resolve(ref, credential), 5)
                    return public(row) if matches(row, query) else None
                except Exception:
                    return None
        verified = await asyncio.gather(*(verify(ref) for ref in references))
        return list({row['seasonId']: row for row in verified if row}.values())


async def _search(query, page, credential):
    ref = reference(query)
    if not ref and trusted_url(query) and urlsplit(query).hostname == 'b23.tv':
        async with httpx.AsyncClient(timeout=6, trust_env=False) as client:
            url, body = await fetch(client, query)
            ref = reference(url)
            if not ref:
                refs = refs_in_text(body)
                ref = refs[0] if refs else None
        if not ref:
            raise CatalogError('unsupported_reference')
    if ref:
        return {'items': [public(await resolve(ref, credential))], 'more': False}
    rows, more, failed = await native(query, page, credential)
    if rows:
        return {'items': rows, 'more': more}
    if page != 1:
        if failed:
            raise CatalogError('search_unavailable')
        return {'items': [], 'more': False}
    try:
        rows = await external(query, credential)
    except Exception:
        raise CatalogError('search_unavailable') from None
    return {'items': rows, 'more': False}


async def discover(query, page, credential):
    key = (query.strip().casefold(), page)
    now = time.monotonic()
    if key in _cache and _cache[key][0] > now:
        return _cache[key][1]
    if key in _pending:
        return await asyncio.shield(_pending[key])
    task = asyncio.create_task(asyncio.wait_for(_search(query, page, credential), 25))
    _pending[key] = task
    try:
        result = await asyncio.shield(task)
        if len(_cache) > 512:
            for old in sorted(_cache, key=lambda k: _cache[k][0])[:128]:
                _cache.pop(old, None)
        _cache[key] = (time.monotonic() + (3600 if result['items'] else 120), result)
        return result
    finally:
        if task.done():
            _pending.pop(key, None)
        else:
            task.add_done_callback(lambda _: _pending.pop(key, None))
