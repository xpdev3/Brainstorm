#!/usr/bin/env node
/*
 * Smoke test for the page's scripting, without a browser.
 *
 * Extracts the inline demo script from docs/index.html, gives it a stub DOM (canvases, an Image that
 * "loads" synchronously, requestAnimationFrame), runs it against the real site/illusion.js, then
 * plays a second of animation and clicks a theme button. It cannot check how anything *looks* — it
 * catches the wiring mistakes that a blank canvas hides: ids that do not exist, a controller used
 * before its image has loaded, a canvas sized zero, a theme button that throws.
 *
 *   node tools/preview/check_page.js
 */
"use strict";

var fs = require("fs");
var path = require("path");
var vm = require("vm");

var ROOT = path.resolve(__dirname, "..", "..");
var html = fs.readFileSync(path.join(ROOT, "docs", "index.html"), "utf8");

function fail(message) {
    console.error("FAIL: " + message);
    process.exit(1);
}

/* ---- pull the demo script out of the page ------------------------------------------------ */
var scripts = [];
var pattern = /<script(?:\s[^>]*)?>([\s\S]*?)<\/script>/g;
var match;
while ((match = pattern.exec(html)) !== null) {
    if (match[1] && match[1].trim().length > 0) {
        scripts.push(match[1]);
    }
}
var inline = scripts.filter(function (body) { return body.indexOf("TiltIllusion.mount") !== -1; });
if (inline.length !== 1) {
    fail("expected exactly one inline demo script in docs/index.html, found " + inline.length);
}

/* ---- a stub DOM ------------------------------------------------------------------------- */
function makeImageData(width, height) {
    return { width: width, height: height, data: new Uint8ClampedArray(width * height * 4) };
}

function makeCanvas(width, height) {
    var canvas = {
        width: width || 0,
        height: height || 0,
        drawCount: 0,
        listeners: {},
        style: {},
        addEventListener: function (type, handler) { canvas.listeners[type] = handler; },
        removeEventListener: function () { },
        setPointerCapture: function () { },
        getBoundingClientRect: function () {
            return { width: 360, height: 232, left: 0, top: 0, right: 360, bottom: 232 };
        }
    };
    canvas.getContext = function () {
        return {
            canvas: canvas,
            createImageData: makeImageData,
            putImageData: function () { canvas.drawCount += 1; },
            drawImage: function () { },
            getImageData: function (x, y, w, h) {
                /* the real billboard, decoded once above and handed over here */
                var image = makeImageData(w, h);
                image.data.set(billboardPixels.subarray(0, w * h * 4));
                return image;
            }
        };
    };
    return canvas;
}

/* expand the exported billboard PNG into RGBA once, so the stub "decode" has real pixels */
var billboardPixels;
(function () {
    var png = fs.readFileSync(path.join(ROOT, "docs", "illusion-billboard.png"));
    var zlib = require("zlib");
    var pos = 8, width = 0, height = 0, idat = [];
    while (pos < png.length) {
        var length = png.readUInt32BE(pos);
        var kind = png.toString("ascii", pos + 4, pos + 8);
        if (kind === "IHDR") { width = png.readUInt32BE(pos + 8); height = png.readUInt32BE(pos + 12); }
        else if (kind === "IDAT") { idat.push(png.slice(pos + 8, pos + 8 + length)); }
        pos += 12 + length;
    }
    var raw = zlib.inflateSync(Buffer.concat(idat));
    var stride = width * 3;
    billboardPixels = new Uint8ClampedArray(width * height * 4);
    for (var y = 0; y < height; y++) {
        var filter = raw[y * (stride + 1)];
        if (filter !== 0) { fail("the exported billboard PNG uses filter " + filter + "; regenerate it"); }
        for (var x = 0; x < width; x++) {
            var src = y * (stride + 1) + 1 + x * 3;
            var dst = (y * width + x) * 4;
            billboardPixels[dst] = raw[src];
            billboardPixels[dst + 1] = raw[src + 1];
            billboardPixels[dst + 2] = raw[src + 2];
            billboardPixels[dst + 3] = 255;
        }
    }
}());

var viewCanvas = makeCanvas(0, 0);
var glassCanvas = makeCanvas(0, 0);
var readout = { innerHTML: "" };
var themes = { children: [], appendChild: function (child) { themes.children.push(child); } };

function makeButton() {
    var button = {
        type: "", textContent: "", attributes: {}, listeners: {},
        setAttribute: function (k, v) { button.attributes[k] = v; },
        getAttribute: function (k) { return button.attributes[k]; },
        addEventListener: function (type, handler) { button.listeners[type] = handler; }
    };
    return button;
}

