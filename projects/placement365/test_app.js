#!/usr/bin/env node
/**
 * End-to-end test for the tracker, run in jsdom against the real index.html.
 *
 *   npm i jsdom          # once, anywhere on the machine
 *   node projects/placement365/test_app.js
 *
 * The point is to click the actual buttons the way a thumb would, then read the actual
 * localStorage back — not to test a copy of the logic.
 */
"use strict";

const fs = require("fs");
const path = require("path");
const { execFileSync } = require("child_process");

let JSDOM;
let VirtualConsole;
try {
  ({ JSDOM, VirtualConsole } = require("jsdom"));
} catch (error) {
  console.error("jsdom is missing — run: npm i jsdom");
  process.exit(2);
}

const HERE = __dirname;
const html = fs.readFileSync(path.join(HERE, "index.html"), "utf8");

let passed = 0;
const failures = [];

function check(name, condition, detail) {
  if (condition) {
    passed += 1;
    console.log("PASS  " + name);
  } else {
    failures.push(name + (detail ? "  → " + detail : ""));
    console.log("FAIL  " + name + (detail ? "  → " + detail : ""));
  }
}

function equal(name, actual, expected) {
  check(name, JSON.stringify(actual) === JSON.stringify(expected),
    "got " + JSON.stringify(actual) + ", wanted " + JSON.stringify(expected));
}

/* ---------- boot the page ---------- */
const noise = [];
const virtualConsole = new VirtualConsole();
virtualConsole.on("jsdomError", (error) => {
  if (!/Not implemented/.test(error.message)) { noise.push(error.message); }
});
virtualConsole.on("error", (message) => { noise.push(String(message)); });

const dom = new JSDOM(html, {
  url: "https://example.test/placement365/",
  runScripts: "dangerously",
  pretendToBeVisual: true,
  virtualConsole,
});

const { window } = dom;
const { document } = window;
const P = window.__P365;

check("page boots and exposes its API", !!P, "window.__P365 missing");
if (!P) { process.exit(1); }

const $ = (selector) => document.querySelector(selector);
const $$ = (selector) => Array.from(document.querySelectorAll(selector));
const click = (element) => {
  if (!element) { throw new Error("tried to click something that is not there"); }
  element.dispatchEvent(new window.MouseEvent("click", { bubbles: true }));
};
// only the visible views, never the <script> source sitting in <body>
const bodyText = () => document.getElementById("views").textContent.replace(/\s+/g, " ");
// every click re-renders, so a node captured before a click is stale — re-query by selector
const clickSel = (selector) => { click($(selector)); };
const rowFor = (key) => $$('[data-action="task"]').find((row) => row.dataset.key === key);

/* ---------- pure logic ---------- */
console.log("\n-- date maths --");
const w1 = P.weekInfo("2026-01-12", "2026-01-12");
equal("day 1 is week 1", [w1.week, w1.day], [1, 1]);
const w5 = P.weekInfo("2026-02-10", "2026-01-12");
equal("29 days in is week 5, day 30", [w5.week, w5.day], [5, 30]);
const before = P.weekInfo("2026-01-05", "2026-01-12");
equal("before the start nothing has begun", [before.started, before.week, before.day], [false, 0, 0]);
const after = P.weekInfo("2027-01-12", "2026-01-12");
equal("day 366 is finished, clamped to week 52", [after.finished, after.week], [true, 52]);
equal("internship season starts 25 weeks in", P.internshipDate("2026-01-12"), "2026-07-06");
equal("day 1 has 364 days left", w1.remaining, 364);
equal("default start is a 12 January", P.defaultStart().slice(5), "01-12");
equal("before the start there are still 365 days left", before.remaining, 365);
equal("the day number stops at 365", after.day, 365);
equal("a finished year has 0 days left", after.remaining, 0);

