/**
 * @name Jamendo 公开音频
 * @version 1.0.0
 * @author Wristhyme contributors
 * @description 播放 Jamendo 曲库公开提供的音频，遵循作品原许可。
 * @license AGPL-3.0-or-later
 */
// SPDX-License-Identifier: AGPL-3.0-or-later
(() => {
  const { EVENT_NAMES, on, send, request } = lx;
  on(EVENT_NAMES.request, ({ info }) => new Promise((resolve, reject) => {
    const id = String(info.musicInfo.id || '');
    if (!/^\d{1,20}$/.test(id)) return reject(new Error('Invalid Jamendo track ID'));
    const url = 'https://mp3d.jamendo.com/?trackid=' + id + '&format=mp31';
    request(url, { method: 'HEAD', timeout: 4500 }, (error, response) => {
      const type = Object.entries(response?.headers || {})
        .find(([name]) => name.toLowerCase() === 'content-type')?.[1] || '';
      if (error || response.statusCode !== 200 || !type.startsWith('audio/')) {
        reject(new Error('Track is not publicly available'));
      } else {
        resolve(url);
      }
    });
  }));
  send(EVENT_NAMES.inited, {
    sources: { jamendo: { name: 'Jamendo', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } },
  });
})();
