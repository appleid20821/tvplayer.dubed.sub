import array
import asyncio
import base64
import collections
import hashlib
import io
import json
import math
import os
import shutil
import tempfile
import time
import wave
from dataclasses import dataclass, field
from pathlib import Path
from typing import Deque, Optional

import edge_tts
import httpx

LANGUAGE_NAMES = {
    "fa": "Persian (Farsi)",
    "en": "English",
    "ar": "Arabic",
    "tr": "Turkish",
    "de": "German",
    "fr": "French",
}

# Local CPU Piper TTS ONNX voices (auto-downloaded on first use into data/models/voices/)
LOCAL_PIPER_VOICES = {
    "fa_amir": {
        "lang": "fa",
        "label": "امیر (فارسی آفلاین)",
        "gender": "male",
        "onnx": "https://huggingface.co/rhasspy/piper-voices/resolve/main/fa/fa_IR/amir/medium/fa_IR-amir-medium.onnx",
        "json": "https://huggingface.co/rhasspy/piper-voices/resolve/main/fa/fa_IR/amir/medium/fa_IR-amir-medium.onnx.json",
    },
    "fa_ganji": {
        "lang": "fa",
        "label": "گنجی ادبی (فارسی آفلاین)",
        "gender": "male",
        "onnx": "https://huggingface.co/rhasspy/piper-voices/resolve/main/fa/fa_IR/ganji_adabi/medium/fa_IR-ganji_adabi-medium.onnx",
        "json": "https://huggingface.co/rhasspy/piper-voices/resolve/main/fa/fa_IR/ganji_adabi/medium/fa_IR-ganji_adabi-medium.onnx.json",
    },
    "fa_gyro": {
        "lang": "fa",
        "label": "جیرو (فارسی آفلاین)",
        "gender": "female",
        "onnx": "https://huggingface.co/rhasspy/piper-voices/resolve/main/fa/fa_IR/gyro/medium/fa_IR-gyro-medium.onnx",
        "json": "https://huggingface.co/rhasspy/piper-voices/resolve/main/fa/fa_IR/gyro/medium/fa_IR-gyro-medium.onnx.json",
    },
    "en_lessac": {
        "lang": "en",
        "label": "Lessac (English Offline)",
        "gender": "female",
        "onnx": "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/en_US-lessac-medium.onnx",
        "json": "https://huggingface.co/rhasspy/piper-voices/resolve/main/en/en_US/lessac/medium/en_US-lessac-medium.onnx.json",
    },
    "ar_kareem": {
        "lang": "ar",
        "label": "کریم (عربی آفلاین)",
        "gender": "male",
        "onnx": "https://huggingface.co/rhasspy/piper-voices/resolve/main/ar/ar_JO/kareem/medium/ar_JO-kareem-medium.onnx",
        "json": "https://huggingface.co/rhasspy/piper-voices/resolve/main/ar/ar_JO/kareem/medium/ar_JO-kareem-medium.onnx.json",
    },
    "tr_dfki": {
        "lang": "tr",
        "label": "DFKI (ترکی آفلاین)",
        "gender": "male",
        "onnx": "https://huggingface.co/rhasspy/piper-voices/resolve/main/tr/tr_TR/dfki/medium/tr_TR-dfki-medium.onnx",
        "json": "https://huggingface.co/rhasspy/piper-voices/resolve/main/tr/tr_TR/dfki/medium/tr_TR-dfki-medium.onnx.json",
    },
    "de_thorsten": {
        "lang": "de",
        "label": "Thorsten (آلمانی آفلاین)",
        "gender": "male",
        "onnx": "https://huggingface.co/rhasspy/piper-voices/resolve/main/de/de_DE/thorsten/medium/de_DE-thorsten-medium.onnx",
        "json": "https://huggingface.co/rhasspy/piper-voices/resolve/main/de/de_DE/thorsten/medium/de_DE-thorsten-medium.onnx.json",
    },
    "fr_siwis": {
        "lang": "fr",
        "label": "Siwis (فرانسوی آفلاین)",
        "gender": "female",
        "onnx": "https://huggingface.co/rhasspy/piper-voices/resolve/main/fr/fr_FR/siwis/medium/fr_FR-siwis-medium.onnx",
        "json": "https://huggingface.co/rhasspy/piper-voices/resolve/main/fr/fr_FR/siwis/medium/fr_FR-siwis-medium.onnx.json",
    },
}

EDGE_VOICES = {
    ("fa", "male"): "fa-IR-FaridNeural",
    ("fa", "female"): "fa-IR-DilaraNeural",
    ("en", "male"): "en-US-AndrewNeural",
    ("en", "female"): "en-US-AriaNeural",
    ("ar", "male"): "ar-SA-HamedNeural",
    ("ar", "female"): "ar-SA-ZariyahNeural",
    ("tr", "male"): "tr-TR-AhmetNeural",
    ("tr", "female"): "tr-TR-EmelNeural",
    ("de", "male"): "de-DE-ConradNeural",
    ("de", "female"): "de-DE-KatjaNeural",
    ("fr", "male"): "fr-FR-HenriNeural",
    ("fr", "female"): "fr-FR-DeniseNeural",
}


