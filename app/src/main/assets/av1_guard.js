(function () {
    "use strict";
    try {
        var av1Re = /(?:^|[,\s";])av01(?:\.|[,\s";]|$)|video\/av01/i;

        if (window.MediaSource && typeof window.MediaSource.isTypeSupported === "function") {
            var origIsTypeSupported = window.MediaSource.isTypeSupported.bind(window.MediaSource);
            window.MediaSource.isTypeSupported = function (type) {
                if (typeof type === "string" && av1Re.test(type)) return false;
                return origIsTypeSupported(type);
            };
        }

        if (window.HTMLMediaElement && window.HTMLMediaElement.prototype &&
            typeof window.HTMLMediaElement.prototype.canPlayType === "function") {
            var origCanPlayType = window.HTMLMediaElement.prototype.canPlayType;
            window.HTMLMediaElement.prototype.canPlayType = function (type) {
                if (typeof type === "string" && av1Re.test(type)) return "";
                return origCanPlayType.call(this, type);
            };
        }

        if (navigator.mediaCapabilities && typeof navigator.mediaCapabilities.decodingInfo === "function") {
            var origDecodingInfo = navigator.mediaCapabilities.decodingInfo.bind(navigator.mediaCapabilities);
            navigator.mediaCapabilities.decodingInfo = function (config) {
                if (config && config.video && typeof config.video.contentType === "string" && av1Re.test(config.video.contentType)) {
                    return Promise.resolve({ supported: false, smooth: false, powerEfficient: false });
                }
                return origDecodingInfo(config);
            };
        }
    } catch (e) {}
})();
