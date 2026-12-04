#!/usr/bin/env node
// Structural invariants for a compiled AndroidManifest.xml (AXML).
// Does not interpret semantics - only checks that the byte stream is self-consistent,
// which is what a broken chunk-offset encoder gets wrong.
'use strict';
const fs = require('fs');

const buf = fs.readFileSync(process.argv[2] || 'build/AndroidManifest.xml');
let bad = 0;
const err = (m) => { console.log('  FAIL ' + m); bad++; };
const ok = (m) => console.log('  ok   ' + m);

const declared = buf.readUInt32LE(4);
declared === buf.length ? ok(`file size ${declared} matches header`) : err(`header size ${declared} != file ${buf.length}`);

let off = buf.readUInt16LE(2);
let pool = null;
const chunks = [];
while (off < buf.length) {
  const type = buf.readUInt16LE(off);
  const hsz = buf.readUInt16LE(off + 2);
  const size = buf.readUInt32LE(off + 4);
  if (size <= 0 || off + size > buf.length) { err(`chunk@${off} type=0x${type.toString(16)} size=${size} out of range`); break; }
  if (hsz > size) err(`chunk@${off} headerSize ${hsz} > chunk size ${size}`);
  chunks.push({ off, type, hsz, size });
  if (type === 0x0001) {
    const count = buf.readUInt32LE(off + 8);
    const stringsStart = buf.readUInt32LE(off + 20);
    const stylesStart = buf.readUInt32LE(off + 24);
    if (hsz !== 0x1c) err(`string pool headerSize ${hsz} != 0x1c`);
    if (stringsStart >= size) err(`string pool stringsStart ${stringsStart} >= chunk size ${size}`);
    const strings = [];
    for (let i = 0; i < count; i++) {
      const so = buf.readUInt32LE(off + hsz + i * 4);
      if (stringsStart + so >= size) { err(`string[${i}] offset ${so} points outside pool (stringsStart=${stringsStart}, size=${size})`); break; }
      const p = off + stringsStart + so;
      const len = buf.readUInt16LE(p);
      strings.push(buf.toString('utf16le', p + 2, p + 2 + len * 2));
    }
    pool = strings;
    ok(`string pool: ${strings.length} strings, first="${strings[0] || ''}", last="${strings[strings.length - 1] || ''}"`);
    if (stylesStart !== 0) err('stylesStart should be 0 (no styles)');
  }
  off += size;
}
off === buf.length ? ok('chunks tile the whole file') : err('chunks do not tile the file');

// 每个 chunk 的起点必须 4 字节对齐。字符串池不补齐到 4 字节时，其后所有分块错位，
// 真机 PackageParser 会直接解析失败（宽松的 Java 解析器却可能读得下去）。
const misaligned = chunks.filter((c) => c.off % 4 !== 0);
misaligned.length === 0
  ? ok('every chunk starts on a 4-byte boundary')
  : err(`chunks not 4-byte aligned: ${misaligned.map((c) => '0x' + c.off.toString(16)).join(', ')}`);

if (!pool) { err('no string pool'); process.exit(1); }

const need = ['manifest', 'application', 'activity', 'intent-filter', 'action', 'category', 'uses-sdk'];
for (const n of need) pool.includes(n) ? ok(`pool contains <${n}>`) : err(`pool missing <${n}>`);

// every START_ELEMENT must have a plausible name index and attribute table
for (const c of chunks.filter((c) => c.type === 0x0102)) {
  const ext = c.off + 16; // attrExt starts after the 16-byte node header
  const ns = buf.readUInt32LE(ext);
  const name = buf.readUInt32LE(ext + 4);
  const attrStart = buf.readUInt16LE(ext + 8);
  const attrSize = buf.readUInt16LE(ext + 10);
  const attrCount = buf.readUInt16LE(ext + 12);
  const tag = pool[name];
  if (name >= pool.length) { err(`element@${c.off} name index ${name} >= pool ${pool.length}`); continue; }
  if (ns !== 0xffffffff && ns >= pool.length) err(`element <${tag}> ns index ${ns} out of pool`);
  if (attrSize !== 0x14) err(`element <${tag}> attributeSize ${attrSize} != 0x14`);
  if (attrStart !== 0x14) err(`element <${tag}> attributeStart ${attrStart} != 0x14`);
  if (36 + attrCount * attrSize !== c.size) err(`element <${tag}> size ${c.size} != 36+${attrCount}*${attrSize}=${36 + attrCount * attrSize}`);
  for (let i = 0; i < attrCount; i++) {
    const a = ext + attrStart + i * attrSize;
    const aNs = buf.readUInt32LE(a);
    const aName = buf.readUInt32LE(a + 4);
    const raw = buf.readUInt32LE(a + 8);
    const dType = buf.readUInt8(a + 15);
    const dData = buf.readUInt32LE(a + 16);
    if (aName >= pool.length) err(`<${tag}> attr[${i}] name index ${aName} out of pool`);
    if (aNs !== 0xffffffff && aNs >= pool.length) err(`<${tag}> attr[${i}] ns index out of pool`);
    if (raw !== 0xffffffff && raw >= pool.length) err(`<${tag}> attr[${i}] rawValue index out of pool`);
    if (dType === 0x03 && dData >= pool.length) err(`<${tag}> attr[${i}] string data index out of pool`);
    // 允许：字符串、十进制/十六进制整数、布尔、资源引用(0x01)
    if (dType !== 0x03 && dType !== 0x10 && dType !== 0x11 && dType !== 0x12 && dType !== 0x01)
      err(`<${tag}> attr[${i}] unexpected dataType 0x${dType.toString(16)}`);
    if (dType === 0x01 && ((dData >>> 0) & 0xff000000) === 0)
      err(`<${tag}> attr[${i}] reference 0x${(dData >>> 0).toString(16)} has no package byte`);
  }
  ok(`element <${tag}> attrs=${attrCount} size=${c.size}`);
}

// resource map ids must all look like framework attrs (0x0101xxxx)
const map = chunks.find((c) => c.type === 0x0180);
if (!map) err('no resource map chunk');
else {
  const n = (map.size - 8) / 4;
  const ids = [];
  for (let i = 0; i < n; i++) ids.push(buf.readUInt32LE(map.off + 8 + i * 4) >>> 0);
  ok(`resource map: ${n} ids: ${ids.map((i) => '0x' + i.toString(16)).join(',')}`);
  ids.forEach((id, i) => {
    if ((id & 0xffff0000) !== 0x01010000) err(`resourceMap[${i}]=0x${id.toString(16)} is not an android.R.attr id (0x0101xxxx)`);
  });
}

console.log(bad === 0 ? 'invariants: PASS' : `invariants: ${bad} problem(s)`);
process.exit(bad === 0 ? 0 : 1);
