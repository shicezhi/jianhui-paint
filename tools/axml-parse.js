#!/usr/bin/env node
/*
 * axml-parse.js — 独立的 Android 二进制清单（AXML）解码器 / 校验器
 *
 * 与 axml.js 完全独立实现（不 import、不共用常量），用于验证编码结果：
 *   node tools/axml-parse.js build/gen/AndroidManifest.xml           # 输出可读 XML
 *   node tools/axml-parse.js build/gen/AndroidManifest.xml --check   # 额外做一致性校验
 *
 * 校验内容：文件头、chunk 边界、字符串池、资源 ID 表与 attr-ids.json 是否一致。
 */
'use strict';

const fs = require('fs');
const path = require('path');

/* 解码器自己的常量表 */
const K_XML = 0x0003;
const K_STRING_POOL = 0x0001;
const K_RESOURCE_MAP = 0x0180;
const K_START_NS = 0x0100;
const K_END_NS = 0x0101;
const K_START_ELEMENT = 0x0102;
const K_END_ELEMENT = 0x0103;

const V_STRING = 0x03;
const V_INT_DEC = 0x10;
const V_INT_HEX = 0x11;
const V_INT_BOOLEAN = 0x12;

const FLAG_UTF8 = 0x100;
const NO_INDEX = 0xffffffff;

class DecodeError extends Error {}

function need(buf, cond, msg) {
  if (!cond) throw new DecodeError(msg);
}

/* ------------------------------------------------------------------ */
/* 字符串池                                                            */
/* ------------------------------------------------------------------ */
function decodeStringPool(buf, off) {
  const type = buf.readUInt16LE(off);
  const headerSize = buf.readUInt16LE(off + 2);
  const size = buf.readUInt32LE(off + 4);
  need(buf, type === K_STRING_POOL, `chunk @${off} is not a string pool`);
  need(buf, headerSize >= 28 && size >= headerSize, `bad string pool header @${off}`);
  const count = buf.readUInt32LE(off + 8);
  const styleCount = buf.readUInt32LE(off + 12);
  const flags = buf.readUInt32LE(off + 16);
  const stringsStart = buf.readUInt32LE(off + 20);
  const stylesStart = buf.readUInt32LE(off + 24);
  const utf8 = (flags & FLAG_UTF8) !== 0;

  const offTable = off + headerSize;
  need(buf, offTable + (count + styleCount) * 4 <= off + size,
       `string offsets overflow pool @${off}`);
  need(buf, stringsStart >= headerSize + (count + styleCount) * 4,
       `stringsStart ${stringsStart} before offset table @${off}`);
  need(buf, stylesStart === 0 || stylesStart >= stringsStart, 'bad stylesStart');

  const strings = [];
  for (let i = 0; i < count; i++) {
    const rel = buf.readUInt32LE(offTable + i * 4);
    let p = off + stringsStart + rel;
    need(buf, p < off + size, `string ${i} offset out of pool`);
    if (utf8) {
      let len = buf[p++];
      if (len & 0x80) len = ((len & 0x7f) << 8) | buf[p++];
      need(buf, p + len <= off + size, `utf8 string ${i} overruns pool`);
      strings.push(buf.toString('utf8', p, p + len));
    } else {
      let len = buf.readUInt16LE(p);
      p += 2;
      if (len & 0x8000) {
        len = ((len & 0x7fff) << 16) | buf.readUInt16LE(p);
        p += 2;
      }
      need(buf, p + len * 2 <= off + size, `utf16 string ${i} overruns pool`);
      strings.push(buf.toString('utf16le', p, p + len * 2));
    }
  }
  return { strings, count, styleCount, flags, utf8, size, headerSize };
}

