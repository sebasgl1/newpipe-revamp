import test from 'node:test';
import assert from 'node:assert/strict';
import { newest, parseRss, parseSegments } from '../src/extras.js';

test('versión nueva de escritorio', () => {
  const releases = [{ tag_name: 'build-30' }, { tag_name: 'desktop-4', html_url: 'a' },
    { tag_name: 'desktop-6', html_url: 'b' }];
  assert.deepEqual(newest(releases, '0.1.4'), { build: 6, url: 'b' });
  assert.equal(newest(releases, '0.1.6'), null);
  assert.equal(newest(releases, '0.1.0'), null);
});

test('segmentos: solo los de este video, sin tramos mínimos', () => {
  const list = [{ videoID: 'otro', segments: [{ segment: [0, 9], category: 'intro' }] },
    { videoID: 'este', segments: [{ segment: [5, 9], category: 'sponsor', actionType: 'skip' },
      { segment: [1, 1.2], category: 'intro' }, { segment: [2, 8], actionType: 'mute' }] }];
  assert.deepEqual(parseSegments(list, 'este'), [{ start: 5, end: 9, category: 'sponsor' }]);
  assert.deepEqual(parseSegments(list, 'nada'), []);
});

test('novedades por RSS', () => {
  const at = new Date(Date.now() - 3 * 86400e3 - 60e3).toISOString();
  const xml = `<feed><title>Canal &amp; Co</title><entry><yt:videoId>abc12345678</yt:videoId>
    <title>Uno &quot;dos&quot;</title><published>${at}</published>
    <media:group><media:community><media:statistics views="1500"/></media:community></media:group>
    </entry></feed>`;
  const [v] = parseRss(xml, 'UC1');
  assert.equal(v.id, 'abc12345678');
  assert.equal(v.title, 'Uno "dos"');
  assert.equal(v.channel, 'Canal & Co');
  assert.equal(v.published, 'hace 3 días');
  assert.match(v.views, /^1.500 vistas$/);
});
