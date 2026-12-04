#!/usr/bin/env node
/*
 * resgen.js — 手写 resources.arsc（ResTable），让 APK 能有一个真正的启动图标。
 *
 * 用法: node tools/resgen.js --out build/gen/resources.arsc \
 *            --package com.jianhui.paint --type mipmap --key ic_launcher \
 *            [--path res/mipmap/ic_launcher.png]
 *
 * 结构（全部按 AOSP ResourceTypes.h）:
 *   ResTable_header(type 0x0002, headerSize 12, packageCount 1)
 *     + 全局值字符串池(UTF-8)，第 0 项是文件路径 res/mipmap/ic_launcher.png
 *   ResTable_package(type 0x0200, headerSize 0x120, id 0x7f, name[128])
 *     + type 字符串池 ["mipmap"]
 *     + key 字符串池 ["ic_launcher"]
 *     + ResTable_typeSpec(type 0x0202, entryCount 1, flags[0]=0)
 *     + ResTable_type(type 0x0201, id 1, flags 0, config 全 0 = 默认配置)
 *         entry[0] = ResTable_entry{size 8, flags 0, key 0}
 *                  + Res_value{size 8, res0 0, dataType TYPE_STRING, data 0}
 *
 * 资源 ID = 0x7f010000（包 0x7f，类型 1，条目 0），清单里用 android:icon="@0x7f010000" 引用。
 */
'use strict';

const fs = require('fs');
const path = require('path');

const RES_TABLE_TYPE = 0x0002;
const RES_STRING_POOL_TYPE = 0x0001;
const RES_TABLE_PACKAGE_TYPE = 0x0200;
const RES_TABLE_TYPE_SPEC_TYPE = 0x0202;
const RES_TABLE_TYPE_TYPE = 0x0201;

const TYPE_STRING = 0x03;
const PACKAGE_ID = 0x7f;
const TYPE_ID = 1;

/* ------------------------------------------------------------------ */
/* UTF-8 字符串池（aapt2 风格）                                         */
/* ------------------------------------------------------------------ */
function encodeUtf8Pool(strings) {
  const encoded = strings.map((s) => {
    const bytes = Buffer.from(s, 'utf8');
    const utf16len = Buffer.byteLength(s, 'utf16le') / 2;
    const lenBytes = [];
    if (utf16len > 0x7f) {
      lenBytes.push(0x80 | (utf16len >> 8), utf16len & 0xff);
    } else {
      lenBytes.push(utf16len);
    }
    const utf8len = bytes.length;
    const len8 = [];
    if (utf8len > 0x7f) {
      len8.push(0x80 | (utf8len >> 8), utf8len & 0xff);
    } else {
      len8.push(utf8len);
    }
    return Buffer.concat([Buffer.from(lenBytes), Buffer.from(len8), bytes, Buffer.from([0x00])]);
  });

  const offsetsSize = 4 * strings.length;
  const stringsStart = 28 + offsetsSize; // 0x1C 头 + 偏移数组
  const dataSize = encoded.reduce((n, b) => n + b.length, 0);
  const pad = (4 - ((stringsStart + dataSize) % 4)) % 4;
  const total = stringsStart + dataSize + pad;

  const chunk = Buffer.alloc(total);
  chunk.writeUInt16LE(RES_STRING_POOL_TYPE, 0);
  chunk.writeUInt16LE(0x1c, 2);
  chunk.writeUInt32LE(total, 4);
  chunk.writeUInt32LE(strings.length, 8);
  chunk.writeUInt32LE(0, 12);      // styleCount
  chunk.writeUInt32LE(0x100, 16);  // flags: UTF8_FLAG
  chunk.writeUInt32LE(stringsStart, 20);
  chunk.writeUInt32LE(0, 24);      // stylesStart

  let off = 0;
  for (let i = 0; i < encoded.length; i++) {
    chunk.writeUInt32LE(off, 28 + i * 4);
    encoded[i].copy(chunk, stringsStart + off);
    off += encoded[i].length;
  }
  return chunk;
}

