# 交接说明（睡前自动任务 + 你醒来要做的 2 件事）

## 现状（预计你醒来看）

| 事情 | 状态 |
|---|---|
| 代码仓库 | ✅ 本地已整理好，`main` 分支 2 次提交、63 个文件、无密钥泄漏 |
| GitHub 推送 | ❌ **做不了**：本机没有任何 GitHub 凭据（无 SSH 公钥、无 PAT、无 gh 登录），仓库也还没建 |
| B站 登录 | ✅ 已完成（账号昵称「绝世大diao」） |
| B站 投稿 | ✅ **已提交成功**：BV1V8k4zdEC2（复核中，当前**仅自己可见**），等仓库链接填进去后切公开 |
| APK / 视频 / 文案 | ✅ 全部就绪（见下表） |

## 你醒来要做的（约 2 分钟）

1. 加 SSH 公钥 → https://github.com/settings/ssh/new
   ```
   ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIBtsF9bgUJc/Jl1pV2YI7rbTftLXtcSwTq0BtMCZ7VgT jianhui-paint@local
   ```
2. 建空仓库 → https://github.com/new ，名字 `jianhui-paint`，**不要**勾 README/LICENSE

然后在本机跑一条命令（会 push 并填好 README 里的仓库地址）：

```bash
cd ~/Desktop/插件/jianhui-paint
export PATH=$HOME/.harmonybrew/Homebrew/Library/Homebrew/vendor/portable-git/current/bin:$PATH
sh scripts/publish-github.sh shicezhi
```

## 视频收尾（一条命令）

B站 稿件提交成功后（`promo/bili/submitted.json` 存在），把仓库地址填进简介、切公开、发置顶评论：

```bash
cd ~/Desktop/插件/jianhui-paint/promo/bili
sh finalize.sh https://github.com/shicezhi/jianhui-paint
```

如果过夜重试没成功（`overnight.log` 里一直是 `406 上传视频过快`），说明限流更久，白天再执行同一条命令前的重试：

```bash
./overnight.sh          # 再跑一轮，每 10 分钟一次
```

## 你要的下载入口

- 本地 APK：`dist/JianhuiPaint-1.0.apk`（70,105 B，sha256 `19c5e877…`）
- 发 Release 让它变成"点链接就能下"：网页 Releases → Draft a new release → tag `v1.0.0` → 拖入上面这个 APK → 正文粘贴 `dist/RELEASE_NOTES-v1.0.0.md`

## 文件清单

| 用途 | 路径 |
| --- | --- |
| 视频 | `promo/JianhuiPromo-1080p.mp4`（40.000s / 1080p30 / 4.2 MB） |
| 封面 | `promo/cover.png` |
| B站 投稿文案 | `promo/B站投稿包.md` |
| APK | `dist/JianhuiPaint-1.0.apk` |
| 安装说明 | `dist/安装说明.md` |
| Release 正文 | `dist/RELEASE_NOTES-v1.0.0.md` |
| 验收报告 | `accept-report.md` |
