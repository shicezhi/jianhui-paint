#!/usr/bin/env node
/*
 * axml.js — Android 二进制清单（AXML）编码器（无 Android SDK / aapt 依赖）
 *
 * 用法:
 *   node tools/axml.js <input.xml> <output.bin> [attr-ids.json]
 *
 * 输入是普通文本 XML（tools/manifest.xml）。脚本自行解析 XML，然后按
 * AOSP ResourceTypes.h 的二进制格式输出，供 Android 包管理器解析。
 *
 * 属性资源 ID 一律从 attr-ids.json 读取（由 tools/gen-attr-ids.sh 用 javap
 * 从真实 android.jar 提取），本文件不硬编码任何属性 ID。
 */
'use strict';

const fs = require('fs');
const path = require('path');

/* ------------------------------------------------------------------ */
/* 二进制常量（编码器自己的定义，独立于解码器 axml-parse.js）              */
/* ------------------------------------------------------------------ */
const RES_XML_TYPE = 0x0003;
const RES_STRING_POOL_TYPE = 0x0001;
const RES_XML_RESOURCE_MAP_TYPE = 0x0180;
const RES_XML_START_NAMESPACE_TYPE = 0x0100;
const RES_XML_END_NAMESPACE_TYPE = 0x0101;
const RES_XML_START_ELEMENT_TYPE = 0x0102;
const RES_XML_END_ELEMENT_TYPE = 0x0103;

const TYPE_STRING = 0x03;
const TYPE_INT_DEC = 0x10;
const TYPE_INT_HEX = 0x11;
const TYPE_INT_BOOLEAN = 0x12;
const TYPE_REFERENCE = 0x01;

const ANDROID_NS = 'http://schemas.android.com/apk/res/android';
const XML_NS = 'http://www.w3.org/XML/1998/namespace';
const NO_INDEX = 0xffffffff;

/* 始终按字符串编码的属性（避免 "0" / "1" 这类值被误判成整数） */
const STRING_TYPED_ATTRS = new Set([
  'name', 'label', 'versionName', 'icon', 'theme', 'permission', 'process',
  'taskAffinity', 'authorities', 'resource', 'value', 'mimeType', 'scheme',
  'host', 'path', 'pathPrefix', 'pathPattern', 'targetActivity',
  'parentActivityName', 'description', 'sharedUserId', 'backupAgent',
  'manageSpaceActivity', 'roundIcon', 'logo', 'banner', 'appComponentFactory',
  'backupInForeground', 'dataExtractionRules', 'fullBackupContent',
]);

/* ------------------------------------------------------------------ */
/* 极简 XML 解析（只覆盖清单需要的语法：元素 / 属性 / 注释 / 声明）        */
/* ------------------------------------------------------------------ */
function decodeEntities(s) {
  return s.replace(/&(amp|lt|gt|quot|apos|#\d+|#x[0-9a-fA-F]+);/g, (m, e) => {
    switch (e) {
      case 'amp': return '&';
      case 'lt': return '<';
      case 'gt': return '>';
      case 'quot': return '"';
      case 'apos': return "'";
      default:
        if (e[0] === '#') {
          const code = e[1] === 'x' || e[1] === 'X'
            ? parseInt(e.slice(2), 16)
            : parseInt(e.slice(1), 10);
          return String.fromCodePoint(code);
        }
        return m;
    }
  });
}

