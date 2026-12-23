import base64
import hashlib
import os
import shutil
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from pathlib import Path
from typing import Optional

import httpx
from fastapi import Depends, FastAPI, File, Form, HTTPException, Request, UploadFile, status
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, Response
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel

from database import IptvDatabase, parse_m3u_text
from security import (
    AdminAuthManager,
    make_admin_dependency,
    safe_resolve_in_dir,
    validate_hls_filename,
    validate_lang_code,
    validate_safe_id,
    validate_upstream_url,
    validate_upstream_url_syntax,
)
from stream_manager import LOCAL_PIPER_VOICES, StreamManager

BASE_DIR = Path(__file__).resolve().parent
DATA_DIR = Path(os.getenv("DATA_DIR", str(BASE_DIR / "data"))).resolve()
HLS_DIR = DATA_DIR / "hls"
MODELS_DIR = DATA_DIR / "models"
APK_DIR = DATA_DIR / "apk"
PUBLIC_DIR = BASE_DIR / "public"
APK_FILE = APK_DIR / "dubstream.apk"

ALLOW_PRIVATE_STREAMS = os.getenv("ALLOW_PRIVATE_STREAMS", "false").lower() == "true"
BANDWIDTH_CAP_MBPS = int(os.getenv("BANDWIDTH_CAP_MBPS", "300"))
IDLE_TIMEOUT_SEC = int(os.getenv("STREAM_IDLE_TIMEOUT_SEC", "90"))
DUB_CHUNK_SECONDS = int(os.getenv("DUB_CHUNK_SECONDS", "5"))

db = IptvDatabase(DATA_DIR / "dubstream.db")
auth_manager = AdminAuthManager(db)
require_admin = make_admin_dependency(auth_manager)
stream_manager = StreamManager(
    hls_root=HLS_DIR,
    models_dir=MODELS_DIR,
    idle_timeout_sec=IDLE_TIMEOUT_SEC,
    chunk_seconds=DUB_CHUNK_SECONDS,
)


@asynccontextmanager
async def lifespan(_app: FastAPI):
    APK_DIR.mkdir(parents=True, exist_ok=True)
    MODELS_DIR.mkdir(parents=True, exist_ok=True)
    stream_manager.start_background_reaper()
    yield
    await stream_manager.stop_all()


app = FastAPI(title="DubStream IPTV Proxy & Local AI Dubbing Server", version="1.3.2", lifespan=lifespan)

raw_origins = [o.strip() for o in os.getenv("CORS_ALLOWED_ORIGINS", "").split(",") if o.strip()]
if raw_origins:
    app.add_middleware(
        CORSMiddleware,
        allow_origins=raw_origins,
        allow_credentials=False,
        allow_methods=["GET", "POST", "PATCH", "DELETE", "OPTIONS"],
        allow_headers=["Authorization", "Content-Type"],
    )


@app.middleware("http")
async def disable_ui_cache_middleware(request: Request, call_next):
    response = await call_next(request)
    path = request.url.path
    if path == "/" or path.endswith((".html", ".js", ".css")):
        response.headers["Cache-Control"] = "no-cache, no-store, must-revalidate"
    return response


class AdminPasswordPayload(BaseModel):
    password: str


class UserRegisterPayload(BaseModel):
    email: str
    password: str
    display_name: str = ""


class UserLoginPayload(BaseModel):
    email: str
    password: str


class DubStartPayload(BaseModel):
    language: str = "fa"
    voice_gender: str = "male"
    voice_id: Optional[str] = None
    original_volume: float = 0.15


class TestVoicePayload(BaseModel):
    language: str = "fa"
    voice_gender: str = "male"
    voice_id: Optional[str] = None
    sample_text: str = "Welcome to DubStream live artificial intelligence dubbing."


class DirectSubtitleStartPayload(BaseModel):
    stream_url: str
    language: str = "fa"


class ImportM3uPayload(BaseModel):
    name: str = "لیست M3U"
    url: Optional[str] = None
    m3u_content: Optional[str] = None


