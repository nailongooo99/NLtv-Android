import { bilibiliRequest, bilibiliSong, originalVideoUrl } from '../bilibili.js';
import { mountMvPlayer } from '../mv.js';
import { player } from '../player.js';
import { esc, fmtDur, renderSongList, skelList, skelVideo } from '../ui.js';

export function renderSearch(root) {
  root.innerHTML = `<form class="cm-search-bar cm-search-submit">
    <mdui-text-field name="query" maxlength="100" label="搜索歌曲、BV 号或视频链接" variant="outlined" enterkeyhint="search" clearable></mdui-text-field>
    <mdui-button type="submit" variant="filled"><span class="material-icons-outlined" slot="icon" aria-hidden="true">search</span>搜索</mdui-button>
  </form><div data-results></div><div role="status" data-message></div>
  <div class="cm-sq-more" data-more hidden><mdui-button variant="tonal">加载更多</mdui-button></div>`;
  const form = root.querySelector('form'), field = form.querySelector('mdui-text-field');
  const results = root.querySelector('[data-results]'), message = root.querySelector('[data-message]');
  const more = root.querySelector('[data-more]'), moreButton = more.firstElementChild;
  let sequence = 0, tracks = [], query = '', offset = null;

  async function load(append) {
    const request = ++sequence;
    if (!append) {
      tracks = [];
      results.innerHTML = skelList();
      more.hidden = true;
    }
    moreButton.loading = append;
    message.textContent = '';
    try {
      const response = await bilibiliRequest('catalog.search', { query, offset: append ? offset : 0, kind: 'song', limit: 20 });
      if (request !== sequence || !results.isConnected) return;
      const from = tracks.length;
      tracks = tracks.concat((response.items || []).map(bilibiliSong).filter(Boolean));
      const songs = tracks;
      if (songs.length) {
        await renderSongList(results, songs, { from, readOnly: true,
          onPlay: i => player.playSong(songs[i]), onQueue: i => player.enqueue(songs[i]),
          onMv: i => { location.hash = '#/bilibili/mv/' + songs[i].bilibili_id; } });
      } else {
        results.innerHTML = '<div class="cm-empty">没有匹配的视频</div>';
      }
      offset = response.nextOffset;
      more.hidden = offset == null;
    } catch (error) {
      if (request !== sequence || !results.isConnected) return;
      if (!append) results.replaceChildren();
      message.textContent = error.message;
    } finally {
      if (request === sequence) moreButton.loading = false;
    }
  }

  function submit() {
    const value = field.value.trim();
    if (!value) return;
    query = value;
    offset = null;
    void load(false);
  }
  form.onsubmit = event => { event.preventDefault(); submit(); };
  field.onkeydown = event => {
    if (event.key !== 'Enter' || event.isComposing || event.keyCode === 229) return;
    event.preventDefault();
    submit();
  };
  moreButton.onclick = () => { if (offset != null && !moreButton.loading) void load(true); };
}

export async function render(root, [id] = []) {
  if (!id) { renderSearch(root); return; }
  root.innerHTML = `<div class="cm-mv-page">${skelVideo()}</div>`;
  const page = root.firstElementChild;
  try {
    const { resource, parts } = await bilibiliRequest('catalog.video', { id });
    if (!page.isConnected) return;
    const song = bilibiliSong(resource);
    const meta = [resource.uploader, resource.durationMs ? fmtDur(resource.durationMs) : ''].filter(Boolean).join(' · ');
    page.innerHTML = `<div class="cm-mv-stage" data-stage></div>
      <header class="cm-mv-info">
        <div><span class="cm-mv-kicker"><span class="material-icons-outlined" aria-hidden="true">smart_display</span>哔哩哔哩</span>
          <h2>${esc(resource.name)}</h2>${meta ? `<p class="cm-detail-sub">${esc(meta)}</p>` : ''}
        </div>
        <div class="cm-detail-actions">
          <mdui-button data-audio variant="tonal"><span class="material-icons-outlined" aria-hidden="true">headphones</span>听音频</mdui-button>
          <mdui-button variant="text" href="${esc(originalVideoUrl(id, resource.page))}" target="_blank" rel="noopener noreferrer">在哔哩哔哩打开</mdui-button>
        </div>
      </header>
      ${parts.length > 1 ? `<label>分 P <select class="cm-platform-select" aria-label="选择分 P">${parts.map(part =>
        `<option value="${esc(part.id)}"${part.id === id ? ' selected' : ''}>P${part.page} ${esc(part.partTitle)}</option>`).join('')}</select></label>` : ''}`;
    page.querySelector('[data-audio]').onclick = () => player.playSong(song);
    const select = page.querySelector('select');
    if (select) select.onchange = () => { location.hash = '#/bilibili/mv/' + select.value; };
    const stage = page.querySelector('[data-stage]');
    const dispose = mountMvPlayer(stage, { id, provider: 'bilibili', title: resource.name, cover: resource.artwork, showOriginal: false });
    const observer = new MutationObserver(() => {
      if (stage.isConnected) return;
      observer.disconnect();
      dispose();
    });
    observer.observe(root.parentNode || root, { childList: true, subtree: true });
  } catch (error) {
    if (page.isConnected) page.innerHTML = `<div class="cm-empty" role="status">${esc(error.message)}</div>`;
  }
}
