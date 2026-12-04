import asyncio, json, os, sys
from bilibili_api import video_uploader, Credential, sync

HERE = os.path.dirname(os.path.abspath(__file__))
VIDEO = os.path.join(HERE, "..", "..", "promo", "JianhuiPromo-1080p.mp4")
COVER = os.path.join(HERE, "..", "..", "promo", "cover.png")

cookies = json.load(open(os.path.join(HERE, "cookies.json")))
cred = Credential(
    sessdata=cookies.get("SESSDATA", ""),
    bili_jct=cookies.get("bili_jct", ""),
    dedeuserid=cookies.get("DedeUserID", ""),
    ac_time_value="",
)

TITLE = "简绘：不装 Android SDK 写的安卓画板"
DESC = "\n".join([
    "40 秒速览「简绘」——一个轻量、干净的安卓画板。",
    "",
    "00:00  开场",
    "00:05  画布与 5 种笔刷：铅笔 / 马克笔 / 喷枪 / 荧光笔 / 橡皮",
    "00:11  调色：光谱选色 + RGB 滑块 + #RRGGBB 色号",
    "00:17  图层：新建 / 排序 / 合并 / 不透明度 / 显隐",
    "00:23  导出 PNG 到相册，作品自动保存，随时接着画",
    "00:28  插入文本框：拖动定位、随时改字、一键合并进图层",
    "00:33  手机 / 平板自适应，横屏或大屏自动用横构图",
    "00:36  结尾",
    "",
    "· 纯 Java，无第三方库、无广告、无权限、不联网",
    "· 不放 Android SDK、不用 Gradle、不用 aapt2：",
    "  二进制清单、resources.arsc、ZIP 打包、v1+v2+v3 签名全部是仓库里手写的脚本",
    "· 由大肥鱼辅助开发",
    "",
    "画面为设计演示（代码渲染），不是录屏。",
])
TAG = "安卓应用,绘画软件,自制软件,简绘,生产力工具,UI设计,独立开发,安卓开发"

page = video_uploader.VideoUploaderPage(path=VIDEO, title=TITLE[:78], description="")
print("VIDEO:", VIDEO, os.path.exists(VIDEO))
print("COVER:", COVER, os.path.exists(COVER), flush=True)
meta = {
    "name": TITLE[:78],
    "copyright": 1,
    "tid": 230,
    "tag": TAG,
    "desc": DESC,
    "no_reprint": 0,
    "is_only_self": 0,
    "source": "",
}
if os.path.exists(COVER):
    meta["cover"] = COVER

async def main():
    up = video_uploader.VideoUploader([page], meta, cred, cover=COVER if os.path.exists(COVER) else None)
    print("开始上传…", flush=True)
    res = await up.start()
    print("RESULT:", json.dumps(res, ensure_ascii=False))
    with open(os.path.join(HERE, "submitted.json"), "w") as f:
        json.dump(res, f, ensure_ascii=False, indent=2)

if __name__ == "__main__":
    sync(main())
