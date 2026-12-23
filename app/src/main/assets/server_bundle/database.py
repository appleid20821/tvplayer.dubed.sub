import hashlib
import re
import sqlite3
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Optional

ATTR_RE = re.compile(r'([\w-]+)="([^"]*)"')


class IptvDatabase:
    def __init__(self, db_path: Path) -> None:
        self.db_path = db_path
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        self._init_schema()

    def _connect(self) -> sqlite3.Connection:
        conn = sqlite3.connect(self.db_path)
        conn.row_factory = sqlite3.Row
        return conn

    def _init_schema(self) -> None:
        with self._connect() as conn:
            conn.executescript(
                """
                CREATE TABLE IF NOT EXISTS settings (
                    key TEXT PRIMARY KEY,
                    value TEXT NOT NULL
                );

                CREATE TABLE IF NOT EXISTS playlists (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    source_url TEXT,
                    channel_count INTEGER NOT NULL DEFAULT 0,
                    updated_at TEXT NOT NULL
                );

                CREATE TABLE IF NOT EXISTS channels (
                    id TEXT PRIMARY KEY,
                    playlist_id TEXT,
                    name TEXT NOT NULL,
                    group_title TEXT NOT NULL DEFAULT 'عمومی',
                    logo_url TEXT,
                    country TEXT,
                    language TEXT,
                    source_url TEXT NOT NULL,
                    dubbing_enabled INTEGER NOT NULL DEFAULT 0,
                    preferred_voice TEXT NOT NULL DEFAULT 'fa_amir',
                    created_at TEXT NOT NULL,
                    FOREIGN KEY (playlist_id) REFERENCES playlists(id) ON DELETE CASCADE
                );

                CREATE TABLE IF NOT EXISTS users (
                    id TEXT PRIMARY KEY,
                    email TEXT NOT NULL UNIQUE,
                    display_name TEXT NOT NULL,
                    password_hash TEXT NOT NULL,
                    role TEXT NOT NULL DEFAULT 'user',
                    created_at TEXT NOT NULL
                );
                """
            )
            # Safe idempotent migration for pre-existing databases
            cols = {row["name"] for row in conn.execute("PRAGMA table_info(channels)").fetchall()}
            if "dubbing_enabled" not in cols:
                conn.execute("ALTER TABLE channels ADD COLUMN dubbing_enabled INTEGER NOT NULL DEFAULT 0")
            if "preferred_voice" not in cols:
                conn.execute("ALTER TABLE channels ADD COLUMN preferred_voice TEXT NOT NULL DEFAULT 'fa_amir'")

    def get_setting(self, key: str) -> Optional[str]:
        with self._connect() as conn:
            row = conn.execute("SELECT value FROM settings WHERE key = ?", (key,)).fetchone()
            return row["value"] if row else None

    def set_setting(self, key: str, value: str) -> None:
        with self._connect() as conn:
            conn.execute(
                "INSERT INTO settings (key, value) VALUES (?, ?) "
                "ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                (key, value),
            )

    def set_setting_if_absent(self, key: str, value: str) -> bool:
        with self._connect() as conn:
            cur = conn.execute(
                "INSERT OR IGNORE INTO settings (key, value) VALUES (?, ?)",
                (key, value),
            )
            return cur.rowcount == 1

    def list_channels(self) -> list[dict[str, Any]]:
        with self._connect() as conn:
            rows = conn.execute(
                "SELECT id, playlist_id, name, group_title, logo_url, country, language, source_url, "
                "dubbing_enabled, preferred_voice, created_at "
                "FROM channels ORDER BY dubbing_enabled DESC, group_title ASC, name ASC"
            ).fetchall()
            return [dict(r) for r in rows]

    def get_channel(self, channel_id: str) -> Optional[dict[str, Any]]:
        with self._connect() as conn:
            row = conn.execute(
                "SELECT id, playlist_id, name, group_title, logo_url, country, language, source_url, "
                "dubbing_enabled, preferred_voice, created_at "
                "FROM channels WHERE id = ?",
                (channel_id,),
            ).fetchone()
            return dict(row) if row else None

    def count_channels(self) -> int:
        with self._connect() as conn:
            row = conn.execute("SELECT COUNT(*) AS cnt FROM channels").fetchone()
            return int(row["cnt"]) if row else 0

    def count_dubbing_channels(self) -> int:
        with self._connect() as conn:
            row = conn.execute("SELECT COUNT(*) AS cnt FROM channels WHERE dubbing_enabled = 1").fetchone()
            return int(row["cnt"]) if row else 0

    def set_channel_dubbing(
        self,
        channel_id: str,
        enabled: bool,
        preferred_voice: Optional[str] = None,
    ) -> bool:
        with self._connect() as conn:
            if preferred_voice:
                cur = conn.execute(
                    "UPDATE channels SET dubbing_enabled = ?, preferred_voice = ? WHERE id = ?",
                    (1 if enabled else 0, preferred_voice.strip()[:40], channel_id),
                )
            else:
                cur = conn.execute(
                    "UPDATE channels SET dubbing_enabled = ? WHERE id = ?",
                    (1 if enabled else 0, channel_id),
                )
            return cur.rowcount > 0

    def upsert_channel(
        self,
        name: str,
        source_url: str,
        group_title: str = "عمومی",
        logo_url: Optional[str] = None,
        country: Optional[str] = None,
        language: Optional[str] = None,
        playlist_id: Optional[str] = None,
        custom_id: Optional[str] = None,
        dubbing_enabled: bool = False,
        preferred_voice: str = "fa_amir",
    ) -> str:
        ch_id = custom_id or self._make_channel_id(name, source_url)
        now = datetime.now(timezone.utc).isoformat()
        with self._connect() as conn:
            conn.execute(
                """
                INSERT INTO channels (id, playlist_id, name, group_title, logo_url, country, language, source_url, dubbing_enabled, preferred_voice, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    playlist_id = excluded.playlist_id,
                    name = excluded.name,
                    group_title = excluded.group_title,
                    logo_url = excluded.logo_url,
                    country = excluded.country,
                    language = excluded.language,
                    source_url = excluded.source_url,
                    dubbing_enabled = excluded.dubbing_enabled,
                    preferred_voice = excluded.preferred_voice
                """,
                (
                    ch_id,
                    playlist_id,
                    name,
                    group_title or "عمومی",
                    logo_url,
                    country,
                    language,
                    source_url,
                    1 if dubbing_enabled else 0,
                    preferred_voice or "fa_amir",
                    now,
                ),
            )
        return ch_id

    def delete_channel(self, channel_id: str) -> bool:
        with self._connect() as conn:
            cur = conn.execute("DELETE FROM channels WHERE id = ?", (channel_id,))
            return cur.rowcount > 0

    def list_playlists(self) -> list[dict[str, Any]]:
        with self._connect() as conn:
            rows = conn.execute(
                "SELECT id, name, source_url, channel_count, updated_at FROM playlists ORDER BY updated_at DESC"
            ).fetchall()
            return [dict(r) for r in rows]

    def save_playlist_channels(
        self,
        playlist_name: str,
        source_url: Optional[str],
        parsed_channels: list[dict[str, Any]],
    ) -> tuple[str, int]:
        pl_seed = source_url or playlist_name
        playlist_id = "pl_" + hashlib.sha1(pl_seed.encode("utf-8")).hexdigest()[:10]
        now = datetime.now(timezone.utc).isoformat()
        with self._connect() as conn:
            conn.execute(
                """
                INSERT INTO playlists (id, name, source_url, channel_count, updated_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    name = excluded.name,
                    source_url = excluded.source_url,
                    channel_count = excluded.channel_count,
                    updated_at = excluded.updated_at
                """,
                (playlist_id, playlist_name, source_url, len(parsed_channels), now),
            )
            conn.execute("DELETE FROM channels WHERE playlist_id = ?", (playlist_id,))
            rows = [
                (
                    self._make_channel_id(ch["name"], ch["source_url"]),
                    playlist_id,
                    ch["name"],
                    ch["group_title"] or "عمومی",
                    ch.get("logo_url"),
                    ch.get("country"),
                    ch.get("language"),
                    ch["source_url"],
                    now,
                )
                for ch in parsed_channels
            ]
            conn.executemany(
                """
                INSERT INTO channels (id, playlist_id, name, group_title, logo_url, country, language, source_url, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(id) DO UPDATE SET
                    playlist_id = excluded.playlist_id,
                    name = excluded.name,
                    group_title = excluded.group_title,
                    logo_url = excluded.logo_url,
                    country = excluded.country,
                    language = excluded.language,
                    source_url = excluded.source_url
                """,
                rows,
            )
        return playlist_id, len(parsed_channels)

    def delete_playlist(self, playlist_id: str) -> bool:
        with self._connect() as conn:
            conn.execute("DELETE FROM channels WHERE playlist_id = ?", (playlist_id,))
            cur = conn.execute("DELETE FROM playlists WHERE id = ?", (playlist_id,))
            return cur.rowcount > 0

    def get_user_by_email(self, email: str) -> Optional[dict[str, Any]]:
        clean = email.strip().lower()
        with self._connect() as conn:
            row = conn.execute(
                "SELECT id, email, display_name, password_hash, role, created_at FROM users WHERE email = ?",
                (clean,),
            ).fetchone()
            return dict(row) if row else None

    def create_user(
        self,
        email: str,
        display_name: str,
        password_hash: str,
        role: str = "user",
    ) -> Optional[dict[str, Any]]:
        clean = email.strip().lower()
        uid = "usr_" + hashlib.sha1(clean.encode("utf-8")).hexdigest()[:12]
        now = datetime.now(timezone.utc).isoformat()
        with self._connect() as conn:
            cur = conn.execute(
                """
                INSERT OR IGNORE INTO users (id, email, display_name, password_hash, role, created_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                (uid, clean, display_name.strip() or clean.split("@")[0], password_hash, role, now),
            )
            if cur.rowcount != 1:
                return None
        return {
            "id": uid,
            "email": clean,
            "display_name": display_name.strip() or clean.split("@")[0],
            "role": role,
            "created_at": now,
        }

    def count_users(self) -> int:
        with self._connect() as conn:
            row = conn.execute("SELECT COUNT(*) AS cnt FROM users").fetchone()
            return int(row["cnt"]) if row else 0

    @staticmethod
    def _make_channel_id(name: str, url: str) -> str:
        digest = hashlib.sha1(f"{name}|{url}".encode("utf-8")).hexdigest()[:12]
        return f"ch_{digest}"


def parse_m3u_text(content: str) -> list[dict[str, Any]]:
    lines = [line.strip() for line in content.splitlines() if line.strip()]
    channels: list[dict[str, Any]] = []
    pending: dict[str, Any] = {}

    for line in lines:
        if line.upper().startswith("#EXTINF:"):
            attrs = {m.group(1).lower(): m.group(2).strip() for m in ATTR_RE.finditer(line)}
            comma_idx = line.rfind(",")
            title = line[comma_idx + 1 :].strip() if comma_idx >= 0 else ""
            logo = attrs.get("tvg-logo", "")
            if logo and not (logo.startswith("http://") or logo.startswith("https://")):
                logo = ""
            pending = {
                "name": title or attrs.get("tvg-name") or f"کانال {len(channels) + 1}",
                "group_title": attrs.get("group-title") or "عمومی",
                "logo_url": logo or None,
                "country": attrs.get("tvg-country") or None,
                "language": attrs.get("tvg-language") or None,
            }
        elif line.startswith("#"):
            continue
        elif line.lower().startswith("http://") or line.lower().startswith("https://"):
            channels.append(
                {
                    "name": pending.get("name") or f"کانال {len(channels) + 1}",
                    "group_title": pending.get("group_title") or "عمومی",
                    "logo_url": pending.get("logo_url"),
                    "country": pending.get("country"),
                    "language": pending.get("language"),
                    "source_url": line,
                }
            )
            pending = {}

    return channels