class CreateChannelPayload(BaseModel):
    name: str
    source_url: str
    group: str = "عمومی"
    logo_url: Optional[str] = None
    country: Optional[str] = None
    language: Optional[str] = None
    dubbing_enabled: bool = False
    preferred_voice: str = "fa_amir"


class ToggleChannelDubbingPayload(BaseModel):
    dubbing_enabled: bool
    preferred_voice: Optional[str] = None


def _apk_metadata() -> dict:
    if not APK_FILE.exists():
        return {
            "available": False,
            "version": None,
            "size_bytes": 0,
            "sha256": None,
            "download_url": "/api/app/download",
            "updated_at": None,
        }
    return {
        "available": True,
        "version": db.get_setting("apk_version") or "1.2.0",
        "size_bytes": APK_FILE.stat().st_size,
        "sha256": db.get_setting("apk_sha256"),
        "download_url": "/api/app/download",
        "updated_at": db.get_setting("apk_updated_at"),
    }


@app.get("/api/health")
async def get_health():
    apk = _apk_metadata()
    return {
        "status": "ok",
        "version": "1.3.2",
        "ffmpeg_available": shutil.which("ffmpeg") is not None,
        "active_proxy_streams": sum(1 for w in stream_manager.original_workers.values() if w.is_running()),
        "active_dub_sessions": sum(1 for w in stream_manager.dub_workers.values() if w.is_running()),
        "active_subtitle_sessions": sum(1 for w in stream_manager.subtitle_workers.values() if w.is_running()),
        "bandwidth_cap_mbps": BANDWIDTH_CAP_MBPS,
        "dubbing_configured": stream_manager.pipeline.is_configured(),
        "stt_provider": stream_manager.pipeline.active_stt_label(),
        "tts_provider": stream_manager.pipeline.active_tts_label(),
        "local_voices": stream_manager.pipeline.local_engine.list_voices_summary(),
        "total_channels": db.count_channels(),
        "dubbing_channels_count": db.count_dubbing_channels(),
        "apk_available": apk["available"],
        "apk_version": apk["version"],
        "apk_download_url": apk["download_url"] if apk["available"] else None,
    }


@app.get("/api/channels")
async def list_channels(dubbing_only: bool = False):
    rows = db.list_channels()
    if dubbing_only:
        rows = [r for r in rows if bool(r.get("dubbing_enabled"))]
    categories = sorted({r["group_title"] or "عمومی" for r in rows})
    channels = [
        {
            "id": r["id"],
            "name": r["name"],
            "group": r["group_title"] or "عمومی",
            "logo_url": r["logo_url"],
            "country": r["country"],
            "language": r["language"],
            "proxy_original_url": f"/api/stream/{r['id']}/original/index.m3u8",
            "proxy_dub_url_template": f"/api/stream/{r['id']}/dub/{{lang}}/index.m3u8",
            "dubbing_enabled": bool(r.get("dubbing_enabled")),
            "preferred_voice": r.get("preferred_voice") or "fa_amir",
            "active_dub_languages": stream_manager.active_dub_languages_for(r["id"]),
            "is_live_active": stream_manager.is_channel_active(r["id"]),
        }
        for r in rows
    ]
    return {"channels": channels, "categories": categories, "total": len(channels)}


@app.get("/api/voices")
async def list_local_voices():
    return {"voices": stream_manager.pipeline.local_engine.list_voices_summary()}


@app.get("/api/playlists")
async def list_playlists():
    return {"playlists": db.list_playlists()}


@app.get("/api/stream/{channel_id}/original/{filename}")
async def serve_original_hls(channel_id: str, filename: str):
    safe_id = validate_safe_id(channel_id, "channel_id")
    safe_file = validate_hls_filename(filename)
    channel = db.get_channel(safe_id)
    if not channel:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Channel not found")

    if shutil.which("ffmpeg") is None:
        raise HTTPException(status_code=status.HTTP_503_SERVICE_UNAVAILABLE, detail="FFmpeg is not installed on server")

    safe_source_url = validate_upstream_url(channel["source_url"], allow_private=ALLOW_PRIVATE_STREAMS)
    out_dir = await stream_manager.ensure_original_proxy(safe_id, safe_source_url)
    target = safe_resolve_in_dir(out_dir, safe_file)

    if safe_file == "index.m3u8":
        ready = await stream_manager.wait_for_playlist(target, timeout_sec=14.0)
        if not ready:
            raise HTTPException(
                status_code=status.HTTP_504_GATEWAY_TIMEOUT,
                detail="استریم منبع آماده نشد. لطفاً لحظاتی دیگر تلاش کنید.",
            )

    if not target.exists():
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Stream segment not ready")

    media_type = "application/vnd.apple.mpegurl" if safe_file.endswith(".m3u8") else "video/mp2t"
    return FileResponse(
        path=target,
        media_type=media_type,
        headers={"Cache-Control": "no-cache, no-store, must-revalidate"},
    )


