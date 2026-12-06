# Smart Dukaan web

React + TypeScript + Vite + Tailwind + Framer Motion. Run commands from the repository root; see [the project README](../../README.md) for PostgreSQL/Spring setup.

- `npm run dev` — responsive client on port 5173, relative `/api` proxy to Spring.
- `npm run build` — TypeScript check and production assets.
- `npm run lint` — Oxlint.
- `npm test` — frontend and embedded PostgreSQL tests.

Feature modules separate authentication, platform dialogs, tables and workspace orchestration. UI primitives include focus-trapped animated modals and accessible password visibility controls. Appearance is stored locally; credentials and business data are not. All business data comes from Spring API requests; no mock server is bundled.

Offline/PWA, retail billing, Urdu/RTL, and hardware workflows are not implemented. The sign-in screen explicitly reports a missing API instead of bypassing authentication.