function parseXml(text) {
  const src = text.replace(/^\uFEFF/, '');
  const root = { name: null, attrs: [], children: [], parent: null };
  const stack = [root];
  let i = 0;

  while (i < src.length) {
    if (src[i] !== '<') { i++; continue; }

    if (src.startsWith('<!--', i)) {
      const end = src.indexOf('-->', i);
      i = end < 0 ? src.length : end + 3;
      continue;
    }
    if (src.startsWith('<?', i)) {
      const end = src.indexOf('?>', i);
      i = end < 0 ? src.length : end + 2;
      continue;
    }
    if (src.startsWith('<![CDATA[', i)) {
      const end = src.indexOf(']]>', i);
      i = end < 0 ? src.length : end + 3;
      continue;
    }
    if (src.startsWith('<!', i)) {
      const end = src.indexOf('>', i);
      i = end < 0 ? src.length : end + 1;
      continue;
    }

    if (src.startsWith('</', i)) {
      const end = src.indexOf('>', i);
      if (end < 0) throw new Error('XML: unterminated end tag at ' + i);
      const tag = src.slice(i + 2, end).trim();
      const top = stack.pop();
      if (!top || top.name !== tag) {
        throw new Error(`XML: mismatched </${tag}>, expected </${top ? top.name : '?'}>`);
      }
      i = end + 1;
      continue;
    }

    // 起始标签：跳过引号内的 '>'
    let j = i + 1;
    let quote = null;
    while (j < src.length) {
      const c = src[j];
      if (quote) { if (c === quote) quote = null; }
      else if (c === '"' || c === "'") quote = c;
      else if (c === '>') break;
      j++;
    }
    if (j >= src.length) throw new Error('XML: unterminated start tag at ' + i);

    let inner = src.slice(i + 1, j);
    const selfClose = /\/\s*$/.test(inner);
    if (selfClose) inner = inner.replace(/\/\s*$/, '');

    const tagMatch = inner.match(/^\s*([A-Za-z_][\w.\-]*)([\s\S]*)$/);
    if (!tagMatch) throw new Error('XML: bad tag at ' + i + ': ' + inner);
    const tagName = tagMatch[1];
    const rest = tagMatch[2];

    const attrs = [];
    const re = /([A-Za-z_][\w.\-]*(?::[A-Za-z_][\w.\-]*)?)\s*=\s*(?:"([^"]*)"|'([^']*)')/g;
    let m;
    while ((m = re.exec(rest))) {
      const rawName = m[1];
      const rawValue = m[2] !== undefined ? m[2] : m[3];
      attrs.push({ rawName, value: decodeEntities(rawValue) });
    }
    if (rest.replace(re, '').replace(/[\s]/g, '') !== '') {
      throw new Error(`XML: unparsed attribute text in <${tagName}>: ${rest}`);
    }

    const el = { name: tagName, attrs, children: [], parent: stack[stack.length - 1] };
    stack[stack.length - 1].children.push(el);
    if (!selfClose) stack.push(el);
    i = j + 1;
  }

  if (stack.length !== 1) throw new Error('XML: unclosed elements: ' + stack.map(e => e.name).join(','));
  if (root.children.length !== 1) throw new Error('XML: expected exactly one root element');
  return root.children[0];
}

/* 属性名拆成 前缀 + 本地名，并把前缀解析成命名空间 URI */
function normalizeAttrs(root) {
  const prefixes = new Map(); // prefix -> uri
  const xmlns = [];           // 根元素上声明的命名空间
  const walk = (el) => {
    for (const a of el.attrs) {
      if (a.rawName === 'xmlns' || a.rawName.startsWith('xmlns:')) {
        const prefix = a.rawName === 'xmlns' ? '' : a.rawName.slice(6);
        if (prefix && !xmlns.some(x => x.prefix === prefix)) {
          xmlns.push({ prefix, uri: a.value });
          prefixes.set(prefix, a.value);
        }
        a.skip = true;
        continue;
      }
      const colon = a.rawName.indexOf(':');
      if (colon >= 0) {
        const prefix = a.rawName.slice(0, colon);
        a.local = a.rawName.slice(colon + 1);
        a.prefix = prefix;
        let uri = prefixes.get(prefix);
        if (!uri && prefix === 'android') uri = ANDROID_NS;
        if (!uri && prefix === 'xml') uri = XML_NS;
        if (!uri) throw new Error(`unknown XML namespace prefix "${prefix}" for ${a.rawName}`);
        a.nsUri = uri;
      } else {
        a.local = a.rawName;
        a.prefix = null;
        a.nsUri = null;
      }
    }
    el.attrs = el.attrs.filter(a => !a.skip);
    el.children.forEach(walk);
  };
  walk(root);
  return { root, xmlns };
}

/* 收集所有元素（文档顺序） */
function allElements(root) {
  const out = [];
  const walk = (el) => { out.push(el); el.children.forEach(walk); };
  walk(root);
  return out;
}