@app.post("/api/channels/{channel_id}/dub/start")
async def start_live_dub(channel_id: str, payload: DubStartPayload):
    safe_id = validate_safe_id(channel_id, "channel_id")
    lang = validate_lang_code(payload.language)
    voice_gender = "female" if payload.voice_gender == "female" else "male"
    original_volume = max(0.0, min(0.5, float(payload.original_volume)))

    channel = db.get_channel(safe_id)
    if not channel:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Channel not found")
    if not bool(channel.get("dubbing_enabled")):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="دوبله همزمان برای این کانال در پنل مدیریت فعال نشده است.",
        )
    if shutil.which("ffmpeg") is None:
        raise HTTPException(status_code=status.HTTP_503_SERVICE_UNAVAILABLE, detail="FFmpeg is not installed on server")

    requested_voice = payload.voice_id if payload.voice_id in LOCAL_PIPER_VOICES else channel.get("preferred_voice")
    safe_source_url = validate_upstream_url(channel["source_url"], allow_private=ALLOW_PRIVATE_STREAMS)

    worker = await stream_manager.ensure_live_dub(
        channel_id=safe_id,
        source_url=safe_source_url,
        language=lang,
        voice_gender=voice_gender,
        original_volume=original_volume,
        voice_id=requested_voice,
    )
    playlist_path = worker.proxy_worker.output_dir / "index.m3u8"
    await stream_manager.wait_for_playlist(playlist_path, timeout_sec=14.0)

    engine_label = stream_manager.pipeline.active_stt_label()
    tts_label = stream_manager.pipeline.active_tts_label()
    return {
        "status": worker.status,
        "channel_id": safe_id,
        "language": lang,
        "stream_url": f"/api/stream/{safe_id}/original/index.m3u8",
        "subtitle_poll_url": f"/api/channels/{safe_id}/subtitles?lang={lang}",
        "estimated_latency_sec": DUB_CHUNK_SECONDS + 2,
        "message": f"دوبله زنده لوکال ({lang.upper()}) فعال شد • موتور: {engine_label} + {tts_label}",
    }


@app.post("/api/dub/test-voice")
async def test_dub_voice(payload: TestVoicePayload):
    lang = validate_lang_code(payload.language)
    voice_gender = "female" if payload.voice_gender == "female" else "male"
    voice_id = payload.voice_id if payload.voice_id in LOCAL_PIPER_VOICES else None
    sample = (payload.sample_text or "Welcome to DubStream live dubbing.").strip()[:220]

    translated = await stream_manager.pipeline.local_engine.translate_text_only(sample, lang, source_lang="en")
    audio_bytes, mime, tts_engine = await stream_manager.pipeline.synthesize_dub_audio(
        translated, lang, voice_gender, voice_id
    )
    return {
        "ok": True,
        "original_text": sample,
        "translated_text": translated,
        "tts_engine": tts_engine,
        "audio_mime": mime,
        "audio_base64": base64.b64encode(audio_bytes).decode("ascii"),
        "whisper_installed": stream_manager.pipeline.local_engine.is_available(),
        "piper_installed": stream_manager.pipeline.local_engine.find_piper_binary() is not None,
        "piper_note": stream_manager.pipeline.local_engine.last_tts_error,
    }


