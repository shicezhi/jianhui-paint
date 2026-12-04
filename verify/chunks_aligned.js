#!/usr/bin/env node
/*
 * chunks_aligned.js — 检查某个 ResChunk 容器的所有子 chunk 是否 4 字节对齐。
 * 用于 resources.arsc：字符串池若不补齐到 4 字节，后续 chunk 全部错位，真机读不了。
 *
 * 用法: node verify/chunks_aligned.js <resources.arsc>
 */
'use strict';
const fs = require('fs');

const file = process.argv[2];
if (!file) {
  console.error('usage: node verify/chunks_aligned.js <resources.arsc>');
  process.exit(2);
}
const buf = fs.readFileSync(file);
const total = buf.readUInt32LE(4);
if (total !== buf.length) {
  console.log(`FAIL declared size ${total} != file size ${buf.length}`);
  process.exit(1);
}

let bad = 0;
let count = 0;

// 容器类型：table(0x0002)、package(0x0200)、xml(0x0003) 需要递归进子 chunk
const CONTAINER = new Set([0x0002, 0x0200, 0x0003]);

function walk(off, end, depth) {
  while (off + 8 <= end) {
    const type = buf.readUInt16LE(off);
    const headerSize = buf.readUInt16LE(off + 2);
    const size = buf.readUInt32LE(off + 4);
    count++;
    if (off % 4 !== 0) {
      console.log(`FAIL chunk at 0x${off.toString(16)} (type 0x${type.toString(16)}) not 4-byte aligned`);
      bad++;
    }
    if (size <= 0 || off + size > end) {
      console.log(`FAIL chunk at 0x${off.toString(16)} size ${size} out of range`);
      bad++;
      return;
    }
    if (depth < 3 && CONTAINER.has(type)) walk(off + headerSize, off + size, depth + 1);
    off += size;
  }
  if (off !== end) {
    console.log(`FAIL sub-chunks stop at 0x${off.toString(16)} but container ends at 0x${end.toString(16)}`);
    bad++;
  }
}

walk(0, buf.length, 0);
console.log(bad === 0
  ? `ok   ${count} chunks, all 4-byte aligned, containers tile exactly`
  : `chunks: ${bad} problem(s)`);
process.exit(bad === 0 ? 0 : 1);
