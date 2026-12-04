"""上传 + 提交（带限流退避；上传成功后缓存 filename，标题失败只重提交不再重传）"""
import asyncio, json, os, time
from bilibili_api import video_uploader, Credential, sync
from bilibili_api.video_uploader import _choose_line
from bilibili_api.exceptions import NetworkException, ResponseCodeException

HERE = os.path.dirname(os.path.abspath(__file__))
VIDEO = os.path.abspath(os.path.join(HERE, "..", "..", "promo", "JianhuiPromo-1080p.mp4"))
COVER = os.path.abspath(os.path.join(HERE, "..", "..", "promo", "cover.png"))
STATE = os.path.join(HERE, "upload_state.json")
cookies = json.load(open(os.path.join(HERE, "cookies.json")))
cred = Credential(sessdata=cookies.get("SESSDATA", ""), bili_jct=cookies.get("bili_jct", ""),
                  dedeuserid=cookies.get("DedeUserID", ""), ac_time_value="")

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
TITLES = [
    "简绘：不装 Android SDK 写的安卓画板",
    "简绘 安卓画板 40 秒宣传片",
    "简绘 40 秒宣传片",
]

def base_meta(title):
    return {"name": title, "copyright": 1, "tid": 230, "tag": TAG, "desc": DESC,
            "no_reprint": 0, "is_only_self": 1}

async def upload_with_backoff():
    """带退避的首次上传（应对 601/406 上传过快限流）"""
    waits = [60, 120, 240, 300, 300]
    for attempt, wait in enumerate([0] + waits):
        if wait:
            print(f"[{time.strftime('%H:%M:%S')}] 等待 {wait}s 后重试上传（第 {attempt} 次）…", flush=True)
            await asyncio.sleep(wait)
        try:
            title = TITLES[0]
            page = video_uploader.VideoUploaderPage(path=VIDEO, title=title, description="")
            up = video_uploader.VideoUploader([page], base_meta(title), cred, cover=COVER)
            up.line = await _choose_line(None)
            print(f"[{time.strftime('%H:%M:%S')}] 开始上传 {os.path.basename(VIDEO)} …", flush=True)
            data = await up._upload_page(page)
            print("上传成功:", data, flush=True)
            cover_url = ""
            try:
                cover_url = await up._upload_cover()
                print("封面:", cover_url, flush=True)
            except Exception as e:
                print("封面失败（忽略）:", e, flush=True)
            state = {"videos": [{"title": page.title, "desc": page.description,
                                 "filename": data["filename"], "cid": data["cid"]}],
                     "cover_url": cover_url}
            json.dump(state, open(STATE, "w"), ensure_ascii=False, indent=2)
            return state
        except (NetworkException, ResponseCodeException) as e:
            msg = str(e)
            print(f"上传失败: {msg[:160]}", flush=True)
            if "上传过快" not in msg and "406" not in msg:
                raise
    raise RuntimeError("多次重试仍被限流")

async def submit(state):
    for title in TITLES:
        page = video_uploader.VideoUploaderPage(path=VIDEO, title=title, description="")
        up = video_uploader.VideoUploader([page], base_meta(title), cred, cover=COVER)
        videos = state["videos"]
        for v in videos:
            v["title"] = title
        try:
            res = await up._submit(videos, state.get("cover_url", ""))
            print("提交成功:", json.dumps(res, ensure_ascii=False), flush=True)
            json.dump(res, open(os.path.join(HERE, "submitted.json"), "w"), ensure_ascii=False, indent=2)
            return res
        except ResponseCodeException as e:
            print(f"标题「{title}」被拒: {e.code} {e.msg if hasattr(e,'msg') else e}", flush=True)
            if e.code != 21009:
                raise
    raise RuntimeError("所有候选标题都被拒")

async def main():
    state = json.load(open(STATE)) if os.path.exists(STATE) else None
    if state:
        print("复用已上传的文件:", state["videos"][0]["filename"], flush=True)
    else:
        state = await upload_with_backoff()
    await submit(state)

if __name__ == "__main__":
    sync(main())
