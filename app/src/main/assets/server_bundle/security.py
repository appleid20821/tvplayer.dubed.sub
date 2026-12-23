import hashlib
import hmac
import ipaddress
import os
import re
import secrets
import socket
import time
from pathlib import Path
from typing import Optional
from urllib.parse import urlparse

from fastapi import Header, HTTPException, status

ALLOWED_LANG_CODES = {"fa", "en", "ar", "tr", "de", "fr"}
SAFE_ID_RE = re.compile(r"^[a-zA-Z0-9_-]{1,64}$")
SAFE_HLS_FILE_RE = re.compile(r"^[a-zA-Z0-9_.-]{1,80}\.(m3u8|ts|m4s|mp4|vtt)$")


def validate_safe_id(value: str, label: str = "id") -> str:
    if not SAFE_ID_RE.match(value):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Invalid {label} format",
        )
    return value


def validate_lang_code(lang: str) -> str:
    clean = lang.strip().lower()
    if clean not in ALLOWED_LANG_CODES:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"Unsupported language code: {lang}",
        )
    return clean


def validate_hls_filename(filename: str) -> str:
    if not SAFE_HLS_FILE_RE.match(filename) or ".." in filename or "/" in filename or "\\" in filename:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Invalid stream segment filename",
        )
    return filename


def safe_resolve_in_dir(base_dir: Path, *parts: str) -> Path:
    base_resolved = base_dir.resolve()
    candidate = (base_resolved.joinpath(*parts)).resolve()
    try:
        candidate.relative_to(base_resolved)
    except ValueError as exc:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="Access outside stream storage is forbidden",
        ) from exc
    return candidate


def _is_blocked_ip(ip_str: str) -> bool:
    try:
        ip = ipaddress.ip_address(ip_str)
    except ValueError:
        return True
    return (
        ip.is_private
        or ip.is_loopback
        or ip.is_link_local
        or ip.is_multicast
        or ip.is_reserved
        or ip.is_unspecified
    )


def validate_upstream_url_syntax(raw_url: str, allow_private: bool = False) -> str:
    """Fast zero-DNS validation suitable for bulk M3U playlist imports (10,000+ channels)."""
    url = raw_url.strip()
    parsed = urlparse(url)
    if parsed.scheme not in ("http", "https"):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="Only http:// and https:// stream/M3U URLs are permitted",
        )
    hostname = parsed.hostname
    if not hostname:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="URL hostname is missing",
        )
    lower_host = hostname.lower()
    if not allow_private:
        if lower_host in ("localhost", "localhost.localdomain", "metadata.google.internal") or lower_host.endswith(".local"):
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="Loopback and metadata hostnames are not permitted",
            )
        try:
            ipaddress.ip_address(lower_host)
            if _is_blocked_ip(lower_host):
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail="Private, loopback, or link-local IP targets are blocked",
                )
        except ValueError:
            pass
    return url


def validate_upstream_url(raw_url: str, allow_private: bool = False) -> str:
    """Full SSRF validation with DNS resolution — executed right before outbound HTTP or FFmpeg fetch."""
    url = validate_upstream_url_syntax(raw_url, allow_private=allow_private)
    parsed = urlparse(url)
    hostname = parsed.hostname or ""
    if not allow_private:
        try:
            infos = socket.getaddrinfo(hostname, parsed.port or (443 if parsed.scheme == "https" else 80))
        except socket.gaierror as exc:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail=f"Unable to resolve hostname: {hostname}",
            ) from exc
        for info in infos:
            ip_addr = info[4][0]
            if _is_blocked_ip(ip_addr):
                raise HTTPException(
                    status_code=status.HTTP_400_BAD_REQUEST,
                    detail="Private, loopback, or link-local IP targets are blocked",
                )
    return url


def hash_password_scrypt(password: str) -> str:
    salt = secrets.token_bytes(16)
    derived = hashlib.scrypt(password.encode("utf-8"), salt=salt, n=16384, r=8, p=1, dklen=32)
    return f"scrypt${salt.hex()}${derived.hex()}"


def verify_password_scrypt(password: str, stored_hash: str) -> bool:
    try:
        scheme, salt_hex, digest_hex = stored_hash.split("$", 2)
        if scheme != "scrypt":
            return False
        salt = bytes.fromhex(salt_hex)
        expected = bytes.fromhex(digest_hex)
        actual = hashlib.scrypt(password.encode("utf-8"), salt=salt, n=16384, r=8, p=1, dklen=32)
        return hmac.compare_digest(actual, expected)
    except Exception:
        return False


