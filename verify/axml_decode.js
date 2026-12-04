#!/usr/bin/env node
// Independent Android binary-XML (AXML) decoder - written from the format spec
// by the captain, deliberately separate from tools/axml.js so encoder bugs are caught.
'use strict';
const fs = require('fs');

const RES_STRING_POOL_TYPE = 0x0001;
const RES_XML_TYPE = 0x0003;
const RES_XML_START_NAMESPACE_TYPE = 0x0100;
const RES_XML_END_NAMESPACE_TYPE = 0x0101;
const RES_XML_START_ELEMENT_TYPE = 0x0102;
const RES_XML_END_ELEMENT_TYPE = 0x0103;
const RES_XML_RESOURCE_MAP_TYPE = 0x0180;

const TYPE_NULL = 0x00, TYPE_REFERENCE = 0x01, TYPE_ATTRIBUTE = 0x02, TYPE_STRING = 0x03,
  TYPE_FLOAT = 0x04, TYPE_INT_DEC = 0x10, TYPE_INT_HEX = 0x11, TYPE_INT_BOOLEAN = 0x12;

function parseStringPool(buf, off) {
  const type = buf.readUInt16LE(off);
  if (type !== RES_STRING_POOL_TYPE) throw new Error('not a string pool at ' + off);
  const headerSize = buf.readUInt16LE(off + 2);
  const size = buf.readUInt32LE(off + 4);
  const stringCount = buf.readUInt32LE(off + 8);
  const styleCount = buf.readUInt32LE(off + 12);
  const flags = buf.readUInt32LE(off + 16);
  const stringsStart = buf.readUInt32LE(off + 20);
  const UTF8_FLAG = 0x100;
  const isUtf8 = (flags & UTF8_FLAG) !== 0;
  const strings = [];
  for (let i = 0; i < stringCount; i++) {
    const idxOff = off + headerSize + i * 4;
    const strOff = off + stringsStart + buf.readUInt32LE(idxOff);
    if (isUtf8) {
      let p = strOff;
      let u16len = 0, shift = 0, b;
      do { b = buf[p++]; u16len |= (b & 0x7f) << shift; shift += 7; } while (b & 0x80);
      let u8len = 0; shift = 0;
      do { b = buf[p++]; u8len |= (b & 0x7f) << shift; shift += 7; } while (b & 0x80);
      strings.push(buf.toString('utf8', p, p + u8len));
    } else {
      let p = strOff;
      let len = buf.readUInt16LE(p); p += 2;
      if (len & 0x8000) { len = ((len & 0x7fff) << 16) | buf.readUInt16LE(p); p += 2; }
      strings.push(buf.toString('utf16le', p, p + len * 2));
    }
  }
  return { strings, isUtf8, size, headerSize };
}

function decode(file) {
  const buf = fs.readFileSync(file);
  const type = buf.readUInt16LE(0);
  if (type !== RES_XML_TYPE) throw new Error('bad magic type 0x' + type.toString(16));
  const headerSize = buf.readUInt16LE(2);
  const totalSize = buf.readUInt32LE(4);
  if (totalSize !== buf.length) throw new Error(`declared size ${totalSize} != file size ${buf.length}`);
  let off = headerSize;
  let pool = null, resMap = null;
  const events = [];
  while (off < totalSize) {
    const ctype = buf.readUInt16LE(off);
    const chdr = buf.readUInt16LE(off + 2);
    const csize = buf.readUInt32LE(off + 4);
    if (csize <= 0 || off + csize > totalSize) throw new Error('bad chunk size at ' + off);
    if (ctype === RES_STRING_POOL_TYPE) {
      pool = parseStringPool(buf, off);
    } else if (ctype === RES_XML_RESOURCE_MAP_TYPE) {
      resMap = [];
      for (let i = chdr; i + 4 <= csize; i += 4) resMap.push(buf.readUInt32LE(off + i));
    } else if (ctype === RES_XML_START_NAMESPACE_TYPE) {
      events.push({ kind: 'nsStart', prefix: pool.strings[buf.readUInt32LE(off + chdr)], uri: pool.strings[buf.readUInt32LE(off + chdr + 4)] });
    } else if (ctype === RES_XML_END_NAMESPACE_TYPE) {
      events.push({ kind: 'nsEnd' });
    } else if (ctype === RES_XML_START_ELEMENT_TYPE) {
      const ext = off + chdr; // attrExt begins right after the 16-byte node header
      const nsIdx = buf.readUInt32LE(ext);
      const nameIdx = buf.readUInt32LE(ext + 4);
      const attributeStart = buf.readUInt16LE(ext + 8);
      const attributeSize = buf.readUInt16LE(ext + 10);
      const attributeCount = buf.readUInt16LE(ext + 12);
      const attrs = [];
      for (let i = 0; i < attributeCount; i++) {
        const a = ext + attributeStart + i * attributeSize;
        const aNs = buf.readUInt32LE(a);
        const aName = buf.readUInt32LE(a + 4);
        const aRaw = buf.readUInt32LE(a + 8);
        const dType = buf.readUInt8(a + 15);
        const dData = buf.readUInt32LE(a + 16);
        attrs.push({
          ns: aNs === 0xffffffff ? null : pool.strings[aNs],
          name: pool.strings[aName],
          resId: resMap && aName < resMap.length ? resMap[aName] : null,
          raw: aRaw === 0xffffffff ? null : pool.strings[aRaw],
          type: dType,
          data: dData,
          value:
            dType === TYPE_STRING ? pool.strings[dData] :
            dType === TYPE_INT_BOOLEAN ? (dData !== 0 ? 'true' : 'false') :
            dType === TYPE_INT_DEC ? String(dData) :
            dType === TYPE_INT_HEX ? '0x' + dData.toString(16) :
            dType === TYPE_REFERENCE ? '@0x' + dData.toString(16) : '?' + dType + ':' + dData,
        });
      }
      events.push({ kind: 'start', ns: nsIdx === 0xffffffff ? null : pool.strings[nsIdx], name: pool.strings[nameIdx], attrs });
    } else if (ctype === RES_XML_END_ELEMENT_TYPE) {
      const ext = off + chdr;
      events.push({ kind: 'end', name: pool.strings[buf.readUInt32LE(ext + 4)] });
    }
    off += csize;
  }
  return { pool, resMap, events };
}

function toXml(decoded) {
  const out = [];
  let depth = 0;
  const ANDROID_NS = 'http://schemas.android.com/apk/res/android';
  for (const e of decoded.events) {
    if (e.kind === 'start') {
      const parts = [e.name];
      for (const a of e.attrs) {
        const p = a.ns === ANDROID_NS ? 'android:' : '';
        parts.push(`${p}${a.name}="${a.value}"`);
      }
      out.push('  '.repeat(depth) + '<' + parts.join(' ') + '>');
      depth++;
    } else if (e.kind === 'end') {
      depth--;
      out.push('  '.repeat(depth) + '</' + e.name + '>');
    }
  }
  return out.join('\n');
}

const file = process.argv[2];
if (!file) { console.error('usage: axml_decode.js <AndroidManifest.xml>'); process.exit(2); }
const dec = decode(file);
if (process.argv.includes('--json')) console.log(JSON.stringify(dec, null, 2));
else console.log(toXml(dec));