def pcm16_to_wav_bytes(pcm_bytes: bytes, sample_rate: int = 16000) -> bytes:
    buf = io.BytesIO()
    with wave.open(buf, "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sample_rate)
        wf.writeframes(pcm_bytes)
    return buf.getvalue()


def wav_bytes_to_pcm16_bytes(wav_bytes: bytes) -> bytes:
    """Extracts raw 16-bit PCM payload from standard or piped FFmpeg WAV bytes."""
    if len(wav_bytes) < 46:
        return b""
    idx = wav_bytes.find(b"data")
    pcm = wav_bytes[idx + 8 :] if (0 <= idx <= 256) else wav_bytes[44:]
    usable = len(pcm) - (len(pcm) % 2)
    return pcm[:usable] if usable > 0 else b""


def compute_wav_rms(wav_bytes: bytes) -> float:
    """Computes approximate RMS amplitude of a 16-bit PCM WAV clip to skip digital silence."""
    pcm = wav_bytes_to_pcm16_bytes(wav_bytes)
    if len(pcm) < 20:
        return 0.0
    samples = array.array("h")
    samples.frombytes(pcm)
    if not samples:
        return 0.0
    step = max(1, len(samples) // 2000)
    total = 0.0
    count = 0
    for i in range(0, len(samples), step):
        val = float(samples[i])
        total += val * val
        count += 1
    return math.sqrt(total / count) if count else 0.0


def parse_hls_completed_segments(playlist_path: Path) -> list[str]:
    """Returns finished segment filenames listed inside an FFmpeg-generated HLS index.m3u8."""
    if not playlist_path.exists():
        return []
    try:
        lines = playlist_path.read_text(encoding="utf-8", errors="ignore").splitlines()
    except OSError:
        return []
    segments: list[str] = []
    for raw in lines:
        line = raw.strip()
        if line and not line.startswith("#") and line.endswith(".ts"):
            segments.append(line)
    return segments


class LocalCpuEngine:
    """
    100% Local, Zero-API-Key CPU speech-to-text, zero-key translation, and local voice synthesis:
    - STT: faster-whisper (tiny 39M / base 74M int8 on CPU)
    - Translation: deep-translator / Google GTX zero-key fallback
    - Voices: Piper TTS local ONNX voices stored in data/models/voices/ (+ Edge-TTS automatic fallback)
    """

    def __init__(self, models_dir: Path) -> None:
        self.models_dir = models_dir
        self.voices_dir = models_dir / "voices"
        self.whisper_dir = models_dir / "whisper"
        self.app_dir = models_dir.parent.parent
        self.voices_dir.mkdir(parents=True, exist_ok=True)
        self.whisper_dir.mkdir(parents=True, exist_ok=True)
        self.whisper_model_name = os.getenv("LOCAL_WHISPER_MODEL", "tiny").strip()
        self.cpu_threads = int(os.getenv("LOCAL_CPU_THREADS", "2"))
        self._whisper_model = None
        self._lock = asyncio.Lock()
        self.last_tts_error: str = ""
        self.last_translate_error: str = ""

    def find_piper_binary(self) -> Optional[str]:
        candidates = [
            self.app_dir / "bin" / "piper" / "piper",
            self.app_dir / ".venv" / "bin" / "piper",
        ]
        for candidate in candidates:
            if candidate.is_file() and os.access(candidate, os.X_OK):
                return str(candidate)
        return shutil.which("piper")

    def is_available(self) -> bool:
        try:
            import faster_whisper  # noqa: F401
            return True
        except Exception:
            return False

    def is_whisper_loaded(self) -> bool:
        return self._whisper_model is not None

    def list_voices_summary(self) -> list[dict]:
        result = []
        for voice_id, meta in LOCAL_PIPER_VOICES.items():
            onnx = self.voices_dir / f"{voice_id}.onnx"
            downloaded = onnx.exists() and onnx.stat().st_size > 500_000
            result.append(
                {
                    "id": voice_id,
                    "lang": meta["lang"],
                    "label": meta["label"],
                    "gender": meta["gender"],
                    "downloaded": downloaded,
                }
            )
        return result

    def _get_whisper_sync(self):
        if self._whisper_model is None:
            from faster_whisper import WhisperModel

            self._whisper_model = WhisperModel(
                self.whisper_model_name,
                device="cpu",
                compute_type="int8",
                cpu_threads=self.cpu_threads,
                download_root=str(self.whisper_dir),
            )
        return self._whisper_model

    def _transcribe_sync(self, wav_bytes: bytes) -> tuple[str, str]:
        import numpy as np

        pcm_bytes = wav_bytes_to_pcm16_bytes(wav_bytes)
        if len(pcm_bytes) < 3200:
            return "", "en"
        # Pass 16kHz float32 NumPy array directly so faster-whisper bypasses PyAV av.open()
        audio_np = np.frombuffer(pcm_bytes, dtype=np.int16).astype(np.float32) / 32768.0
        model = self._get_whisper_sync()
        segments, info = model.transcribe(
            audio_np,
            beam_size=1,
            vad_filter=False,
            condition_on_previous_text=False,
            no_speech_threshold=0.75,
            without_timestamps=True,
        )
        text = " ".join(seg.text.strip() for seg in segments if seg.text.strip()).strip()
        detected_lang = (getattr(info, "language", None) or "en").lower()
        if len(text) < 2:
            return "", detected_lang
        return text, detected_lang

    def _translate_local_sync(self, text: str, src_lang: str, dst_lang: str) -> str:
        clean = text.strip()
        if not clean or src_lang == dst_lang:
            return clean

        errors: list[str] = []

        # 1. deep-translator GoogleTranslator (zero API key)
        try:
            from deep_translator import GoogleTranslator

            translated = GoogleTranslator(source="auto", target=dst_lang).translate(clean)
            if translated and translated.strip():
                self.last_translate_error = ""
                return translated.strip()
        except Exception as exc:
            errors.append(f"GoogleTranslator: {exc}")

        # 2. Direct zero-key translate.googleapis.com GTX endpoint
        try:
            resp = httpx.get(
                "https://translate.googleapis.com/translate_a/single",
                params={"client": "gtx", "sl": "auto", "tl": dst_lang, "dt": "t", "q": clean},
                timeout=8.0,
            )
            if resp.status_code == 200:
                payload = resp.json()
                if isinstance(payload, list) and payload and isinstance(payload[0], list):
                    joined = "".join(str(part[0]) for part in payload[0] if isinstance(part, list) and part and part[0])
                    if joined.strip():
                        self.last_translate_error = ""
                        return joined.strip()
        except Exception as exc:
            errors.append(f"GTX: {exc}")

        # 3. MyMemory fallback
        try:
            from deep_translator import MyMemoryTranslator

            translated = MyMemoryTranslator(source=src_lang or "en", target=dst_lang).translate(clean)
            if translated and translated.strip():
                self.last_translate_error = ""
                return translated.strip()
        except Exception as exc:
            errors.append(f"MyMemory: {exc}")

        self.last_translate_error = " | ".join(errors)[:160]
        return clean

    async def transcribe_and_translate(self, wav_bytes: bytes, target_lang: str) -> tuple[str, str]:
        async with self._lock:
            original, detected_lang = await asyncio.to_thread(self._transcribe_sync, wav_bytes)
            if not original:
                return "", ""
            translated = await asyncio.to_thread(self._translate_local_sync, original, detected_lang, target_lang)
            return original, translated

    async def translate_text_only(self, text: str, target_lang: str, source_lang: str = "en") -> str:
        return await asyncio.to_thread(self._translate_local_sync, text, source_lang, target_lang)

    def resolve_voice_id(self, target_lang: str, voice_gender: str, voice_id: Optional[str] = None) -> str:
        if voice_id and voice_id in LOCAL_PIPER_VOICES and LOCAL_PIPER_VOICES[voice_id]["lang"] == target_lang:
            return voice_id
        for vid, meta in LOCAL_PIPER_VOICES.items():
            if meta["lang"] == target_lang and meta["gender"] == voice_gender:
                return vid
        for vid, meta in LOCAL_PIPER_VOICES.items():
            if meta["lang"] == target_lang:
                return vid
        return "fa_amir"

    def _sanitize_piper_json(self, json_path: Path) -> None:
        """
        Piper C++ (2023.11.14-2) aborts with SIGABRT if phoneme_id_map or phoneme_map
        contains any multi-codepoint IPA keys (e.g. 'aɪ' in Persian fa_IR voices).
        Strip non-single-codepoint keys so local Piper voices synthesize cleanly.
        """
        if not json_path.exists():
            return
        try:
            data = json.loads(json_path.read_text(encoding="utf-8"))
            changed = False
            for map_key in ("phoneme_id_map", "phoneme_map"):
                pmap = data.get(map_key)
                if isinstance(pmap, dict):
                    cleaned = {k: v for k, v in pmap.items() if isinstance(k, str) and len(k) == 1}
                    if len(cleaned) != len(pmap):
                        data[map_key] = cleaned
                        changed = True
            if changed:
                tmp_path = json_path.with_suffix(".json.sanitized.tmp")
                tmp_path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
                tmp_path.replace(json_path)
        except Exception:
            pass

    async def ensure_piper_voice(self, voice_id: str) -> Optional[Path]:
        meta = LOCAL_PIPER_VOICES.get(voice_id)
        if not meta:
            return None
        onnx_path = self.voices_dir / f"{voice_id}.onnx"
        json_path = self.voices_dir / f"{voice_id}.onnx.json"

        onnx_ok = onnx_path.exists() and onnx_path.stat().st_size > 500_000
        json_ok = json_path.exists() and json_path.stat().st_size > 50
        if onnx_ok and json_ok:
            self._sanitize_piper_json(json_path)
            return onnx_path

        onnx_tmp = self.voices_dir / f"{voice_id}.onnx.tmp"
        json_tmp = self.voices_dir / f"{voice_id}.onnx.json.tmp"
        try:
            async with httpx.AsyncClient(timeout=120.0, follow_redirects=True) as client:
                if not onnx_ok:
                    async with client.stream("GET", meta["onnx"]) as r1:
                        r1.raise_for_status()
                        with open(onnx_tmp, "wb") as f:
                            async for chunk in r1.aiter_bytes(1024 * 256):
                                f.write(chunk)
                    if onnx_tmp.stat().st_size < 500_000:
                        onnx_tmp.unlink(missing_ok=True)
                        raise RuntimeError("فایل صدای Piper ناقص دانلود شد")
                    onnx_tmp.replace(onnx_path)

                if not json_ok:
                    r2 = await client.get(meta["json"])
                    r2.raise_for_status()
                    json.loads(r2.text)  # validate JSON
                    json_tmp.write_bytes(r2.content)
                    json_tmp.replace(json_path)
            self._sanitize_piper_json(json_path)
            self.last_tts_error = ""
            return onnx_path
        except Exception as exc:
            onnx_tmp.unlink(missing_ok=True)
            json_tmp.unlink(missing_ok=True)
            self.last_tts_error = f"دانلود صدای Piper ناموفق بود: {str(exc)[:120]}"
            return None

    async def synthesize_piper_audio(
        self, text: str, target_lang: str, voice_gender: str, voice_id: Optional[str]
    ) -> tuple[bytes, str]:
        """Generates dubbed audio using local Piper binary -> returns (audio_bytes, mime_type)."""
        piper_bin = self.find_piper_binary()
        if not piper_bin:
            self.last_tts_error = "باینری Piper یافت نشد"
            return b"", ""

        chosen = self.resolve_voice_id(target_lang, voice_gender, voice_id)
        onnx_path = await self.ensure_piper_voice(chosen)
        if not onnx_path:
            return b"", ""

        piper_dir = Path(piper_bin).resolve().parent
        env = os.environ.copy()
        prev_ld = env.get("LD_LIBRARY_PATH", "")
        env["LD_LIBRARY_PATH"] = f"{piper_dir}:{prev_ld}" if prev_ld else str(piper_dir)

        cmd = [piper_bin, "--model", str(onnx_path)]
        espeak_dir = piper_dir / "espeak-ng-data"
        if espeak_dir.is_dir():
            cmd.extend(["--espeak_data", str(espeak_dir)])

        fd, wav_out_path = tempfile.mkstemp(suffix=".wav")
        os.close(fd)
        cmd.extend(["--output_file", wav_out_path])
        try:
            proc = await asyncio.create_subprocess_exec(
                *cmd,
                stdin=asyncio.subprocess.PIPE,
                stdout=asyncio.subprocess.DEVNULL,
                stderr=asyncio.subprocess.PIPE,
                env=env,
            )
            _, stderr_bytes = await asyncio.wait_for(
                proc.communicate(input=(text.strip() + "\n").encode("utf-8")),
                timeout=25.0,
            )
            if proc.returncode != 0 or not os.path.exists(wav_out_path) or os.path.getsize(wav_out_path) < 200:
                err_txt = (stderr_bytes or b"").decode("utf-8", errors="ignore").strip()
                self.last_tts_error = f"Piper exit={proc.returncode}: {err_txt[:120]}"
                return b"", ""

            wav_data = Path(wav_out_path).read_bytes()
            # Compress WAV -> compact 64kbps MP3 for fast web/Android delivery; fall back to WAV directly if needed
            if shutil.which("ffmpeg"):
                conv = await asyncio.create_subprocess_exec(
                    "ffmpeg",
                    "-hide_banner",
                    "-loglevel",
                    "error",
                    "-i",
                    wav_out_path,
                    "-ac",
                    "1",
                    "-ar",
                    "24000",
                    "-b:a",
                    "64k",
                    "-f",
                    "mp3",
                    "pipe:1",
                    stdout=asyncio.subprocess.PIPE,
                    stderr=asyncio.subprocess.DEVNULL,
                )
                mp3_out, _ = await asyncio.wait_for(conv.communicate(), timeout=10.0)
                if conv.returncode == 0 and mp3_out and len(mp3_out) > 200:
                    self.last_tts_error = ""
                    return mp3_out, "audio/mpeg"

            self.last_tts_error = ""
            return wav_data, "audio/wav"
        except Exception as exc:
            self.last_tts_error = f"Piper error: {str(exc)[:120]}"
            return b"", ""
        finally:
            try:
                os.remove(wav_out_path)
            except OSError:
                pass


class DubbingPipeline:
    """Unified zero-GPU dubbing pipeline: defaults to 100% local CPU models (no API key required)."""

    def __init__(self, models_dir: Path) -> None:
        self.stt_provider = os.getenv("STT_PROVIDER", "local").strip().lower()
        self.tts_provider = os.getenv("TTS_PROVIDER", "piper").strip().lower()
        self.gemini_key = os.getenv("GEMINI_API_KEY", "").strip()
        self.openai_key = os.getenv("OPENAI_API_KEY", "").strip()
        self.deepgram_key = os.getenv("DEEPGRAM_API_KEY", "").strip()
        self.gemini_model = os.getenv("GEMINI_MODEL", "gemini-2.5-flash").strip()
        self.openai_model = os.getenv("OPENAI_CHAT_MODEL", "gpt-4o-mini").strip()
        self.local_engine = LocalCpuEngine(models_dir)

    def is_configured(self) -> bool:
        if self.stt_provider == "local":
            return self.local_engine.is_available()
        if self.stt_provider == "gemini" and self.gemini_key:
            return True
        if self.stt_provider == "openai" and self.openai_key:
            return True
        if self.stt_provider == "deepgram" and self.deepgram_key and (self.openai_key or self.gemini_key):
            return True
        return self.local_engine.is_available() or bool(self.gemini_key or self.openai_key)

    def active_stt_label(self) -> str:
        if self.stt_provider == "local" or (not self.gemini_key and not self.openai_key and not self.deepgram_key):
            return f"local-whisper-{self.local_engine.whisper_model_name}"
        return self.stt_provider

    def active_tts_label(self) -> str:
        if self.tts_provider == "piper" and self.local_engine.find_piper_binary():
            return "piper-local-voices"
        return "edge-tts"

    async def transcribe_and_translate(self, wav_bytes: bytes, target_lang: str) -> tuple[str, str]:
        if self.stt_provider == "local" or (not self.gemini_key and not self.openai_key and not self.deepgram_key):
            if self.local_engine.is_available():
                return await self.local_engine.transcribe_and_translate(wav_bytes, target_lang)
            return "", ""

        target_name = LANGUAGE_NAMES.get(target_lang, "Persian (Farsi)")
        async with httpx.AsyncClient(timeout=20.0) as client:
            if self.stt_provider == "gemini" and self.gemini_key:
                return await self._gemini_audio_translate(client, wav_bytes, target_name)

            transcript = ""
            if self.stt_provider == "deepgram" and self.deepgram_key:
                transcript = await self._deepgram_stt(client, wav_bytes)
            elif self.openai_key:
                transcript = await self._openai_whisper_stt(client, wav_bytes)

            if not transcript.strip():
                return "", ""

            if self.openai_key:
                translated = await self._openai_translate(client, transcript, target_name)
                return transcript, translated
            return transcript, transcript

    async def _gemini_audio_translate(
        self, client: httpx.AsyncClient, wav_bytes: bytes, target_name: str
    ) -> tuple[str, str]:
        endpoint = (
            f"https://generativelanguage.googleapis.com/v1beta/models/"
            f"{self.gemini_model}:generateContent"
        )
        b64_audio = base64.b64encode(wav_bytes).decode("ascii")
        prompt = (
            f"Listen to this short TV broadcast audio clip. "
            f"Return STRICT JSON with keys 'original' and 'translated' where 'translated' is a concise, "
            f"natural TV dubbing translation into {target_name}. "
            f"If there is only silence, music, or no intelligible speech, return "
            f"{{\"original\": \"\", \"translated\": \"\"}}."
        )
        payload = {
            "contents": [
                {
                    "parts": [
                        {"text": prompt},
                        {"inline_data": {"mime_type": "audio/wav", "data": b64_audio}},
                    ]
                }
            ],
            "generationConfig": {"responseMimeType": "application/json", "temperature": 0.2},
        }
        resp = await client.post(
            endpoint,
            headers={"x-goog-api-key": self.gemini_key, "Content-Type": "application/json"},
            json=payload,
        )
        resp.raise_for_status()
        data = resp.json()
        text = (
            data.get("candidates", [{}])[0]
            .get("content", {})
            .get("parts", [{}])[0]
            .get("text", "{}")
        )
        parsed = json.loads(text)
        return str(parsed.get("original", "")).strip(), str(parsed.get("translated", "")).strip()

    async def _openai_whisper_stt(self, client: httpx.AsyncClient, wav_bytes: bytes) -> str:
        resp = await client.post(
            "https://api.openai.com/v1/audio/transcriptions",
            headers={"Authorization": f"Bearer {self.openai_key}"},
            data={"model": "whisper-1"},
            files={"file": ("chunk.wav", wav_bytes, "audio/wav")},
        )
        resp.raise_for_status()
        return str(resp.json().get("text", "")).strip()

    async def _deepgram_stt(self, client: httpx.AsyncClient, wav_bytes: bytes) -> str:
        resp = await client.post(
            "https://api.deepgram.com/v1/listen?model=nova-2&detect_language=true&smart_format=true",
            headers={
                "Authorization": f"Token {self.deepgram_key}",
                "Content-Type": "audio/wav",
            },
            content=wav_bytes,
        )
        resp.raise_for_status()
        data = resp.json()
        return (
            data.get("results", {})
            .get("channels", [{}])[0]
            .get("alternatives", [{}])[0]
            .get("transcript", "")
            .strip()
        )

    async def _openai_translate(
        self, client: httpx.AsyncClient, text: str, target_name: str
    ) -> str:
        resp = await client.post(
            "https://api.openai.com/v1/chat/completions",
            headers={
                "Authorization": f"Bearer {self.openai_key}",
                "Content-Type": "application/json",
            },
            json={
                "model": self.openai_model,
                "temperature": 0.2,
                "messages": [
                    {
                        "role": "system",
                        "content": (
                            f"Translate this live TV transcript into natural, concise spoken {target_name} "
                            "suitable for voice dubbing. Return only the translated sentence."
                        ),
                    },
                    {"role": "user", "content": text},
                ],
            },
        )
        resp.raise_for_status()
        return str(resp.json()["choices"][0]["message"]["content"]).strip()

    async def synthesize_dub_audio(
        self,
        text: str,
        target_lang: str,
        voice_gender: str = "male",
        voice_id: Optional[str] = None,
    ) -> tuple[bytes, str, str]:
        """Returns (audio_bytes, mime_type, engine_used). Tries local Piper first, then Edge-TTS."""
        piper_err = ""
        if self.tts_provider == "piper":
            audio_bytes, mime = await self.local_engine.synthesize_piper_audio(
                text, target_lang, voice_gender, voice_id
            )
            if audio_bytes:
                return audio_bytes, mime, "piper-local"
            piper_err = self.local_engine.last_tts_error

        # Automatic fallback to Edge-TTS (outputs native MP3)
        voice = EDGE_VOICES.get((target_lang, voice_gender), "fa-IR-FaridNeural")
        try:
            communicate = edge_tts.Communicate(text=text, voice=voice, rate="+8%")
            mp3_chunks: list[bytes] = []
            async for chunk in communicate.stream():
                if chunk["type"] == "audio":
                    mp3_chunks.append(chunk["data"])
            if mp3_chunks:
                return b"".join(mp3_chunks), "audio/mpeg", "edge-tts"
            edge_err = "Edge-TTS returned empty audio"
        except Exception as exc:
            edge_err = f"Edge-TTS: {str(exc)[:100]}"

        raise RuntimeError(f"تولید صدا ناموفق بود ({piper_err or 'piper unavailable'} | {edge_err})")


@dataclass
class SubtitleCue:
    id: int
    original_text: str
    translated_text: str
    language: str
    timestamp_ms: int
    audio_url: str = ""
    audio_mime: str = ""


@dataclass
class ProxyWorker:
    channel_id: str
    source_url: str
    output_dir: Path
    process: Optional[asyncio.subprocess.Process] = None
    last_access: float = field(default_factory=time.time)

    def touch(self) -> None:
        self.last_access = time.time()

    def is_running(self) -> bool:
        return self.process is not None and self.process.returncode is None

    async def start(self) -> None:
        if self.is_running():
            return
        shutil.rmtree(self.output_dir, ignore_errors=True)
        self.output_dir.mkdir(parents=True, exist_ok=True)
        playlist_path = str(self.output_dir / "index.m3u8")
        segment_pattern = str(self.output_dir / "seg_%05d.ts")

        cmd = [
            "ffmpeg",
            "-hide_banner",
            "-loglevel",
            "warning",
            "-reconnect",
            "1",
            "-reconnect_streamed",
            "1",
            "-reconnect_delay_max",
            "5",
            "-i",
            self.source_url,
            "-map",
            "0:v:0",
            "-map",
            "0:a:0?",
            "-c:v",
            "copy",
            "-c:a",
            "aac",
            "-b:a",
            "128k",
            "-ac",
            "2",
            "-f",
            "hls",
            "-hls_time",
            "3",
            "-hls_list_size",
            "8",
            "-hls_flags",
            "delete_segments+append_list+independent_segments",
            "-hls_segment_filename",
            segment_pattern,
            playlist_path,
        ]
        self.process = await asyncio.create_subprocess_exec(
            *cmd,
            stdout=asyncio.subprocess.DEVNULL,
            stderr=asyncio.subprocess.DEVNULL,
        )
        self.touch()

    async def stop(self) -> None:
        if self.process and self.process.returncode is None:
            self.process.terminate()
            try:
                await asyncio.wait_for(self.process.wait(), timeout=4.0)
            except asyncio.TimeoutError:
                self.process.kill()
        self.process = None


@dataclass
class SubtitleOnlyWorker:
    """Lightweight CPU-only live subtitle generator for manual IPTV channels (no voice dubbing)."""

    session_key: str
    source_url: str
    language: str
    pipeline: DubbingPipeline
    chunk_seconds: int = 5
    tap_process: Optional[asyncio.subprocess.Process] = None
    loop_task: Optional[asyncio.Task] = None
    last_access: float = field(default_factory=time.time)
    status: str = "starting"
    cues: Deque[SubtitleCue] = field(default_factory=lambda: collections.deque(maxlen=24))
    _cue_seq: int = 0
    _stop_event: asyncio.Event = field(default_factory=asyncio.Event)

    def touch(self) -> None:
        self.last_access = time.time()

    def is_running(self) -> bool:
        return self.tap_process is not None and self.tap_process.returncode is None

    async def start(self) -> None:
        if self.is_running():
            return
        self._stop_event.clear()
        tap_cmd = [
            "ffmpeg",
            "-hide_banner",
            "-loglevel",
            "error",
            "-reconnect",
            "1",
            "-reconnect_streamed",
            "1",
            "-i",
            self.source_url,
            "-vn",
            "-ar",
            "16000",
            "-ac",
            "1",
            "-f",
            "s16le",
            "pipe:1",
        ]
        self.tap_process = await asyncio.create_subprocess_exec(
            *tap_cmd,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.DEVNULL,
        )
        self.status = "subtitling"
        self.loop_task = asyncio.create_task(self._loop())
        self.touch()

    async def _loop(self) -> None:
        capture_bytes = 16000 * 2 * self.chunk_seconds
        while not self._stop_event.is_set() and self.is_running():
            try:
                if not self.tap_process or not self.tap_process.stdout:
                    break
                pcm_in = await self.tap_process.stdout.readexactly(capture_bytes)
            except Exception:
                break
            try:
                wav_bytes = pcm16_to_wav_bytes(pcm_in, sample_rate=16000)
                original_text, translated_text = await self.pipeline.transcribe_and_translate(
                    wav_bytes, self.language
                )
                if translated_text:
                    self._cue_seq += 1
                    self.cues.append(
                        SubtitleCue(
                            id=self._cue_seq,
                            original_text=original_text,
                            translated_text=translated_text,
                            language=self.language,
                            timestamp_ms=int(time.time() * 1000),
                        )
                    )
                    self.status = "subtitling"
            except Exception:
                self.status = "provider_error"

    async def stop(self) -> None:
        self._stop_event.set()
        if self.loop_task:
            self.loop_task.cancel()
        if self.tap_process and self.tap_process.returncode is None:
            self.tap_process.terminate()
            try:
                await asyncio.wait_for(self.tap_process.wait(), timeout=3.0)
            except asyncio.TimeoutError:
                self.tap_process.kill()
        self.tap_process = None
        self.status = "stopped"


@dataclass
class LiveDubWorker:
    """
    Zero-deadlock, single-upstream-connection live dubbing worker:
    - Reads finished HLS .ts segments directly from the channel's ProxyWorker on local disk
      (zero second IPTV connection, zero FFmpeg amix/pipe:0 PTS deadlocks).
    - Extracts 16kHz mono WAV via a fast 30ms local FFmpeg pass.
    - Runs Faster-Whisper (CPU int8) + translation + Piper/Edge-TTS.
    - Serves synchronized MP3/WAV dubbed voice clips + live subtitles to Web & Android players.
    """

    channel_id: str
    source_url: str
    language: str
    voice_gender: str
    voice_id: Optional[str]
    original_volume: float
    proxy_worker: ProxyWorker
    pipeline: DubbingPipeline
    chunk_seconds: int = 4
    loop_task: Optional[asyncio.Task] = None
    last_access: float = field(default_factory=time.time)
    status: str = "starting"
    status_detail: str = "در حال دریافت سگمنت‌های صدا از استریم پراکسی…"
    last_error: str = ""
    tap_bytes_total: int = 0
    chunks_processed: int = 0
    tts_chunks_produced: int = 0
    cues: Deque[SubtitleCue] = field(default_factory=lambda: collections.deque(maxlen=24))
    audio_clips: dict[int, tuple[bytes, str]] = field(default_factory=dict)
    _cue_seq: int = 0
    _stop_event: asyncio.Event = field(default_factory=asyncio.Event)

    def touch(self) -> None:
        self.last_access = time.time()
        self.proxy_worker.touch()

    def is_running(self) -> bool:
        return not self._stop_event.is_set() and self.loop_task is not None and not self.loop_task.done()

    async def start(self) -> None:
        if self.is_running():
            return
        self._stop_event.clear()
        self.last_error = ""
        self.status = "warming_up" if self.pipeline.is_configured() else "engine_missing"
        self.status_detail = (
            "در حال دریافت سگمنت‌های استریم از پراکسی محلی سرور…"
            if self.pipeline.is_configured()
            else "موتور تشخیص گفتار Faster-Whisper روی سرور نصب نیست."
        )
        if not self.proxy_worker.is_running():
            await self.proxy_worker.start()
        self.loop_task = asyncio.create_task(self._dub_loop())
        self.touch()

    async def _extract_wav_from_ts_bytes(self, ts_bytes: bytes) -> bytes:
        proc = await asyncio.create_subprocess_exec(
            "ffmpeg",
            "-hide_banner",
            "-loglevel",
            "error",
            "-f",
            "mpegts",
            "-i",
            "pipe:0",
            "-vn",
            "-ar",
            "16000",
            "-ac",
            "1",
            "-f",
            "wav",
            "pipe:1",
            stdin=asyncio.subprocess.PIPE,
            stdout=asyncio.subprocess.PIPE,
            stderr=asyncio.subprocess.PIPE,
        )
        wav_out, stderr_bytes = await asyncio.wait_for(proc.communicate(input=ts_bytes), timeout=12.0)
        if proc.returncode != 0 or len(wav_out) < 1000:
            err = (stderr_bytes or b"").decode("utf-8", errors="ignore").strip()
            if err:
                self.last_error = f"استخراج صدا: {err[:120]}"
            return b""
        return wav_out

    async def _dub_loop(self) -> None:
        seen_segments: set[str] = set()
        playlist_path = self.proxy_worker.output_dir / "index.m3u8"

        while not self._stop_event.is_set():
            try:
                self.proxy_worker.touch()
                if not self.proxy_worker.is_running():
                    await self.proxy_worker.start()
                    await asyncio.sleep(1.5)
                    continue

                if not self.pipeline.is_configured():
                    await asyncio.sleep(2.0)
                    continue

                all_segs = parse_hls_completed_segments(playlist_path)
                unseen = [s for s in all_segs if s not in seen_segments]

                # First chunk triggers immediately on 1 segment (~3s); afterwards batch 2 segments (~6s)
                min_needed = 1 if self.chunks_processed == 0 else 2
                if len(unseen) < min_needed:
                    await asyncio.sleep(0.8)
                    continue

                # Always pick the newest segments so CPU processing never falls behind live TV
                batch = unseen[-2:] if len(unseen) >= 2 else unseen[-1:]
                for s in unseen:
                    seen_segments.add(s)
                if len(seen_segments) > 200:
                    seen_segments = set(all_segs[-20:])

                ts_parts: list[bytes] = []
                for seg_name in batch:
                    seg_file = self.proxy_worker.output_dir / seg_name
                    if seg_file.exists():
                        try:
                            ts_parts.append(seg_file.read_bytes())
                        except OSError:
                            pass
                if not ts_parts:
                    await asyncio.sleep(0.6)
                    continue

                wav_bytes = await self._extract_wav_from_ts_bytes(b"".join(ts_parts))
                if not wav_bytes:
                    await asyncio.sleep(0.8)
                    continue

                self.tap_bytes_total += len(wav_bytes)
                rms = compute_wav_rms(wav_bytes)
                if rms < 35.0:
                    self.status = "listening"
                    self.status_detail = f"در حال گوش دادن به کانال (بخش بدون گفتار • {self.tap_bytes_total // 1024}KB)"
                    continue

                self.chunks_processed += 1
                if not self.pipeline.local_engine.is_whisper_loaded():
                    self.status_detail = (
                        "صدا دریافت شد ✓ • در حال دانلود و بارگذاری مدل Faster-Whisper روی CPU (فقط بار اول)…"
                    )
                else:
                    self.status_detail = f"در حال تشخیص گفتار و ترجمه بخش #{self.chunks_processed}…"

                original_text, translated_text = await self.pipeline.transcribe_and_translate(
                    wav_bytes, self.language
                )
                if not translated_text:
                    self.status = "listening"
                    self.status_detail = (
                        f"مدل آماده است ✓ • در حال شنیدن گفتار کانال (بخش #{self.chunks_processed} — موسیقی/سکوت)"
                    )
                    continue

                next_id = self._cue_seq + 1
                self.status_detail = f"ترجمه انجام شد؛ در حال ساخت صدای دوبله (#{next_id})…"

                audio_bytes = b""
                media_type = ""
                tts_used = ""
                tts_error = ""
                try:
                    audio_bytes, media_type, tts_used = await self.pipeline.synthesize_dub_audio(
                        translated_text,
                        self.language,
                        self.voice_gender,
                        self.voice_id,
                    )
                except Exception as tts_exc:
                    tts_error = str(tts_exc)[:180]

                self._cue_seq = next_id
                audio_url = ""
                if audio_bytes:
                    self.audio_clips[next_id] = (audio_bytes, media_type)
                    # Keep memory compact (last 24 clips)
                    while len(self.audio_clips) > 24:
                        oldest_key = next(iter(self.audio_clips))
                        self.audio_clips.pop(oldest_key, None)
                    audio_url = f"/api/channels/{self.channel_id}/dub/{self.language}/audio/{next_id}"
                    self.tts_chunks_produced += 1

                self.cues.append(
                    SubtitleCue(
                        id=next_id,
                        original_text=original_text,
                        translated_text=translated_text,
                        language=self.language,
                        timestamp_ms=int(time.time() * 1000),
                        audio_url=audio_url,
                        audio_mime=media_type,
                    )
                )
                if audio_bytes:
                    self.status = "dubbing"
                    self.last_error = ""
                    self.status_detail = (
                        f"دوبله زنده فعال ✓ (قطعه #{self.tts_chunks_produced} • "
                        f"{self.pipeline.active_stt_label()} + {tts_used})"
                    )
                else:
                    self.status = "subtitling"
                    self.last_error = tts_error
                    self.status_detail = f"زیرنویس زنده فعال (#{next_id}) • خطای صدا: {tts_error}"
            except asyncio.CancelledError:
                break
            except Exception as exc:
                self.status = "provider_error"
                self.last_error = str(exc)[:180]
                self.status_detail = f"خطای پردازش دوبله: {self.last_error}"
                await asyncio.sleep(2.0)

    async def stop(self) -> None:
        self._stop_event.set()
        if self.loop_task:
            self.loop_task.cancel()
        self.audio_clips.clear()
        self.status = "stopped"


class StreamManager:
    def __init__(self, hls_root: Path, models_dir: Path, idle_timeout_sec: int = 90, chunk_seconds: int = 4) -> None:
        self.hls_root = hls_root
        self.hls_root.mkdir(parents=True, exist_ok=True)
        self.idle_timeout_sec = idle_timeout_sec
        self.chunk_seconds = chunk_seconds
        self.pipeline = DubbingPipeline(models_dir)
        self.original_workers: dict[str, ProxyWorker] = {}
        self.dub_workers: dict[tuple[str, str], LiveDubWorker] = {}
        self.subtitle_workers: dict[str, SubtitleOnlyWorker] = {}
        self._cleanup_task: Optional[asyncio.Task] = None

    def start_background_reaper(self) -> None:
        if not self._cleanup_task or self._cleanup_task.done():
            self._cleanup_task = asyncio.create_task(self._reaper_loop())

    async def _reaper_loop(self) -> None:
        while True:
            await asyncio.sleep(20)
            now = time.time()
            for key, worker in list(self.dub_workers.items()):
                if now - worker.last_access > self.idle_timeout_sec:
                    await worker.stop()
                    self.dub_workers.pop(key, None)
            for ch_id, worker in list(self.original_workers.items()):
                if now - worker.last_access > self.idle_timeout_sec:
                    await worker.stop()
                    self.original_workers.pop(ch_id, None)
            for key, worker in list(self.subtitle_workers.items()):
                if now - worker.last_access > self.idle_timeout_sec:
                    await worker.stop()
                    self.subtitle_workers.pop(key, None)

    async def ensure_original_proxy(self, channel_id: str, source_url: str) -> Path:
        worker = self.original_workers.get(channel_id)
        if not worker or not worker.is_running():
            out_dir = self.hls_root / channel_id / "original"
            worker = ProxyWorker(channel_id=channel_id, source_url=source_url, output_dir=out_dir)
            self.original_workers[channel_id] = worker
            await worker.start()
        worker.touch()
        return worker.output_dir

    def get_running_dub_worker(self, channel_id: str, language: str) -> Optional[LiveDubWorker]:
        worker = self.dub_workers.get((channel_id, language))
        if worker and worker.is_running():
            worker.touch()
            return worker
        return None

    def get_dub_audio_clip(self, channel_id: str, language: str, cue_id: int) -> Optional[tuple[bytes, str]]:
        worker = self.dub_workers.get((channel_id, language))
        if not worker:
            return None
        worker.touch()
        return worker.audio_clips.get(cue_id)

    async def ensure_live_dub(
        self,
        channel_id: str,
        source_url: str,
        language: str,
        voice_gender: str = "male",
        original_volume: float = 0.15,
        voice_id: Optional[str] = None,
    ) -> LiveDubWorker:
        await self.ensure_original_proxy(channel_id, source_url)
        proxy_worker = self.original_workers[channel_id]

        key = (channel_id, language)
        worker = self.dub_workers.get(key)
        if worker is not None and worker.is_running():
            # Update voice & ducking preferences in-place with ZERO restart
            worker.voice_gender = voice_gender
            worker.voice_id = voice_id
            worker.original_volume = original_volume
            worker.proxy_worker = proxy_worker
            worker.touch()
            return worker

        if worker is not None:
            await worker.stop()

        worker = LiveDubWorker(
            channel_id=channel_id,
            source_url=source_url,
            language=language,
            voice_gender=voice_gender,
            voice_id=voice_id,
            original_volume=original_volume,
            proxy_worker=proxy_worker,
            pipeline=self.pipeline,
            chunk_seconds=self.chunk_seconds,
        )
        self.dub_workers[key] = worker
        await worker.start()
        worker.touch()
        return worker

    async def ensure_subtitle_only(self, source_url: str, language: str) -> SubtitleOnlyWorker:
        session_key = "sub_" + hashlib.sha1(f"{source_url}|{language}".encode("utf-8")).hexdigest()[:14]
        worker = self.subtitle_workers.get(session_key)
        if worker is None or not worker.is_running():
            worker = SubtitleOnlyWorker(
                session_key=session_key,
                source_url=source_url,
                language=language,
                pipeline=self.pipeline,
                chunk_seconds=self.chunk_seconds,
            )
            self.subtitle_workers[session_key] = worker
            await worker.start()
        worker.touch()
        return worker

    def active_dub_languages_for(self, channel_id: str) -> list[str]:
        return [lang for (cid, lang), w in self.dub_workers.items() if cid == channel_id and w.is_running()]

    def is_channel_active(self, channel_id: str) -> bool:
        orig = self.original_workers.get(channel_id)
        if orig and orig.is_running():
            return True
        return bool(self.active_dub_languages_for(channel_id))

    async def wait_for_playlist(self, playlist_file: Path, timeout_sec: float = 12.0) -> bool:
        deadline = time.time() + timeout_sec
        while time.time() < deadline:
            if playlist_file.exists() and playlist_file.stat().st_size > 20:
                return True
            await asyncio.sleep(0.35)
        return playlist_file.exists()

    async def stop_all(self) -> None:
        for w in list(self.dub_workers.values()):
            await w.stop()
        for w in list(self.original_workers.values()):
            await w.stop()
        for w in list(self.subtitle_workers.values()):
            await w.stop()
        self.original_workers.clear()
        self.dub_workers.clear()
        self.subtitle_workers.clear()
