#!/usr/bin/env node
/*
 * zipalign_check.js — 检查 APK 的 ZIP 布局是否符合 Android 的硬性要求：
 *
 *   1) resources.arsc 必须 STORED（未压缩），且数据起始偏移 4 字节对齐
 *      （targetSdk >= 30 的应用否则会安装失败/资源加载失败）
 *   2) 所有条目不得使用 data descriptor（gp flag bit 3）
 *   3) 条目名不重复
 *
 * 用法: node verify/zipalign_check.js <apk>
 */
'use strict';
const fs = require('fs');

const file = process.argv[2];
if (!file) {
  console.error('usage: node verify/zipalign_check.js <apk>');
  process.exit(2);
}
const buf = fs.readFileSync(file);

// 找 EOCD
let eocd = -1;
for (let i = buf.length - 22; i >= 0 && i > buf.length - 22 - 65536; i--) {
  if (buf.readUInt32LE(i) === 0x06054b50) { eocd = i; break; }
}
if (eocd < 0) { console.error('FAIL: no EOCD'); process.exit(1); }
const count = buf.readUInt16LE(eocd + 10);
const cdSize = buf.readUInt32LE(eocd + 12);
const cdOffset = buf.readUInt32LE(eocd + 16);

let problems = 0;
const seen = new Set();
const rows = [];
let p = cdOffset;
for (let i = 0; i < count; i++) {
  if (buf.readUInt32LE(p) !== 0x02014b50) { console.error('FAIL: bad central header at ' + p); problems++; break; }
  const flags = buf.readUInt16LE(p + 8);
  const method = buf.readUInt16LE(p + 10);
  const crc = buf.readUInt32LE(p + 16);
  const compSize = buf.readUInt32LE(p + 20);
  const nameLen = buf.readUInt16LE(p + 28);
  const extraLen = buf.readUInt16LE(p + 30);
  const commentLen = buf.readUInt16LE(p + 32);
  const localOff = buf.readUInt32LE(p + 42);
  const name = buf.toString('utf8', p + 46, p + 46 + nameLen);
  p += 46 + nameLen + extraLen + commentLen;

  // 本地头里的 name/extra 长度更准（可能与中央目录不同）
  const lNameLen = buf.readUInt16LE(localOff + 26);
  const lExtraLen = buf.readUInt16LE(localOff + 28);
  const dataOffset = localOff + 30 + lNameLen + lExtraLen;

  if (seen.has(name)) { console.log(`FAIL duplicate entry: ${name}`); problems++; }
  seen.add(name);
  if (flags & 0x0008) { console.log(`FAIL data descriptor used: ${name}`); problems++; }

  rows.push({ name, method, dataOffset, size: compSize, crc });

  if (name === 'resources.arsc') {
    if (method !== 0) { console.log('FAIL resources.arsc is compressed (must be STORED)'); problems++; }
    if (dataOffset % 4 !== 0) { console.log(`FAIL resources.arsc data offset ${dataOffset} not 4-byte aligned`); problems++; }
    else console.log(`ok   resources.arsc stored, data offset ${dataOffset} (4-byte aligned)`);
  }
}

console.log('entry                       method   dataOff  align    size');
for (const r of rows) {
  const aligned = r.method === 0 ? (r.dataOffset % 4 === 0 ? 'ok  ' : 'BAD ') : 'n/a ';
  console.log(
    r.name.padEnd(27) +
    (r.method === 0 ? 'stored ' : 'deflate') + '  ' +
    String(r.dataOffset).padStart(7) + '  ' + aligned + '  ' +
    r.size);
}

const hasArsc = rows.some((r) => r.name === 'resources.arsc');
if (!hasArsc) console.log('note: no resources.arsc in this APK');

// 数据区不越界
for (const r of rows) {
  if (r.dataOffset + r.size > cdOffset) {
    console.log(`FAIL entry data overlaps central directory: ${r.name}`);
    problems++;
  }
}

console.log(problems === 0 ? 'zipalign: PASS' : `zipalign: ${problems} problem(s)`);
process.exit(problems === 0 ? 0 : 1);