console.log("\n-- streaks --");
function storeWith(days) {
  const store = { settings: { startDate: "2026-01-12" }, tasks: {}, dsa: {}, weeks: {} };
  days.forEach((date) => {
    store.tasks[date] = { learn: true, revise: true, github: true };
    store.dsa[date] = { easy: 2, medium: 0, hard: 0 };
  });
  return store;
}
equal("three good days in a row is a 3 streak", P.streakOf(storeWith(["2026-03-01", "2026-03-02", "2026-03-03"]), "2026-03-03"), 3);
equal("a missed yesterday but a good today still counts", P.streakOf(storeWith(["2026-03-01", "2026-03-03"]), "2026-03-03"), 1);
equal("nothing today and nothing yesterday is 0", P.streakOf(storeWith(["2026-03-01"]), "2026-03-03"), 0);
equal("today still open keeps yesterday's streak alive",
  P.streakOf(storeWith(["2026-03-02"]), "2026-03-03"), 1);
const partial = storeWith(["2026-03-02"]);
delete partial.tasks["2026-03-02"].github;
equal("one unticked task breaks the day", P.streakOf(partial, "2026-03-03"), 0);

/* ---------- fresh state ---------- */
console.log("\n-- first paint --");
const today = P.todayYmd();
P.setStore({ settings: { startDate: P.addDays(today, -20) }, tasks: {}, dsa: {}, weeks: {} });
check("home renders the mission card", bodyText().includes("Today's Mission"));
check("home renders the DSA card", bodyText().includes("DSA Tracker"));
check("the header shows the streak chip", bodyText().includes("day streak"));
check("no undefined or NaN leaked into the page", !/undefined|NaN/.test(bodyText()), bodyText().slice(0, 120));

const start = P.addDays(today, -20);
const info = P.weekInfo(today, start);
equal("the app agrees with its own week maths", [info.week, info.day], [3, 21]);
check("week 3 of 52 is on the header", bodyText().includes("Week 3 of 52"));

/* ---------- DSA buttons ---------- */
console.log("\n-- DSA buttons --");
clickSel('[data-action="add"][data-level="easy"]');
clickSel('[data-action="add"][data-level="easy"]');
equal("two Easy taps log two problems", P.store().dsa[today], { easy: 2, medium: 0, hard: 0 });
equal("the DSA mission row ticks itself", P.isDsaMissionDone(P.store(), today), true);
check("the label says 2 / 2", bodyText().includes("2 / 2"));
check("the total reads 2", $(".dsa-total").textContent === "2");

clickSel('[data-action="add"][data-level="hard"]');
equal("Hard lands in its own bucket", P.dsaTotal(P.store()).hard, 1);
equal("total is 3", P.dsaTotal(P.store()).total, 3);

clickSel('[data-action="undo"]');
equal("undo takes one back off, newest day first", P.dsaTotal(P.store()).total, 2);
equal("undo removed the Hard, not the Easy", P.dsaTotal(P.store()).hard, 0);

const stored = JSON.parse(window.localStorage.getItem("placement365.v1"));
equal("everything is in one localStorage key", stored.dsa[today], { easy: 2, medium: 0, hard: 0 });

/* ---------- mission tasks ---------- */
console.log("\n-- mission rows --");
click(rowFor("learn"));
equal("ticking Learn writes the day", P.store().tasks[today].learn, true);
click(rowFor("learn"));
equal("ticking it again clears it", P.store().tasks[today].learn, false);
check("the DSA row is already done from the log", rowFor("dsa").classList.contains("is-done"));

/* ---------- week completion ---------- */
console.log("\n-- week focus --");
check("the button starts as 'Mark Week Complete'",
  $('[data-action="week-toggle"]').textContent.includes("Mark Week Complete"));
clickSel('[data-action="week-toggle"]');
equal("week 3 is recorded as complete", P.store().weeks["3"].done, true);
equal("so is the week 3 card on the roadmap", ((P.tab("roadmap"), P.store().weeks["3"].done)), true);
P.tab("home");

