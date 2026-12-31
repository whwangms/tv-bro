// WebView: starts the scripts of the frame (media_controls.js, page_videos.js, run before this one) with the
// tvBroMedia object the app adds to every frame (WebViewMediaControls). Without that object (old WebViews) it
// runs in the main frame only, and the app calls tvBroMediaCommand itself.
(function() {
    if (window.tvBroMediaCommand) return;

    // Promote playing <video> elements to their own GPU compositing layer without overriding page transforms
    function ensureGpuVideoStyle(doc) {
        try {
            if (!doc || doc.querySelector('style[data-desktv-gpu]')) return;
            var parent = doc.head || doc.documentElement;
            if (!parent) return;
            var s = doc.createElement('style');
            s.setAttribute('data-desktv-gpu', '1');
            s.textContent = 'video{will-change:transform;backface-visibility:hidden}';
            parent.appendChild(s);
        } catch (e) {}
    }
    window.addEventListener('play', function(e) {
        if (e && e.target && e.target.tagName === 'VIDEO') {
            ensureGpuVideoStyle(e.target.ownerDocument || document);
        }
    }, true);

    var channel = window.tvBroMedia;
    var send = channel ? function(message) { channel.postMessage(message); } : null;
    // WebView runs no scripts in frames of about:blank and about:srcdoc: these take the media of such frames inside
    window.tvBroMediaCommand = tvBroWatchMedia(send, !!channel);
    if (!channel) return;
    channel.onmessage = function(e) {
        window.tvBroMediaCommand(e.data);
    };
    tvBroWatchPageVideos(send, true);
})();
