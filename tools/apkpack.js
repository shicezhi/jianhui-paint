#!/usr/bin/env node
/*
 * apkpack.js — 纯 node 实现的 ZIP 打包（deflate + 手写 CRC32），不依赖系统 zip
 *
 * 用法:
 *   node tools/apkpack.js --out build/unsigned.apk \
 *        [--manifest build/gen/AndroidManifest.xml] \
 *        [--dex build/dex/classes.dex] \
 *        [--entry <zip内路径>=<本地文件> ...]
 *
 * APK 就是一个 ZIP：AndroidManifest.xml 必须存在，classes.dex 承载代码。
 */
'use strict';

const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

/* ---- CRC32（IEEE 802.3 多项式 0xEDB88320） ---- */
const CRC_TABLE = new Uint32Array(256);
for (let n = 0; n < 256; n++) {
  let c = n;
  for (let k = 0; k < 8; k++) c = (c & 1) ? (0xEDB88320 ^ (c >>> 1)) : (c >>> 1);
  CRC_TABLE[n] = c >>> 0;
}

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) {
    c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  }
  return (c ^ 0xffffffff) >>> 0;
}

/* 固定的 DOS 时间戳，保证构建可重复（2024-01-01 12:00:00） */
const DOS_TIME = 0x6000;
const DOS_DATE = 0x5821;

const LOCAL_SIG = 0x04034b50;
const CENTRAL_SIG = 0x02014b50;
const EOCD_SIG = 0x06054b50;

const METHOD_STORED = 0;
const METHOD_DEFLATE = 8;

function buildZip(entries) {
  const locals = [];
  const centrals = [];
  let offset = 0;

  for (const entry of entries) {
    const nameBuf = Buffer.from(entry.name, 'utf8');
    const data = entry.data;
    const crc = crc32(data);
    let method = METHOD_STORED;
    let payload = data;
    if (entry.compress !== false && data.length > 0) {
      const deflated = zlib.deflateRawSync(data, { level: 9 });
      if (deflated.length < data.length) {
        method = METHOD_DEFLATE;
        payload = deflated;
      }
    }

    // 对齐：Android 要求 resources.arsc 以 STORED 方式存储且数据起始偏移 4 字节对齐。
    // 通过本地文件头的 extra field 填充实现（与 zipalign 的做法一致，Android 会忽略其内容）。
    const align = entry.align || 0;
    let extra = Buffer.alloc(0);
    if (align > 1 && method === METHOD_STORED) {
      const fixed = 30 + nameBuf.length + 4; // 额外字段至少 4 字节（id + size）
      let pad = (align - ((offset + fixed) % align)) % align;
      const extraLen = 4 + pad;
      extra = Buffer.alloc(extraLen);
      extra.writeUInt16LE(0x0000, 0);        // 填充用的 extra 头 id
      extra.writeUInt16LE(extraLen - 4, 2);  // 数据长度
    }

    // 本地文件头 30 字节
    const local = Buffer.alloc(30 + nameBuf.length + extra.length);
    local.writeUInt32LE(LOCAL_SIG, 0);
    local.writeUInt16LE(20, 4);              // version needed
    local.writeUInt16LE(0, 6);               // gp flags（已知大小，无 data descriptor）
    local.writeUInt16LE(method, 8);
    local.writeUInt16LE(DOS_TIME, 10);
    local.writeUInt16LE(DOS_DATE, 12);
    local.writeUInt32LE(crc, 14);
    local.writeUInt32LE(payload.length, 18);
    local.writeUInt32LE(data.length, 22);
    local.writeUInt16LE(nameBuf.length, 26);
    local.writeUInt16LE(extra.length, 28);   // extra len
    nameBuf.copy(local, 30);
    extra.copy(local, 30 + nameBuf.length);
    locals.push(local, payload);

    // 中央目录项 46 字节（extra 只在本地头里，中央目录留 0 即可，zipalign 同样如此）
    const central = Buffer.alloc(46 + nameBuf.length);
    central.writeUInt32LE(CENTRAL_SIG, 0);
    central.writeUInt16LE(0x0014, 4);        // version made by: 2.0 / MS-DOS
    central.writeUInt16LE(20, 6);            // version needed
    central.writeUInt16LE(0, 8);             // gp flags
    central.writeUInt16LE(method, 10);
    central.writeUInt16LE(DOS_TIME, 12);
    central.writeUInt16LE(DOS_DATE, 14);
    central.writeUInt32LE(crc, 16);
    central.writeUInt32LE(payload.length, 20);
    central.writeUInt32LE(data.length, 24);
    central.writeUInt16LE(nameBuf.length, 28);
    central.writeUInt16LE(0, 30);            // extra
    central.writeUInt16LE(0, 32);            // comment
    central.writeUInt16LE(0, 34);            // disk start
    central.writeUInt16LE(0, 36);            // internal attrs
    central.writeUInt32LE(0, 38);            // external attrs
    central.writeUInt32LE(offset, 42);       // local header offset
    nameBuf.copy(central, 46);
    centrals.push(central);

    offset += local.length + payload.length;
  }

  const centralBuf = Buffer.concat(centrals);
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(EOCD_SIG, 0);
  eocd.writeUInt16LE(0, 4);
  eocd.writeUInt16LE(0, 6);
  eocd.writeUInt16LE(entries.length, 8);
  eocd.writeUInt16LE(entries.length, 10);
  eocd.writeUInt32LE(centralBuf.length, 12);
  eocd.writeUInt32LE(offset, 16);
  eocd.writeUInt16LE(0, 20);

  return Buffer.concat([...locals, centralBuf, eocd]);
}

