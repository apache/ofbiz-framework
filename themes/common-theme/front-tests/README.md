# Front-end safety net for the common-theme

Tests that let the front-end revamp (library clean-up, unified loading and initialisation of the widget libraries,
native widgets) change the implementation **without changing the behaviour**. Nothing here is served by the
webapp: this folder is deliberately outside `webapp/`.

| Layer | What it checks | Needs a server? | Command |
|---|---|---|---|
| **Ratchet** (`scripts/ratchet.mjs`) | Counts of the legacy patterns to remove (`importLibrary`, hard-coded `/common/js/…` paths, inline `<script>` / `onclick=`, `javascript:` targets, jQuery UI widget calls, synchronous XHR, `eval`…), in the framework and, when checked out next to it, in `applications/` and `plugins/`. A counter can only go **down**. | no | `npm run ratchet:check` |
| **Unit** (`unit/`, Vitest + jsdom) | The real `OfbizUtil.js` loaded with jQuery / jQuery UI / DOMPurify: pure helpers, DOM helpers, the public global API. Characterization tests: they pin today's behaviour. | no | `npm test` |
| **E2E behaviour** (`e2e/gallery-*.spec.js`, Playwright) | Every widget of the *Widget Gallery* page works in a real browser: dates, lookups, drop-downs, masks, rich text, notifications, ajax areas (including re-initialisation after a DOM update), modal, drawer, collapsible panels, row selection, in-place editor. Console, network and CSP are recorded. | yes | `npm run e2e:functional` |
| **E2E visual** (`e2e/gallery-visual.spec.js`) | Screenshots of the gallery sections and of the interactive states (calendar, modal, drawer, notification), per theme. | yes | `npm run e2e:baseline`, then `npm run e2e:visual` |
| **E2E dates** (`e2e/dates-locale-timezone.spec.js`) | What the date widgets post and how the framework reads it, for 6 combinations of browser (language, time zone) and OFBiz session (locale, time zone), summer time changes, and the formats the server refuses. First theme of `OFBIZ_THEMES` only. **Changes the locale and time zone of the test user** and puts them back to English and the server time zone (every test also sets them at its start, `e2e/fixtures.js`). Use `OFBIZ_USER` / `OFBIZ_PASS` with another login to keep using `admin` in a browser while the tests run. | yes | `npx playwright test e2e/dates-locale-timezone.spec.js` |
| **E2E dates from the server** (`e2e/dates-from-server.spec.js`) | The other direction: the gallery page `WebtoolsWidgetGalleryDateRender` gives the date widgets typed values (Timestamp, java.sql.Date, java.sql.Time, as a form gets them from the entity engine) and the tests check what the user reads, in 6 sessions and 6 instants (summer / winter time changes). Records two known defects of OFBiz (a Date or a Time is rendered through the time zone of the session) as `test.fail`. Same side effect on the test user as the previous line. | yes | `npx playwright test e2e/dates-from-server.spec.js` |
| **Head resources** (`scripts/head-resources.mjs`) | The ordered list of scripts and style sheets of the `<head>` of 6 pages (gallery, main, lookup, find party, login) for the 5 themes, as sent by the server. Used to compare before / after a refactoring of the templates: `node scripts/head-resources.mjs before.json`, then again after the change, then `node scripts/head-resources.mjs --diff before.json after.json`. | yes | see left |

## Prerequisites

* `./gradlew npmInstall` (installs the libraries of the theme, which the unit tests load).
* Java 25, `./gradlew loadAll` (demo data, `admin` / `ofbiz`), `./gradlew ofbiz` running on <https://localhost:8443>.
* In this folder: `npm install` then `npx playwright install chromium`.

## The widget gallery

`/webtools/control/WebtoolsWidgetGallery` (menu *Web Tools* → *Widget Gallery*, sources in
`framework/webtools/widget/WidgetGallery{Screens,Forms}.xml`) renders one example of every front-end widget with
deterministic values. It lives in the framework, so the framework CI job (which starts OFBiz) can run the tests
without the applications. The ids of the screenlets and of the fields are used by the tests: keep them stable.

* `?galleryMessages=event|error|both` renders event / error messages with the page.
* `WebtoolsWidgetGalleryEcho` / `WebtoolsWidgetGalleryError` answer ajax submissions with a JSON event / error message.
* To cover a new widget: add a field (or a form) to the gallery, then a test in `gallery-widgets.spec.js`.

## Running the e2e tests

```
OFBIZ_URL=https://localhost:8443   # default
OFBIZ_USER=admin OFBIZ_PASS=ofbiz  # defaults
OFBIZ_THEMES=COMMON,FLAT_GREY,BLUELIGHT,HELVETICUS_EMERALD,TOMAHAWK,RAINBOWSTONE_SAPHIR   # default: HELVETICUS_EMERALD
npm run e2e:functional
```

The visual theme is a **user preference** of the test user: the tests run one theme after the other (a single worker)
and set the preference before each project. It stays set to the last theme afterwards.

Reports: `e2e-report/` (HTML) and `e2e-results/metrics-<theme>.json` (scripts, stylesheets, duplicated resources,
console warnings, **CSP violations**) — the figures to compare before / after a change.

### Implementation-specific selectors

Everything that depends on *which library* renders a widget (jGrowl toasts, jQuery UI dialog / datepicker,
select2…) is in `e2e/selectors.js`. Replacing a library means updating that file; the behaviour tests stay as they are.

### Known problems of the current code

Tests that describe a behaviour the current code does **not** have are written with `test.fail(true, reason)`: they
pass while the problem exists and **fail when it is fixed**, as a reminder to remove the annotation.
Problems seen in the page's network / console are listed in `KNOWN_ISSUES` (`e2e/fixtures.js`); an entry that no longer
occurs fails the smoke test and must be removed. These lists only shrink.

### Videos

`OFBIZ_VIDEO=1 OFBIZ_SLOWMO=250 npx playwright test e2e/gallery-widgets.spec.js --headed` records one video per test
(`e2e-results/<test>/video.webm`); `OFBIZ_SLOWMO` is the pause in milliseconds between two actions, to follow the clicks.

### Visual baseline

Reference screenshots are not committed (size, fonts and browser build make them machine specific). Take them on the
revision you consider correct (trunk) **before** starting a change, on the machine that runs the comparison:

```
git switch trunk
npm run e2e:baseline      # writes e2e/__screenshots__/<theme>/…
git switch <your branch>
npm run e2e:visual
```

## The ratchet

```
npm run ratchet                       # report
npm run ratchet -- --details          # where each pattern is
npm run ratchet:check                 # fails when a counter went up (used by CI, framework only)
npm run ratchet:update                # after an improvement: lock the new, lower numbers in
```

`ratchet-baseline.json` holds the counters of the three repositories as of the start of the revamp. The CI job of the
framework checks `--roots=framework`. `applications/` and `plugins/` are checked locally while they are checked out
next to the framework. The tests and the gallery are not counted.
