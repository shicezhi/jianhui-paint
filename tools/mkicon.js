#!/usr/bin/env node
/*
 * mkicon.js — 用纯 JS 画出启动图标并编码成 PNG（不依赖任何图像库）
 *
 * 用法: node tools/mkicon.js <out.png> [size]
 *
 * 图标设计（与 App 配色一致）：
 *   圆角方块 + 靛蓝渐变底（#4C6FFF → #8B5CF6）+ 一道白色毛笔弧线 + 一枚琥珀色圆点。
 * 先按 4 倍超采样绘制、再按 2x2 平均降采样，得到平滑边缘（等效 4x4=16 次覆盖采样）。
 */
'use strict';

const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

/* ------------------------------------------------------------------ */
/* 颜色与几何                                                          */
/* ------------------------------------------------------------------ */
const BG_TOP = [0x4c, 0x6f, 0xff];
const BG_BOTTOM = [0x8b, 0x5c, 0xf6];
const STROKE = [0xff, 0xff, 0xff];
const DOT = [0xff, 0xc4, 0x4d];

const CORNER_RADIUS = 0.225;   // 相对边长

function lerp(a, b, t) {
  return a + (b - a) * t;
}

function mix(c1, c2, t) {
  return [lerp(c1[0], c2[0], t), lerp(c1[1], c2[1], t), lerp(c1[2], c2[2], t)];
}

/** 圆角方块内部判定（归一化坐标 0..1，圆角半径 r） */
function insideRoundRect(u, v, r) {
  if (u < 0 || u > 1 || v < 0 || v > 1) return false;
  const dx = Math.max(r - u, 0, u - (1 - r));
  const dy = Math.max(r - v, 0, v - (1 - r));
  if (dx === 0 || dy === 0) return true;
  return dx * dx + dy * dy <= r * r;
}

/** 二次贝塞尔上的点 */
function bezier(p0, p1, p2, t) {
  const mt = 1 - t;
  return [
    mt * mt * p0[0] + 2 * mt * t * p1[0] + t * t * p2[0],
    mt * mt * p0[1] + 2 * mt * t * p1[1] + t * t * p2[1],
  ];
}

/** 密集采样贝塞尔，返回点集（预计算，避免逐像素求解） */
function sampleCurve(p0, p1, p2, n) {
  const pts = new Array(n);
  for (let i = 0; i < n; i++) pts[i] = bezier(p0, p1, p2, i / (n - 1));
  return pts;
}

/* 毛笔弧线：从左下扫到右上，两端细、中间粗 */
const CURVE_P0 = [0.20, 0.79];
const CURVE_P1 = [0.47, 0.95];
const CURVE_P2 = [0.83, 0.24];
const CURVE_PTS = sampleCurve(CURVE_P0, CURVE_P1, CURVE_P2, 260);

const DOT_C = [0.755, 0.705];
const DOT_R = 0.068;

/** 归一化点到曲线的最小距离，并返回对应参数 t（用于判断粗细） */
function distToCurve(u, v) {
  let best = Infinity;
  let bestT = 0;
  for (let i = 0; i < CURVE_PTS.length; i++) {
    const p = CURVE_PTS[i];
    const dx = u - p[0];
    const dy = v - p[1];
    const d = dx * dx + dy * dy;
    if (d < best) {
      best = d;
      bestT = i / (CURVE_PTS.length - 1);
    }
  }
  return [Math.sqrt(best), bestT];
}

function strokeHalfWidth(t) {
  // 两端收细（笔锋），中间最粗
  const taper = Math.sin(Math.PI * Math.min(1, Math.max(0, t)));
  return 0.030 + 0.052 * Math.pow(taper, 0.65);
}