@app.get("/api/channels/{channel_id}/dub/{lang}/audio/{cue_id}")
async def serve_dub_audio_clip(channel_id: str, lang: str, cue_id: int):
    safe_id = validate_safe_id(channel_id, "channel_id")
    safe_lang = validate_lang_code(lang)
    clip = stream_manager.get_dub_audio_clip(safe_id, safe_lang, cue_id)
    if not clip:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Dub audio clip not found")
    audio_bytes, media_type = clip
    return Response(
        content=audio_bytes,
        media_type=media_type or "audio/mpeg",
        headers={"Cache-Control": "no-cache, no-store, must-revalidate"},
    )


@app.get("/api/stream/{channel_id}/dub/{lang}/{filename}")
async def serve_dub_hls(channel_id: str, lang: str, filename: str):
    safe_id = validate_safe_id(channel_id, "channel_id")
    safe_lang = validate_lang_code(lang)
    safe_file = validate_hls_filename(filename)

    channel = db.get_channel(safe_id)
    if not channel:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Channel not found")
    if not bool(channel.get("dubbing_enabled")):
        raise HTTPException(status_code=status.HTTP_403_FORBIDDEN, detail="دوبله همزمان برای این کانال فعال نیست")

    safe_source_url = validate_upstream_url(channel["source_url"], allow_private=ALLOW_PRIVATE_STREAMS)
    worker = stream_manager.get_running_dub_worker(safe_id, safe_lang)
    if worker is None:
        worker = await stream_manager.ensure_live_dub(
            channel_id=safe_id,
            source_url=safe_source_url,
            language=safe_lang,
            voice_id=channel.get("preferred_voice"),
        )
    out_dir = worker.proxy_worker.output_dir
    target = safe_resolve_in_dir(out_dir, safe_file)

    if safe_file == "index.m3u8":
        ready = await stream_manager.wait_for_playlist(target, timeout_sec=14.0)
        if not ready:
            raise HTTPException(status_code=status.HTTP_504_GATEWAY_TIMEOUT, detail="دوبله زنده در حال آماده‌سازی است")

    if not target.exists():
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Dub segment not ready")

    media_type = "application/vnd.apple.mpegurl" if safe_file.endswith(".m3u8") else "video/mp2t"
    return FileResponse(
        path=target,
        media_type=media_type,
        headers={"Cache-Control": "no-cache, no-store, must-revalidate"},
    )


@app.get("/api/channels/{channel_id}/subtitles")
async def poll_subtitles(channel_id: str, lang: str = "fa"):
    safe_id = validate_safe_id(channel_id, "channel_id")
    safe_lang = validate_lang_code(lang)
    worker = stream_manager.dub_workers.get((safe_id, safe_lang))
    if not worker:
        return {"cues": [], "dub_active": False, "worker_status": "idle"}
    worker.touch()
    return {
        "cues": [
            {
                "id": c.id,
                "original_text": c.original_text,
                "translated_text": c.translated_text,
                "language": c.language,
                "timestamp_ms": c.timestamp_ms,
                "audio_url": c.audio_url,
                "audio_mime": c.audio_mime,
            }
            for c in list(worker.cues)
        ],
        "dub_active": worker.is_running(),
        "worker_status": worker.status,
        "status_detail": worker.status_detail,
        "last_error": worker.last_error,
        "tap_kb": worker.tap_bytes_total // 1024,
        "chunks_processed": worker.chunks_processed,
        "tts_chunks": worker.tts_chunks_produced,
    }


# Subtitle-Only live endpoints for manually added IPTV channels in Android app (no voice dubbing)
@app.post("/api/subtitles/direct/start")
async def start_direct_subtitle_only(payload: DirectSubtitleStartPayload):
    safe_url = validate_upstream_url(payload.stream_url, allow_private=ALLOW_PRIVATE_STREAMS)
    lang = validate_lang_code(payload.language)
    if shutil.which("ffmpeg") is None:
        raise HTTPException(status_code=status.HTTP_503_SERVICE_UNAVAILABLE, detail="FFmpeg is not installed on server")
    worker = await stream_manager.ensure_subtitle_only(safe_url, lang)
    return {
        "session_key": worker.session_key,
        "language": lang,
        "status": worker.status,
        "message": "زیرنویس زنده (بدون دوبله صوتی) با موتور لوکال فعال شد.",
    }


