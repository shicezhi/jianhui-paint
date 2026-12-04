// B站扫码登录：生成二维码 + 轮询登录结果，成功后把 cookie 存到 cookies.json
// 用法: node login.mjs generate   → 生成 qr.png 并打印 qrcode_key
//       node login.mjs poll       → 轮询直到登录成功或超时
import fs from 'node:fs';
import QRCode from 'qrcode';

const UA = 'Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36';

async function generate() {
  const r = await fetch('https://passport.bilibili.com/x/passport-login/web/qrcode/generate', {
    headers: { 'User-Agent': UA, 'Referer': 'https://www.bilibili.com/' },
  });
  const j = await r.json();
  if (j.code !== 0) throw new Error('生成二维码失败: ' + JSON.stringify(j));
  const { url, qrcode_key } = j.data;
  await QRCode.toFile('qr.png', url, { width: 720, margin: 1, errorCorrectionLevel: 'M' });
  fs.writeFileSync('qrcode_key.txt', qrcode_key);
  console.log(JSON.stringify({ qrcode_key, url, png: process.cwd() + '/qr.png' }, null, 2));
}

async function poll() {
  const key = fs.readFileSync('qrcode_key.txt', 'utf8').trim();
  const deadline = Date.now() + 6 * 60 * 1000;
  let last = null;
  while (Date.now() < deadline) {
    const r = await fetch(
      'https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=' + encodeURIComponent(key),
      { headers: { 'User-Agent': UA, 'Referer': 'https://www.bilibili.com/' } });
    const j = await r.json();
    const code = j?.data?.code;
    if (code !== last) {
      last = code;
      console.log(new Date().toISOString(), 'poll code =', code, '(', j?.data?.message || '', ')');
    }
    if (code === 0) {
      // 成功：cookie 在 data.url 的 query 里，另外响应头也带 Set-Cookie
      const out = {};
      const setCookie = r.headers.getSetCookie ? r.headers.getSetCookie() : [];
      for (const c of setCookie) {
        const [pair] = c.split(';');
        const i = pair.indexOf('=');
        if (i > 0) out[pair.slice(0, i).trim()] = pair.slice(i + 1).trim();
      }
      const u = new URL(j.data.url);
      for (const [k, v] of u.searchParams) if (!(k in out)) out[k] = v;
      fs.writeFileSync('cookies.json', JSON.stringify(out, null, 2));
      console.log('LOGIN_OK 已保存 cookies.json：', Object.keys(out).join(', '));
      return;
    }
    if (code === 86038) { console.log('二维码已失效，需要重新生成'); return; }
    await new Promise((res) => setTimeout(res, 2000));
  }
  console.log('轮询超时（等待期间没有完成扫码）');
}

const cmd = process.argv[2];
if (cmd === 'generate') await generate();
else if (cmd === 'poll') await poll();
else console.log('用法: node login.mjs generate|poll');
