# Retrieve website

Live at **https://retrieve-cs9.pages.dev** (Cloudflare Pages, built from `web/` on every push to `main`).
This README lives outside `web/` because Cloudflare publishes every file in that folder.

The landing page and privacy policy for the Retrieve app. Plain static files with no build step and no
dependencies.

```
web/
  index.html        landing page
  privacy.html      privacy policy (also the URL for the Play Console)
  404.html          Cloudflare Pages serves this for unknown paths
  _headers          security and cache headers (Cloudflare Pages)
  robots.txt
  assets/
    styles.css      all styles; colours match app/src/main/java/.../ui/theme/Theme.kt
    main.js         hero demo typing loop + scroll reveals
    favicon.svg     the launcher icon
    apple-touch-icon.png, og.png, qr-play.svg   generated, see below
```

## Preview locally

```sh
python3 -m http.server 8000 -d web     # then open http://localhost:8000
```

`_headers` only applies on Cloudflare. Locally the CSP isn't enforced.

## Deploy to Cloudflare Pages

**Git integration (deploys on every push to `main`):**

1. Push the repo to GitHub.
2. Cloudflare dashboard → Workers & Pages → Create → Pages → Connect to Git → pick the repo.
3. Build settings:
   - Framework preset: **None**
   - Build command: *(leave empty)*
   - Build output directory: **`web`**
   - Root directory: *(leave empty)*
4. After the first deploy: Settings → Builds → **Build watch paths** → include `web/*`, so app-only commits
   don't redeploy the site.
5. The site is live at `https://<project-name>.pages.dev`. Add a custom domain under Custom domains when you have one.

Cloudflare serves `privacy.html` at `/privacy` too. Use `https://retrieve-cs9.pages.dev/privacy` as the Play Console privacy policy URL.

**Or upload from the terminal** (no Git connection):

```sh
npx wrangler pages deploy web --project-name retrieve
```

## Regenerate the images

```sh
scripts/web/build_assets.sh
```

This renders `og.png` from `scripts/web/og.html` and `apple-touch-icon.png` from the favicon with headless
Chrome. It also makes `qr-play.svg` with macOS Core Image, and the script fails unless the QR decodes back to the Play URL.
Re-run it after changing the Play URL or the OG copy.
