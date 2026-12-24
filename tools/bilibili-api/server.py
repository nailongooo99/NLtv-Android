"""Loopback HTTP adapter for the pinned TZFC Bilibili SDK."""
import asyncio
from concurrent.futures import ThreadPoolExecutor
from contextlib import suppress
from html import unescape
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path
import re
import threading
from urllib.parse import parse_qs, urlsplit

from bilibili_api import Credential, bangumi, search, user, video
from bilibili_api.exceptions import ResponseCodeException
from bilibili_api.utils.network import Api
from catalog import discover, CatalogError
from bilibili_api.exceptions.DanmakuClosedException import DanmakuClosedException

BV = re.compile(r'BV[0-9A-Za-z]{10}')
SDK = ThreadPoolExecutor(max_workers=12)
SLOTS = threading.BoundedSemaphore(24)
LOOP = asyncio.new_event_loop()


class Error(Exception):
    def __init__(self, status, code):
        self.status, self.code = status, code


def session():
    try:
        directory = os.environ.get('CREDENTIALS_DIRECTORY')
        path = Path(directory) / 'bilibili-cookie' if directory else Path(os.environ['CM_BILIBILI_COOKIE_FILE'])
        with path.open(encoding='utf-8') as source:
            if os.fstat(source.fileno()).st_mode & 0o077:
                raise ValueError
            values = json.loads(source.read(8192))
        keys = ('sessdata', 'bili_jct', 'dedeuserid', 'buvid3', 'buvid4')
        if not isinstance(values.get('sessdata'), str) or not values['sessdata']:
            raise ValueError
        return Credential(**{key: values[key] for key in keys if isinstance(values.get(key), str)})
    except (OSError, ValueError, KeyError, AttributeError):
        raise Error(503, 'bilibili_session_unavailable') from None


async def details(bvid):
    info = await video.Video(bvid=bvid).get_info()
    owner = info.get('owner') or {}
    return {
        'bvid': bvid, 'title': info.get('title', ''), 'artwork': info.get('pic', ''),
        'uploader': owner.get('name', ''), 'description': info.get('desc', ''),
        'parts': [{key: part.get(key) for key in ('cid', 'page', 'part', 'duration')}
                  for part in (info.get('pages') or []) if part.get('cid')],
    }


def normalise_danmakus(rows):
    items = []
    for dm in rows:
        try:
            mode = int(dm.mode) if dm.mode is not None else 1
        except (TypeError, ValueError):
            mode = 1
        if mode not in (1, 4, 5, 6):
            continue
        color = dm.color if isinstance(dm.color, str) else ''
        if not re.fullmatch(r'[0-9a-fA-F]{6}', color or ''):
            color = 'ffffff'
        text = str(dm.text or '').replace('\n', ' ').replace('\r', ' ').strip()[:200]
        if not text:
            continue
        try:
            time_ms = max(0, int(float(dm.dm_time or 0) * 1000))
            size = int(dm.font_size or 25)
        except (TypeError, ValueError):
            continue
        items.append({'timeMs': time_ms, 'mode': mode, 'fontSize': max(12, min(size, 64)),
                      'color': color.lower(), 'text': text})
    items.sort(key=lambda row: row['timeMs'])
    return {'items': items[:6000], 'closed': False, 'count': len(items)}


def clean_title(value):
    return unescape(re.sub(r'<[^>]+>', '', value or '')).strip()


async def bangumi_search(keyword, page):
    return await discover(keyword, page, session())


async def bangumi_episodes(season_id):
    info = await bangumi.Bangumi(ssid=season_id).get_episode_list()
    rows = (info.get('main_section') or {}).get('episodes') or []
    items = []
    for position, ep in enumerate(rows, 1):
        ep_id = ep.get('id')
        if not isinstance(ep_id, int) or not 0 < ep_id < 10**18:
            continue
        title = str(ep.get('title') or '').strip()
        long_title = str(ep.get('long_title') or '').strip()
        label = ' · '.join(part for part in (title, long_title) if part) or f'第 {position} 集'
        items.append({'epId': ep_id, 'cid': ep.get('cid'), 'page': position,
                      'title': label[:300], 'cover': ep.get('cover') or '', 'aid': ep.get('aid')})
    return {'items': items, 'count': len(items)}