/* ------------------------------------------------------------------ */
/* 主解码                                                              */
/* ------------------------------------------------------------------ */
function decode(buf, attrIds, opts) {
  const warnings = [];
  const stats = { chunks: [], elements: 0, attributes: 0, namespaces: 0 };
  const warn = (msg) => { warnings.push(msg); };

  need(buf, buf.length >= 8, 'file shorter than 8 bytes');
  const fileType = buf.readUInt16LE(0);
  const fileHeaderSize = buf.readUInt16LE(2);
  const fileSize = buf.readUInt32LE(4);
  need(buf, fileType === K_XML, `not an AXML file (type 0x${fileType.toString(16)})`);
  need(buf, fileHeaderSize === 8, `unexpected file headerSize ${fileHeaderSize}`);
  need(buf, fileSize === buf.length, `declared size ${fileSize} != actual ${buf.length}`);

  let pool = null;
  let resourceIds = [];
  const namespaces = [];        // {prefix, uri}
  const nsPrefixByUri = new Map();
  const rootChildren = [];
  const stack = [];             // {el, children}

  let off = fileHeaderSize;
  while (off < fileSize) {
    need(buf, off + 8 <= fileSize, `truncated chunk header @${off}`);
    const type = buf.readUInt16LE(off);
    const headerSize = buf.readUInt16LE(off + 2);
    const size = buf.readUInt32LE(off + 4);
    need(buf, headerSize >= 8, `chunk @${off} headerSize ${headerSize} < 8`);
    need(buf, size >= headerSize && off + size <= fileSize,
         `chunk @${off} size ${size} out of bounds (file ${fileSize})`);
    stats.chunks.push({ type, off, size });

    switch (type) {
      case K_STRING_POOL: {
        need(buf, !pool, 'duplicate string pool');
        pool = decodeStringPool(buf, off);
        break;
      }
      case K_RESOURCE_MAP: {
        need(buf, pool, 'resource map before string pool');
        const n = (size - headerSize) / 4;
        need(buf, Number.isInteger(n), `resource map size ${size} not multiple of 4`);
        resourceIds = [];
        for (let i = 0; i < n; i++) resourceIds.push(buf.readUInt32LE(off + headerSize + i * 4));
        break;
      }
      case K_START_NS:
      case K_END_NS: {
        need(buf, pool, 'namespace before string pool');
        need(buf, size >= 24, `namespace chunk too small @${off}`);
        const prefix = pool.strings[buf.readUInt32LE(off + 16)];
        const uri = pool.strings[buf.readUInt32LE(off + 20)];
        need(buf, prefix !== undefined && uri !== undefined, 'namespace string index out of range');
        if (type === K_START_NS) {
          namespaces.push({ prefix, uri });
          nsPrefixByUri.set(uri, prefix);
          stats.namespaces++;
        }
        break;
      }
      case K_START_ELEMENT: {
        need(buf, pool, 'element before string pool');
        const body = off + headerSize;
        need(buf, body + 20 <= off + size, `element body truncated @${off}`);
        const nsIdx = buf.readUInt32LE(body);
        const nameIdx = buf.readUInt32LE(body + 4);
        const attrStart = buf.readUInt16LE(body + 8);
        const attrSize = buf.readUInt16LE(body + 10);
        const attrCount = buf.readUInt16LE(body + 12);
        const element = {
          name: pool.strings[nameIdx],
          attrs: [],
          children: [],
        };
        need(buf, element.name !== undefined, `element name index ${nameIdx} out of range`);
        need(buf, nsIdx === NO_INDEX || pool.strings[nsIdx] !== undefined,
             `element namespace index ${nsIdx} out of range`);
        need(buf, attrSize >= 20, `element attrSize ${attrSize} < 20`);
        const attrsBase = body + attrStart;
        need(buf, attrsBase + attrCount * attrSize <= off + size,
             `element attributes overrun chunk @${off}`);
        for (let i = 0; i < attrCount; i++) {
          const p = attrsBase + i * attrSize;
          const aNs = buf.readUInt32LE(p);
          const aName = buf.readUInt32LE(p + 4);
          const rawValue = buf.readUInt32LE(p + 8);
          const vSize = buf.readUInt16LE(p + 12);
          const vType = buf.readUInt8(p + 15);
          const vData = buf.readUInt32LE(p + 16);
          const name = pool.strings[aName];
          need(buf, name !== undefined, `attribute name index ${aName} out of range`);
          need(buf, vSize === 8, `attribute value size ${vSize} != 8`);
          const nsUri = aNs === NO_INDEX ? null : pool.strings[aNs];
          need(buf, aNs === NO_INDEX || nsUri !== undefined, `attribute namespace ${aNs} out of range`);
          const prefix = nsUri ? (nsPrefixByUri.get(nsUri) ||
                          (nsUri === 'http://schemas.android.com/apk/res/android' ? 'android' : null)) : null;
          if (nsUri && !prefix) warn(`attribute ${name}: unknown namespace ${nsUri}`);
          const attr = { name, prefix, nsUri, rawValue, vType, vData, nameIdx: aName };
          if (nsUri && aName < resourceIds.length) {
            const chunkId = resourceIds[aName];
            const expected = attrIds.attrs ? attrIds.attrs[name] : undefined;
            if (expected !== undefined && expected !== chunkId) {
              warn(`attr ${name}: resource map id ${chunkId} != android.R.attr.${name} ${expected}`);
            }
            attr.resId = chunkId;
          } else if (nsUri && aName >= resourceIds.length) {
            warn(`attr ${name}: namespaced attr has no entry in resource map (index ${aName} >= ${resourceIds.length})`);
          }
          element.attrs.push(attr);
          stats.attributes++;
        }
        if (stack.length === 0) rootChildren.push(element);
        else stack[stack.length - 1].children.push(element);
        stack.push(element);
        stats.elements++;
        break;
      }
      case K_END_ELEMENT: {
        need(buf, pool, 'end element before string pool');
        need(buf, stack.length > 0, `unbalanced end element @${off}`);
        const nameIdx = buf.readUInt32LE(off + 20);
        const el = stack.pop();
        need(buf, pool.strings[nameIdx] === el.name,
             `end element </${pool.strings[nameIdx]}> does not match <${el.name}>`);
        break;
      }
      default:
        // 未知 chunk 跳过（向前兼容），但记录下来
        warn(`skipped unknown chunk type 0x${type.toString(16)} @${off} size ${size}`);
        break;
    }
    off += size;
  }

  need(buf, off === fileSize, `chunk walk ended at ${off}, expected ${fileSize}`);
  need(buf, pool !== null, 'missing string pool');
  need(buf, stack.length === 0, `${stack.length} unclosed element(s)`);
  need(buf, rootChildren.length === 1, `expected 1 root element, got ${rootChildren.length}`);

  // 字符串池前 N 项必须与资源 ID 表一一对应（前 N 项应为 android 属性名）
  for (let i = 0; i < resourceIds.length; i++) {
    const s = pool.strings[i];
    if (s === undefined) { warn(`resource map index ${i} beyond string count`); continue; }
    const expected = attrIds.attrs ? attrIds.attrs[s] : undefined;
    if (expected === undefined) {
      warn(`resource map index ${i} ("${s}") is not a known android attr`);
    } else if (expected !== resourceIds[i]) {
      warn(`resource map index ${i} ("${s}") id ${resourceIds[i]} != ${expected}`);
    }
  }

  return {
    root: rootChildren[0],
    namespaces,
    resourceIds,
    warnings,
    stats,
    strings: pool.strings,
  };
}

