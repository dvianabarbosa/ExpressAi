# Dependency licenses

ExpressAi is licensed under AGPL-3.0-only (see `LICENSE`). These reports list the licenses of what
it depends on at runtime, generated for the first public release. Regenerate them when
dependencies change.

| Report | Covers | Generated with |
|---|---|---|
| `backend-maven.txt` | Backend runtime dependencies (test scope excluded) | `mvn org.codehaus.mojo:license-maven-plugin:aggregate-add-third-party -Dlicense.excludedScopes=test`, run in `backend/` |
| `web-app-summary.txt`, `web-app.csv` | Web app production dependencies | `npx license-checker --production --excludePrivatePackages --summary` (and `--csv`), run in `frontend/` |
| `docs-site-summary.txt`, `docs-site.csv` | Docs site production dependencies | the same command, run in `docs-site/` |
| `voice-agent.csv` | Voice agent runtime dependencies | `pip-licenses --from=mixed --format=csv --with-urls` in a clean virtualenv with `voice/requirements.txt` installed |

## Result

No dependency is licensed under the SSPL, the BUSL or a non-commercial license. What the reports
contain:

- **Permissive:** MIT, Apache-2.0, BSD-2/3-Clause, ISC, 0BSD, MIT-0, CC0-1.0, BlueOak-1.0.0,
  Python-2.0, PSF-2.0, Zlib.
- **Weak copyleft, compatible with AGPL-3.0:** the Eclipse licenses (EPL-1.0, EPL-2.0, EDL-1.0),
  GPL-2.0 with the Classpath Exception (the Jakarta APIs), LGPL-2.1 (Hibernate), LGPL-3.0-or-later
  (the prebuilt `sharp-libvips` image library that `next/image` loads), and MPL-2.0. They are used
  as unmodified libraries.
- **Dual licensed:** `jszip` (MIT OR GPL-3.0-or-later) is used under MIT. `logback` is EPL-1.0 and
  LGPL.
- **Data:** `caniuse-lite` is CC-BY-4.0 browser-support data used at build time.

## Voice agent: two LiveKit components are not open source

- `livekit-plugins-noise-cancellation` is under LiveKit's terms of service, and only works against
  LiveKit Cloud. `voice/agent.py` imports it inside a `try`, so the agent runs without it and
  simply skips noise cancellation. A self-hoster who runs their own LiveKit server can remove it
  from `voice/requirements.txt`.
- `livekit-local-inference` carries the LiveKit model license for its bundled models.

Neither is part of this repository's code, and neither is needed to run the backend or the web
app.