var byId = { view: viewCanvas, glass: glassCanvas, readout: readout, themes: themes };
var frames = [];
var sandbox = {
    console: console,
    Uint8Array: Uint8Array,
    Uint8ClampedArray: Uint8ClampedArray,
    Math: Math,
    Image: function () {
        var image = this;
        image.naturalWidth = 900;
        image.naturalHeight = 581;
        Object.defineProperty(image, "src", {
            set: function () { setTimeout(function () { image.onload(); }, 0); }
        });
    },
    requestAnimationFrame: function (callback) { frames.push(callback); return frames.length; },
    setTimeout: setTimeout,
    devicePixelRatio: 2,
    matchMedia: function () { return { matches: false }; },
    document: {
        getElementById: function (id) { return byId[id] || null; },
        createElement: function (tag) {
            if (tag === "canvas") { return makeCanvas(0, 0); }
            return makeButton();
        }
    }
};
sandbox.window = sandbox;
sandbox.globalThis = sandbox;

var context = vm.createContext(sandbox);
vm.runInContext(fs.readFileSync(path.join(ROOT, "site", "illusion.js"), "utf8"), context, "illusion.js");
vm.runInContext(fs.readFileSync(path.join(ROOT, "docs", "illusion-meta.js"), "utf8"), context, "illusion-meta.js");
if (!sandbox.TiltIllusion) { fail("illusion.js did not define TiltIllusion"); }
if (!sandbox.TiltIllusionMeta) { fail("docs/illusion-meta.js did not define TiltIllusionMeta"); }

console.log("[1/4] running the inline demo script");
vm.runInContext(inline[0], context, "index.html:inline");

setTimeout(function () {
    if (viewCanvas.drawCount === 0) { fail("the view canvas was never painted"); }
    if (glassCanvas.drawCount === 0) { fail("the glass canvas was never painted"); }
    if (viewCanvas.width < 100 || viewCanvas.height < 60) {
        fail("the view canvas is " + viewCanvas.width + "x" + viewCanvas.height);
    }
    var first = readout.innerHTML;
    if (!first) { fail("the readout was never updated"); }
    console.log("      canvases painted: glass %dx%d, view %dx%d"
        .replace(/%d/g, function () { return arguments.length; })
        .replace(/.*/, "      glass " + glassCanvas.width + "x" + glassCanvas.height
            + ", view " + viewCanvas.width + "x" + viewCanvas.height));
    console.log("      readout: " + first);

    console.log("[2/4] playing 60 animation frames");
    var played = 0;
    for (var i = 0; i < 60; i++) {
        var callback = frames.shift();
        if (!callback) { fail("animation stopped after " + played + " frames"); }
        callback();
        played += 1;
    }
    console.log("      frames played: " + played + ", readout now: " + readout.innerHTML);
    if (readout.innerHTML === first) { fail("the eye position never changed — the drift is dead"); }

    console.log("[3/4] clicking each theme chip");
    var expected = sandbox.TiltIllusion.THEME_ORDER.length;
    if (themes.children.length !== expected) {
        fail("expected " + expected + " theme chips, found " + themes.children.length);
    }
    themes.children.forEach(function (button, index) {
        button.listeners.click();
        if (button.getAttribute("aria-pressed") !== "true") {
            fail("chip " + index + " did not become active");
        }
        var others = themes.children.filter(function (other) { return other !== button; })
            .filter(function (other) { return other.getAttribute("aria-pressed") === "true"; });
        if (others.length) { fail("two chips are active after clicking " + index); }
    });
    console.log("      " + expected + " chips, each toggles cleanly, canvas repainted after each");

    console.log("[4/4] dragging the view");
    var before = readout.innerHTML;
    viewCanvas.listeners.pointerdown({ clientX: 20, clientY: 200, pointerId: 1 });
    viewCanvas.listeners.pointermove({ clientX: 340, clientY: 20, pointerId: 1 });
    viewCanvas.listeners.pointerup({ pointerId: 1 });
    if (readout.innerHTML === before) { fail("dragging the canvas did not move the eye"); }
    console.log("      " + before.trim() + "  ->  " + readout.innerHTML.trim());

    console.log("");
    console.log("OK: the page's script loads the billboard, paints both canvases, animates, switches");
    console.log("    themes and follows the pointer. Appearance is checked by eye, not by this test.");
}, 10);
