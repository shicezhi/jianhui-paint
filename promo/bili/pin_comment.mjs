// 发置顶评论。用法: node pin_comment.mjs <仓库URL>
import fs from 'node:fs';
const UA = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/126.0 Safari/537.36';
const c = JSON.parse(fs.readFileSync('cookies.json', 'utf8'));
const COOKIE = Object.entries(c).map(([k, v]) => `${k}=${v}`).join('; ');
const CSRF = c.bili_jct;
const sub = JSON.parse(fs.readFileSync('submitted.json', 'utf8'));
const aid = sub.aid;
const repo = process.argv[2] || '（仓库地址待补）';
const msg = `开源地址：${repo}
源码 + 构建脚本 + APK 都在里面，README 写了怎么从零把它重新构建出来（不需要 Android SDK）。
有任何问题直接在仓库提 issue，或者在这条下面留言，我会看。`;

const H = { 'User-Agent': UA, 'Cookie': COOKIE, 'Referer': `https://www.bilibili.com/video/${sub.bvid}/` };

// 1) 发评论
const form = new URLSearchParams({ oid: String(aid), type: '1', message: msg, plat: '1', csrf: CSRF });
const r = await fetch('https://api.bilibili.com/x/v2/reply/add', {
  method: 'POST', headers: { ...H, 'Content-Type': 'application/x-www-form-urlencoded' }, body: form,
});
const j = await r.json();
if (j.code !== 0) { console.error('发评论失败:', j.code, j.message); process.exit(1); }
const rpid = j.data.rpid;
console.log('评论已发 rpid =', rpid);

// 2) 置顶（UP 主权限）
const body2 = new URLSearchParams({ oid: String(aid), type: '1', action: '1', rpid: String(rpid), csrf: CSRF });
const r2 = await fetch('https://api.bilibili.com/x/v2/reply/top', {
  method: 'POST', headers: { ...H, 'Content-Type': 'application/x-www-form-urlencoded' }, body: body2,
});
const j2 = await r2.json();
console.log(j2.code === 0 ? '已置顶' : `置顶返回 ${j2.code} ${j2.message}（可能需要在网页/App 里手动点置顶）`);