class AdminAuthManager:
    """Server-side Bearer session manager supporting both User/Admin accounts and Admin passcode."""

    def __init__(self, db) -> None:
        self.db = db
        self._sessions: dict[str, dict] = {}
        self.session_ttl_sec = 60 * 60 * 24 * 7  # 7 days

    def owner_admin_email(self) -> str:
        return os.getenv("OWNER_ADMIN_EMAIL", "appleid20821@gmail.com").strip().lower()

    def env_passcode(self) -> str:
        return os.getenv("ADMIN_PASSCODE", "").strip()

    def is_claimed_or_configured(self) -> bool:
        if self.env_passcode():
            return True
        if self.db.get_setting("admin_password_hash"):
            return True
        return self.db.get_user_by_email(self.owner_admin_email()) is not None

    def claim_initial_password(self, password: str) -> str:
        if len(password) < 8:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="رمز عبور باید حداقل ۸ کاراکتر باشد",
            )
        if self.is_claimed_or_configured():
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="رمز مدیریت قبلاً ثبت شده است",
            )
        pw_hash = hash_password_scrypt(password)
        claimed = self.db.set_setting_if_absent("admin_password_hash", pw_hash)
        if not claimed:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="رمز مدیریت قبلاً ثبت شده است",
            )
        owner_email = self.owner_admin_email()
        self.db.create_user(owner_email, "مدیر سیستم", pw_hash, role="admin")
        return self._issue_token(email=owner_email, display_name="مدیر سیستم", role="admin")

    def login(self, password: str) -> str:
        env_pw = self.env_passcode()
        owner_email = self.owner_admin_email()
        if env_pw:
            if not hmac.compare_digest(password.encode("utf-8"), env_pw.encode("utf-8")):
                raise HTTPException(
                    status_code=status.HTTP_401_UNAUTHORIZED,
                    detail="رمز عبور مدیریت اشتباه است",
                )
            return self._issue_token(email=owner_email, display_name="مدیر سیستم", role="admin")

        stored_hash = self.db.get_setting("admin_password_hash")
        owner_user = self.db.get_user_by_email(owner_email)
        if not stored_hash and owner_user:
            stored_hash = owner_user["password_hash"]
        if not stored_hash:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="ابتدا رمز مدیریت را در بخش راه‌اندازی اولیه ثبت کنید",
            )
        if not verify_password_scrypt(password, stored_hash):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="رمز عبور مدیریت اشتباه است",
            )
        return self._issue_token(email=owner_email, display_name="مدیر سیستم", role="admin")

    def register_user(self, email: str, password: str, display_name: str) -> tuple[str, dict]:
        clean_email = email.strip().lower()
        if "@" not in clean_email or "." not in clean_email.split("@")[-1]:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="ایمیل معتبر نیست")
        if len(password) < 8:
            raise HTTPException(status_code=status.HTTP_400_BAD_REQUEST, detail="رمز عبور باید حداقل ۸ کاراکتر باشد")

        role = "admin" if clean_email == self.owner_admin_email() else "user"
        pw_hash = hash_password_scrypt(password)
        created = self.db.create_user(clean_email, display_name, pw_hash, role=role)
        if not created:
            raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="این ایمیل قبلاً ثبت شده است")
        if role == "admin":
            self.db.set_setting_if_absent("admin_password_hash", pw_hash)
        token = self._issue_token(email=created["email"], display_name=created["display_name"], role=role)
        return token, created

    def login_user(self, email: str, password: str) -> tuple[str, dict]:
        clean_email = email.strip().lower()
        user = self.db.get_user_by_email(clean_email)
        if not user:
            # Allow env passcode login for owner email even before explicit registration
            if clean_email == self.owner_admin_email() and self.env_passcode():
                if hmac.compare_digest(password.encode("utf-8"), self.env_passcode().encode("utf-8")):
                    token = self._issue_token(email=clean_email, display_name="مدیر سیستم", role="admin")
                    return token, {"id": "owner", "email": clean_email, "display_name": "مدیر سیستم", "role": "admin"}
            raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="ایمیل یا رمز عبور اشتباه است")

        if not verify_password_scrypt(password, user["password_hash"]):
            raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="ایمیل یا رمز عبور اشتباه است")

        role = "admin" if clean_email == self.owner_admin_email() else user["role"]
        token = self._issue_token(email=user["email"], display_name=user["display_name"], role=role)
        return token, {
            "id": user["id"],
            "email": user["email"],
            "display_name": user["display_name"],
            "role": role,
        }

    def _issue_token(self, email: str, display_name: str, role: str) -> str:
        self._purge_expired()
        token = secrets.token_urlsafe(32)
        self._sessions[token] = {
            "exp": time.time() + self.session_ttl_sec,
            "email": email,
            "display_name": display_name,
            "role": role,
        }
        return token

    def _purge_expired(self) -> None:
        now = time.time()
        expired = [t for t, sess in self._sessions.items() if sess["exp"] <= now]
        for t in expired:
            self._sessions.pop(t, None)

    def verify_session(self, authorization: Optional[str]) -> dict:
        if not authorization or not authorization.startswith("Bearer "):
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="نیاز به ورود به حساب کاربری دارید",
            )
        token = authorization.removeprefix("Bearer ").strip()
        self._purge_expired()
        sess = self._sessions.get(token)
        if not sess or sess["exp"] <= time.time():
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="نشست شما منقضی شده است",
            )
        return sess

    def verify_bearer(self, authorization: Optional[str]) -> str:
        sess = self.verify_session(authorization)
        if sess.get("role") != "admin":
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail="این بخش فقط برای مدیر سیستم مجاز است",
            )
        return authorization.removeprefix("Bearer ").strip()


def make_admin_dependency(auth_manager: AdminAuthManager):
    async def require_admin(authorization: Optional[str] = Header(default=None)) -> str:
        return auth_manager.verify_bearer(authorization)

    return require_admin

