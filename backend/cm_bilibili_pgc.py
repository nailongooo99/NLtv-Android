"""Authenticated clear PGC playback over the existing Bilibili ticket transport."""
import json
import math
import re

import cm_bilibili as bili
import cm_db


_ERRORS = {
    'bilibili_region_restricted': '当前服务器所在地区无法观看这部番剧，可在哔哩哔哩官方页面打开',
    'bilibili_membership_required': '服务端 B 站账号暂无此番剧的观看权限',
}


def episode(data):
    ep = data.get('epId')
    if type(ep) is not int or not 0 < ep < 10**18:
        raise bili.Error(400, 'invalid_input', '需要有效的番剧 epId')
    return ep


def streams(ep):
    key = f'bili-pgc-streams:{ep}'
    cached = cm_db.cache_get(key)
    raw = json.loads(cached) if cached else bili._call('/bangumi/streams', {'ep_id': ep}, timeout=27)
    if raw.get('is_preview') or raw.get('isPreview'):
        raise bili.Error(403, 'bilibili_preview_only', '此番剧当前仅提供试看，无法播放完整内容')
    if raw.get('is_drm') or raw.get('isDrm') or raw.get('drm_tech_type'):
        raise bili.Error(403, 'bilibili_drm_unsupported', '此番剧需要 DRM 播放，请在哔哩哔哩官方页面打开')
    if not isinstance(raw.get('dash'), dict):
        raise bili.Error(403, 'bilibili_format_unavailable', '此番剧未返回可用的完整 DASH 播放信息')
    if not cached:
        cm_db.cache_set(key, json.dumps(raw, ensure_ascii=False), 30)
    return raw


def codec(track):
    value = str(track.get('codecs') or '')
    for prefix, name in (('avc1.', 'avc'), ('hev1.', 'hevc'), ('hvc1.', 'hevc'), ('dvh1.', 'hevc'), ('dvhe.', 'hevc'), ('av01.', 'av1')):
        if value.startswith(prefix):
            return name
    return ''


def frame_rate(value):
    try:
        parts = str(value or 0).split('/')
        result = float(parts[0]) / (float(parts[1]) if len(parts) == 2 else 1)
        return result if math.isfinite(result) and 0 <= result <= 240 else 0
    except (ValueError, ZeroDivisionError):
        return 0


def tracks(raw, data):
    allowed = data.get('codecs', ['avc'])
    if not isinstance(allowed, list) or not allowed or len(allowed) > 3 or any(x not in ('avc', 'hevc', 'av1') for x in allowed):
        raise bili.Error(400, 'invalid_input', '不支持的视频编码能力')
    max_width, max_height = data.get('maxWidth', 8192), data.get('maxHeight', 8192)
    if any(type(x) is not int or not 1 <= x <= 16384 for x in (max_width, max_height)):
        raise bili.Error(400, 'invalid_input', '无效的设备分辨率能力')
    result = []
    for row in raw['dash'].get('video') or []:
        if (not isinstance(row, dict) or codec(row) not in allowed or not bili._track_url(row) or not bili._segment(row)
                or row.get('drm_type') or row.get('drm_info')):
            continue
        qn = row.get('id')
        if type(qn) is not int or qn < 1:
            continue
        if qn == 126 and data.get('supportsDolbyVision') is not True:
            continue
        if qn == 125 and data.get('supportsHdr') is not True:
            continue
        width, height = row.get('width', 0), row.get('height', 0)
        if type(width) is not int or type(height) is not int or not 0 < width <= max_width or not 0 < height <= max_height:
            continue
        result.append(row)
    return sorted(result, key=lambda row: (int(row.get('width') or 0) * int(row.get('height') or 0),
                  frame_rate(row.get('frame_rate') or row.get('frameRate')), int(row.get('bandwidth') or 0)), reverse=True)


def audio(raw):
    return max((row for row in raw['dash'].get('audio') or [] if isinstance(row, dict)
                and str(row.get('codecs') or '').startswith('mp4a.') and not row.get('drm_type')
                and not row.get('drm_info') and bili._track_url(row) and bili._segment(row)),
               key=lambda row: int(row.get('bandwidth') or 0), default=None)


def levels(raw, candidates):
    descriptions = {row.get('quality'): str(row.get('new_description') or row.get('display_desc') or '')[:60]
                    for row in raw.get('support_formats') or [] if isinstance(row, dict)}
    descriptions.update({q: str(label)[:60] for q, label in zip(raw.get('accept_quality') or [], raw.get('accept_description') or [])
                         if q not in descriptions})
    rows = {}
    for track in candidates:
        qn = track['id']
        if qn not in rows:
            rows[qn] = {'quality': qn, 'label': descriptions.get(qn) or f"{track['height']}P",
                        'width': track['width'], 'height': track['height'], 'codecs': []}
        if codec(track) not in rows[qn]['codecs']:
            rows[qn]['codecs'].append(codec(track))
    return list(rows.values())


def operation(name, data, uid, origin):
    ep = episode(data)
    raw = streams(ep)
    candidates = tracks(raw, data)
    sound = audio(raw)
    if not candidates or sound is None:
        raise bili.Error(403, 'bilibili_codec_unavailable', '当前设备没有可用的番剧音视频编码，请在官方页面打开')
    choices = levels(raw, candidates)
    if name == 'playback.bangumi.qualities':
        return {'epId': ep, 'levels': choices, 'defaultQuality': choices[0]['quality']}
    quality = data.get('quality', 'auto')
    if quality != 'auto' and (type(quality) is not int or quality not in {x['quality'] for x in choices}):
        raise bili.Error(400, 'bilibili_quality_unavailable', '当前剧集没有所选清晰度，请重新选择')
    selected = candidates[0] if quality == 'auto' else next(row for row in candidates if row['id'] == quality)
    duration = float(raw['dash'].get('duration') or raw.get('timelength', 0) / 1000)
    if not math.isfinite(duration) or not 0 < duration <= 86400:
        raise bili.Error(502, 'bilibili_upstream_error', '番剧时长信息无效')
    output = bili._manifest(f'ep:{ep}', sound, [selected], duration, uid, origin, pgc=True)
    return dict(output, epId=ep, quality=selected['id'], qualityLabel=next(x['label'] for x in choices if x['quality'] == selected['id']),
                width=selected['width'], height=selected['height'], videoCodec=selected['codecs'], audioCodec=sound['codecs'],
                originalUrl=f'https://www.bilibili.com/bangumi/play/ep{ep}')
