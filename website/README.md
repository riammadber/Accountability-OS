# GoalFlow Web & iOS PWA (`website/`)

Responsive web version of **GoalFlow (Accountability OS)** for **iOS Safari / PWA**, **Android browsers**, **Tablets**, and **Laptop / PC Desktops** — sharing the exact same Supabase backend, RLS privacy rules, and business logic as the Android app.

## Local Development

```bash
cd website
cp .env.example .env.local
# Fill in VITE_SUPABASE_URL and VITE_SUPABASE_ANON_KEY
npm install
npm run dev
```

## Deploy to Vercel (2 Minutes)

1. Push this repository to GitHub (already done when you run `git push origin main`).
2. Open [Vercel](https://vercel.com) → **Add New Project** → Import `riammadber/Accountability-OS`.
3. Under **Root Directory**, click Edit and select **`website`**.
4. Framework Preset is auto-detected as **Vite** (`Build Command: npm run build`, `Output Directory: dist`).
5. Under **Environment Variables**, add:
   - `VITE_SUPABASE_URL` = your Supabase Project URL
   - `VITE_SUPABASE_ANON_KEY` = your Supabase Publishable / Anon Key
6. Click **Deploy**.

## One-Time Supabase Redirect URL Setup

Open **Supabase Dashboard → Authentication → URL Configuration → Redirect URLs** and add (keeping your existing `accountabilityos://auth-callback`!):

- `https://<your-vercel-domain>.vercel.app/auth-callback`
- `https://<your-vercel-domain>.vercel.app/reset-password`
- `http://localhost:5173/auth-callback`
- `http://localhost:5173/reset-password`

## iOS "Add to Home Screen" (App-like PWA)

1. Open your Vercel URL in **Safari** on iPhone/iPad.
2. Tap **Share** → **Add to Home Screen** → **Add**.
3. Launch GoalFlow from your home screen with full-screen standalone layout, safe-area support, and offline caching.