/* ------------------------------------------------------------------ */
/* 渲染成 XML 文本                                                      */
/* ------------------------------------------------------------------ */
function escapeAttr(s) {
  return String(s)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function formatValue(attr, strings, attrIds) {
  switch (attr.vType) {
    case V_STRING: {
      const s = strings[attr.vData];
      need(null, s !== undefined, `string value index ${attr.vData} out of range`);
      return s;
    }
    case V_INT_BOOLEAN:
      return attr.vData !== 0 ? 'true' : 'false';
    case V_INT_DEC:
    case V_INT_HEX: {
      const signed = attr.vData | 0;
      const sym = (attrIds.symbolic || {})[attr.name];
      if (sym && sym[String(signed)] !== undefined) return sym[String(signed)];
      if (sym && sym[String(attr.vData)] !== undefined) return sym[String(attr.vData)];
      if (attr.vType === V_INT_HEX) return '0x' + attr.vData.toString(16);
      return String(signed);
    }
    default:
      return '0x' + attr.vData.toString(16);
  }
}

function render(result, attrIds) {
  const lines = [];
  const nsByPrefix = new Map();
  for (const ns of result.namespaces) {
    if (!nsByPrefix.has(ns.prefix)) nsByPrefix.set(ns.prefix, ns.uri);
  }
  const emit = (el, depth) => {
    const pad = '  '.repeat(depth);
    const parts = ['<' + el.name];
    if (depth === 0) {
      for (const [prefix, uri] of nsByPrefix) parts.push(`xmlns:${prefix}="${escapeAttr(uri)}"`);
    }
    for (const a of el.attrs) {
      const q = a.prefix ? a.prefix + ':' : '';
      parts.push(`${q}${a.name}="${escapeAttr(formatValue(a, result.strings, attrIds))}"`);
    }
    if (el.children.length === 0) {
      lines.push(pad + parts.join(' ') + ' />');
    } else {
      lines.push(pad + parts.join(' ') + '>');
      for (const c of el.children) emit(c, depth + 1);
      lines.push(pad + `</${el.name}>`);
    }
  };
  lines.push('<?xml version="1.0" encoding="utf-8"?>');
  emit(result.root, 0);
  return lines.join('\n') + '\n';
}

/* ------------------------------------------------------------------ */
/* CLI                                                                 */
/* ------------------------------------------------------------------ */
function main(argv) {
  const args = argv.slice(2);
  if (args.length < 1) {
    console.error('usage: node tools/axml-parse.js <file.axml> [--check] [--ids attr-ids.json]');
    return 2;
  }
  const file = args[0];
  const check = args.includes('--check');
  const idsIdx = args.indexOf('--ids');
  const idsPath = idsIdx >= 0 && args[idsIdx + 1]
    ? args[idsIdx + 1]
    : path.join(__dirname, 'attr-ids.json');

  const attrIds = JSON.parse(fs.readFileSync(idsPath, 'utf8'));
  const buf = fs.readFileSync(file);
  const result = decode(buf, attrIds, { check });
  const xml = render(result, attrIds);
  process.stdout.write(xml);

  if (result.warnings.length > 0) {
    for (const w of result.warnings) console.error('axml-parse: WARNING: ' + w);
    if (check) {
      console.error(`axml-parse: ${result.warnings.length} warning(s) -> FAIL`);
      return 2;
    }
  }
  if (check) {
    console.error(`axml-parse: OK — ${result.stats.elements} elements, ` +
                  `${result.stats.attributes} attrs, ${result.stats.namespaces} ns, ` +
                  `${result.strings.length} strings, ${result.resourceIds.length} res ids`);
  }
  return 0;
}

if (require.main === module) {
  try {
    process.exit(main(process.argv));
  } catch (e) {
    console.error('axml-parse: ' + (e instanceof DecodeError ? e.message : (e && e.stack) || e));
    process.exit(1);
  }
}

module.exports = { decode, render };