/* ------------------------------------------------------------------ */
/* 字符串池                                                            */
/* ------------------------------------------------------------------ */
function encodeStringPool(strings) {
  const encoded = strings.map(s => {
    const buf = Buffer.alloc(2 + s.length * 2 + 2);
    buf.writeUInt16LE(s.length, 0);
    for (let i = 0; i < s.length; i++) buf.writeUInt16LE(s.charCodeAt(i), 2 + i * 2);
    buf.writeUInt16LE(0, 2 + s.length * 2);
    return buf;
  });

  const offsetsSize = 4 * strings.length;
  const stylesSize = 0; // styleCount = 0
  const stringsStart = 28 + offsetsSize + stylesSize; // 0x1C header
  const dataSize = encoded.reduce((n, b) => n + b.length, 0);
  // 关键：AXML 里每个 chunk 的起点必须 4 字节对齐（aapt 也是把字符串池补齐）。
  // 这里少补一个 pad，后面所有分块都会整体错位，真机 PackageParser 直接解析失败
  // （而宽松的 Java 解析器可能仍然能读，所以这一条必须显式做对）。
  const unpadded = stringsStart + dataSize;
  const pad = (4 - (unpadded % 4)) % 4;
  const total = unpadded + pad;

  const chunk = Buffer.alloc(total);
  chunk.writeUInt16LE(RES_STRING_POOL_TYPE, 0);
  chunk.writeUInt16LE(0x1c, 2);
  chunk.writeUInt32LE(total, 4);
  chunk.writeUInt32LE(strings.length, 8);
  chunk.writeUInt32LE(0, 12);            // styleCount
  chunk.writeUInt32LE(0, 16);            // flags: 0 => UTF-16LE（不排序）
  chunk.writeUInt32LE(stringsStart, 20);
  chunk.writeUInt32LE(0, 24);            // stylesStart

  // 字符串 offsets 数组中的值是「相对 stringsStart 的偏移」，首项必须为 0
  let off = 0;
  let dataOff = stringsStart;
  for (let i = 0; i < encoded.length; i++) {
    chunk.writeUInt32LE(off, 28 + i * 4);
    encoded[i].copy(chunk, dataOff);
    off += encoded[i].length;
    dataOff += encoded[i].length;
  }
  return chunk;
}

