# DubStream — Linux IPTV Proxy, Live AI Dubbing & Web Portal (Zero GPU)

این پوشه یک وب‌سایت کامل IPTV + سرور پراکسی FFmpeg (بدون نیاز به کارت گرافیک) + موتور دوبله و زیرنویس زنده + صفحه دانلود مستقیم اپلیکیشن اندروید است.

## ویژگی‌ها
- **پراکسی کامل استریم بدون GPU:** ویدیو با `-c:v copy` دست‌نخورده و با کمترین مصرف CPU به صورت HLS به کاربران وب و اندروید ارسال می‌شود.
- **اشتراک استریم (Fan-out):** اگر چند کاربر هم‌زمان یک کانال را ببینند، سرور فقط یک بار به منبع اصلی وصل می‌شود و یک بار دوبله را تولید می‌کند (مناسب پهنای باند 300 Mbps نامحدود).
- **دوبله و زیرنویس زنده بدون GPU:** تبدیل گفتار و ترجمه از طریق API ابری (`Gemini` یا `OpenAI` یا `Deepgram`) و تولید صدای فارسی/چندزبانه با `Edge-TTS` رایگان.
- **صفحه دانلود مستقیم اپلیکیشن اندروید:** پس از ساخت فایل APK از پروژه اندروید، کافی است آن را از «پنل مدیریت» سایت آپلود کنید تا کاربران مستقیم از وب‌سایت شما دانلود کنند.

## نصب سریع با Docker (پیشنهادی)
```bash
cd linux-server
cp .env.example .env
# در فایل .env کلید GEMINI_API_KEY یا OPENAI_API_KEY را وارد کنید
docker compose up -d --build
```

## نصب مستقیم روی Ubuntu / Debian (بدون Docker)
```bash
cd linux-server
chmod +x install.sh
./install.sh
```

سپس سایت روی پورت `8080` در دسترس است (`http://SERVER_IP:8080`).

## راه‌اندازی Nginx + SSL (پیشنهادی برای دامنه)
```nginx
server {
    server_name tv.yourdomain.com;
    client_max_body_size 250M;

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
        proxy_buffering off;
    }
}
```
پس از تنظیم دامنه با Certbot (`sudo certbot --nginx -d tv.yourdomain.com`)، وارد سایت شوید، از **پنل مدیریت** رمز مدیریت را ثبت کنید، لیست M3U خود را وارد کنید و فایل `DubStream.apk` را آپلود نمایید.
