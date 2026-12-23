(() => {
  const state = {
    channels: [],
    categories: ["همه"],
    selectedCategory: "همه",
    searchQuery: "",
    activeChannel: null,
    loadedStreamUrl: "",
    audioMode: "original",
    hlsInstance: null,
    subtitleTimer: null,
    lastQueuedCueId: 0,
    dubAudioQueue: [],
    isPlayingDubAudio: false,
    // Admin session token kept strictly in JS memory (never localStorage)
    adminToken: null,
    adminConfigured: true,
    health: null,
    channelLimit: 100,
    adminLimit: 80,
  };

  const els = {
    navButtons: document.querySelectorAll(".nav-btn"),
    views: document.querySelectorAll(".view"),
    serverHealthPill: document.getElementById("serverHealthPill"),
    video: document.getElementById("videoPlayer"),
    dubAudio: document.getElementById("dubAudioPlayer"),
    overlay: document.getElementById("playerOverlay"),
    subtitleBox: document.getElementById("liveSubtitleBox"),
    activeTitle: document.getElementById("activeChannelTitle"),
    activeMeta: document.getElementById("activeChannelMeta"),
    streamModeBadge: document.getElementById("streamModeBadge"),
    btnModeOriginal: document.getElementById("btnModeOriginal"),
    btnModeDub: document.getElementById("btnModeDub"),
    dubLanguageSelect: document.getElementById("dubLanguageSelect"),
    dubVoiceSelect: document.getElementById("dubVoiceSelect"),
    duckingSlider: document.getElementById("duckingSlider"),
    duckingValue: document.getElementById("duckingValue"),
    subtitleToggle: document.getElementById("subtitleToggle"),
    btnTestDubVoice: document.getElementById("btnTestDubVoice"),
    dubStatusText: document.getElementById("dubStatusText"),
    channelSearch: document.getElementById("channelSearch"),
    categoryChips: document.getElementById("categoryChips"),
    channelsList: document.getElementById("channelsList"),
    currentOriginCode: document.getElementById("currentOriginCode"),
    copyOriginBtn: document.getElementById("copyOriginBtn"),
    apkDownloadBtn: document.getElementById("apkDownloadBtn"),
    apkMetaInfo: document.getElementById("apkMetaInfo"),
    adminAuthCard: document.getElementById("adminAuthCard"),
    adminAuthTitle: document.getElementById("adminAuthTitle"),
    adminAuthHint: document.getElementById("adminAuthHint"),
    adminAuthForm: document.getElementById("adminAuthForm"),
    adminPasswordInput: document.getElementById("adminPasswordInput"),
    adminAuthSubmit: document.getElementById("adminAuthSubmit"),
    adminAuthMessage: document.getElementById("adminAuthMessage"),
    adminDashboard: document.getElementById("adminDashboard"),
    importM3uForm: document.getElementById("importM3uForm"),
    importM3uStatus: document.getElementById("importM3uStatus"),
    addChannelForm: document.getElementById("addChannelForm"),
    addChannelStatus: document.getElementById("addChannelStatus"),
    uploadApkForm: document.getElementById("uploadApkForm"),
    uploadApkStatus: document.getElementById("uploadApkStatus"),
    adminStatsBox: document.getElementById("adminStatsBox"),
    stopAllStreamsBtn: document.getElementById("stopAllStreamsBtn"),
    adminLogoutBtn: document.getElementById("adminLogoutBtn"),
    adminControlStatus: document.getElementById("adminControlStatus"),
    dubManagerCounter: document.getElementById("dubManagerCounter"),
    adminChannelSearch: document.getElementById("adminChannelSearch"),
    adminOnlyDubToggle: document.getElementById("adminOnlyDubToggle"),
    adminChannelsManagerList: document.getElementById("adminChannelsManagerList"),
    adminChannelsManagerStatus: document.getElementById("adminChannelsManagerStatus"),
  };

  function isSafeHttpUrl(url) {
    if (!url || typeof url !== "string") return false;
    try {
      const parsed = new URL(url, window.location.origin);
      return parsed.protocol === "http:" || parsed.protocol === "https:";
    } catch {
      return false;
    }
  }

  function switchView(viewName) {
    els.navButtons.forEach((b) => b.classList.toggle("active", b.dataset.view === viewName));
    els.views.forEach((v) => v.classList.toggle("active", v.id === `view-${viewName}`));
    if (viewName === "admin") {
      refreshAdminStatus();
    }
    if (viewName === "download") {
      refreshApkInfo();
    }
  }

  els.navButtons.forEach((btn) => {
    btn.addEventListener("click", () => switchView(btn.dataset.view));
  });

  async function apiFetch(path, options = {}) {
    const headers = Object.assign({}, options.headers || {});
    if (state.adminToken) {
      headers["Authorization"] = `Bearer ${state.adminToken}`;
    }
    const resp = await fetch(path, Object.assign({}, options, { headers }));
    const data = await resp.json().catch(() => ({}));
    if (!resp.ok) {
      throw new Error(data.detail || `خطای سرور (${resp.status})`);
    }
    return data;
  }

  async function refreshHealth() {
    try {
      const h = await apiFetch("/api/health");
      state.health = h;
      els.serverHealthPill.textContent =
        `آنلاین v${h.version || "1.3"} • ${h.total_channels} کانال • ${h.active_proxy_streams} پراکسی • ${h.active_dub_sessions} دوبله`;
      renderAdminStats(h);
    } catch {
      els.serverHealthPill.textContent = "خطای اتصال به سرور";
    }
  }

  async function refreshChannels() {
    try {
      const data = await apiFetch("/api/channels");
      state.channels = data.channels || [];
      state.categories = ["همه", "دوبله همزمان", ...(data.categories || [])];
      renderCategories();
      renderChannels();
      renderAdminChannelsManager();
    } catch (err) {
      els.channelsList.textContent = err.message;
    }
  }

  function renderCategories() {
    els.categoryChips.textContent = "";
    state.categories.forEach((cat) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = `chip${cat === state.selectedCategory ? " active" : ""}`;
      btn.textContent = cat;
      btn.addEventListener("click", () => {
        state.selectedCategory = cat;
        state.channelLimit = 100;
        renderCategories();
        renderChannels();
      });
      els.categoryChips.appendChild(btn);
    });
  }

  function renderChannels() {
    els.channelsList.textContent = "";
    const q = state.searchQuery.trim().toLowerCase();
    const filtered = state.channels.filter((ch) => {
      const catOk =
        state.selectedCategory === "همه" ||
        (state.selectedCategory === "دوبله همزمان" && Boolean(ch.dubbing_enabled)) ||
        ch.group === state.selectedCategory;
      const qOk =
        !q ||
        ch.name.toLowerCase().includes(q) ||
        (ch.group || "").toLowerCase().includes(q);
      return catOk && qOk;
    });

    if (filtered.length === 0) {
      const empty = document.createElement("p");
      empty.className = "muted";
      empty.textContent =
        state.channels.length === 0
          ? "هنوز کانالی اضافه نشده است. از تب «پنل مدیریت» لیست M3U خود را وارد کنید."
          : "کانالی با این فیلتر پیدا نشد.";
      els.channelsList.appendChild(empty);
      return;
    }

    const visible = filtered.slice(0, state.channelLimit);
    visible.forEach((ch) => {
      const row = document.createElement("div");
      row.className = `channel-row${state.activeChannel && state.activeChannel.id === ch.id ? " active" : ""}`;
      row.addEventListener("click", () => selectChannel(ch));

      const logoWrap = document.createElement("div");
      logoWrap.className = "channel-logo";
      if (isSafeHttpUrl(ch.logo_url)) {
        const img = document.createElement("img");
        img.src = ch.logo_url;
        img.alt = ch.name;
        img.loading = "lazy";
        logoWrap.appendChild(img);
      } else {
        logoWrap.textContent = "TV";
      }

      const meta = document.createElement("div");
      meta.className = "channel-meta";

      const title = document.createElement("div");
      title.className = "channel-name";
      title.textContent = ch.name;

      const sub = document.createElement("div");
      sub.className = "channel-group";
      sub.textContent = ch.dubbing_enabled
        ? `${ch.group} • دوبله همزمان لوکال`
        : `${ch.group} • پراکسی صدای اصلی`;

      meta.appendChild(title);
      meta.appendChild(sub);
      row.appendChild(logoWrap);
      row.appendChild(meta);
      els.channelsList.appendChild(row);
    });

    if (filtered.length > visible.length) {
      const moreBtn = document.createElement("button");
      moreBtn.type = "button";
      moreBtn.className = "btn-secondary";
      moreBtn.textContent = `نمایش ۱۰۰ کانال بعدی (${visible.length} از ${filtered.length})`;
      moreBtn.addEventListener("click", () => {
        state.channelLimit += 100;
        renderChannels();
      });
      els.channelsList.appendChild(moreBtn);
    }
  }

  function loadHlsStream(url, forceReload = false) {
    if (!forceReload && state.loadedStreamUrl === url && state.hlsInstance) {
      els.video.play().catch(() => {});
      return;
    }
    state.loadedStreamUrl = url;
    if (state.hlsInstance) {
      state.hlsInstance.destroy();
      state.hlsInstance = null;
    }
    els.overlay.classList.add("hidden");

    if (window.Hls && window.Hls.isSupported()) {
      const hls = new window.Hls({
        lowLatencyMode: false,
        liveSyncDurationCount: 3,
        maxBufferLength: 20,
      });
      hls.loadSource(url);
      hls.attachMedia(els.video);
      hls.on(window.Hls.Events.MANIFEST_PARSED, () => {
        els.video.play().catch(() => {});
      });
      hls.on(window.Hls.Events.ERROR, (_evt, data) => {
        if (data.fatal) {
          els.dubStatusText.textContent = "در حال اتصال مجدد به استریم پراکسی…";
          if (data.type === window.Hls.ErrorTypes.NETWORK_ERROR) {
            setTimeout(() => hls.startLoad(), 2000);
          }
        }
      });
      state.hlsInstance = hls;
    } else if (els.video.canPlayType("application/vnd.apple.mpegurl")) {
      els.video.src = url;
      els.video.play().catch(() => {});
    }
  }

  function unlockDubAudio() {
    if (!els.dubAudio) return;
    // Play a tiny silent WAV data URI inside the click gesture so browser allows subsequent dub audio
    try {
      els.dubAudio.volume = 1.0;
      els.dubAudio.src =
        "data:audio/wav;base64,UklGRigAAABXQVZFZm10IBIAAAABAAEARKwAAIhYAQACABAAAABkYXRhAgAAAAEA";
      els.dubAudio.play().catch(() => {});
    } catch {
      // Ignore unlock failures
    }
  }

  function stopDubAudio() {
    state.dubAudioQueue = [];
    state.isPlayingDubAudio = false;
    state.lastQueuedCueId = 0;
    if (els.dubAudio) {
      els.dubAudio.onended = null;
      els.dubAudio.onerror = null;
      els.dubAudio.pause();
      els.dubAudio.removeAttribute("src");
    }
  }

  function drainDubAudioQueue() {
    if (state.audioMode !== "dub" || state.isPlayingDubAudio || state.dubAudioQueue.length === 0 || !els.dubAudio) {
      return;
    }
    const nextItem = state.dubAudioQueue.shift();
    state.isPlayingDubAudio = true;

    if (els.subtitleToggle.checked && nextItem.text) {
      els.subtitleBox.textContent = nextItem.text;
      els.subtitleBox.classList.remove("hidden");
    }

    const advance = () => {
      state.isPlayingDubAudio = false;
      drainDubAudioQueue();
    };

    els.dubAudio.onended = advance;
    els.dubAudio.onerror = advance;
    els.dubAudio.volume = 1.0;
    els.dubAudio.src = nextItem.url;
    els.dubAudio.play().catch(() => {
      els.dubStatusText.textContent = "مرورگر پخش خودکار صدای دوبله را مسدود کرد — یک‌بار روی صفحه کلیک کنید.";
      state.isPlayingDubAudio = false;
    });
  }

  function stopSubtitlePolling() {
    if (state.subtitleTimer) {
      clearInterval(state.subtitleTimer);
      state.subtitleTimer = null;
    }
    stopDubAudio();
    els.subtitleBox.classList.add("hidden");
    els.subtitleBox.textContent = "";
  }

  function startSubtitlePolling(channelId, lang) {
    stopSubtitlePolling();
    const pollOnce = async () => {
      if (state.audioMode !== "dub") return;
      try {
        const res = await apiFetch(
          `/api/channels/${encodeURIComponent(channelId)}/subtitles?lang=${encodeURIComponent(lang)}`
        );
        const parts = [];
        if (res.status_detail) parts.push(res.status_detail);
        if (typeof res.tap_kb === "number") {
          parts.push(`صدای ورودی: ${res.tap_kb}KB`);
        }
        if (typeof res.tts_chunks === "number" && res.tts_chunks > 0) {
          parts.push(`دوبله‌شده: ${res.tts_chunks}`);
        }
        if (res.last_error) {
          parts.push(`خطا: ${res.last_error}`);
        }
        if (parts.length > 0) {
          els.dubStatusText.textContent = parts.join(" • ");
        }

        const cues = res.cues || [];
        if (cues.length > 0) {
          // On initial attach to an already-running worker, only play from the latest cue onward
          if (state.lastQueuedCueId === 0 && cues.length > 1) {
            state.lastQueuedCueId = cues[cues.length - 2].id;
          }
          for (const cue of cues) {
            if (cue.id > state.lastQueuedCueId) {
              state.lastQueuedCueId = cue.id;
              const text = cue.translated_text || cue.original_text || "";
              if (cue.audio_url) {
                state.dubAudioQueue.push({ id: cue.id, url: cue.audio_url, text });
                while (state.dubAudioQueue.length > 3) {
                  state.dubAudioQueue.shift();
                }
              } else if (els.subtitleToggle.checked && text) {
                els.subtitleBox.textContent = text;
                els.subtitleBox.classList.remove("hidden");
              }
            }
          }
          drainDubAudioQueue();
        }
        if (!els.subtitleToggle.checked) {
          els.subtitleBox.classList.add("hidden");
        }
      } catch {
        // Ignore transient polling errors
      }
    };
    pollOnce();
    state.subtitleTimer = setInterval(pollOnce, 1500);
  }

  async function selectChannel(ch) {
    state.activeChannel = ch;
    els.activeTitle.textContent = ch.name;
    els.activeMeta.textContent = `دسته: ${ch.group} • پراکسی مستقیم از سرور شما`;
    renderChannels();
    await applyPlaybackMode(state.audioMode);
  }

  async function applyPlaybackMode(mode) {
    state.audioMode = mode;
    els.btnModeOriginal.classList.toggle("active", mode === "original");
    els.btnModeDub.classList.toggle("active", mode === "dub");

    if (!state.activeChannel) return;

    if (mode === "original") {
      stopSubtitlePolling();
      els.video.volume = 1.0;
      els.streamModeBadge.textContent = "ORIGINAL PROXY";
      els.streamModeBadge.className = "badge badge-cyan";
      els.dubStatusText.textContent = "پخش صدای اصلی از سرور پراکسی (بدون رمزگذاری مجدد ویدیو)";
      loadHlsStream(state.activeChannel.proxy_original_url);
      return;
    }

    const lang = els.dubLanguageSelect.value;
    const voiceId = els.dubVoiceSelect.value;
    const voiceGender = voiceId === "fa_gyro" || voiceId === "en_lessac" || voiceId === "fr_siwis" ? "female" : "male";
    const originalVolume = Number(els.duckingSlider.value) / 100;

    if (!state.activeChannel.dubbing_enabled) {
      els.dubStatusText.textContent = "دوبله همزمان برای این کانال در پنل مدیریت فعال نیست. ابتدا از «پنل مدیریت» آن را به لیست دوبله اضافه کنید.";
      return;
    }

    unlockDubAudio();
    els.video.volume = originalVolume;
    els.streamModeBadge.textContent = `LOCAL DUB (${lang.toUpperCase()})`;
    els.streamModeBadge.className = "badge badge-amber";
    els.dubStatusText.textContent = "در حال راه‌اندازی موتور دوبله لوکال (Faster-Whisper + Piper) روی سرور…";

    try {
      const resp = await apiFetch(`/api/channels/${encodeURIComponent(state.activeChannel.id)}/dub/start`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          language: lang,
          voice_gender: voiceGender,
          voice_id: voiceId,
          original_volume: originalVolume,
        }),
      });
      els.dubStatusText.textContent = resp.message || "دوبله زنده فعال شد.";
      loadHlsStream(resp.stream_url);
      startSubtitlePolling(state.activeChannel.id, lang);
    } catch (err) {
      els.dubStatusText.textContent = err.message;
    }
  }

  els.btnModeOriginal.addEventListener("click", () => applyPlaybackMode("original"));
  els.btnModeDub.addEventListener("click", () => applyPlaybackMode("dub"));
  els.dubLanguageSelect.addEventListener("change", () => {
    if (state.audioMode === "dub") applyPlaybackMode("dub");
  });
  els.dubVoiceSelect.addEventListener("change", () => {
    if (state.audioMode === "dub") applyPlaybackMode("dub");
  });
  els.duckingSlider.addEventListener("input", () => {
    els.duckingValue.textContent = `${els.duckingSlider.value}%`;
    if (state.audioMode === "dub") {
      els.video.volume = Number(els.duckingSlider.value) / 100;
    }
  });
  els.subtitleToggle.addEventListener("change", () => {
    if (!els.subtitleToggle.checked) els.subtitleBox.classList.add("hidden");
  });
  if (els.btnTestDubVoice) {
    els.btnTestDubVoice.addEventListener("click", async () => {
      const lang = els.dubLanguageSelect.value;
      const voiceId = els.dubVoiceSelect.value;
      const voiceGender = voiceId === "fa_gyro" || voiceId === "en_lessac" || voiceId === "fr_siwis" ? "female" : "male";
      els.dubStatusText.textContent = "در حال تست ترجمه و تولید صدای دوبله روی سرور…";
      try {
        const res = await apiFetch("/api/dub/test-voice", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ language: lang, voice_id: voiceId, voice_gender: voiceGender }),
        });
        const src = `data:${res.audio_mime || "audio/mpeg"};base64,${res.audio_base64}`;
        if (els.dubAudio) {
          els.dubAudio.volume = 1.0;
          els.dubAudio.src = src;
          await els.dubAudio.play().catch(() => {});
        }
        const piperNote = res.piper_note ? ` • یادداشت Piper: ${res.piper_note}` : "";
        els.dubStatusText.textContent =
          `تست موفق ✓ • موتور صدا: ${res.tts_engine} • Whisper: ${res.whisper_installed ? "نصب" : "نصب نیست"} • ترجمه: «${res.translated_text}»${piperNote}`;
      } catch (err) {
        els.dubStatusText.textContent = `خطای تست موتور دوبله: ${err.message}`;
      }
    });
  }
  els.channelSearch.addEventListener("input", (e) => {
    state.searchQuery = e.target.value;
    state.channelLimit = 100;
    renderChannels();
  });

  // Download Section
  els.currentOriginCode.textContent = window.location.origin;
  els.copyOriginBtn.addEventListener("click", async () => {
    try {
      await navigator.clipboard.writeText(window.location.origin);
      els.copyOriginBtn.textContent = "کپی شد!";
      setTimeout(() => {
        els.copyOriginBtn.textContent = "کپی آدرس";
      }, 1800);
    } catch {
      els.copyOriginBtn.textContent = "کپی ناموفق";
    }
  });

  async function refreshApkInfo() {
    try {
      const apk = await apiFetch("/api/app/latest");
      if (apk.available) {
        const mb = (apk.size_bytes / (1024 * 1024)).toFixed(1);
        els.apkDownloadBtn.classList.remove("disabled");
        els.apkMetaInfo.textContent = `نسخه ${apk.version} • حجم ${mb} مگابایت • آماده دانلود مستقیم`;
      } else {
        els.apkDownloadBtn.classList.add("disabled");
        els.apkMetaInfo.textContent =
          "هنوز فایل APK آپلود نشده است. از «پنل مدیریت» فایل APK ساخته‌شده را آپلود کنید تا لینک دانلود فعال شود.";
      }
    } catch {
      els.apkMetaInfo.textContent = "خطا در بررسی وضعیت فایل APK.";
    }
  }

  // Admin Section
  async function refreshAdminStatus() {
    if (state.adminToken) {
      els.adminAuthCard.classList.add("hidden");
      els.adminDashboard.classList.remove("hidden");
      refreshHealth();
      return;
    }
    els.adminAuthCard.classList.remove("hidden");
    els.adminDashboard.classList.add("hidden");
    try {
      const st = await apiFetch("/api/admin/status");
      state.adminConfigured = Boolean(st.configured);
      if (!state.adminConfigured) {
        els.adminAuthTitle.textContent = "راه‌اندازی اولیه رمز مدیریت";
        els.adminAuthHint.textContent =
          "هنوز رمز مدیریتی تعیین نشده است. اولین رمز عبور خود را (حداقل ۸ کاراکتر) ثبت کنید تا پنل قفل و ایمن شود.";
        els.adminAuthSubmit.textContent = "ثبت رمز مدیریت و ورود";
      } else {
        els.adminAuthTitle.textContent = "ورود به پنل مدیریت سایت";
        els.adminAuthHint.textContent = "رمز عبور مدیریت را وارد کنید.";
        els.adminAuthSubmit.textContent = "ورود مدیریت";
      }
    } catch (err) {
      els.adminAuthMessage.textContent = err.message;
    }
  }

  els.adminAuthForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const password = els.adminPasswordInput.value;
    const endpoint = state.adminConfigured ? "/api/admin/login" : "/api/admin/claim";
    els.adminAuthMessage.textContent = "در حال بررسی…";
    try {
      const res = await apiFetch(endpoint, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ password }),
      });
      state.adminToken = res.token;
      state.adminConfigured = true;
      els.adminPasswordInput.value = "";
      els.adminAuthMessage.textContent = "";
      refreshAdminStatus();
    } catch (err) {
      els.adminAuthMessage.textContent = err.message;
    }
  });

  els.adminLogoutBtn.addEventListener("click", () => {
    state.adminToken = null;
    refreshAdminStatus();
  });

  els.importM3uForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const name = document.getElementById("m3uNameInput").value.trim();
    const url = document.getElementById("m3uUrlInput").value.trim();
    const m3uContent = document.getElementById("m3uContentInput").value.trim();
    els.importM3uStatus.textContent = "در حال دریافت و ذخیره لیست M3U…";
    try {
      const res = await apiFetch("/api/admin/playlists/import", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name,
          url: url || null,
          m3u_content: m3uContent || null,
        }),
      });
      els.importM3uStatus.textContent = res.message;
      els.importM3uForm.reset();
      await refreshChannels();
      await refreshHealth();
    } catch (err) {
      els.importM3uStatus.textContent = err.message;
    }
  });

  els.addChannelForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const name = document.getElementById("chNameInput").value.trim();
    const group = document.getElementById("chGroupInput").value.trim() || "عمومی";
    const sourceUrl = document.getElementById("chUrlInput").value.trim();
    const logoUrl = document.getElementById("chLogoInput").value.trim();
    const dubbingEnabled = Boolean(document.getElementById("chDubEnabledInput")?.checked);
    const preferredVoice = document.getElementById("chVoiceSelect")?.value || "fa_amir";
    els.addChannelStatus.textContent = "در حال ذخیره کانال…";
    try {
      const res = await apiFetch("/api/admin/channels", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          name,
          group,
          source_url: sourceUrl,
          logo_url: logoUrl || null,
          dubbing_enabled: dubbingEnabled,
          preferred_voice: preferredVoice,
        }),
      });
      els.addChannelStatus.textContent = res.message;
      els.addChannelForm.reset();
      await refreshChannels();
      await refreshHealth();
    } catch (err) {
      els.addChannelStatus.textContent = err.message;
    }
  });

  function renderAdminChannelsManager() {
    if (!els.adminChannelsManagerList) return;
    const enabledCount = state.channels.filter((c) => Boolean(c.dubbing_enabled)).length;
    if (els.dubManagerCounter) {
      els.dubManagerCounter.textContent = `${enabledCount} کانال در بخش دوبله همزمان اندروید`;
    }

    const q = (els.adminChannelSearch?.value || "").trim().toLowerCase();
    const onlyDub = Boolean(els.adminOnlyDubToggle?.checked);
    const list = state.channels.filter((ch) => {
      if (onlyDub && !ch.dubbing_enabled) return false;
      if (!q) return true;
      return ch.name.toLowerCase().includes(q) || (ch.group || "").toLowerCase().includes(q);
    });

    els.adminChannelsManagerList.textContent = "";
    if (list.length === 0) {
      const p = document.createElement("p");
      p.className = "muted";
      p.textContent = "کانالی برای نمایش وجود ندارد.";
      els.adminChannelsManagerList.appendChild(p);
      return;
    }

    const voiceOptions = [
      ["fa_amir", "امیر (فارسی)"],
      ["fa_ganji", "گنجی ادبی (فارسی)"],
      ["fa_gyro", "جیرو (فارسی)"],
      ["en_lessac", "Lessac (EN)"],
      ["ar_kareem", "کریم (AR)"],
      ["tr_dfki", "DFKI (TR)"],
    ];

    const visibleAdminList = list.slice(0, state.adminLimit);
    visibleAdminList.forEach((ch) => {
      const row = document.createElement("div");
      row.className = `manager-row${ch.dubbing_enabled ? " dub-on" : ""}`;

      const info = document.createElement("div");
      info.className = "channel-meta";
      const title = document.createElement("div");
      title.className = "channel-name";
      title.textContent = ch.name;
      const group = document.createElement("div");
      group.className = "channel-group";
      group.textContent = ch.dubbing_enabled
        ? `${ch.group} • نمایش در بخش دوبله همزمان اندروید`
        : `${ch.group} • فقط صدای اصلی`;
      info.appendChild(title);
      info.appendChild(group);

      const controls = document.createElement("div");
      controls.className = "manager-controls";

      const voiceSel = document.createElement("select");
      voiceOptions.forEach(([vid, vlabel]) => {
        const opt = document.createElement("option");
        opt.value = vid;
        opt.textContent = vlabel;
        if ((ch.preferred_voice || "fa_amir") === vid) opt.selected = true;
        voiceSel.appendChild(opt);
      });
      voiceSel.addEventListener("change", async () => {
        try {
          await apiFetch(`/api/admin/channels/${encodeURIComponent(ch.id)}/dubbing`, {
            method: "PATCH",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              dubbing_enabled: Boolean(ch.dubbing_enabled),
              preferred_voice: voiceSel.value,
            }),
          });
          ch.preferred_voice = voiceSel.value;
          els.adminChannelsManagerStatus.textContent = `صدای لوکال «${ch.name}» ذخیره شد.`;
        } catch (err) {
          els.adminChannelsManagerStatus.textContent = err.message;
        }
      });

      const toggleBtn = document.createElement("button");
      toggleBtn.type = "button";
      toggleBtn.className = ch.dubbing_enabled ? "btn-amber" : "btn-secondary";
      toggleBtn.textContent = ch.dubbing_enabled ? "فعال در دوبله همزمان ✓" : "+ افزودن به دوبله همزمان";
      toggleBtn.addEventListener("click", async () => {
        const nextVal = !ch.dubbing_enabled;
        try {
          await apiFetch(`/api/admin/channels/${encodeURIComponent(ch.id)}/dubbing`, {
            method: "PATCH",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({
              dubbing_enabled: nextVal,
              preferred_voice: voiceSel.value,
            }),
          });
          els.adminChannelsManagerStatus.textContent = nextVal
            ? `کانال «${ch.name}» به بخش دوبله همزمان اندروید اضافه شد.`
            : `کانال «${ch.name}» از بخش دوبله همزمان حذف شد.`;
          await refreshChannels();
          await refreshHealth();
        } catch (err) {
          els.adminChannelsManagerStatus.textContent = err.message;
        }
      });

      const delBtn = document.createElement("button");
      delBtn.type = "button";
      delBtn.className = "btn-danger";
      delBtn.textContent = "حذف";
      delBtn.addEventListener("click", async () => {
        try {
          await apiFetch(`/api/admin/channels/${encodeURIComponent(ch.id)}`, { method: "DELETE" });
          els.adminChannelsManagerStatus.textContent = `کانال «${ch.name}» حذف شد.`;
          await refreshChannels();
          await refreshHealth();
        } catch (err) {
          els.adminChannelsManagerStatus.textContent = err.message;
        }
      });

      controls.appendChild(voiceSel);
      controls.appendChild(toggleBtn);
      controls.appendChild(delBtn);
      row.appendChild(info);
      row.appendChild(controls);
      els.adminChannelsManagerList.appendChild(row);
    });

    if (list.length > visibleAdminList.length) {
      const moreBtn = document.createElement("button");
      moreBtn.type = "button";
      moreBtn.className = "btn-secondary";
      moreBtn.textContent = `نمایش ۸۰ کانال بعدی (${visibleAdminList.length} از ${list.length}) — برای دسترسی سریع‌تر نام کانال را جستجو کنید`;
      moreBtn.addEventListener("click", () => {
        state.adminLimit += 80;
        renderAdminChannelsManager();
      });
      els.adminChannelsManagerList.appendChild(moreBtn);
    }
  }

  if (els.adminChannelSearch) {
    els.adminChannelSearch.addEventListener("input", () => {
      state.adminLimit = 80;
      renderAdminChannelsManager();
    });
  }
  if (els.adminOnlyDubToggle) {
    els.adminOnlyDubToggle.addEventListener("change", () => {
      state.adminLimit = 80;
      renderAdminChannelsManager();
    });
  }

  els.uploadApkForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const version = document.getElementById("apkVersionInput").value.trim();
    const fileInput = document.getElementById("apkFileInput");
    if (!fileInput.files || !fileInput.files[0]) return;
    const formData = new FormData();
    formData.append("version", version || "1.0.0");
    formData.append("file", fileInput.files[0]);
    els.uploadApkStatus.textContent = "در حال آپلود فایل APK روی سرور…";
    try {
      const res = await apiFetch("/api/admin/apk/upload", {
        method: "POST",
        body: formData,
      });
      els.uploadApkStatus.textContent = res.message;
      els.uploadApkForm.reset();
      await refreshApkInfo();
      await refreshHealth();
    } catch (err) {
      els.uploadApkStatus.textContent = err.message;
    }
  });

  els.stopAllStreamsBtn.addEventListener("click", async () => {
    try {
      const res = await apiFetch("/api/admin/streams/stop-all", { method: "POST" });
      els.adminControlStatus.textContent = res.message;
      await refreshHealth();
    } catch (err) {
      els.adminControlStatus.textContent = err.message;
    }
  });

  function renderAdminStats(h) {
    if (!els.adminStatsBox) return;
    els.adminStatsBox.textContent = "";
    const tiles = [
      ["کانال‌های ثبت‌شده", String(h.total_channels)],
      ["پراکسی‌های فعال", String(h.active_proxy_streams)],
      ["دوبله‌های زنده", String(h.active_dub_sessions)],
      ["پهنای باند سرور", `${h.bandwidth_cap_mbps} Mbps`],
    ];
    tiles.forEach(([label, val]) => {
      const tile = document.createElement("div");
      tile.className = "stat-tile";
      const strong = document.createElement("strong");
      strong.textContent = val;
      const span = document.createElement("span");
      span.className = "muted";
      span.textContent = label;
      tile.appendChild(strong);
      tile.appendChild(span);
      els.adminStatsBox.appendChild(tile);
    });
  }

  refreshHealth();
  refreshChannels();
  refreshApkInfo();
  setInterval(refreshHealth, 15000);
})();
