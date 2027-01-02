#!/usr/bin/env node
/**
 * Runs preview.html's own inline script against a stub DOM.
 *
 * There is no browser here and the Playwright download is blocked, so this is the closest thing to
 * clicking the page: it loads the script the page ships, paints once, then "clicks" every control
 * group and checks that the frame really changed. It does not check layout or CSS — only that the
 * page's logic runs and responds.
 *
 *   node projects/prism/check_preview_dom.js
 */
"use strict";

const fs = require("fs");
const path = require("path");

const page = path.join(__dirname, "preview.html");
const html = fs.readFileSync(page, "utf8");
const scripts = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)];
if (scripts.length === 0) {
  throw new Error("preview.html has no inline script");
}
const script = scripts[scripts.length - 1][1];

function element(extra = {}) {
  return Object.assign(
    {
      dataset: {},
      style: {},
      attributes: {},
      listeners: {},
      src: "",
      alt: "",
      innerHTML: "",
      parentElement: { style: {} },
      setAttribute(name, value) {
        this.attributes[name] = value;
      },
      getAttribute(name) {
        return this.attributes[name];
      },
      addEventListener(name, handler) {
        this.listeners[name] = handler;
      },
    },
    extra,
  );
}

const frame = element();
const spec = element();
const groups = {
  presets: ["midnight", "obsidian", "aurora", "porcelain", "sakura"].map((preset) =>
    element({ dataset: { preset } }),
  ),
  sizes: ["square", "wide"].map((size) => element({ dataset: { size } })),
  pages: ["clock", "insight"].map((pageName) => element({ dataset: { page: pageName } })),
  modes: ["colour", "tinted"].map((mode) => element({ dataset: { mode } })),
};

global.document = {
  getElementById(id) {
    return id === "frame" ? frame : id === "spec" ? spec : element();
  },
  querySelectorAll(selector) {
    return groups[selector.split(" ")[0].replace("#", "")] || [];
  },
};

new Function(script)();

function fail(message) {
  console.error("check_preview_dom: " + message);
  process.exit(1);
}

if (!frame.src.startsWith("data:image/png;base64,iVBOR")) {
  fail("the page did not paint a frame on load");
}
const fields = (spec.innerHTML.match(/<dt>/g) || []).length;
if (fields === 0) {
  fail("the spec panel is empty");
}
console.log(`loaded     ${frame.alt}  (${fields} spec fields)`);

groups.presets[2].listeners.click();
groups.sizes[1].listeners.click();
groups.pages[1].listeners.click();
if (frame.alt !== "aurora wide insight widget") {
  fail(`state did not follow the clicks, frame is "${frame.alt}"`);
}
if (!frame.src.startsWith("data:image/png;base64,iVBOR")) {
  fail("the frame lost its image after switching");
}
console.log(`clicked    ${frame.alt}`);

groups.modes[1].listeners.click();
if (frame.alt !== "aurora wide insight tinted widget") {
  fail(`tinted mode did not switch, frame is "${frame.alt}"`);
}
const tintedFields = (spec.innerHTML.match(/<dt>/g) || []).length;
if (!spec.innerHTML.includes("accented")) {
  fail("the spec panel does not report the accented mode");
}
console.log(`tinted     ${frame.alt}  (${tintedFields} spec fields)`);
console.log("ok - paints on load, reacts to palette, size, page and mode");
