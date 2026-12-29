/*
 * TiltSecret — the illusion, running in the browser.
 *
 * The app and the CLI compute the wallpaper in Java: an inverse ray cast from every glass pixel to a
 * virtual billboard, then a colour lookup (ink / contour band / diagonal stripe). This file performs
 * exactly the same arithmetic on the page, so the demo shows the real optics rather than a video of
 * them. `render()` is a byte-for-byte re-implementation of Projector.renderRow + Theme.sample, and
 * tools/preview/check_illusion_js.py fails if the two ever disagree.
 *
 * Inputs: the billboard, exported by tools/preview/BillboardExport.java as a PNG where
 *   R = ink (255 = stroke), G = BFS distance to the nearest stroke, B = unused,
 * plus docs/illusion-meta.js with the optics constants.
 *
 * Two views:
 *   render()  — what is printed on the glass, i.e. the wallpaper itself.
 *   perceive()— what an eye at (d', h') makes of that wallpaper. It is the engine's own mapping,
 *               run for the viewer's eye position instead of the design position:
 *                   perceived = billboard ∘ toSource(design) ∘ toSource(eye)⁻¹
 *               At the design eye the retinal window is the whole billboard, so the message is
 *               readable; raise or lower the eye and the same window shows a compressed phone.
 *               This is a level pinhole camera, the same one the engine's canvas mapping is affine
 *               in — not a full optics simulation with lens blur or a tilted camera.
 */