/* ------------------------------------------------------------------ */
/* 资源表                                                              */
/* ------------------------------------------------------------------ */
function buildTable(opts) {
  const packageName = opts.package || 'com.jianhui.paint';
  const typeName = opts.type || 'mipmap';
  const keyName = opts.key || 'ic_launcher';
  const filePath = opts.path || `res/${typeName}/${keyName}.png`;

  const valuePool = encodeUtf8Pool([filePath]);
  const typePool = encodeUtf8Pool([typeName]);
  const keyPool = encodeUtf8Pool([keyName]);

  /* ---- ResTable_package ---- */
  const NAME_CHARS = 128;
  const pkgHeaderSize = 0x120;
  const typeStringsOffset = pkgHeaderSize;
  const keyStringsOffset = typeStringsOffset + typePool.length;
  const specOffset = keyStringsOffset + keyPool.length;

  // ResTable_typeSpec: header 8 + id/res0/res1 (4) + entryCount (4) + flags (4*1)
  const entryCount = 1;
  const specSize = 0x10 + 4 * entryCount;
  const spec = Buffer.alloc(specSize);
  spec.writeUInt16LE(RES_TABLE_TYPE_SPEC_TYPE, 0);
  spec.writeUInt16LE(0x10, 2);
  spec.writeUInt32LE(specSize, 4);
  spec.writeUInt8(TYPE_ID, 8);       // id
  spec.writeUInt8(0, 9);             // res0
  spec.writeUInt16LE(0, 10);         // res1
  spec.writeUInt32LE(entryCount, 12);
  spec.writeUInt32LE(0, 16);         // flags[0]: 非 public

  /* ---- ResTable_type ---- */
  const CONFIG = Buffer.alloc(0x40); // ResTable_config，全 0 = 默认配置（density=0/ANY）
  CONFIG.writeUInt32LE(0x40, 0);     // config.size
  const typeHeaderSize = 8 + 12 + CONFIG.length; // 0x54
  const entriesStart = typeHeaderSize + 4 * entryCount; // 偏移数组之后
  const entrySize = 8 + 8;           // ResTable_entry + Res_value
  const typeSize = entriesStart + entrySize;

  const type = Buffer.alloc(typeSize);
  type.writeUInt16LE(RES_TABLE_TYPE_TYPE, 0);
  type.writeUInt16LE(typeHeaderSize, 2);
  type.writeUInt32LE(typeSize, 4);
  type.writeUInt8(TYPE_ID, 8);       // id
  type.writeUInt8(0, 9);             // flags: 0（非 sparse、非 offset16）
  type.writeUInt16LE(0, 10);         // reserved
  type.writeUInt32LE(entryCount, 12);
  type.writeUInt32LE(entriesStart, 16);
  CONFIG.copy(type, 20);
  type.writeUInt32LE(0, typeHeaderSize); // entry 偏移数组[0] = 0
  // ResTable_entry
  let p = entriesStart;
  type.writeUInt16LE(8, p);          // size
  type.writeUInt16LE(0, p + 2);      // flags: FLAG_COMPLEX=0
  type.writeUInt32LE(0, p + 4);      // key index -> keyPool[0]
  // Res_value
  type.writeUInt16LE(8, p + 8);      // size
  type.writeUInt8(0, p + 10);        // res0
  type.writeUInt8(TYPE_STRING, p + 11); // dataType
  type.writeUInt32LE(0, p + 12);     // data -> valuePool[0]（文件路径）

  /* ---- package 组装 ---- */
  const pkgSize = specOffset + spec.length + type.length;
  const pkg = Buffer.alloc(pkgSize);
  pkg.writeUInt16LE(RES_TABLE_PACKAGE_TYPE, 0);
  pkg.writeUInt16LE(pkgHeaderSize, 2);
  pkg.writeUInt32LE(pkgSize, 4);
  pkg.writeUInt32LE(PACKAGE_ID, 8);
  // name[128] UTF-16LE
  const nameBuf = Buffer.from(packageName, 'utf16le');
  nameBuf.copy(pkg, 12);
  pkg.writeUInt32LE(typeStringsOffset, 12 + NAME_CHARS * 2);
  pkg.writeUInt32LE(1, 12 + NAME_CHARS * 2 + 4);   // lastPublicType
  pkg.writeUInt32LE(keyStringsOffset, 12 + NAME_CHARS * 2 + 8);
  pkg.writeUInt32LE(1, 12 + NAME_CHARS * 2 + 12);  // lastPublicKey
  pkg.writeUInt32LE(0, 12 + NAME_CHARS * 2 + 16);  // typeIdOffset

  typePool.copy(pkg, typeStringsOffset);
  keyPool.copy(pkg, keyStringsOffset);
  spec.copy(pkg, specOffset);
  type.copy(pkg, specOffset + spec.length);

  /* ---- table 组装 ---- */
  const tableHeaderSize = 12;
  const total = tableHeaderSize + valuePool.length + pkg.length;
  const table = Buffer.alloc(total);
  table.writeUInt16LE(RES_TABLE_TYPE, 0);
  table.writeUInt16LE(tableHeaderSize, 2);
  table.writeUInt32LE(total, 4);
  table.writeUInt32LE(1, 8);         // packageCount
  valuePool.copy(table, tableHeaderSize);
  pkg.copy(table, tableHeaderSize + valuePool.length);

  return { buffer: table, resourceId: (PACKAGE_ID << 24) | (TYPE_ID << 16), filePath };
}

/* ------------------------------------------------------------------ */
function main(argv) {
  const args = argv.slice(2);
  const opts = {};
  for (let i = 0; i < args.length; i++) {
    const a = args[i];
    if (a === '--out') opts.out = args[++i];
    else if (a === '--package') opts.package = args[++i];
    else if (a === '--type') opts.type = args[++i];
    else if (a === '--key') opts.key = args[++i];
    else if (a === '--path') opts.path = args[++i];
    else {
      console.error('resgen: unknown argument: ' + a);
      return 2;
    }
  }
  if (!opts.out) {
    console.error('usage: node tools/resgen.js --out <resources.arsc> [--package P] [--type T] [--key K] [--path P]');
    return 2;
  }
  const { buffer, resourceId, filePath } = buildTable(opts);
  fs.mkdirSync(path.dirname(path.resolve(opts.out)), { recursive: true });
  fs.writeFileSync(opts.out, buffer);
  console.log(`resgen: ${opts.out} ${buffer.length} bytes, resource id 0x${resourceId.toString(16)} -> ${filePath}`);
  return 0;
}

if (require.main === module) {
  try {
    process.exit(main(process.argv));
  } catch (e) {
    console.error('resgen: ' + (e && e.stack ? e.stack : e));
    process.exit(1);
  }
}

module.exports = { buildTable, encodeUtf8Pool };
