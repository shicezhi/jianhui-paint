// 修改稿件简介 + 切公开。用法: node edit_video.mjs <仓库URL> [--public]
import fs from 'node:fs';
const UA = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/126.0 Safari/537.36';
const c = JSON.parse(fs.readFileSync('cookies.json', 'utf8'));
const COOKIE = Object.entries(c).map(([k, v]) => `${k}=${v}`).join('; ');
const CSRF = c.bili_jct;
const H = { 'User-Agent': UA, 'Cookie': COOKIE, 'Referer': 'https://member.bilibili.com/' };
const sub = JSON.parse(fs.readFileSync('submitted.json', 'utf8'));
const state = JSON.parse(fs.readFileSync('upload_state.json', 'utf8'));
const repo = process.argv[2] || '';
const makePublic = process.argv.includes('--public');

const DESC = `40 秒速览「简绘」——一个轻量、干净的安卓画板。

00:00  开场
00:05  画布与 5 种笔刷：铅笔 / 马克笔 / 喷枪 / 荧光笔 / 橡皮
00:11  调色：光谱选色 + RGB 滑块 + #RRGGBB 色号
00:17  图层：新建 / 排序 / 合并 / 不透明度 / 显隐
00:23  导出 PNG 到相册，作品自动保存，随时接着画
00:28  插入文本框：拖动定位、随时改字、一键合并进图层
00:33  手机 / 平板自适应，横屏或大屏自动用横构图
00:36  结尾

${repo ? `开源地址（含 APK 下载）：${repo}\n` : ''}· 纯 Java，无第三方库、无广告、无权限、不联网
· 不放 Android SDK、不用 Gradle、不用 aapt2：
  二进制清单、resources.arsc、ZIP 打包、v1+v2+v3 签名全部是仓库里手写的脚本
· 由大肥鱼辅助开发

画面为设计演示（代码渲染），不是录屏。`;

// 1) 读当前稿件
const view = await (await fetch(`https://member.bilibili.com/x/vupre/web/archive/view?aid=${sub.aid}`, { headers: H })).json();
if (view.code !== 0) { console.error('读取稿件失败', view.code, view.message); process.exit(1); }
const a = view.data.archive;

// 2) 提交编辑
const body = {
  aid: sub.aid,
  title: a.title,
  copyright: a.copyright ?? 1,
  tid: a.tid,
  tag: a.tag,
  desc: DESC,
  cover: a.cover,
  no_reprint: a.no_reprint ?? 0,
  is_only_self: makePublic ? 0 : 1,
  videos: state.videos.map((v, i) => ({ filename: v.filename, title: a.title, desc: '', cid: v.cid })),
  desc_format_id: 9999,
};
const r = await fetch(`https://member.bilibili.com/x/vu/web/edit?t=${Date.now()}&csrf=${CSRF}`, {
  method: 'POST', headers: { ...H, 'Content-Type': 'application/json' }, body: JSON.stringify(body),
});
const j = await r.json();
if (j.code !== 0) { console.error('更新失败', j.code, j.message, JSON.stringify(j).slice(0,200)); process.exit(1); }
console.log(`✓ 简介已更新，可见性：${makePublic ? '公开' : '仅自己可见'}`);

// 3) 回读确认
const back = await (await fetch(`https://member.bilibili.com/x/vupre/web/archive/view?aid=${sub.aid}`, { headers: H })).json();
const b = back.data?.archive || {};
console.log('回读 is_only_self =', b.is_only_self, '| 简介含链接:', (b.desc || '').includes(repo || '\u0000'));
