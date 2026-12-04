#!/usr/bin/env node
// Minimal DEX class-name reader (independent check that app classes really landed in classes.dex)
'use strict';
const fs = require('fs');

function readUleb(buf, p) {
  let result = 0, shift = 0, b;
  do { b = buf[p++]; result |= (b & 0x7f) << shift; shift += 7; } while (b & 0x80);
  return [result >>> 0, p];
}

function parse(file) {
  const buf = fs.readFileSync(file);
  const magic = buf.toString('latin1', 0, 8);
  if (!magic.startsWith('dex\n')) throw new Error('not a dex: ' + JSON.stringify(magic));
  const stringIdsSize = buf.readUInt32LE(0x38), stringIdsOff = buf.readUInt32LE(0x3c);
  const typeIdsSize = buf.readUInt32LE(0x40), typeIdsOff = buf.readUInt32LE(0x44);
  const classDefsSize = buf.readUInt32LE(0x60), classDefsOff = buf.readUInt32LE(0x64);
  const strings = [];
  for (let i = 0; i < stringIdsSize; i++) {
    const off = buf.readUInt32LE(stringIdsOff + i * 4);
    const [len, p] = readUleb(buf, off);
    strings.push(buf.toString('utf8', p, p + len));
  }
  const classes = [];
  for (let i = 0; i < classDefsSize; i++) {
    const classIdx = buf.readUInt32LE(classDefsOff + i * 32);
    const descIdx = buf.readUInt32LE(typeIdsOff + classIdx * 4);
    classes.push(strings[descIdx]);
  }
  return { version: magic.trim(), strings: strings.length, classes };
}

const file = process.argv[2];
if (!file) { console.error('usage: dex_classes.js <classes.dex>'); process.exit(2); }
const info = parse(file);
const app = info.classes.filter((c) => c.startsWith('Lcom/jianhui/'));
if (process.argv.includes('--all')) info.classes.forEach((c) => console.log(c));
else {
  console.log(`dex ${info.version}  strings=${info.strings}  classes=${info.classes.length}`);
  console.log(`app classes (com/jianhui): ${app.length}`);
  app.forEach((c) => console.log('  ' + c));
}
