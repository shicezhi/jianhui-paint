#!/usr/bin/env node
/*
 * gen-attr-ids.js — 从 javap 输出解析出 android.R.attr 真实资源 ID + 枚举常量
 *
 * 由 tools/gen-attr-ids.sh 调用：
 *   node tools/gen-attr-ids.js <android.jar> <javap-dir> <out.json>
 * javap-dir 内包含 attrs.txt / activityinfo.txt / layoutparams.txt。
 */
'use strict';

const fs = require('fs');
const path = require('path');

const [androidJar, javapDir, outPath] = process.argv.slice(2);
if (!androidJar || !javapDir || !outPath) {
  console.error('usage: node tools/gen-attr-ids.js <android.jar> <javap-dir> <out.json>');
  process.exit(2);
}

function parseConsts(file) {
  const text = fs.readFileSync(file, 'utf8');
  const map = {};
  for (const line of text.split('\n')) {
    const m = line.match(/public static final int ([A-Za-z_$][\w$]*) = (-?\d+);/);
    if (m) map[m[1]] = Number(m[2]);
  }
  return map;
}

const attrs = parseConsts(path.join(javapDir, 'attrs.txt'));
const activityInfo = parseConsts(path.join(javapDir, 'activityinfo.txt'));
const layoutParams = parseConsts(path.join(javapDir, 'layoutparams.txt'));

if (Object.keys(attrs).length < 100) {
  console.error(`gen-attr-ids: only ${Object.keys(attrs).length} attrs parsed; javap output looks wrong`);
  process.exit(1);
}

const required = [
  'name', 'label', 'versionCode', 'versionName', 'minSdkVersion',
  'targetSdkVersion', 'exported', 'screenOrientation', 'windowSoftInputMode',
  'allowBackup', 'hardwareAccelerated', 'supportsRtl',
];
for (const k of required) {
  if (attrs[k] === undefined) {
    console.error(`gen-attr-ids: required android.R.attr.${k} not found`);
    process.exit(1);
  }
}

const pick = (map, prefix) => {
  const out = {};
  for (const [k, v] of Object.entries(map)) {
    if (k.startsWith(prefix)) out[k.slice(prefix.length).toLowerCase()] = v;
  }
  return out;
};

/* aapt 的 XML 枚举名是 lowerCamelCase：SOFT_INPUT_ADJUST_RESIZE -> adjustResize */
const toCamel = (s) => s.toLowerCase().replace(/_([a-z0-9])/g, (m, c) => c.toUpperCase());

const pickEnum = (map, prefix, skipSubstrings) => {
  const out = {};
  for (const [k, v] of Object.entries(map)) {
    if (!k.startsWith(prefix)) continue;
    const suffix = k.slice(prefix.length);
    if (skipSubstrings && skipSubstrings.some(s => suffix.includes(s))) continue;
    out[toCamel(suffix)] = v;
  }
  return out;
};

const orientation = pickEnum(activityInfo, 'SCREEN_ORIENTATION_');
// 这些是位掩码/标志常量，不是属性可取值
const softInput = pickEnum(layoutParams, 'SOFT_INPUT_', ['MASK_', 'IS_', 'MODE_']);

const out = {
  generatedBy: 'tools/gen-attr-ids.sh (javap -constants)',
  androidJar: path.resolve(androidJar),
  attrs,
  enum: {
    screenOrientation: orientation,
    windowSoftInputMode: softInput,
  },
  // 解码器展示用：属性名 -> { 数值: 符号名 }，与 enum 互为逆映射
  symbolic: {
    screenOrientation: invert(orientation),
    windowSoftInputMode: invert(softInput),
  },
};

function invert(map) {
  const out = {};
  for (const [name, value] of Object.entries(map)) out[String(value)] = name;
  return out;
}

fs.mkdirSync(path.dirname(path.resolve(outPath)), { recursive: true });
fs.writeFileSync(outPath, JSON.stringify(out, null, 2) + '\n');
console.log(`gen-attr-ids: ${outPath} (${Object.keys(attrs).length} attrs, ` +
            `${Object.keys(out.enum.screenOrientation).length} orientation syms, ` +
            `${Object.keys(out.enum.windowSoftInputMode).length} softInput syms)`);