/* ------------------------------------------------------------------ */
/* 主编码流程                                                          */
/* ------------------------------------------------------------------ */
function encode(root, attrIds) {
  const { root: doc } = normalizeAttrs(root);
  const elements = allElements(doc);

  // 1) android 命名空间的属性名必须排在最前面，资源 ID 表按索引一一对应
  const androidAttrNames = [];
  for (const el of elements) {
    for (const a of el.attrs) {
      if (a.nsUri === ANDROID_NS && !androidAttrNames.includes(a.local)) {
        androidAttrNames.push(a.local);
      }
    }
  }

  const pool = [];
  const attrIndex = new Map();
  for (const name of androidAttrNames) {
    attrIndex.set(name, pool.length);
    pool.push(name);
  }

  const otherIndex = new Map();
  const addOther = (s) => {
    if (!otherIndex.has(s)) { otherIndex.set(s, pool.length); pool.push(s); }
    return otherIndex.get(s);
  };

  const attrIdMap = attrIds.attrs || {};
  const enumMap = attrIds.enum || {};

  // 2) 命名空间、标签名、属性值入池（文档顺序，保证可重复）
  const nsList = [];
  for (const el of elements) {
    for (const a of el.attrs) {
      if (a.nsUri && !nsList.some(n => n.uri === a.nsUri)) {
        nsList.push({ prefix: a.prefix, uri: a.nsUri });
      }
    }
  }
  for (const ns of nsList) {
    addOther(ns.prefix);
    addOther(ns.uri);
  }
  for (const el of elements) {
    addOther(el.name);
    for (const a of el.attrs) {
      if (!a.nsUri) addOther(a.local); // 例如 <manifest package="...">
    }
  }

  const attrValues = new Map(); // attr 对象 -> {rawValue, dataType, data}
  for (const el of elements) {
    for (const a of el.attrs) {
      if (!a.nsUri) {
        const idx = addOther(a.value);
        attrValues.set(a, { rawValue: idx, dataType: TYPE_STRING, data: idx });
        continue;
      }
      if (a.nsUri !== ANDROID_NS) {
        throw new Error(`unsupported attribute namespace ${a.nsUri} (${a.rawName})`);
      }
      const value = a.value;
      if (enumMap[a.local]) {
        const symbolic = enumMap[a.local];
        if (!(value in symbolic)) {
          throw new Error(`unknown symbolic value "${value}" for android:${a.local}; ` +
                          `known: ${Object.keys(symbolic).join(', ')}`);
        }
        attrValues.set(a, { rawValue: NO_INDEX, dataType: TYPE_INT_DEC, data: symbolic[value] >>> 0 });
        continue;
      }
      if (value === 'true' || value === 'false') {
        attrValues.set(a, { rawValue: NO_INDEX, dataType: TYPE_INT_BOOLEAN, data: value === 'true' ? 1 : 0 });
        continue;
      }
      // 资源引用：@0x7f010000 这种写法编成 TYPE_REFERENCE
      if (/^@0x[0-9a-fA-F]+$/.test(value)) {
        attrValues.set(a, { rawValue: NO_INDEX, dataType: TYPE_REFERENCE,
                            data: (parseInt(value.slice(3), 16) >>> 0) });
        continue;
      }
      if (!STRING_TYPED_ATTRS.has(a.local) && /^-?\d+$/.test(value)) {
        attrValues.set(a, { rawValue: NO_INDEX, dataType: TYPE_INT_DEC, data: (parseInt(value, 10) | 0) >>> 0 });
        continue;
      }
      const idx = addOther(value);
      attrValues.set(a, { rawValue: idx, dataType: TYPE_STRING, data: idx });
    }
  }

  // 3) 资源 ID 表：索引必须与字符串池前 N 项完全对应
  const resourceIds = androidAttrNames.map(name => {
    const id = attrIdMap[name];
    if (id === undefined) {
      throw new Error(`no android.R.attr id for "${name}" in attr-ids.json; run tools/gen-attr-ids.sh`);
    }
    return id >>> 0;
  });

  const chunks = [];

  // 字符串池
  chunks.push(encodeStringPool(pool));

  // 资源 ID 表（可以为空）
  if (resourceIds.length > 0) {
    const map = Buffer.alloc(8 + resourceIds.length * 4);
    map.writeUInt16LE(RES_XML_RESOURCE_MAP_TYPE, 0);
    map.writeUInt16LE(8, 2);
    map.writeUInt32LE(map.length, 4);
    resourceIds.forEach((id, i) => map.writeUInt32LE(id, 8 + i * 4));
    chunks.push(map);
  }

  // 所有字符串此时已入池完毕；后续只做查表，禁止再新增
  const lookup = (s) => {
    const i = otherIndex.get(s);
    if (i === undefined) throw new Error(`internal: string "${s}" missing from pool`);
    return i;
  };

  // 命名空间开始
  const nsIndex = new Map();
  for (const ns of nsList) {
    const prefixIdx = lookup(ns.prefix);
    const uriIdx = lookup(ns.uri);
    nsIndex.set(ns.uri, { prefixIdx, uriIdx });
    chunks.push(makeNamespaceChunk(RES_XML_START_NAMESPACE_TYPE, prefixIdx, uriIdx));
  }

  // 元素
  const emitElement = (el) => {
    const attrs = el.attrs;
    const size = 0x10 + 0x14 + attrs.length * 20;
    const buf = Buffer.alloc(size);
    buf.writeUInt16LE(RES_XML_START_ELEMENT_TYPE, 0);
    buf.writeUInt16LE(0x10, 2);
    buf.writeUInt32LE(size, 4);
    // ResXMLTree_node: header(8) + lineNumber(8) + comment(12) = 16 字节
    buf.writeUInt32LE(NO_INDEX, 8);                 // lineNumber
    buf.writeUInt32LE(NO_INDEX, 12);                // comment
    // ResXMLTree_attrExt 从偏移 16 开始
    buf.writeUInt32LE(NO_INDEX, 16);                // ns: 元素本身不在命名空间里
    buf.writeUInt32LE(lookup(el.name), 20);         // name
    buf.writeUInt16LE(0x14, 24);                    // attributeStart
    buf.writeUInt16LE(0x14, 26);                    // attributeSize
    buf.writeUInt16LE(attrs.length, 28);            // attributeCount
    buf.writeUInt16LE(0, 30);                       // idIndex
    buf.writeUInt16LE(0, 32);                       // classIndex
    buf.writeUInt16LE(0, 34);                       // styleIndex
    attrs.forEach((a, i) => {
      const off = 0x10 + 0x14 + i * 20;
      const ns = a.nsUri ? lookup(a.nsUri) : NO_INDEX;
      buf.writeUInt32LE(ns, off);
      buf.writeUInt32LE(a.nsUri ? attrIndex.get(a.local) : lookup(a.local), off + 4);
      const v = attrValues.get(a);
      buf.writeUInt32LE(v.rawValue >>> 0, off + 8);
      buf.writeUInt16LE(8, off + 12);
      buf.writeUInt8(0, off + 14);
      buf.writeUInt8(v.dataType, off + 15);
      buf.writeUInt32LE(v.data >>> 0, off + 16);
    });
    chunks.push(buf);
    for (const child of el.children) emitElement(child);
    chunks.push(makeEndElementChunk(addOther(el.name)));
  };
  emitElement(doc);

  // 命名空间结束
  for (const ns of nsList) {
    const { prefixIdx, uriIdx } = nsIndex.get(ns.uri);
    chunks.push(makeNamespaceChunk(RES_XML_END_NAMESPACE_TYPE, prefixIdx, uriIdx));
  }

  // 文件头
  const bodySize = chunks.reduce((n, c) => n + c.length, 0);
  const header = Buffer.alloc(8);
  header.writeUInt16LE(RES_XML_TYPE, 0);
  header.writeUInt16LE(8, 2);
  header.writeUInt32LE(8 + bodySize, 4);

  return { buffer: Buffer.concat([header, ...chunks]), pool, resourceIds, androidAttrNames };
}

