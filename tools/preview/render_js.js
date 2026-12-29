#!/usr/bin/env node
/*
 * Head-less driver for site/illusion.js: renders frames in Node so the build check can compare them
 * with the Java engine. Not shipped to the browser.
 *
 *   node tools/preview/render_js.js <job.json>
 *
 * The job names a billboard dump (uint32 width, uint32 height, ink bytes, dist bytes), the optics
 * constants, and a list of frames to render. Each frame is written as raw RGB24.
 */
"use strict";

var fs = require("fs");
var path = require("path");

var jobPath = process.argv[2];
if (!jobPath) {
    console.error("usage: render_js.js <job.json>");
    process.exit(2);
}
var job = JSON.parse(fs.readFileSync(jobPath, "utf8"));

var TiltIllusion = require(path.resolve(job.illusion || "site/illusion.js"));

var dump = fs.readFileSync(job.billboard);
var billboardWidth = dump.readUInt32LE(0);
var billboardHeight = dump.readUInt32LE(4);
var count = billboardWidth * billboardHeight;
var cfg = {
    width: billboardWidth,
    height: billboardHeight,
    ink: new Uint8Array(dump.buffer, dump.byteOffset + 8, count),
    dist: new Uint8Array(dump.buffer, dump.byteOffset + 8 + count, count),
    wMm: job.meta.wMm,
    hMm: job.meta.hMm,
    designDist: job.meta.eyeDist,
    designHeight: job.meta.eyeHeight,
    glassW: job.meta.glassW || 1080,
    glassH: job.meta.glassH || 2400
};

var summary = [];
job.frames.forEach(function (frame) {
    var pixels = frame.width * frame.height;
    var rgba = new Uint8ClampedArray(pixels * 4);
    var started = process.hrtime.bigint();
    if (frame.kind === "view") {
        TiltIllusion.perceive(rgba, frame.width, frame.height, cfg,
            frame.eyeDist, frame.eyeHeight, frame.theme, frame.samples || 1);
    } else if (frame.kind === "billboard") {
        /* The readable reference: the billboard sampled straight, no optics in the way. */
        var theme = TiltIllusion.THEMES[frame.theme] || TiltIllusion.THEMES.slate;
        var o = 0;
        var sub = frame.samples || 1;
        var step = 1 / sub;
        var total = sub * sub;
        for (var row = 0; row < frame.height; row++) {
            for (var col = 0; col < frame.width; col++) {
                var rs = 0, gs = 0, bs = 0;
                for (var sy = 0; sy < sub; sy++) {
                    var v = 1 - (row + (sy + 0.5) * step) / frame.height;
                    for (var sx = 0; sx < sub; sx++) {
                        var u = (col + (sx + 0.5) * step) / frame.width;
                        var r = Math.min(billboardHeight - 1,
                            Math.max(0, ((1 - v) * (billboardHeight - 1)) | 0));
                        var c = Math.min(billboardWidth - 1,
                            Math.max(0, (u * (billboardWidth - 1)) | 0));
                        var idx = r * billboardWidth + c;
                        var colour = TiltIllusion.sample(theme, cfg.ink[idx] > 127, cfg.dist[idx],
                            (u * cfg.glassW) | 0, ((1 - v) * cfg.glassH) | 0, false);
                        rs += (colour >> 16) & 255;
                        gs += (colour >> 8) & 255;
                        bs += colour & 255;
                    }
                }
                rgba[o++] = (rs / total) | 0;
                rgba[o++] = (gs / total) | 0;
                rgba[o++] = (bs / total) | 0;
                rgba[o++] = 255;
            }
        }
    } else {
        TiltIllusion.render(rgba, frame.width, frame.height, cfg,
            frame.eyeDist, frame.eyeHeight, frame.theme, frame.samples || 1);
    }
    var millis = Number(process.hrtime.bigint() - started) / 1e6;
    var rgb = Buffer.alloc(pixels * 3);
    for (var i = 0; i < pixels; i++) {
        rgb[i * 3] = rgba[i * 4];
        rgb[i * 3 + 1] = rgba[i * 4 + 1];
        rgb[i * 3 + 2] = rgba[i * 4 + 2];
    }
    var out = path.join(job.out, frame.id + ".rgb");
    fs.writeFileSync(out, rgb);
    summary.push({ id: frame.id, file: out, width: frame.width, height: frame.height,
        millis: Math.round(millis * 100) / 100 });
});

fs.writeFileSync(path.join(job.out, "index.json"), JSON.stringify(summary, null, 2));
console.log(JSON.stringify(summary));
