// 直接用 B站 add/v3 接口提交（复用已上传的 filename + 封面），避开库的字段名问题
import fs from 'node:fs';
const UA = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/126.0 Safari/537.36';
const c = JSON.parse(fs.readFileSync('cookies.json', 'utf8'));
const COOKIE = Object.entries(c).map(([k, v]) => `${k}=${v}`).join('; ');
const CSRF = c.bili_jct;
const H = { 'User-Agent': UA, 'Cookie': COOKIE, 'Referer': 'https://member.bilibili.com/' };
const state = JSON.parse(fs.readFileSync('upload_state.json', 'utf8'));

const TITLE = process.env.TITLE || '简绘：不装 Android SDK 写的安卓画板';
const DESC = process.env.DESC_FILE ? fs.readFileSync(process.env.DESC_FILE, 'utf8') : [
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
].join('\n');

const body = {
  copyright: 1,
  source: '',
  tid: 230,
  title: TITLE,
  desc: DESC,
  tag: '安卓应用,绘画软件,自制软件,简绘,生产力工具,UI设计,独立开发,安卓开发',
  cover: state.cover_url || '',
  desc_format_id: 9999,
  dynamic: '',
  interactive: 0,
  no_reprint: 0,
  no_disturbance: 0,
  subtitle: { open: 0, lan: '' },
  videos: state.videos.map((v, i) => ({
    filename: v.filename, title: (i === 0 ? TITLE : v.title) || TITLE, desc: '', cid: v.cid, duration: 40,
  })),
  up_selection_reply: false, up_close_reply: false, up_close_danmu: false,
  is_only_self: Number(process.env.ONLY_SELF ?? 1),
  watermark: { state: 0 },
};

const r = await fetch(`https://member.bilibili.com/x/vu/web/add/v3?ts=${Date.now()}&csrf=${CSRF}`, {
  method: 'POST', headers: { ...H, 'Content-Type': 'application/json' }, body: JSON.stringify(body),
});
const j = await r.json();
console.log('提交结果:', JSON.stringify(j).slice(0, 400));
if (j.code === 0) {
  fs.writeFileSync('submitted.json', JSON.stringify({ ...j.data, title: TITLE }, null, 2));
  console.log(`✓ 成功  aid=${j.data.aid}  bvid=${j.data.bvid}  → https://www.bilibili.com/video/${j.data.bvid}`);
  process.exit(0);
}
process.exit(1);