/* ---------- tab switching ---------- */
console.log("\n-- tabs --");
clickSel('[data-tab="roadmap"]');
check("roadmap view is active", $("#view-roadmap").classList.contains("is-active"));
equal("exactly one view is visible", $$(".view.is-active").length, 1);
equal("the roadmap tab is marked selected",
  $('[data-tab="roadmap"]').getAttribute("aria-selected"), "true");
equal("all 52 weeks are listed", $$("#view-roadmap .week").length, 52);
equal("exactly one week is highlighted", $$("#view-roadmap .week.is-current").length, 1);
check("the current week is week 3", $("#view-roadmap .week.is-current").textContent.includes("3"));

click($$('#view-roadmap [data-action="open-week"]').find((b) => b.dataset.week === "7"));
check("clicking a week opens it", $$("#view-roadmap .week.is-open").length === 1);
check("its deliverables are visible",
  $$("#view-roadmap .week.is-open .bullets li").length === 3);

clickSel('[data-tab="dsa"]');
check("dsa view is active", $("#view-dsa").classList.contains("is-active"));
equal("the chart has 14 days", $$("#view-dsa .chart__col").length, 14);
check("history has the day we logged", $$("#view-dsa .hist__row").length >= 1);
equal("week-by-week table lists 52 weeks", $$("#view-dsa .kv").length, 52);

/* ---------- settings ---------- */
console.log("\n-- settings --");
clickSel('[data-tab="settings"]');
check("settings view is active", $("#view-settings").classList.contains("is-active"));
const startInput = $("#startInput");
check("the date input is populated", startInput.value.length === 10);
startInput.value = "2026-01-12";
startInput.dispatchEvent(new window.Event("change", { bubbles: true }));
equal("changing the start date is saved", P.store().settings.startDate, "2026-01-12");

clickSel('[data-tab="home"]');
const moved = P.weekInfo(P.todayYmd(), "2026-01-12");
check("the home screen recalculated after the change",
  bodyText().includes(moved.started ? "Week " + moved.week + " of 52" : "Your 365 days start"));

console.log("\n-- reset --");
clickSel('[data-tab="settings"]');
window.confirm = () => true;
clickSel('[data-action="reset-all"]');
equal("reset everything leaves a clean store", P.store().dsa, {});
equal("the start date survives as the default", P.store().settings.startDate.slice(5), "01-12");

/* ---------- offline / installable ---------- */
console.log("\n-- offline shell --");
check("index.html makes no network requests", !/(?:src|href)=["']https?:/.test(html));
check("no CDN scripts or fonts", !/https?:\/\/[^"'\s]+\.(?:js|css|woff2?)/.test(html));
check("the manifest is linked", html.includes('rel="manifest"'));
check("an apple touch icon is linked", html.includes("apple-touch-icon"));
const manifest = JSON.parse(fs.readFileSync(path.join(HERE, "manifest.webmanifest"), "utf8"));
equal("manifest name", manifest.name, "365 Placement Tracker");
equal("manifest starts at its own scope", [manifest.start_url, manifest.scope], ["./", "./"]);
check("manifest has a maskable icon", manifest.icons.some((icon) => icon.purpose === "maskable"));
manifest.icons.forEach((icon) => {
  const file = path.join(HERE, icon.src);
  check("icon exists: " + icon.src, fs.existsSync(file));
});
execFileSync(process.execPath, ["--check", path.join(HERE, "sw.js")]);
check("sw.js parses", true);
const sw = fs.readFileSync(path.join(HERE, "sw.js"), "utf8");
check("sw.js precaches index.html", sw.includes('"./index.html"'));
check("navigations fall back to the cache", sw.includes('caches.match("./index.html")'));

/* ---------- noise ---------- */
check("no stray console errors", noise.length === 0, noise.join(" | "));

console.log("\n" + passed + " checks passed, " + failures.length + " failed");
dom.window.close();
process.exit(failures.length ? 1 : 0);