/* ------------------------------------------------------------------ */
/* 绘制 + 超采样                                                       */
/* ------------------------------------------------------------------ */
function render(size, ss) {
  const big = size * ss;
  const acc = new Float64Array(size * size * 4); // 预乘累积

  for (let y = 0; y < big; y++) {
    const v = (y + 0.5) / big;
    for (let x = 0; x < big; x++) {
      const u = (x + 0.5) / big;
      let r = 0, g = 0, b = 0, a = 0;

      if (insideRoundRect(u, v, CORNER_RADIUS)) {
        const bg = mix(BG_TOP, BG_BOTTOM, Math.min(1, Math.max(0, (v - 0.05) / 0.9)));
        r = bg[0]; g = bg[1]; b = bg[2]; a = 1;

        // 圆点
        const dxd = u - DOT_C[0];
        const dyd = v - DOT_C[1];
        if (dxd * dxd + dyd * dyd <= DOT_R * DOT_R) {
          r = DOT[0]; g = DOT[1]; b = DOT[2];
        }

        // 笔刷弧线（覆盖在圆点之上，模拟笔画压过）
        const [dist, t] = distToCurve(u, v);
        if (dist <= strokeHalfWidth(t)) {
          r = STROKE[0]; g = STROKE[1]; b = STROKE[2];
        }
      }

      // 累加到目标像素（2x2 平均）
      const ox = (x / ss) | 0;
      const oy = (y / ss) | 0;
      const idx = (oy * size + ox) * 4;
      acc[idx] += r * a;
      acc[idx + 1] += g * a;
      acc[idx + 2] += b * a;
      acc[idx + 3] += a;
    }
  }

  const samples = ss * ss;
  const out = Buffer.alloc(size * size * 4);
  for (let i = 0; i < size * size; i++) {
    const alphaSum = acc[i * 4 + 3];
    const a = alphaSum / samples;                 // 平均不透明度 0..1
    out[i * 4 + 3] = Math.round(Math.min(1, a) * 255);
    if (alphaSum > 0) {
      // r/g/b 累积时是 0..255 的分量，先除以 255 再归一化
      out[i * 4] = Math.round(Math.min(1, acc[i * 4] / alphaSum / 255) * 255);
      out[i * 4 + 1] = Math.round(Math.min(1, acc[i * 4 + 1] / alphaSum / 255) * 255);
      out[i * 4 + 2] = Math.round(Math.min(1, acc[i * 4 + 2] / alphaSum / 255) * 255);
    }
  }
  return out;
}

/* ------------------------------------------------------------------ */
/* PNG 编码                                                            */
/* ------------------------------------------------------------------ */
const CRC_TABLE = (() => {
  const t = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    t[n] = c >>> 0;
  }
  return t;
})();

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

function chunk(type, data) {
  const out = Buffer.alloc(12 + data.length);
  out.writeUInt32BE(data.length, 0);
  out.write(type, 4, 'latin1');
  data.copy(out, 8);
  out.writeUInt32BE(crc32(out.subarray(4, 8 + data.length)), 8 + data.length);
  return out;
}

function encodePng(rgba, width, height) {
  const sig = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8;      // bit depth
  ihdr[9] = 6;      // colour type RGBA
  ihdr[10] = 0;     // compression
  ihdr[11] = 0;     // filter
  ihdr[12] = 0;     // interlace

  // 每行前置 filter byte 0，再整段 zlib 压缩
  const raw = Buffer.alloc(height * (width * 4 + 1));
  for (let y = 0; y < height; y++) {
    raw[y * (width * 4 + 1)] = 0;
    rgba.copy(raw, y * (width * 4 + 1) + 1, y * width * 4, (y + 1) * width * 4);
  }
  return Buffer.concat([
    sig,
    chunk('IHDR', ihdr),
    chunk('IDAT', zlib.deflateSync(raw, { level: 9 })),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

/* ------------------------------------------------------------------ */
const out = process.argv[2];
if (!out) {
  console.error('usage: node tools/mkicon.js <out.png> [size]');
  process.exit(2);
}
const size = parseInt(process.argv[3] || '192', 10);
if (!(size >= 16 && size <= 1024)) {
  console.error('mkicon: size out of range');
  process.exit(2);
}
const px = render(size, 4);
const png = encodePng(px, size, size);
fs.mkdirSync(path.dirname(path.resolve(out)), { recursive: true });
fs.writeFileSync(out, png);
console.log(`mkicon: ${out} ${size}x${size} ${png.length} bytes`);
