#!/usr/bin/env node
/* 生成 40 秒宣传片配乐（48kHz / 16bit / 立体声 WAV）。纯合成，无外部素材。 */
'use strict';
const fs = require('fs');

const SR = 48000, DUR = 40, N = SR * DUR;
const L = new Float64Array(N), R = new Float64Array(N);

function add(i, v, pan) {
  if (i < 0 || i >= N) return;
  const l = Math.cos((pan + 1) * Math.PI / 4), r = Math.sin((pan + 1) * Math.PI / 4);
  L[i] += v * l; R[i] += v * r;
}
const midi = (m) => 440 * Math.pow(2, (m - 69) / 12);

// 音乐盒音色：基频 + 二次谐波，指数衰减
function pluck(t0, m, gain, pan, decay = 0.9) {
  const f = midi(m), start = Math.floor(t0 * SR), len = Math.floor(1.6 * SR);
  for (let k = 0; k < len; k++) {
    const t = k / SR;
    const env = Math.exp(-t / decay) * (1 - Math.exp(-t * 400));
    const v = (Math.sin(2 * Math.PI * f * t) + 0.35 * Math.sin(4 * Math.PI * f * t)
             + 0.12 * Math.sin(6 * Math.PI * f * t)) * env * gain;
    add(start + k, v, pan);
  }
}

// 柔和铺底：三个正弦，慢起慢落
function pad(t0, dur, notes, gain) {
  const start = Math.floor(t0 * SR), len = Math.floor(dur * SR);
  for (let k = 0; k < len; k++) {
    const t = k / SR;
    const env = Math.min(1, t / 0.6) * Math.min(1, (dur - t) / 0.8);
    let v = 0;
    for (const m of notes) {
      const f = midi(m);
      v += Math.sin(2 * Math.PI * f * t) * 0.5 + Math.sin(2 * Math.PI * f * 0.5 * t) * 0.2;
    }
    add(start + k, v * env * gain, 0);
  }
}

// 轻鼓
function kick(t0, gain = 0.5) {
  const start = Math.floor(t0 * SR), len = Math.floor(0.35 * SR);
  for (let k = 0; k < len; k++) {
    const t = k / SR;
    const f = 120 * Math.exp(-t * 28) + 42;
    const env = Math.exp(-t * 16);
    add(start + k, Math.sin(2 * Math.PI * f * t) * env * gain, 0);
  }
}

// 沙锤（滤波噪声）
function hat(t0, gain = 0.12) {
  const start = Math.floor(t0 * SR), len = Math.floor(0.07 * SR);
  let prev = 0;
  for (let k = 0; k < len; k++) {
    const t = k / SR;
    const n = (Math.random() * 2 - 1);
    const hp = n - prev; prev = n;
    add(start + k, hp * Math.exp(-t * 60) * gain, (Math.random() - 0.5) * 0.6);
  }
}

// 转场 whoosh：扫频噪声
function whoosh(t0, dur = 0.55, gain = 0.16) {
  const start = Math.floor(t0 * SR), len = Math.floor(dur * SR);
  let lp = 0;
  for (let k = 0; k < len; k++) {
    const t = k / SR, p = t / dur;
    const cut = 0.02 + 0.5 * Math.sin(Math.PI * p);
    const n = Math.random() * 2 - 1;
    lp += cut * (n - lp);
    const env = Math.sin(Math.PI * p) ** 1.6;
    add(start + k, lp * env * gain, Math.sin(p * Math.PI) * 0.7);
  }
}

// 结尾铃音
function chime(t0, gain = 0.22) {
  for (const m of [81, 84, 88]) pluck(t0, m, gain, (Math.random() - 0.5) * 0.4, 1.8);
}

const BPM = 100, BEAT = 60 / BPM, BAR = BEAT * 4;
const chords = [
  { pad: [57, 60, 64], arp: [69, 72, 76, 72, 69, 64, 69, 72] },  // Am
  { pad: [53, 57, 60], arp: [65, 69, 72, 69, 65, 60, 65, 69] },  // F
  { pad: [48, 55, 64], arp: [72, 76, 79, 76, 72, 67, 72, 76] },  // C
  { pad: [55, 59, 62], arp: [67, 71, 74, 71, 67, 62, 67, 71] },  // G
];

// 编曲
let bar = 0;
for (let t0 = 0; t0 < DUR - 0.5; t0 += BAR, bar++) {
  const ch = chords[bar % 4];
  const soft = t0 < 4.6 ? 0.7 : 1.0;              // 开场轻一点
  pad(t0, BAR * 1.02, ch.pad, 0.045 * soft);
  kick(t0, 0.40 * soft);
  for (let i = 0; i < 8; i++) {
    const t = t0 + i * BEAT / 2;
    if (t > DUR - 0.4) break;
    const g = (i % 2 === 0 ? 0.085 : 0.055) * soft;
    pluck(t, ch.arp[i], g, (i % 2 ? -0.25 : 0.25), 0.75);
    hat(t, 0.05 * soft);
  }
}

// 转场音效对齐每个场景切换
for (const t of [4.6, 11.2, 17.2, 23.2, 28.2, 33.2]) whoosh(t - 0.12, 0.6, 0.14);
whoosh(36.4, 0.8, 0.18);
chime(36.9, 0.20);

// 主处理：轻低通 + 软限幅 + 首尾淡入淡出
let lp1 = [0, 0], lp2 = [0, 0];
const out = Buffer.alloc(N * 4);
for (let i = 0; i < N; i++) {
  const t = i / SR;
  let l = L[i], r = R[i];
  // 一阶低通（两次）去掉刺耳高频
  for (let ch = 0; ch < 2; ch++) {
    const x = ch === 0 ? l : r;
    lp1[ch] += 0.35 * (x - lp1[ch]);
    lp2[ch] += 0.35 * (lp1[ch] - lp2[ch]);
    if (ch === 0) l = lp2[ch]; else r = lp2[ch];
  }
  const fadeIn = Math.min(1, t / 0.35);
  const fadeOut = t > 38.6 ? Math.max(0, 1 - (t - 38.6) / 1.3) : 1;
  const g = 1.35 * fadeIn * fadeOut;
  l = Math.tanh(l * g) * 0.85;
  r = Math.tanh(r * g) * 0.85;
  out.writeInt16LE(Math.max(-32767, Math.min(32767, Math.round(l * 32767))), i * 4);
  out.writeInt16LE(Math.max(-32767, Math.min(32767, Math.round(r * 32767))), i * 4 + 2);
}

// WAV 头
const header = Buffer.alloc(44);
header.write('RIFF', 0);
header.writeUInt32LE(36 + out.length, 4);
header.write('WAVE', 8);
header.write('fmt ', 12);
header.writeUInt32LE(16, 16);
header.writeUInt16LE(1, 20);
header.writeUInt16LE(2, 22);
header.writeUInt32LE(SR, 24);
header.writeUInt32LE(SR * 4, 28);
header.writeUInt16LE(4, 32);
header.writeUInt16LE(16, 34);
header.write('data', 36);
header.writeUInt32LE(out.length, 40);

fs.writeFileSync('soundtrack.wav', Buffer.concat([header, out]));
console.log('soundtrack.wav', (44 + out.length) / 1024 / 1024, 'MB', DUR + 's');
