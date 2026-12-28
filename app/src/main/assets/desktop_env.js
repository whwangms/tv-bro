(function () {
    "use strict";
    try {
        if (!window.DeskTVEnv || !window.DeskTVEnv.isDesktopMode()) return;

        function defineGetter(obj, prop, value) {
            try {
                Object.defineProperty(obj, prop, {
                    get: function () { return value; },
                    configurable: true
                });
            } catch (e) {}
        }

        var navProto = Object.getPrototypeOf(navigator);
        defineGetter(navProto, "platform", "Win32");
        defineGetter(navProto, "maxTouchPoints", 0);
        defineGetter(navProto, "vendor", "Google Inc.");

        // Align navigator.userAgentData with Windows desktop Chrome (guards against ROMs without USER_AGENT_METADATA)
        var uaMatch = /Chrome\/(\d+)/.exec(navigator.userAgent || "");
        var major = uaMatch ? uaMatch[1] : "116";
        var desktopBrands = [
            { brand: "Chromium", version: major },
            { brand: "Google Chrome", version: major },
            { brand: "Not;A=Brand", version: "8" }
        ];
        var desktopFullBrands = [
            { brand: "Chromium", version: major + ".0.0.0" },
            { brand: "Google Chrome", version: major + ".0.0.0" },
            { brand: "Not;A=Brand", version: "8.0.0.0" }
        ];
        var fakeUAData = {
            brands: desktopBrands,
            mobile: false,
            platform: "Windows",
            getHighEntropyValues: function (hints) {
                return Promise.resolve({
                    architecture: "x86",
                    bitness: "64",
                    brands: desktopBrands,
                    fullVersionList: desktopFullBrands,
                    mobile: false,
                    model: "",
                    platform: "Windows",
                    platformVersion: "15.0.0",
                    uaFullVersion: major + ".0.0.0",
                    wow64: false
                });
            },
            toJSON: function () {
                return { brands: desktopBrands, mobile: false, platform: "Windows" };
            }
        };
        defineGetter(navProto, "userAgentData", fakeUAData);

        // Expose 1920x1080 desktop screen dimensions when TV logical screen.width is < 1280 (e.g. 960 at density 2.0)
        if (window.screen && window.screen.width < 1280) {
            var screenProto = Object.getPrototypeOf(window.screen);
            defineGetter(screenProto, "width", 1920);
            defineGetter(screenProto, "height", 1080);
            defineGetter(screenProto, "availWidth", 1920);
            defineGetter(screenProto, "availHeight", 1040);
        }

        // Hide touch-only feature probes ('ontouchstart' in window) in desktop mode
        try { delete window.ontouchstart; } catch (e) {}
        try { delete document.ontouchstart; } catch (e) {}
        try { delete Window.prototype.ontouchstart; } catch (e) {}
        try { delete Document.prototype.ontouchstart; } catch (e) {}

        // Align pointer/hover media queries with desktop mouse environment
        if (typeof window.matchMedia === "function") {
            var origMatchMedia = window.matchMedia.bind(window);
            window.matchMedia = function (query) {
                var res = origMatchMedia(query);
                if (typeof query !== "string") return res;
                var q = query.toLowerCase();
                var override = null;
                if (/\(\s*(?:any-)?pointer\s*:\s*coarse\s*\)/.test(q) || /\(\s*(?:any-)?hover\s*:\s*none\s*\)/.test(q)) {
                    override = false;
                } else if (/\(\s*(?:any-)?pointer\s*:\s*fine\s*\)/.test(q) || /\(\s*(?:any-)?hover\s*:\s*hover\s*\)/.test(q)) {
                    override = true;
                }
                if (override === null) return res;
                try {
                    return Object.create(res, {
                        matches: { get: function () { return override; }, configurable: true }
                    });
                } catch (e) {
                    return res;
                }
            };
        }

        if (!window.chrome) {
            try {
                Object.defineProperty(window, "chrome", {
                    value: {
                        app: { isInstalled: false },
                        runtime: {}
                    },
                    configurable: true,
                    writable: true
                });
            } catch (e) {}
        }
    } catch (e) {}
})();
