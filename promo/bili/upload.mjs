// B站投稿：preupload → upos 分片上传 → 封面上传 → add/v3 提交
// 用法: node upload.mjs            （读取同目录 cookies.json / ../../promo 下的视频与封面）
import fs from 'node:fs';
import path from 'node:path';

const UA = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36';
const c = JSON.parse(fs.readFileSync('cookies.json', 'utf8'));
const COOKIE = Object.entries(c).map(([k, v]) => `${k}=${v}`).join('; ');
const CSRF = c.bili_jct;
const H = { 'User-Agent': UA, 'Cookie': COOKIE, 'Referer': 'https://member.bilibili.com/' };

const VIDEO = path.resolve('../../promo/JianhuiPromo-1080p.mp4');
const COVER = path.resolve('../../promo/cover.png');

const META = {
  tid: 230, // 科技 → 软件应用
  title: '【自制】简绘 · 一个不依赖 Android SDK 手搓出来的安卓画板（40 秒）',
  desc: [
    '40 秒速览「简绘」——一个轻量、干净的安卓画板。',
    '',
    '00:00  开场',
    '00:05  画布与 5 种笔刷：铅笔 / 马克笔 / 喷枪 / 荧光笔 / 橡皮',
    '00:11  调色：光谱选色 + RGB 滑块 + #RRGGBB 色号',
    '00:17  图层：新建 / 排序 / 合并 / 不透明度 / 显隐',
    '00:23  导出 PNG 到相册，作品自动保存，随时接着画',
    '00:28  插入文本框：拖动定位、随时改字、一键合并进图层',
    '00:33  手机 / 平板自适应，横屏或大屏自动用横构图',
    '00:36  结尾',
    '',
    '· 纯 Java，无第三方库、无广告、无权限、不联网',
    '· 不放 Android SDK、不用 Gradle、不用 aapt2：',
    '  二进制清单、resources.arsc、ZIP 打包、v1+v2+v3 签名全部是仓库里手写的脚本',
    '· 由大肥鱼辅助开发',
    '',
    '画面为设计演示（代码渲染），不是录屏。',
  ].join('\n'),
  tag: '安卓应用,绘画软件,自制软件,简绘,生产力工具,UI设计,独立开发,安卓开发',
};

function log(...a) { console.log(...a); }

// 1) preupload
async function preupload() {
  const name = path.basename(VIDEO);
  const size = fs.statSync(VIDEO).size;
  const url = `https://member.bilibili.com/preupload?name=${encodeURIComponent(name)}&size=${size}&r=upos&profile=ugcfx/bup`;
  const r = await fetch(url, { headers: H });
  const j = await r.json();
  if (j.OK !== 1 && j.code !== 0) throw new Error('preupload 失败: ' + JSON.stringify(j).slice(0, 300));
  log('preupload OK  endpoint=%s  biz_id=%s  chunk=%s', j.endpoint, j.biz_id, j.chunk_size);
  return { ...j, size, name };
}

// 2) upos 上传：这个 CDN（upos-cs-*）不接受 ?uploads 初始化，
//    但对整文件单次 PUT 返回 200 PUT_OK，随后用 upos_uri 的文件名提交即可。
async function upload(id) {
  const base = 'https:' + id.endpoint + '/' + id.upos_uri.replace('upos://', '');
  const buf = fs.readFileSync(VIDEO);
  const q = `?output=json&name=${encodeURIComponent(id.name)}&profile=ugcfx%2Fbup&biz_id=${id.biz_id}`;
  log('上传中 %.2f MB …', buf.length / 1048576);
  const r = await fetch(base + q, {
    method: 'PUT',
    headers: { 'User-Agent': UA, 'Cookie': COOKIE, 'X-Upos-Auth': id.auth, 'Content-Type': 'application/octet-stream' },
    body: buf,
  });
  const t = (await r.text()).trim();
  if (r.status !== 200) throw new Error(`上传失败 HTTP ${r.status}: ${t.slice(0, 200)}`);
  log('上传完成 status=%d body=%s', r.status, t);
  const filename = id.upos_uri.split('/').pop();
  log('稿件文件名 filename=%s', filename);
  return filename;
}

// 3) 封面上传
async function uploadCover() {
  if (!fs.existsSync(COVER)) { log('没有封面文件，跳过'); return ''; }
  const form = new FormData();
  const blob = new Blob([fs.readFileSync(COVER)], { type: 'image/png' });
  form.append('cover', blob, 'cover.png');
  form.append('cover_type', 'cover');
  const r = await fetch(`https://member.bilibili.com/x/vu/web/cover/up?ts=${Date.now()}&csrf=${CSRF}`, {
    method: 'POST',
    headers: { 'User-Agent': UA, 'Cookie': COOKIE, 'Referer': 'https://member.bilibili.com/' },
    body: form,
  });
  const j = await r.json();
  if (j.code !== 0) { log('封面上传失败（继续）:', j.code, j.message); return ''; }
  log('封面 OK %s', j.data.url);
  return j.data.url;
}

// 4) 提交稿件
async function submit(filename, cover) {
  const body = {
    copyright: 1,
    source: '',
    tid: META.tid,
    title: META.title,
    desc: META.desc,
    tag: META.tag,
    cover,
    desc_format_id: 9999,
    dynamic: '',
    interactive: 0,
    no_reprint: 0,
    no_disturbance: 0,
    subtitle: { open: 0, lan: '' },
    videos: [{ filename, title: META.title.slice(0, 80), desc: '', cid: 0, duration: 40 }],
    up_selection_reply: false,
    up_close_reply: false,
    up_close_danmu: false,
    is_only_self: 0,
    watermark: { state: 0 },
  };
  const r = await fetch(`https://member.bilibili.com/x/vu/web/add/v3?ts=${Date.now()}&csrf=${CSRF}`, {
    method: 'POST',
    headers: { ...H, 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
  const j = await r.json();
  if (j.code !== 0) throw new Error('提交失败 code=' + j.code + ' msg=' + j.message);
  log('提交成功 aid=%s bvid=%s', j.data.aid, j.data.bvid);
  fs.writeFileSync('submitted.json', JSON.stringify(j.data, null, 2));
  return j.data;
}

(async () => {
  if (!fs.existsSync(VIDEO)) throw new Error('找不到视频: ' + VIDEO);
  log('视频 %s  %d MB', path.basename(VIDEO), (fs.statSync(VIDEO).size / 1048576).toFixed(2));
  const id = await preupload();
  const filename = await upload(id);
  const cover = await uploadCover();
  await submit(filename, cover);
})().catch((e) => { console.error('ERROR:', e.message); process.exit(1); });
