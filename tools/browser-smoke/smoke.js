// Browser smoke test for the shipped single-file build, run in jsdom with a stub canvas and WebAudio.
// It boots the real compiled game, plays a full climb by aiming at the targets the game reports,
// enters a tag, and checks the board view. Usage: node smoke.js path/to/stratoflick.html
const fs = require('fs');
const { JSDOM, VirtualConsole } = require('jsdom');

const html = fs.readFileSync(process.argv[2], 'utf8');
const errors = [];
let presents = 0, lastSum = 0;

function stubs(window) {
  window.devicePixelRatio = 1;
  Object.defineProperty(window, 'innerWidth', { value: 1920 });
  Object.defineProperty(window, 'innerHeight', { value: 1080 });
  window.ImageData = class { constructor(d, w, h) { this.data = d; this.width = w; this.height = h; } };
  window.CanvasRenderingContext2D = class {};
  const ctx = Object.assign(Object.create(window.CanvasRenderingContext2D.prototype), {
    putImageData(img) {
      presents++;
      if (img.data.length !== 384 * 216 * 4) errors.push('bad frame size ' + img.data.length);
      let s = 0; for (let i = 0; i < img.data.length; i += 97) s = (s + img.data[i]) | 0; lastSum = s;
    },
    fillRect() {}, drawImage() {}, fillStyle: '', imageSmoothingEnabled: false,
  });
  window.HTMLCanvasElement.prototype.getContext = function () { return ctx; };
  const param = () => ({ value: 1, setValueAtTime() {}, linearRampToValueAtTime() {} });
  window.AudioContext = class {
    constructor() { this.state = 'running'; this.currentTime = 0; this.destination = {}; this.sampleRate = 44100; window.__audio = this; this.started = 0; }
    createGain() { return { gain: param(), connect() {} }; }
    createBuffer(ch, len, sr) { const d = new Float32Array(len); return { length: len, sampleRate: sr, getChannelData: () => d, copyToChannel(src) { d.set(src); } }; }
    createBufferSource() { const a = this; return { buffer: null, playbackRate: param(), loop: false, connect() {}, start() { a.started++; }, stop() {} }; }
    resume() {}
  };
  window.onerror = (m) => errors.push('onerror: ' + m);
}

const vc = new VirtualConsole();
vc.on('jsdomError', (e) => { if (!/Not implemented/.test(e.message)) errors.push('jsdom: ' + e.message); });
vc.on('error', (e) => errors.push('console.error: ' + e));

function boot(url) {
  return new JSDOM(html, { runScripts: 'dangerously', pretendToBeVisual: true, url, virtualConsole: vc, beforeParse: stubs });
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

(async () => {
  const dom = boot('http://booth.local/stratoflick.html?day=20270112');
  const w = dom.window;
  const canvas = () => w.document.getElementById('game');
  const ev = (type, x, y) => canvas().dispatchEvent(new w.MouseEvent(type, { clientX: x, clientY: y, button: 0, bubbles: true }));
  const key = (k) => w.dispatchEvent(new w.KeyboardEvent('keydown', { key: k, bubbles: true }));
  let hook;
  for (let i = 0; i < 100; i++) { hook = w.__stratoflick; if (hook && hook.state) break; await sleep(100); }
  hook = w.__stratoflick;
  if (!hook || !hook.state) throw new Error('game did not boot: ' + errors.join('; '));
  const log = (m) => console.log(`[${(performance.now() / 1000).toFixed(1)}s] ${m}`);
  log('booted, state=' + hook.state() + ', loading text gone=' + !w.document.getElementById('loading'));

  await sleep(600);
  const p0 = presents;
  await sleep(1000);
  log(`frames presented in 1 s: ${presents - p0}`);
  const entries0 = hook.entries();

  ev('pointerdown', 960, 540);
  await sleep(100);
  log('after click: state=' + hook.state());
  if (hook.state() !== 'RUN') errors.push('click on title did not start a run');

  const phases = new Set();
  let clicks = 0, last = 0;
  while (hook.state() === 'RUN') {
    phases.add(hook.phase());
    const t = hook.target();
    if (t) {
      const [sx, sy] = hook.toScreen(t[0], t[1]);
      ev('pointermove', sx, sy);
      const now = performance.now();
      if (hook.phase() !== 'TRACK' && now - last > 280) { ev('pointerdown', sx, sy); clicks++; last = now; }
    }
    await sleep(30);
  }
  log(`run over: state=${hook.state()} meters=${hook.meters()} clicks=${clicks} phases=${[...phases].join(',')}`);
  if (hook.meters() < 20000) errors.push('aimed run climbed only ' + hook.meters());
  if (!w.__audio || w.__audio.started < 20) errors.push('audio barely played: ' + (w.__audio && w.__audio.started));

  await sleep(1800);
  ev('pointerdown', 960, 540);
  await sleep(200);
  log('results -> ' + hook.state());
  for (const k of ['T', 'S', 'T']) { key(k); await sleep(80); }
  key('Enter');
  await sleep(300);
  log('after tag: state=' + hook.state() + ' entries ' + entries0 + ' -> ' + hook.entries());
  if (hook.entries() !== entries0 + 1) errors.push('score was not saved');
  const stored = w.localStorage.getItem('stratoflick.board.v1') || '';
  if (!/^TST\|/m.test(stored)) errors.push('tag not in localStorage');
  key('Enter');
  await sleep(300);
  log('back to ' + hook.state());
  key('F2'); await sleep(200); key('Escape'); await sleep(200);

  // the second-monitor board, sharing the same storage origin
  const bd = new JSDOM(html, { runScripts: 'dangerously', pretendToBeVisual: true, url: 'http://booth.local/stratoflick.html#board', virtualConsole: vc, beforeParse: (win) => { stubs(win); win.localStorage.setItem('stratoflick.board.v1', stored); } });
  await sleep(1500);
  log('board mode: ' + (bd.window.__stratoflick && bd.window.__stratoflick.mode) + ', frame checksum ' + lastSum);
  if (!bd.window.__stratoflick || bd.window.__stratoflick.mode !== 'board') errors.push('board view did not boot');

  dom.window.close(); bd.window.close();
  if (errors.length) { console.log('FAIL\n' + errors.join('\n')); process.exit(1); }
  console.log('PASS: real build booted, played a full climb, saved a tag, board view ran');
  process.exit(0);
})().catch((e) => { console.log('FAIL ' + e.stack + '\n' + errors.join('\n')); process.exit(1); });
