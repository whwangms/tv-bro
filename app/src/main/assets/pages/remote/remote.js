(function () {
  "use strict";

  var hashParams = new URLSearchParams(location.hash.replace(/^#/, ""));
  var queryParams = new URLSearchParams(location.search);
  var token = hashParams.get("k") || queryParams.get("k") || localStorage.getItem("desktv_token") || "";
  if (token) {
    try { localStorage.setItem("desktv_token", token); } catch (e) {}
  }

  var statusDot = document.getElementById("statusDot");
  var statusText = document.getElementById("statusText");
  var pageInfoBtn = document.getElementById("pageInfoBtn");
  var tvTitle = document.getElementById("tvTitle");
  var tvUrl = document.getElementById("tvUrl");
  var mediaToggleBtn = document.getElementById("mediaToggleBtn");
  var mediaBar = document.getElementById("mediaBar");
  var mediaPlayBtn = document.getElementById("mediaPlayBtn");
  var reconnectBtn = document.getElementById("reconnectBtn");
  var urlForm = document.getElementById("urlForm");
  var urlInput = document.getElementById("urlInput");
  var openNewTabBtn = document.getElementById("openNewTabBtn");
  var textForm = document.getElementById("textForm");
  var textInput = document.getElementById("textInput");
  var appendModeBtn = document.getElementById("appendModeBtn");
  var sendTextBtn = document.getElementById("sendTextBtn");
  var touchpad = document.getElementById("touchpad");
  var leftClickBtn = document.getElementById("leftClickBtn");
  var dragLockBtn = document.getElementById("dragLockBtn");
  var rightClickBtn = document.getElementById("rightClickBtn");
  var invertScrollBtn = document.getElementById("invertScrollBtn");
  var sensRange = document.getElementById("sensRange");
  var tabPad = document.getElementById("tabPad");
  var tabDpad = document.getElementById("tabDpad");
  var padSection = document.getElementById("padSection");
  var dpadSection = document.getElementById("dpadSection");
  var siteViewLabel = document.getElementById("siteViewLabel");
  var zoomLabel = document.getElementById("zoomLabel");
  var tabsBtn = document.getElementById("tabsBtn");
  var tabsCountLabel = document.getElementById("tabsCountLabel");
  var tabsModal = document.getElementById("tabsModal");
  var tabsList = document.getElementById("tabsList");
  var modalNewTabBtn = document.getElementById("modalNewTabBtn");
  var modalCloseBtn = document.getElementById("modalCloseBtn");
  var urlSheet = document.getElementById("urlSheet");
  var sheetUrlPreview = document.getElementById("sheetUrlPreview");
  var urlSheetCloseBtn = document.getElementById("urlSheetCloseBtn");
  var copyTvUrlBtn = document.getElementById("copyTvUrlBtn");
  var openTvUrlPhoneBtn = document.getElementById("openTvUrlPhoneBtn");
  var toastEl = document.getElementById("toast");

  var latestState = { title: "", url: "", tabs: [] };
  var appendMode = localStorage.getItem("desktv_append") === "1";
  var invertScroll = localStorage.getItem("desktv_invert_scroll") === "1";
  var dragLocked = false;

  var savedSens = localStorage.getItem("desktv_sens");
  if (savedSens) sensRange.value = savedSens;
  sensRange.addEventListener("input", function () {
    localStorage.setItem("desktv_sens", sensRange.value);
  });

  function syncToggleButtons() {
    appendModeBtn.textContent = appendMode ? "追加" : "替换";
    appendModeBtn.classList.toggle("active-toggle", appendMode);
    invertScrollBtn.textContent = invertScroll ? "滚轮反" : "滚轮正";
    invertScrollBtn.classList.toggle("active-toggle", invertScroll);
    dragLockBtn.classList.toggle("active-toggle", dragLocked);
    touchpad.classList.toggle("dragging", dragLocked);
  }
  syncToggleButtons();

  appendModeBtn.addEventListener("click", function () {
    appendMode = !appendMode;
    localStorage.setItem("desktv_append", appendMode ? "1" : "0");
    syncToggleButtons();
    showToast(appendMode ? "已切换为追加输入" : "已切换为替换输入");
  });

  invertScrollBtn.addEventListener("click", function () {
    invertScroll = !invertScroll;
    localStorage.setItem("desktv_invert_scroll", invertScroll ? "1" : "0");
    syncToggleButtons();
    showToast(invertScroll ? "滚轮已切换为反向（自然滚动）" : "滚轮已切换为正向");
  });

  dragLockBtn.addEventListener("click", function () {
    if (!dragLocked) {
      if (send({ t: "down" })) {
        dragLocked = true;
        syncToggleButtons();
        showToast("拖拽已锁定：单指拖动，轻点释放");
      }
    } else {
      dragLocked = false;
      syncToggleButtons();
      send({ t: "up" }, true);
      showToast("已释放拖拽");
    }
  });

  mediaToggleBtn.addEventListener("click", function () {
    mediaBar.hidden = !mediaBar.hidden;
  });

  var toastTimer = null;
  function showToast(msg) {
    toastEl.textContent = msg;
    toastEl.hidden = false;
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      toastEl.hidden = true;
    }, 1600);
  }

  function setStatus(mode, text) {
    statusDot.className = "dot " + mode;
    statusText.textContent = text;
  }

  var ws = null;
  var reconnectTimer = null;
  var pingTimer = null;
  var closedByUser = false;

  function wsUrl() {
    var proto = location.protocol === "https:" ? "wss:" : "ws:";
    return proto + "//" + location.host + "/ws?k=" + encodeURIComponent(token);
  }

  function connect() {
    if (reconnectTimer) {
      clearTimeout(reconnectTimer);
      reconnectTimer = null;
    }
    if (ws && (ws.readyState === WebSocket.OPEN || ws.readyState === WebSocket.CONNECTING)) {
      return;
    }
    if (!token) {
      setStatus("offline", "缺少密钥");
      showToast("请重新扫描电视上的二维码");
      return;
    }
    setStatus("connecting", "连接中");
    try {
      ws = new WebSocket(wsUrl());
    } catch (e) {
      scheduleReconnect();
      return;
    }

    ws.onopen = function () {
      setStatus("online", "已连接");
      startPing();
    };

    ws.onmessage = function (ev) {
      try {
        var data = JSON.parse(ev.data);
        if (data.t === "state") {
          latestState = data;
          tvTitle.textContent = data.title || "DeskTV Browser";
          tvUrl.textContent = data.url || "--";
          siteViewLabel.textContent = viewText(data.siteView);
          zoomLabel.textContent = (data.zoomPercent || 100) + "%";
          var count = Array.isArray(data.tabs) ? data.tabs.length : 1;
          tabsCountLabel.textContent = "标签(" + count + ")";
          mediaToggleBtn.classList.toggle("highlight", !!data.hasMedia);
          mediaPlayBtn.textContent = data.mediaPlaying ? "⏸ 暂停" : "▶ 播放";
          if (!tabsModal.hidden) renderTabsList();
        } else if (data.t === "ack" && data.msg) {
          showToast(data.msg);
        }
      } catch (e) {}
    };

    ws.onclose = function (ev) {
      stopPing();
      ws = null;
      if (dragLocked) {
        dragLocked = false;
        syncToggleButtons();
      }
      if (ev.code === 4001) {
        setStatus("offline", "密钥失效");
        showToast("电视已刷新密钥，请重新扫码");
        return;
      }
      setStatus("offline", "已断开");
      if (!closedByUser) scheduleReconnect();
    };

    ws.onerror = function () {
      setStatus("offline", "连接错");
    };
  }

  function scheduleReconnect() {
    if (reconnectTimer) return;
    reconnectTimer = setTimeout(function () {
      reconnectTimer = null;
      connect();
    }, 1500);
  }

  function startPing() {
    stopPing();
    pingTimer = setInterval(function () {
      if (ws && ws.readyState === WebSocket.OPEN) {
        ws.send('{"t":"ping"}');
      }
    }, 20000);
  }

  function stopPing() {
    if (pingTimer) {
      clearInterval(pingTimer);
      pingTimer = null;
    }
  }

  function send(obj, silent) {
    if (!ws || ws.readyState !== WebSocket.OPEN) {
      if (!silent) {
        showToast("未连接到电视");
        connect();
      }
      return false;
    }
    ws.send(JSON.stringify(obj));
    return true;
  }

  function viewText(v) {
    if (v === "desktop") return "桌面";
    if (v === "tablet") return "平板";
    if (v === "mobile") return "移动";
    return "视图";
  }

  document.addEventListener("visibilitychange", function () {
    if (!document.hidden && (!ws || ws.readyState !== WebSocket.OPEN)) {
      connect();
    }
  });

  reconnectBtn.addEventListener("click", function () {
    if (ws) ws.close();
    connect();
  });

  // 顶部当前电视网址复制 / 手机打开
  pageInfoBtn.addEventListener("click", function () {
    if (!latestState.url || latestState.url === "--") {
      showToast("当前无可复制网址");
      return;
    }
    sheetUrlPreview.textContent = latestState.url;
    urlSheet.hidden = false;
  });
  urlSheetCloseBtn.addEventListener("click", function () {
    urlSheet.hidden = true;
  });
  urlSheet.addEventListener("click", function (e) {
    if (e.target === urlSheet) urlSheet.hidden = true;
  });
  copyTvUrlBtn.addEventListener("click", function () {
    var u = latestState.url || "";
    if (!u) return;
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(u).then(function () {
        showToast("已复制电视网址");
      }, function () {
        fallbackCopy(u);
      });
    } else {
      fallbackCopy(u);
    }
    urlSheet.hidden = true;
  });
  function fallbackCopy(text) {
    var ta = document.createElement("textarea");
    ta.value = text;
    ta.style.position = "fixed";
    ta.style.opacity = "0";
    document.body.appendChild(ta);
    ta.select();
    try {
      document.execCommand("copy");
      showToast("已复制电视网址");
    } catch (e) {
      showToast("复制失败，请手动复制");
    }
    document.body.removeChild(ta);
  }
  openTvUrlPhoneBtn.addEventListener("click", function () {
    var u = latestState.url || "";
    if (u && /^https?:\/\//i.test(u)) {
      window.open(u, "_blank", "noopener,noreferrer");
    } else {
      showToast("仅支持打开 http/https 链接");
    }
    urlSheet.hidden = true;
  });

  // 多标签页切换抽屉
  function renderTabsList() {
    tabsList.innerHTML = "";
    var list = Array.isArray(latestState.tabs) ? latestState.tabs : [];
    if (list.length === 0) {
      var empty = document.createElement("div");
      empty.className = "tab-url";
      empty.textContent = "暂无标签页";
      tabsList.appendChild(empty);
      return;
    }
    list.forEach(function (tab) {
      var item = document.createElement("div");
      item.className = "tab-item" + (tab.active ? " active" : "");

      var main = document.createElement("div");
      main.className = "tab-main";
      var t = document.createElement("div");
      t.className = "tab-title";
      t.textContent = (tab.active ? "● " : "") + (tab.title || "新标签页");
      var u = document.createElement("div");
      u.className = "tab-url";
      u.textContent = tab.url || "";
      main.appendChild(t);
      main.appendChild(u);
      main.addEventListener("click", function () {
        send({ t: "switch_tab", index: tab.index });
        tabsModal.hidden = true;
      });

      var closeBtn = document.createElement("button");
      closeBtn.type = "button";
      closeBtn.className = "tab-close";
      closeBtn.textContent = "×";
      closeBtn.addEventListener("click", function (e) {
        e.stopPropagation();
        send({ t: "close_tab_at", index: tab.index });
      });

      item.appendChild(main);
      item.appendChild(closeBtn);
      tabsList.appendChild(item);
    });
  }

  tabsBtn.addEventListener("click", function () {
    renderTabsList();
    tabsModal.hidden = false;
  });
  modalCloseBtn.addEventListener("click", function () {
    tabsModal.hidden = true;
  });
  tabsModal.addEventListener("click", function (e) {
    if (e.target === tabsModal) tabsModal.hidden = true;
  });
  modalNewTabBtn.addEventListener("click", function () {
    send({ t: "action", a: "new_tab" });
    tabsModal.hidden = true;
  });

  // 模式切换
  tabPad.addEventListener("click", function () {
    tabPad.classList.add("active");
    tabDpad.classList.remove("active");
    padSection.hidden = false;
    dpadSection.hidden = true;
  });
  tabDpad.addEventListener("click", function () {
    tabDpad.classList.add("active");
    tabPad.classList.remove("active");
    dpadSection.hidden = false;
    padSection.hidden = true;
  });

  // 发送网址
  function submitUrl(newTab) {
    var val = urlInput.value.trim();
    if (!val) return;
    if (send({ t: "open_url", url: val, newTab: !!newTab })) {
      showToast(newTab ? "已在新标签打开" : "已发送网址");
      urlInput.blur();
    }
  }
  urlForm.addEventListener("submit", function (e) {
    e.preventDefault();
    submitUrl(false);
  });
  openNewTabBtn.addEventListener("click", function () {
    submitUrl(true);
  });

  // 网页文字注入
  function submitText(withEnter) {
    var val = textInput.value;
    if (!val && !withEnter) return;
    if (send({ t: "input_text", text: val, submit: !!withEnter, append: appendMode })) {
      showToast(withEnter ? "已输入并回车" : (appendMode ? "已追加文字" : "已输入文字"));
      textInput.value = "";
      textInput.blur();
    }
  }
  textForm.addEventListener("submit", function (e) {
    e.preventDefault();
    submitText(true);
  });
  sendTextBtn.addEventListener("click", function () {
    submitText(false);
  });

  // 快捷键、媒体键与按钮
  document.querySelectorAll("[data-key]").forEach(function (el) {
    el.addEventListener("click", function () {
      send({ t: "key", k: el.getAttribute("data-key") });
    });
  });
  document.querySelectorAll("[data-action]").forEach(function (el) {
    el.addEventListener("click", function () {
      send({ t: "action", a: el.getAttribute("data-action") });
    });
  });
  document.querySelectorAll("[data-media]").forEach(function (el) {
    el.addEventListener("click", function () {
      send({ t: "media", cmd: el.getAttribute("data-media") });
    });
  });
  leftClickBtn.addEventListener("click", function () {
    send({ t: "click" });
  });
  rightClickBtn.addEventListener("click", function () {
    send({ t: "rclick" });
  });

  // 触控板手势引擎（非线性加速度曲线 + 拖拽锁定 + 双指滚轮/右键）
  var activeTouches = new Map();
  var gestureStartTime = 0;
  var totalMoved = 0;
  var maxTouchCount = 0;
  var lastTapTime = 0;
  var isDoubleTapDragging = false;
  var lastSingleX = 0;
  var lastSingleY = 0;
  var lastMidX = 0;
  var lastMidY = 0;

  var pendingMoveX = 0;
  var pendingMoveY = 0;
  var pendingScrollX = 0;
  var pendingScrollY = 0;
  var rafScheduled = false;

  function accelGain(dx, dy) {
    var speed = Math.hypot(dx, dy);
    // 慢速微调（<= 3px）降到 0.65x 方便对准小按钮；快速甩动最高加速到 2.6x 一把跨屏
    if (speed <= 3) return 0.65;
    if (speed <= 14) return 0.65 + (speed - 3) * (0.75 / 11);
    return Math.min(2.6, 1.4 + (speed - 14) * 0.06);
  }

  function flushMotion() {
    rafScheduled = false;
    var sens = parseFloat(sensRange.value) || 1.6;
    if (pendingMoveX !== 0 || pendingMoveY !== 0) {
      var gain = accelGain(pendingMoveX, pendingMoveY);
      var mx = Math.round(pendingMoveX * sens * gain * 10) / 10;
      var my = Math.round(pendingMoveY * sens * gain * 10) / 10;
      pendingMoveX = 0;
      pendingMoveY = 0;
      if (mx !== 0 || my !== 0) send({ t: "move", dx: mx, dy: my }, true);
    }
    if (pendingScrollX !== 0 || pendingScrollY !== 0) {
      var dir = invertScroll ? 1 : -1;
      var sx = Math.round(pendingScrollX * dir * 2.3 * 10) / 10;
      var sy = Math.round(pendingScrollY * dir * 2.3 * 10) / 10;
      pendingScrollX = 0;
      pendingScrollY = 0;
      if (sx !== 0 || sy !== 0) send({ t: "scroll", dx: sx, dy: sy }, true);
    }
  }

  function scheduleFlush() {
    if (!rafScheduled) {
      rafScheduled = true;
      requestAnimationFrame(flushMotion);
    }
  }

  function getMidpoint(touches) {
    var x = 0, y = 0;
    for (var i = 0; i < touches.length; i++) {
      x += touches[i].clientX;
      y += touches[i].clientY;
    }
    return { x: x / touches.length, y: y / touches.length };
  }

  touchpad.addEventListener("touchstart", function (e) {
    e.preventDefault();
    touchpad.classList.add("active");
    var now = Date.now();
    if (activeTouches.size === 0) {
      gestureStartTime = now;
      totalMoved = 0;
      maxTouchCount = 0;
    }
    for (var i = 0; i < e.changedTouches.length; i++) {
      var t = e.changedTouches[i];
      activeTouches.set(t.identifier, { x: t.clientX, y: t.clientY });
    }
    if (e.touches.length > maxTouchCount) maxTouchCount = e.touches.length;

    if (e.touches.length === 1) {
      var single = e.touches[0];
      lastSingleX = single.clientX;
      lastSingleY = single.clientY;
      if (!dragLocked && now - lastTapTime < 260 && !isDoubleTapDragging) {
        isDoubleTapDragging = true;
        send({ t: "down" }, true);
      }
    } else if (e.touches.length >= 2) {
      if (isDoubleTapDragging) {
        isDoubleTapDragging = false;
        send({ t: "up" }, true);
      }
      var mid = getMidpoint(e.touches);
      lastMidX = mid.x;
      lastMidY = mid.y;
    }
  }, { passive: false });

  touchpad.addEventListener("touchmove", function (e) {
    e.preventDefault();
    if (e.touches.length === 1) {
      var single = e.touches[0];
      var dx = single.clientX - lastSingleX;
      var dy = single.clientY - lastSingleY;
      lastSingleX = single.clientX;
      lastSingleY = single.clientY;
      totalMoved += Math.abs(dx) + Math.abs(dy);
      pendingMoveX += dx;
      pendingMoveY += dy;
      scheduleFlush();
    } else if (e.touches.length >= 2) {
      var mid = getMidpoint(e.touches);
      var sdx = mid.x - lastMidX;
      var sdy = mid.y - lastMidY;
      lastMidX = mid.x;
      lastMidY = mid.y;
      totalMoved += Math.abs(sdx) + Math.abs(sdy);
      pendingScrollX += sdx;
      pendingScrollY += sdy;
      scheduleFlush();
    }
  }, { passive: false });

  function handleTouchEnd(e) {
    e.preventDefault();
    for (var i = 0; i < e.changedTouches.length; i++) {
      activeTouches.delete(e.changedTouches[i].identifier);
    }
    if (e.touches.length === 1) {
      lastSingleX = e.touches[0].clientX;
      lastSingleY = e.touches[0].clientY;
    }
    if (e.touches.length === 0) {
      flushMotion();
      touchpad.classList.remove("active");
      var duration = Date.now() - gestureStartTime;
      if (isDoubleTapDragging) {
        isDoubleTapDragging = false;
        send({ t: "up" }, true);
        lastTapTime = 0;
        return;
      }
      if (duration < 260 && totalMoved < 12) {
        if (dragLocked) {
          dragLocked = false;
          syncToggleButtons();
          send({ t: "up" }, true);
          lastTapTime = 0;
          return;
        }
        if (maxTouchCount === 1) {
          send({ t: "click" });
          lastTapTime = Date.now();
        } else if (maxTouchCount >= 2) {
          send({ t: "rclick" });
          lastTapTime = 0;
        }
      }
    }
  }

  touchpad.addEventListener("touchend", handleTouchEnd, { passive: false });
  touchpad.addEventListener("touchcancel", handleTouchEnd, { passive: false });

  connect();
})();
