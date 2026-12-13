/**
 * @name 网易云公开音频
 * @version 1.0.0
 * @author Wristhyme contributors
 * @description 使用网易云公开媒体入口，仅播放平台公开提供的曲目。
 * @license AGPL-3.0-or-later
 */
// SPDX-License-Identifier: AGPL-3.0-or-later
(() => {
  const { EVENT_NAMES, on, send, request } = lx;
  on(EVENT_NAMES.request, ({ info }) => new Promise((resolve, reject) => {
    const id = String(info.musicInfo.id || '');
    if (!/^\d{1,20}$/.test(id)) return reject(new Error('Invalid NetEase ID'));
    const url = 'https://music.163.com/song/media/outer/url?id=' + id;
    const head = { method: 'HEAD', timeout: 4500, followRedirects: false };
    const header = (response, key) => Object.entries(response?.headers || {})
      .find(([name]) => name.toLowerCase() === key)?.[1] || '';
    const isAudio = response => response?.statusCode === 200 && header(response, 'content-type').startsWith('audio/');
    const unavailable = () => reject(new Error('Track is not publicly available'));
    request(url, head, (error, response) => {
      if (error) return unavailable();
      if (isAudio(response)) return resolve(url);
      const location = header(response, 'location');
      if (response.statusCode < 300 || response.statusCode >= 400 ||
          !/^https?:\/\/m\d+\.music\.126\.net\//i.test(location)) return unavailable();
      const media = location.replace(/^http:/i, 'https:');
      request(media, head, (failed, audio) => failed || !isAudio(audio) ? unavailable() : resolve(media));
    });
  }));
  send(EVENT_NAMES.inited, {
    sources: { wy: { name: '网易云音乐', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } },
  });
})();