/* ------------------------------------------------------------------ */
/* CLI                                                                 */
/* ------------------------------------------------------------------ */
function main(argv) {
  const args = argv.slice(2);
  const opts = {
    out: null,
    manifest: 'build/gen/AndroidManifest.xml',
    dex: 'build/dex/classes.dex',
    entries: [],
  };
  for (let i = 0; i < args.length; i++) {
    const a = args[i];
    if (a === '--out') opts.out = args[++i];
    else if (a === '--manifest') opts.manifest = args[++i];
    else if (a === '--dex') opts.dex = args[++i];
    else if (a === '--entry') opts.entries.push(args[++i]);
    else if (a === '--stored') opts.entries.push('stored:' + args[++i]);
    else if (a === '--aligned') opts.entries.push('aligned:' + args[++i]);
    else if (a === '--no-dex') opts.dex = null;
    else if (a === '--help' || a === '-h') {
      console.log('usage: node tools/apkpack.js --out <apk> [--manifest <file>] [--dex <file>] [--entry name=file]...');
      return 0;
    } else {
      console.error('apkpack: unknown argument: ' + a);
      return 2;
    }
  }
  if (!opts.out) {
    console.error('apkpack: --out is required');
    return 2;
  }

  const entries = [];
  const add = (zipName, file, flags) => {
    if (!fs.existsSync(file)) {
      throw new Error(`missing input file: ${file}`);
    }
    const entry = { name: zipName, data: fs.readFileSync(file) };
    if (flags && flags.stored) entry.compress = false;
    if (flags && flags.align) entry.align = flags.align;
    entries.push(entry);
    console.log(`apkpack: + ${zipName} <- ${file} (${entry.data.length} bytes`
      + `${entry.compress === false ? ', stored' : ''}${entry.align ? ', align ' + entry.align : ''})`);
  };

  add('AndroidManifest.xml', opts.manifest);
  if (opts.dex) add('classes.dex', opts.dex);
  for (const spec of opts.entries) {
    let flags = null;
    let rest = spec;
    if (rest.startsWith('stored:')) { flags = { stored: true }; rest = rest.slice(7); }
    else if (rest.startsWith('aligned:')) { flags = { stored: true, align: 4 }; rest = rest.slice(8); }
    const eq = rest.indexOf('=');
    if (eq < 0) throw new Error(`bad --entry "${spec}" (expected name=file)`);
    add(rest.slice(0, eq), rest.slice(eq + 1), flags);
  }

  const zip = buildZip(entries);
  fs.mkdirSync(path.dirname(path.resolve(opts.out)), { recursive: true });
  fs.writeFileSync(opts.out, zip);

  const names = entries.map(e => e.name).join(', ');
  console.log(`apkpack: wrote ${opts.out} (${zip.length} bytes) entries: ${names}`);
  return 0;
}

if (require.main === module) {
  try {
    process.exit(main(process.argv));
  } catch (e) {
    console.error('apkpack: ' + (e && e.stack ? e.stack : e));
    process.exit(1);
  }
}

module.exports = { buildZip, crc32 };