async def dispatch(path, query):
    if path == '/health':
        return {'ok': True}
    if path == '/session':
        identity = await user.get_self_info(session())
        return {'activeVip': (identity.get('vip') or {}).get('status') == 1}
    if path == '/search':
        keyword = query.get('query', '').strip()
        page = int(query.get('page', 1))
        if not 1 <= len(keyword) <= 100 or not 1 <= page <= 100:
            raise Error(400, 'invalid_input')
        raw = await search.search_by_type(keyword, search_type=search.SearchObjectType.VIDEO, page=page, page_size=20)
        items = []
        for row in raw.get('result') or []:
            bvid = row.get('bvid')
            if isinstance(bvid, str) and BV.fullmatch(bvid):
                items.append({'bvid': bvid, 'title': unescape(re.sub(r'<[^>]+>', '', row.get('title') or ''))})
        return {'items': items, 'more': page < (raw.get('numPages') or page)}
    if path == '/bangumi/streams':
        ep_id = int(query.get('ep_id', '0'))
        if not 0 < ep_id < 10**18:
            raise Error(400, 'invalid_input')
        # Use the account only on Bilibili's fixed first-party endpoint.
        try:
            raw = await Api(url='https://api.bilibili.com/pgc/player/web/playurl', method='GET',
                credential=session()).update_params(ep_id=ep_id, qn=127, fnval=4048, fourk=1).result
        except ResponseCodeException as error:
            if error.code == -10403:
                text = str(getattr(error, 'msg', '') or getattr(error, 'message', ''))
                code = 'bilibili_region_restricted' if '地区' in text else 'bilibili_membership_required'
                raise Error(403, code) from None
            raise
        return raw.get('video_info') or raw
    if path == '/bangumi/search':
        keyword = query.get('query', '').strip()
        page = int(query.get('page', 1))
        if not 1 <= len(keyword) <= 200 or not 1 <= page <= 100:
            raise Error(400, 'invalid_input')
        return await bangumi_search(keyword, page)
    if path == '/bangumi/episodes':
        season_id = int(query.get('season_id', '0'))
        if not 0 < season_id < 10**18:
            raise Error(400, 'invalid_input')
        return await bangumi_episodes(season_id)
    if path == '/bangumi/danmaku':
        ep_id = int(query.get('ep_id', '0'))
        if not 0 < ep_id < 10**18:
            raise Error(400, 'invalid_input')
        try:
            rows = await bangumi.Episode(epid=ep_id).get_danmakus()
        except DanmakuClosedException:
            return {'items': [], 'closed': True, 'count': 0}
        return normalise_danmakus(rows)
    bvid = query.get('bvid', '')
    if not BV.fullmatch(bvid):
        raise Error(400, 'invalid_input')
    if path == '/details':
        return await details(bvid)
    if path == '/danmaku':
        cid = int(query.get('cid', '0'))
        if not 0 < cid < 10**18:
            raise Error(400, 'invalid_input')
        try:
            rows = await video.Video(bvid=bvid).get_danmakus(cid=cid)
        except DanmakuClosedException:
            return {'items': [], 'closed': True, 'count': 0}
        return normalise_danmakus(rows)
    if path == '/streams':
        cid = int(query.get('cid', '0'))
        if not 0 < cid < 10**18:
            raise Error(400, 'invalid_input')
        return await video.Video(bvid=bvid, credential=session()).get_download_url(cid=cid)
    raise Error(404, 'unsupported_operation')


class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        path = urlsplit(self.path)
        query = {key: value[0] for key, value in parse_qs(path.query, max_num_fields=8).items()}
        status = 200
        if not SLOTS.acquire(blocking=False):
            self.reply(503, {'code': 'bilibili_busy'})
            return
        try:
            timeout = 30 if path.path == '/bangumi/search' else 25 if path.path in ('/danmaku', '/bangumi/danmaku', '/bangumi/streams') else 7
            result = asyncio.run_coroutine_threadsafe(asyncio.wait_for(dispatch(path.path, query), timeout), LOOP).result(timeout + 2)
        except CatalogError:
            status, result = 503, {'code': 'bilibili_search_unavailable'}
        except Error as error:
            status, result = error.status, {'code': error.code}
        except (ValueError, TypeError):
            status, result = 400, {'code': 'invalid_input'}
        except ResponseCodeException as error:
            if error.code in (-101, -111):
                status, result = 503, {'code': 'bilibili_session_unavailable'}
            elif error.code in (-404, 62002, 62004):
                status, result = 404, {'code': 'not_found'}
            else:
                status, result = 502, {'code': 'bilibili_upstream_error'}
        except Exception:
            status, result = 502, {'code': 'bilibili_upstream_error'}
        finally:
            SLOTS.release()
        self.reply(status, result)

    def reply(self, status, value):
        raw = json.dumps(value, ensure_ascii=False).encode('utf-8')
        self.send_response(status)
        self.send_header('Content-Type', 'application/json')
        self.send_header('Cache-Control', 'no-store')
        self.send_header('Content-Length', str(len(raw)))
        self.end_headers()
        with suppress(BrokenPipeError, ConnectionResetError):
            self.wfile.write(raw)

    def log_message(self, *_):
        pass


def main():
    LOOP.set_default_executor(SDK)
    threading.Thread(target=LOOP.run_forever, daemon=True).start()
    with ThreadingHTTPServer(('127.0.0.1', int(os.environ.get('CM_BILIBILI_PORT', '3202'))), Handler) as server:
        server.serve_forever()


if __name__ == '__main__':
    main()