(function (global) {
    "use strict";

    /* Palettes are a direct copy of brainstorm.tilt.Theme. */
    var THEMES = {
        /* 1.2.3 themes: hard contour rings, solid ink. */
        slate:  { ink: 0xEAEFF5, band: 0x243247, a: 0x10141A, b: 0x1E2633, stripe: 6, radius: 120, bandWidth: 4, comb: 0, softBand: false },
        ember:  { ink: 0xFFE9D0, band: 0x3A2418, a: 0x140D0A, b: 0x241812, stripe: 6, radius: 120, bandWidth: 4, comb: 0, softBand: false },
        matrix: { ink: 0xCFFFD6, band: 0x123B1E, a: 0x06120A, b: 0x0C2414, stripe: 6, radius: 140, bandWidth: 3, comb: 0, softBand: false },
        mono:   { ink: 0xFFFFFF, band: 0x2A2A2A, a: 0x000000, b: 0x1A1A1A, stripe: 5, radius: 110, bandWidth: 4, comb: 0, softBand: false },
        paper:  { ink: 0x141414, band: 0xD8D2C4, a: 0xF2EFE6, b: 0xE4DFD2, stripe: 7, radius: 130, bandWidth: 5, comb: 0, softBand: false },
        /* 1.3 calibres: soft halo, and three ink treatments from loud to invisible. */
        sculpt: { ink: 0xDCE6F4, band: 0x2C3A52, a: 0x10141A, b: 0x1E2633, stripe: 6, radius: 200, bandWidth: 7, comb: 0, softBand: true },
        dusk:   { ink: 0xEAEFF5, band: 0x2C3A52, a: 0x10141A, b: 0x1E2633, stripe: 6, radius: 200, bandWidth: 7, comb: 8, softBand: true },
        veil:   { ink: 0x6E4630, band: 0x252D3B, a: 0x10141A, b: 0x1E2633, stripe: 6, radius: 200, bandWidth: 7, comb: 0, softBand: true }
    };

    var THEME_ORDER = ["slate", "sculpt", "dusk", "veil", "ember", "matrix", "mono", "paper"];
    var OFF_PHONE = 0x07080A;

    /*
     * Theme.sample(), verbatim. px/py are glass coordinates counted from the charging port;
     * `outside` means the sample missed the virtual canvas, in which case the ink and the contour
     * band are suppressed but the camouflage stripes still paint — exactly as in Java.
     */
    function blend(from, to, t) {
        if (t <= 0) { return from; }
        if (t >= 1) { return to; }
        var r = Math.round(((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
        var g = Math.round(((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
        var b = Math.round((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
        return (r << 16) | (g << 8) | b;
    }

    function sample(theme, isInk, dist, px, py, outside) {
        var diagonal = Math.floor((px + Math.floor(py / 3)) / theme.stripe);
        var background = (diagonal % 2 === 0) ? theme.a : theme.b;
        if (!outside && isInk) {
            if (theme.comb > 0) {
                return (py % theme.comb) < (theme.comb / 2) ? theme.ink : background;
            }
            return theme.ink;
        }
        if (!outside && dist > 0 && dist <= theme.radius) {
            if (theme.softBand) {
                var falloff = 1 - dist / theme.radius;
                var ring = 0.5 + 0.5 * Math.cos((dist * Math.PI) / theme.bandWidth);
                return blend(background, theme.band, falloff * (0.35 + 0.65 * ring));
            }
            if (((dist / theme.bandWidth) | 0) % 2 === 1) {
                return theme.band;
            }
        }
        return background;
    }

    /* Projector.toSource(): glass (mm, y counted from the port) -> billboard (0..1, 0..1). */
    function toSource(eyeDist, eyeHeightUnused, wMm, hMm, xMm, yMm, out) {
        var t = (hMm + eyeDist) / (yMm + eyeDist);
        out[0] = 0.5 + (xMm * t) / wMm;
        out[1] = (yMm * t) / hMm;
        return out;
    }

    /* The inverse of toSource for a given eye: billboard (u, v) -> glass (mm). */
    function fromSource(eyeDist, wMm, hMm, u, v, out) {
        var denom = (hMm + eyeDist) - v * hMm;
        if (!(denom > 1e-9)) {
            out[0] = NaN;
            out[1] = NaN;
            return out;
        }
        var yMm = (v * hMm * eyeDist) / denom;
        var t = (hMm + eyeDist) / (yMm + eyeDist);
        out[0] = ((u - 0.5) * wMm) / t;
        out[1] = yMm;
        return out;
    }

    function clampIndex(value, max) {
        var i = value | 0;
        /* `|0` truncates toward zero, exactly like the Java (int) cast; negatives are clamped. */
        return i < 0 ? 0 : (i > max ? max : i);
    }

    /**
     * The wallpaper: what the screen has printed on it.
     *
     * @param out      Uint8ClampedArray, width*height*4
     * @param cfg      { width, height, ink, dist, wMm, hMm }
     */
    function render(out, width, height, cfg, eyeDist, eyeHeight, themeName, samples) {
        var theme = THEMES[themeName] || THEMES.slate;
        var srcW = cfg.width, srcH = cfg.height, ink = cfg.ink, dist = cfg.dist;
        var wMm = cfg.wMm, hMm = cfg.hMm;
        samples = Math.max(1, Math.min(3, samples | 0));
        var step = 1 / samples;
        var total = samples * samples;
        var o = 0;

        for (var row = 0; row < height; row++) {
            /* Image row 0 is the far edge of the phone (a BMP is stored bottom-up). */
            var py = height - 1 - row;
            for (var col = 0; col < width; col++) {
                var rSum = 0, gSum = 0, bSum = 0;
                for (var sy = 0; sy < samples; sy++) {
                    var yMm = ((py + (sy + 0.5) * step) / height) * hMm;
                    var t = (hMm + eyeDist) / (yMm + eyeDist);
                    for (var sx = 0; sx < samples; sx++) {
                        var xMm = (((col + (sx + 0.5) * step) / width) - 0.5) * wMm;
                        var u = 0.5 + (xMm * t) / wMm;
                        var v = (yMm * t) / hMm;
                        var rgb;
                        if (u < 0 || u >= 1 || v < 0 || v >= 1) {
                            rgb = sample(theme, false, 0, col, py, true);
                        } else {
                            var idx = clampIndex((1 - v) * (srcH - 1), srcH - 1) * srcW
                                    + clampIndex(u * (srcW - 1), srcW - 1);
                            rgb = sample(theme, ink[idx] > 127, dist[idx], col, py, false);
                        }
                        rSum += (rgb >> 16) & 0xFF;
                        gSum += (rgb >> 8) & 0xFF;
                        bSum += rgb & 0xFF;
                    }
                }
                out[o++] = (rSum / total) | 0;
                out[o++] = (gSum / total) | 0;
                out[o++] = (bSum / total) | 0;
                out[o++] = 255;
            }
        }
        return out;
    }

    /**
     * The illusion: the wallpaper as seen by an eye at (eyeDist, eyeHeight).
     *
     * The engine's canvas mapping is affine in the retina coordinates of a level camera at
     * (0, -designDist, designHeight):
     *
     *     X = x / (y + d)          Y = -h / (y + d)
     *     u = 0.5 + X * (hMm + d) / wMm
     *     v = (hMm + d) / hMm * (1 + d / h * Y)
     *
     * so the design eye's retinal window is the whole billboard. Move the eye and the same window
     * shows a differently-compressed phone — which is exactly what breaking the illusion looks like.
     * At the design position this collapses back onto the billboard, and the build check asserts it.
     */
    function perceive(out, width, height, cfg, eyeDist, eyeHeight, themeName, samples) {
        var theme = THEMES[themeName] || THEMES.slate;
        var srcW = cfg.width, srcH = cfg.height, ink = cfg.ink, dist = cfg.dist;
        var wMm = cfg.wMm, hMm = cfg.hMm;
        var designDist = cfg.designDist, designHeight = cfg.designHeight;
        var glassW = cfg.glassW || 1080, glassH = cfg.glassH || 2400;
        /* Retinal window. The design eye's window is the whole billboard; to keep the demo framed
         * we zoom by sigma, the ratio between how tall the phone looks now and how tall it looked at
         * the design position. sigma is a single uniform number, so it can frame the phone but it
         * cannot undo the change in shape — a scene stretched vertically stays stretched. The zoom
         * is centred on the phone's own image, so the phone always fills the frame. */
        var yNear = -eyeHeight / eyeDist;
        var yFar = -eyeHeight / (hMm + eyeDist);
        var designSpan = (designHeight * hMm) / (designDist * (hMm + designDist));
        if (!(yFar > yNear)) { return out; }
        var sigma = (yFar - yNear) / designSpan;
        var halfX = ((wMm / 2) / (hMm + designDist)) * sigma;
        var yCentre = (yNear + yFar) / 2;
        var yHalf = (designSpan / 2) * sigma;
        samples = Math.max(1, Math.min(3, samples | 0));
        var step = 1 / samples;
        var total = samples * samples;
        var source = [0, 0];
        var o = 0;

        for (var row = 0; row < height; row++) {
            for (var col = 0; col < width; col++) {
                var rSum = 0, gSum = 0, bSum = 0;
                for (var sy = 0; sy < samples; sy++) {
                    var v = 1 - (row + (sy + 0.5) * step) / height;
                    for (var sx = 0; sx < samples; sx++) {
                        var u = (col + (sx + 0.5) * step) / width;
                        var xRetina = (u - 0.5) * 2 * halfX;
                        var yRetina = yCentre + (v - 0.5) * 2 * yHalf;   /* negative: below the horizon */
                        var rgb;
                        if (!(yRetina < -1e-6)) {
                            rgb = OFF_PHONE;
                        } else {
                            var yMm = -eyeHeight / yRetina - eyeDist;
                            var xMm = -xRetina * eyeHeight / yRetina;
                            if (yMm < 0 || yMm > hMm || xMm < -wMm / 2 || xMm > wMm / 2) {
                                rgb = OFF_PHONE;      /* the desk beyond the phone's edges */
                            } else {
                                toSource(designDist, designHeight, wMm, hMm, xMm, yMm, source);
                                if (source[0] < 0 || source[0] >= 1 || source[1] < 0 || source[1] >= 1) {
                                    rgb = sample(theme, false, 0,
                                            (u * glassW) | 0, ((1 - v) * glassH) | 0, true);
                                } else {
                                    var idx = clampIndex((1 - source[1]) * (srcH - 1), srcH - 1) * srcW
                                            + clampIndex(source[0] * (srcW - 1), srcW - 1);
                                    rgb = sample(theme, ink[idx] > 127, dist[idx],
                                            (u * glassW) | 0, ((1 - v) * glassH) | 0, false);
                                }
                            }
                        }
                        rSum += (rgb >> 16) & 0xFF;
                        gSum += (rgb >> 8) & 0xFF;
                        bSum += rgb & 0xFF;
                    }
                }
                out[o++] = (rSum / total) | 0;
                out[o++] = (gSum / total) | 0;
                out[o++] = (bSum / total) | 0;
                out[o++] = 255;
            }
        }
        return out;
    }

    /** Reads the exported billboard PNG into flat ink/dist arrays. Needs a DOM canvas. */
    function loadBillboard(image) {
        var canvas = document.createElement("canvas");
        canvas.width = image.naturalWidth || image.width;
        canvas.height = image.naturalHeight || image.height;
        var context = canvas.getContext("2d");
        context.drawImage(image, 0, 0);
        var data = context.getImageData(0, 0, canvas.width, canvas.height).data;
        var count = canvas.width * canvas.height;
        var ink = new Uint8Array(count);
        var dist = new Uint8Array(count);
        for (var i = 0; i < count; i++) {
            ink[i] = data[i * 4];
            dist[i] = data[i * 4 + 1];
        }
        return { width: canvas.width, height: canvas.height, ink: ink, dist: dist };
    }

    /** Linear interpolation helper used by the camera drift. */
    function mix(a, b, t) {
        return a + (b - a) * t;
    }

    /**
     * Wires the demo up. Two canvases: the glass (static wallpaper) and the view (animated eye).
     *
     * The drift runs 12 s: it starts at the design eye, where the message is readable, then leans
     * away until the letters dissolve into the stripes, then comes back. Pointer drag scrubs the
     * eye position by hand; a theme button repaints everything.
     */
    function mount(glassCanvas, viewCanvas, billboardUrl, options) {
        options = options || {};
        var meta = options.meta || {};
        var viewContext = viewCanvas.getContext("2d");
        var glassContext = glassCanvas ? glassCanvas.getContext("2d") : null;
        var cfg = null;
        var themeName = options.theme || "slate";
        var viewBuffer = null, viewImage = null;
        var glassBuffer = null, glassImage = null;
        var designDist = meta.eyeDist || 120, designHeight = meta.eyeHeight || 35;
        var eye = { dist: designDist, height: designHeight };
        var dragging = false;
        var frame = 0;
        var running = false;
        var animate = options.static ? false : true;
        var paused = false;
        var onChange = options.onChange || function () { };

        function fit(canvas, context2d, maxWidth) {
            var rect = canvas.getBoundingClientRect();
            var dpr = Math.min(global.devicePixelRatio || 1, 2);
            var scale = Math.min(dpr, maxWidth / Math.max(1, rect.width));
            var w = Math.max(60, Math.round(rect.width * scale));
            var h = Math.max(110, Math.round(rect.height * scale));
            if (canvas.width !== w || canvas.height !== h) {
                canvas.width = w;
                canvas.height = h;
            }
            return { w: w, h: h };
        }

        function drawGlass() {
            if (!glassContext || !cfg) { return; }
            var size = fit(glassCanvas, glassContext, 220);
            if (!glassBuffer || glassImage.width !== size.w || glassImage.height !== size.h) {
                glassImage = glassContext.createImageData(size.w, size.h);
                glassBuffer = new Uint8ClampedArray(size.w * size.h * 4);
            }
            render(glassBuffer, size.w, size.h, cfg, designDist, designHeight, themeName, 1);
            glassImage.data.set(glassBuffer);
            glassContext.putImageData(glassImage, 0, 0);
        }

        function drawView() {
            if (!cfg) { return; }
            var size = fit(viewCanvas, viewContext, 300);
            if (!viewBuffer || viewImage.width !== size.w || viewImage.height !== size.h) {
                viewImage = viewContext.createImageData(size.w, size.h);
                viewBuffer = new Uint8ClampedArray(size.w * size.h * 4);
            }
            var samples = size.w > 220 ? 1 : 2;
            perceive(viewBuffer, size.w, size.h, cfg, eye.dist, eye.height, themeName, samples);
            viewImage.data.set(viewBuffer);
            viewContext.putImageData(viewImage, 0, 0);
            onChange(eye);
        }

        function tick() {
            if (!running) { return; }
            frame += 1;
            if (animate && !dragging && !paused) {
                /* 12 s loop: readers start at the design eye, drift up and away, come back. */
                var phase = (frame % 720) / 720;
                var swing = 0.5 - 0.5 * Math.cos(phase * Math.PI * 2);
                eye.dist = mix(designDist, designDist * 0.85, swing);
                eye.height = mix(designHeight, designHeight * 5.4, swing);
            }
            if (animate || dragging) { drawView(); }     /* idle: leave the last frame alone */
            if (global.requestAnimationFrame) {
                global.requestAnimationFrame(tick);
            } else {
                global.setTimeout(tick, 60);
            }
        }

        function pointer(event) {
            var rect = viewCanvas.getBoundingClientRect();
            var x = Math.min(1, Math.max(0, (event.clientX - rect.left) / rect.width));
            var y = Math.min(1, Math.max(0, (event.clientY - rect.top) / rect.height));
            /* Drag left/right to lean further back, up/down to raise the eye off the desk. */
            eye.dist = mix(designDist * 0.7, designDist * 2.4, x);
            eye.height = mix(designHeight * 0.35, designHeight * 5.0, y);
            drawView();
        }

        var image = new global.Image();
        image.onload = function () {
            var loaded = loadBillboard(image);
            cfg = {
                width: loaded.width,
                height: loaded.height,
                ink: loaded.ink,
                dist: loaded.dist,
                wMm: meta.wMm || 70,
                hMm: meta.hMm || 155,
                designDist: designDist,
                designHeight: designHeight,
                glassW: meta.glassW || 1080,
                glassH: meta.glassH || 2400
            };
            drawGlass();
            drawView();
            running = true;
            if (animate && global.requestAnimationFrame) { tick(); }
            if (options.onReady) { options.onReady(); }
        };
        image.src = billboardUrl;

        if (viewCanvas.addEventListener) {
            viewCanvas.addEventListener("pointerdown", function (event) {
                dragging = true;
                animate = false;
                if (viewCanvas.setPointerCapture) { viewCanvas.setPointerCapture(event.pointerId); }
                pointer(event);
            });
            viewCanvas.addEventListener("pointermove", function (event) {
                if (dragging) { pointer(event); }
            });
            viewCanvas.addEventListener("pointerup", function () { dragging = false; });
            viewCanvas.addEventListener("pointercancel", function () { dragging = false; });
        }

        return {
            setTheme: function (name) {
                themeName = name;
                drawGlass();
                drawView();
            },
            setAnimated: function (on) {
                animate = on;
                if (!on) {
                    eye.dist = designDist;
                    eye.height = designHeight;
                    drawView();
                }
            },
            /* freeze the drift where it is, without snapping back to the design eye */
            setPaused: function (value) { paused = !!value; },
            state: function () { return { dist: eye.dist, height: eye.height, theme: themeName }; }
        };
    }

    var api = {
        THEMES: THEMES,
        THEME_ORDER: THEME_ORDER,
        sample: sample,
        blend: blend,
        toSource: toSource,
        fromSource: fromSource,
        render: render,
        perceive: perceive,
        loadBillboard: loadBillboard,
        mount: mount,
        version: 2
    };

    if (typeof module !== "undefined" && module.exports) {
        module.exports = api;
    } else {
        global.TiltIllusion = api;
    }
}(typeof globalThis !== "undefined" ? globalThis : this));
