# 0004: No CORS in the request path; one public entry point

**Status:** accepted

## Context

The public demo is: browser → `https://<project>.vercel.app` (React) → Vercel rewrite of `/api/*` → ngrok static
domain → api-gateway on a laptop. Locally, the Vite dev server (or nginx in Docker) serves the UI.

## Decision

- The frontend only ever calls the relative path `/api` (`VITE_API_BASE_URL`). In production the Vercel rewrite,
  and in development the Vite proxy / nginx, forward it to the gateway. Every browser request is therefore
  **same-origin**, so no CORS preflight happens and no `Access-Control-Allow-*` header is needed.
- The gateway keeps a config-driven `zerosum.gateway.cors-allowed-origins` list, **empty by default**, only as a
  fallback (e.g. a UI on a different origin during an experiment). An empty list means cross-origin browser calls
  are refused.
- The gateway is the only published port. It routes `/api/v1/**` only (no `/internal/**`), requires a JWT on
  everything except register/login, rate-limits per client IP (in-memory fixed window; no Redis), caps request
  bodies at 64 KB, and serves only `/livez` and `/readyz` publicly. Actuator (metrics, health details) is on an
  unpublished management port. The `demo` profile turns off Swagger UI and API docs in every service.

## Consequences

- No wildcard origins, no credentials-with-CORS pitfalls, nothing to keep in sync when the Vercel URL changes.
- The rewrite destination (`frontend/vercel.json`) is the single place that knows where the backend lives. Moving
  to an always-on VM later changes only that line.
- The client IP comes from `X-Forwarded-For` (`server.forward-headers-strategy: framework`), which Vercel sets
  and ngrok appends to. Spring uses the first (leftmost) entry, so a caller that bypasses Vercel and hits the ngrok
  domain directly could spoof it to dodge the per-IP limit. Acceptable for a demo; in production, trust only a
  known number of proxy hops (take the n-th entry from the right) or rate-limit at the edge.
- The in-memory limiter is per gateway instance; with several replicas it would move to Redis
  (Spring Cloud Gateway `RequestRateLimiter`) or the edge.
