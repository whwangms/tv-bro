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