@app.get("/api/subtitles/direct/{session_key}")
async def poll_direct_subtitles(session_key: str):
    safe_key = validate_safe_id(session_key, "session_key")
    worker = stream_manager.subtitle_workers.get(safe_key)
    if not worker:
        return {"cues": [], "dub_active": False, "worker_status": "idle"}
    worker.touch()
    return {
        "cues": [
            {
                "id": c.id,
                "original_text": c.original_text,
                "translated_text": c.translated_text,
                "language": c.language,
                "timestamp_ms": c.timestamp_ms,
            }
            for c in list(worker.cues)
        ],
        "dub_active": False,
        "worker_status": worker.status,
    }


@app.get("/api/app/latest")
async def get_latest_apk_info():
    return _apk_metadata()


@app.get("/api/app/download")
async def download_android_apk():
    if not APK_FILE.exists():
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="فایل APK اپلیکیشن اندروید هنوز در پنل مدیریت بارگذاری نشده است.",
        )
    resolved = safe_resolve_in_dir(APK_DIR, "dubstream.apk")
    return FileResponse(
        path=resolved,
        media_type="application/vnd.android.package-archive",
        filename="DubStream-Android.apk",
    )


# ---------------- User & Admin Auth Routes ----------------

@app.post("/api/auth/register")
async def user_register(payload: UserRegisterPayload):
    token, user = auth_manager.register_user(payload.email, payload.password, payload.display_name)
    return {"token": token, "user": user, "message": "ثبت‌نام با موفقیت انجام شد."}


@app.post("/api/auth/login")
async def user_login(payload: UserLoginPayload):
    token, user = auth_manager.login_user(payload.email, payload.password)
    return {"token": token, "user": user, "message": "ورود با موفقیت انجام شد."}


@app.get("/api/auth/me")
async def user_me(request: Request):
    sess = auth_manager.verify_session(request.headers.get("Authorization"))
    return {
        "email": sess["email"],
        "display_name": sess["display_name"],
        "role": sess["role"],
    }


@app.get("/api/admin/status")
async def admin_status():
    return {
        "configured": auth_manager.is_claimed_or_configured(),
        "using_env_passcode": bool(auth_manager.env_passcode()),
    }


@app.post("/api/admin/claim")
async def admin_claim(payload: AdminPasswordPayload):
    token = auth_manager.claim_initial_password(payload.password)
    return {"token": token, "message": "رمز مدیریت با موفقیت ثبت شد."}


@app.post("/api/admin/login")
async def admin_login(payload: AdminPasswordPayload):
    token = auth_manager.login(payload.password)
    return {"token": token, "message": "ورود مدیریت موفق بود."}


@app.post("/api/admin/playlists/import")
async def import_m3u_playlist(payload: ImportM3uPayload, _token: str = Depends(require_admin)):
    raw_content = payload.m3u_content or ""
    validated_url: Optional[str] = None

    if payload.url:
        validated_url = validate_upstream_url(payload.url, allow_private=ALLOW_PRIVATE_STREAMS)
        async with httpx.AsyncClient(timeout=45.0, follow_redirects=True) as client:
            resp = await client.get(validated_url, headers={"User-Agent": "DubStream-Proxy/1.2"})
            if resp.status_code >= 400:
                raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail=f"خطا در دریافت M3U ({resp.status_code})")
            raw_content = resp.text

    parsed = parse_m3u_text(raw_content)
    safe_channels = []
    for ch in parsed:
        try:
            ch["source_url"] = validate_upstream_url_syntax(ch["source_url"], allow_private=ALLOW_PRIVATE_STREAMS)
            safe_channels.append(ch)
        except HTTPException:
            continue

    if not safe_channels:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="هیچ کانال معتبری در لیست M3U پیدا نشد.",
        )

    _, count = db.save_playlist_channels(
        playlist_name=payload.name.strip() or "لیست M3U",
        source_url=validated_url,
        parsed_channels=safe_channels,
    )
    return {
        "imported_count": count,
        "total_channels": db.count_channels(),
        "message": f"{count} کانال با موفقیت وارد سرور پراکسی شد. از بخش مدیریت کانال‌های دوبله، کانال‌های مورد نظر برای دوبله همزمان را انتخاب کنید.",
    }


