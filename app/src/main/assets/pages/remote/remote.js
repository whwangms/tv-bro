(function () {
  "use strict";

  var hashParams = new URLSearchParams(location.hash.replace(/^#/, ""));
  var queryParams = new URLSearchParams(location.search);
  var token = hashParams.get("k") || queryParams.get("k") || "";

  var statusDot = document.getElementById("statusDot");
  var statusText = document.getElementById("statusText");
  var tvTitle = document.getElementById("tvTitle");
  var tvUrl = document.getElementById("tvUrl");
  var reconnectBtn = document.getElementById("reconnectBtn");
  var urlForm = document.getElementById("urlForm");
  var urlInput = document.getElementById("urlInput");
  var openNewTabBtn = document.getElementById("openNewTabBtn");
  var textForm = document.getElementById("textForm");
  var textInput = document.getElementById("textInput");
  var sendTextBtn = document.getElementById("sendTextBtn");
  var touchpad = document.getElementById("touchpad");
  var leftClickBtn = document.getElementById("leftClickBtn");
  var rightClickBtn = document.getElementById("rightClickBtn");
  var sensRange = document.getElementById("sensRange");
  var tabPad = document.getElementById("tabPad");
  var tabDpad = document.getElementById("tabDpad");
  var padSection = document.getElementById("padSection");
  var dpadSection = document.getElementById("dpadSection");
  var siteViewLabel = document.getElementById("siteViewLabel");
  var zoomLabel = document.getElementById("zoomLabel");
  var toastEl = document.getElementById("toast");

  var savedSens = localStorage.getItem("desktv_sens");
  if (savedSens) sensRange.value = savedSens;
  sensRange.addEventListener("input", function () {
    localStorage.setItem("desktv_sens", sensRange.value);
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
    setStatus("connecting", "连接中...");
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
          tvTitle.textContent = data.title || "DeskTV Browser";
          tvUrl.textContent = data.url || "--";
          siteViewLabel.textContent = viewText(data.siteView);
          zoomLabel.textContent = (data.zoomPercent || 100) + "%";
        } else if (data.t === "ack" && data.msg) {
          showToast(data.msg);
        }
      } catch (e) {
        // ignore malformed message
      }
    };

    ws.onclose = function (ev) {
      stopPing();
      ws = null;
      if (ev.code === 4001) {
        setStatus("offline", "密钥已更新");
        showToast("电视已刷新密钥，请重新扫码");
        return;
      }
      setStatus("offline", "已断开");
      if (!closedByUser) scheduleReconnect();
    };

    ws.onerror = function () {
      setStatus("offline", "连接错误");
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
    if (send({ t: "input_text", text: val, submit: !!withEnter })) {
      showToast(withEnter ? "已输入并回车" : "已输入文字");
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

  // 快捷键与按钮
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
  leftClickBtn.addEventListener("click", function () {
    send({ t: "click" });
  });
  rightClickBtn.addEventListener("click", function () {
    send({ t: "rclick" });
  });

  // 触控板手势引擎（支持单指移动/点击/双击/双击按住拖拽、双指滚动/双指右键）
  var activeTouches = new Map();
  var gestureStartTime = 0;
  var totalMoved = 0;
  var maxTouchCount = 0;
  var lastTapTime = 0;
  var isDragging = false;
  var lastSingleX = 0;
  var lastSingleY = 0;
  var lastMidX = 0;
  var lastMidY = 0;

  var pendingMoveX = 0;
  var pendingMoveY = 0;
  var pendingScrollX = 0;
  var pendingScrollY = 0;
  var rafScheduled = false;

  function flushMotion() {
    rafScheduled = false;
    var sens = parseFloat(sensRange.value) || 1.8;
    if (pendingMoveX !== 0 || pendingMoveY !== 0) {
      var mx = Math.round(pendingMoveX * sens * 10) / 10;
      var my = Math.round(pendingMoveY * sens * 10) / 10;
      pendingMoveX = 0;
      pendingMoveY = 0;
      if (mx !== 0 || my !== 0) send({ t: "move", dx: mx, dy: my }, true);
    }
    if (pendingScrollX !== 0 || pendingScrollY !== 0) {
      var sx = Math.round(-pendingScrollX * 2.2 * 10) / 10;
      var sy = Math.round(-pendingScrollY * 2.2 * 10) / 10;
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
      // 双击并按住 -> 进入拖拽模式
      if (now - lastTapTime < 260 && !isDragging) {
        isDragging = true;
        send({ t: "down" });
      }
    } else if (e.touches.length >= 2) {
      if (isDragging) {
        isDragging = false;
        send({ t: "up" });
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
      if (isDragging) {
        isDragging = false;
        send({ t: "up" });
        lastTapTime = 0;
        return;
      }
      if (duration < 260 && totalMoved < 12) {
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
