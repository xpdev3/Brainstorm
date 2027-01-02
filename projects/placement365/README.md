# 365 Placement Tracker

A mobile-first, offline study tracker for one year of placement prep: a 52-week roadmap, a daily
mission, a DSA log with a 500-problem goal, a streak, and a countdown to internship season. It
installs to a phone home screen as a PWA and keeps **everything in `localStorage`** — no backend, no
account, no network calls after the first load.

<img src="icons/icon-192.png" width="88" height="88" alt="365 Tracker icon">

---

## Files, in plain English

| file | what it is |
| --- | --- |
| `index.html` | The entire app: markup, CSS and JavaScript in one file. This is the only file you edit. |
| `manifest.webmanifest` | Tells the phone the app's name, icon, colours and that it should open full-screen (no browser bar). |
| `sw.js` | The service worker. It saves a copy of the app so it opens with no internet. Network-first for the page, cache-first for everything else. |
| `icons/` | The four PNG icons (192, 512, a maskable 512, and the 180px Apple touch icon). |
| `make_icons.py` | Regenerates those icons from code — a 5×7 font, a gradient and a zlib PNG writer, no image library. |
| `test_app.js` | 69 checks that drive the real page in jsdom: clicks the buttons, reads `localStorage` back. |
| `README.md` | This file. |

Nothing else is required. No frameworks, no build step, no CDN — the page makes zero network
requests, which is what makes it work offline and on a locked-down phone.

## The look, in one paragraph

Dark, but not flat: the page sits on `#080D18` with three soft radial lights behind it and a 5%
grain on top, so on an OLED phone it reads as depth rather than black. Everything is built from
tokens at the top of `index.html` (`--bg`, `--text`, `--muted`, `--dim`, four accents, three radii,
two shadows, one easing curve) — change them there and the whole app follows. Each card carries an
accent that matches its job: amber for the week's focus, mint for DSA, blue for daily tasks, violet
for counts and backups. Numbers are tabular everywhere, so they stop jittering as they count up.
Motion is two gestures only — cards rising when you change tab, and a 7% pop when a problem is
logged — and both stop entirely if the phone asks for reduced motion.

## What is on each screen

**Home** — today's date, streak chip, week progress; Today's Mission (4 tasks, the DSA one ticks
itself once two problems are logged); This Week Focus (week number, phase, title, three
deliverables, *Mark Week Complete*); DSA Tracker (big total, today, this week, Easy/Medium/Hard +1,
a −1 undo, three progress bars, per-difficulty counts); Countdown (days left in 365, days to
internship season).

**Roadmap** — all 52 weeks, current one highlighted, tap any week to open its three deliverables,
its solved count against the weekly target, and a complete toggle.

**DSA** — big total, year/week bars, last 14 days as bars, a history list by date with the
difficulty split, and a week-by-week table for all 52 weeks.

**Settings** — start date (default 12 January), where you are, storage used, Export/Import a JSON
backup, Add to Home Screen, and the two resets.

## The rules it follows

- **Week and day** come from the start date every time the page renders: `week = floor(days since / 7) + 1`,
  `day = days since + 1`. Change the start date and everything recalculates; history stays put.
- **Two problems a day** is the daily target, so a week's target is 14. The year goal is 500 — the
  three bars measure different things on purpose (day, week, year).
- **The streak** counts consecutive days where all four mission tasks are done, ending today or
  yesterday. A day with only three ticks does not count; today being unfinished does not break a
  streak that is still alive from yesterday.
- **Undo (−1)** takes one problem off the newest day that has any, hardest first (Hard → Medium →
  Easy), and removes the day entirely when it hits zero.
- **Nothing is graded.** Marking a week complete is your own record.

## Run it on your phone

### Option A — the hosted copy

If this repository is deployed (it is, at `tiltsecret.vercel.app`), open:

```
https://tiltsecret.vercel.app/placement365/
```

Then **Chrome on Android**: ⋮ menu → *Install app* (or *Add to Home screen*).
**Safari on iPhone**: Share → *Add to Home Screen*.
It opens full screen, with no address bar, and works with the phone in aeroplane mode.

### Option B — GitHub Pages, your own copy

1. Create a public repo (for example `placement365`).
2. Upload the contents of **this folder** — `index.html`, `manifest.webmanifest`, `sw.js`,
   `icons/` — to the root of that repo. Keep the folder names.
3. Repo → **Settings → Pages** → Source: *Deploy from a branch* → Branch: `main`, folder `/ (root)` →
   **Save**.
4. Wait a minute, then open `https://<your-user>.github.io/placement365/` on the phone.
5. Add to Home Screen the same way as above.

There is no build step and no keys to configure, so this works first time.

### Option C — just this repo

Any static server will do, e.g. `python3 -m http.server` in this folder and open
`http://<your-computer-ip>:8000/` on the phone. Service workers need `https://` or `localhost`,
so offline install only works from a real host.

**Check it really works offline:** open the app once while online, then turn on aeroplane mode and
open it from the home screen. It should load instantly and keep your ticks. If you see the browser's
"no internet" page instead, the service worker did not register — reload once online and try again.

## Where your data lives

One `localStorage` key: **`placement365.v1`**. One JSON object:

```json
{
  "v": 1,
  "settings": { "startDate": "2027-01-12" },
  "tasks":  { "2027-01-12": { "dsa": false, "learn": true, "revise": true, "github": false } },
  "dsa":    { "2027-01-12": { "easy": 2, "medium": 1, "hard": 0 } },
  "weeks":  { "3": { "done": true, "at": "2027-01-27T05:31:00.000Z" } },
  "extras": []
}
```

`tasks` and `dsa` are keyed by `YYYY-MM-DD`, so every day is saved separately and ticking a box
never rewrites other days. `weeks` is keyed by week number. If you clear site data or
"Reset everything", the object is deleted — use **Export** in Settings first if you care.

## Testing it

```bash
npm i jsdom                      # once
node projects/placement365/test_app.js
```

69 checks: date maths (day 1, week 5 day 30, before-start, day 366, internship date), streak edge
cases, every button on Home, week completion, all four tabs, the start-date change, reset, and the
offline shell (no external URLs, manifest, icons, service worker parses).

```console
$ NODE_PATH=/tmp/node_modules node projects/placement365/test_app.js
...
69 checks passed, 0 failed
```

## Honest limits

- **Per browser, per phone.** Data does not sync between devices; that is the trade for having no
  backend. Export/Import moves it by hand.
- **iOS can evict storage** for websites you have not installed, after a week or so of not opening
  them. Once it is on the home screen it is treated like an app and is safe. Export is the belt and
  braces.
- **No screenshots in this repo.** The page was tested for behaviour in jsdom, but this sandbox has
  no browser with the libraries Chromium needs, so it was not visually screenshotted here. Open it
  and judge the look yourself — the CSS is all in `index.html`, in one `<style>` block.
- **The plan is data, not magic.** To change a week, edit the `ROADMAP` array in `index.html`
  (`w`, `phase`, `title`, `d` for the three deliverables). Nothing else needs touching.