@app.post("/api/admin/channels")
async def add_single_channel(payload: CreateChannelPayload, _token: str = Depends(require_admin)):
    safe_url = validate_upstream_url(payload.source_url, allow_private=ALLOW_PRIVATE_STREAMS)
    safe_logo = (
        validate_upstream_url(payload.logo_url, allow_private=ALLOW_PRIVATE_STREAMS)
        if payload.logo_url
        else None
    )
    voice = payload.preferred_voice if payload.preferred_voice in LOCAL_PIPER_VOICES else "fa_amir"
    ch_id = db.upsert_channel(
        name=payload.name.strip(),
        source_url=safe_url,
        group_title=payload.group.strip() or "عمومی",
        logo_url=safe_logo,
        country=payload.country,
        language=payload.language,
        dubbing_enabled=payload.dubbing_enabled,
        preferred_voice=voice,
    )
    return {"id": ch_id, "message": "کانال با موفقیت ذخیره شد."}


@app.patch("/api/admin/channels/{channel_id}/dubbing")
async def toggle_channel_dubbing(
    channel_id: str,
    payload: ToggleChannelDubbingPayload,
    _token: str = Depends(require_admin),
):
    safe_id = validate_safe_id(channel_id, "channel_id")
    voice = payload.preferred_voice if (payload.preferred_voice in LOCAL_PIPER_VOICES) else None
    updated = db.set_channel_dubbing(safe_id, payload.dubbing_enabled, voice)
    if not updated:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Channel not found")
    return {
        "id": safe_id,
        "dubbing_enabled": payload.dubbing_enabled,
        "dubbing_channels_count": db.count_dubbing_channels(),
        "message": "وضعیت دوبله همزمان کانال به‌روزرسانی شد.",
    }


@app.delete("/api/admin/channels/{channel_id}")
async def delete_channel(channel_id: str, _token: str = Depends(require_admin)):
    safe_id = validate_safe_id(channel_id, "channel_id")
    deleted = db.delete_channel(safe_id)
    if not deleted:
        raise HTTPException(status_code=status.HTTP_404_NOT_FOUND, detail="Channel not found")
    return {"deleted": True}


@app.post("/api/admin/apk/upload")
async def upload_android_apk(
    version: str = Form("1.2.0"),
    file: UploadFile = File(...),
    _token: str = Depends(require_admin),
):
    if not file.filename or not file.filename.lower().endswith(".apk"):
        raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="لطفاً فقط فایل با پسوند .apk آپلود کنید.")
    APK_DIR.mkdir(parents=True, exist_ok=True)
    target = safe_resolve_in_dir(APK_DIR, "dubstream.apk")
    temp_target = safe_resolve_in_dir(APK_DIR, "dubstream.apk.tmp")

    sha256 = hashlib.sha256()
    total_size = 0
    max_apk_bytes = 250 * 1024 * 1024
    with open(temp_target, "wb") as out:
        while True:
            chunk = await file.read(1024 * 1024)
            if not chunk:
                break
            total_size += len(chunk)
            if total_size > max_apk_bytes:
                out.close()
                temp_target.unlink(missing_ok=True)
                raise HTTPException(status_code=status.HTTP_413_REQUEST_ENTITY_TOO_LARGE, detail="حجم فایل APK بیش از حد مجاز است.")
            sha256.update(chunk)
            out.write(chunk)

    temp_target.replace(target)
    db.set_setting("apk_version", version.strip()[:32] or "1.2.0")
    db.set_setting("apk_sha256", sha256.hexdigest())
    db.set_setting("apk_updated_at", datetime.now(timezone.utc).isoformat())
    return {"message": "نسخه جدید اپلیکیشن اندروید برای دانلود روی سایت منتشر شد.", "apk": _apk_metadata()}


@app.post("/api/admin/streams/stop-all")
async def stop_all_streams(_token: str = Depends(require_admin)):
    await stream_manager.stop_all()
    return {"message": "تمام استریم‌های فعال متوقف شدند."}


app.mount("/", StaticFiles(directory=str(PUBLIC_DIR), html=True), name="public")