function makeNamespaceChunk(type, prefixIdx, uriIdx) {
  const buf = Buffer.alloc(0x18);
  buf.writeUInt16LE(type, 0);
  buf.writeUInt16LE(0x10, 2);
  buf.writeUInt32LE(0x18, 4);
  buf.writeUInt32LE(NO_INDEX, 8);   // lineNumber
  buf.writeUInt32LE(NO_INDEX, 12);  // comment
  buf.writeUInt32LE(prefixIdx >>> 0, 16);
  buf.writeUInt32LE(uriIdx >>> 0, 20);
  return buf;
}

function makeEndElementChunk(nameIdx) {
  const buf = Buffer.alloc(0x18);
  buf.writeUInt16LE(RES_XML_END_ELEMENT_TYPE, 0);
  buf.writeUInt16LE(0x10, 2);
  buf.writeUInt32LE(0x18, 4);
  buf.writeUInt32LE(NO_INDEX, 8);
  buf.writeUInt32LE(NO_INDEX, 12);
  buf.writeUInt32LE(NO_INDEX, 16);
  buf.writeUInt32LE(nameIdx >>> 0, 20);
  return buf;
}

/* ------------------------------------------------------------------ */
/* CLI                                                                 */
/* ------------------------------------------------------------------ */
function main(argv) {
  const args = argv.slice(2);
  if (args.length < 2) {
    console.error('usage: node tools/axml.js <input.xml> <output.bin> [attr-ids.json]');
    process.exit(2);
  }
  const [input, output, idsArg] = args;
  const idsPath = idsArg || path.join(__dirname, 'attr-ids.json');
  if (!fs.existsSync(idsPath)) {
    console.error(`axml: missing ${idsPath}; run tools/gen-attr-ids.sh first`);
    process.exit(2);
  }
  const attrIds = JSON.parse(fs.readFileSync(idsPath, 'utf8'));
  const xml = fs.readFileSync(input, 'utf8');
  const root = parseXml(xml);
  const { buffer, pool, androidAttrNames } = encode(root, attrIds);

  fs.mkdirSync(path.dirname(path.resolve(output)), { recursive: true });
  fs.writeFileSync(output, buffer);

  console.log(`axml: ${input} -> ${output}`);
  console.log(`axml: ${buffer.length} bytes, ${pool.length} strings, ${androidAttrNames.length} android attrs`);
  return 0;
}

if (require.main === module) {
  try {
    process.exit(main(process.argv));
  } catch (e) {
    console.error('axml: ' + (e && e.stack ? e.stack : e));
    process.exit(1);
  }
}

module.exports = { encode, parseXml, encodeStringPool };
