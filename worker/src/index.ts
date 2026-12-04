import puppeteer from "@cloudflare/puppeteer";

export interface Env {
  DB: D1Database;
  OPERATOR_SHARED_KEY: string;
  BROWSER: Fetcher;
}

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
  "Access-Control-Allow-Headers": "Authorization,Content-Type",
  "Content-Type": "application/json; charset=utf-8",
};

function json(data: unknown, status = 200): Response {
  return new Response(JSON.stringify(data), { status, headers: cors });
}

function authorized(request: Request, env: Env): boolean {
  const key = env.OPERATOR_SHARED_KEY || "";
  return key.length >= 32 && request.headers.get("Authorization") === `Bearer ${key}`;
}

function validPayload(action: string, p: any): boolean {
  const num = (v: unknown) => typeof v === "number" && Number.isFinite(v) && v >= 0 && v <= 10000;
  if (!p || typeof p !== "object" || Array.isArray(p)) return false;
  switch (action) {
    case "tap": return num(p.x) && num(p.y);
    case "swipe":
    case "scroll":
      return num(p.x1) && num(p.y1) && num(p.x2) && num(p.y2) &&
        (p.duration_ms === undefined || (Number.isInteger(p.duration_ms) && p.duration_ms >= 100 && p.duration_ms <= 1500));
    case "type_text": return typeof p.text === "string" && p.text.length > 0 && p.text.length <= 500;
    case "open_url":
      if (typeof p.url !== "string" || p.url.length > 2048) return false;
      return isSafeHttpsUrl(p.url);
    case "press_back": return Object.keys(p).length === 0;
    default: return false;
  }
}

function isSafeHttpsUrl(value: string): boolean {
  if (typeof value !== "string" || value.length > 2048) return false;
  try {
    const u = new URL(value);
    const h = u.hostname.toLowerCase();
    if (u.protocol !== "https:" || !h || h === "localhost" || h.endsWith(".localhost") || h.endsWith(".local")) return false;
    if (/^(127\.|10\.|192\.168\.|169\.254\.)/.test(h)) return false;
    const match = h.match(/^172\.(\d+)\./);
    if (match && Number(match[1]) >= 16 && Number(match[1]) <= 31) return false;
    return true;
  } catch { return false; }
}

async function pageObservation(page: any) {
  const title = String(await page.title()).slice(0, 250);
  const currentUrl = String(page.url()).slice(0, 2048);
  const visibleText = String(await page.evaluate(() => document.body?.innerText || ""))
    .replace(/\b(?:otp|verification|security)\s*(?:code)?\s*[:\-]?\s*\d{4,8}\b/gi, "[REDACTED CODE]")
    .slice(0, 7000);
  return { title, url: currentUrl, visible_text: visibleText };
}

async function loadBrowserSession(env: Env, sessionId: string) {
  const row = await env.DB.prepare(
    "SELECT session_id FROM browser_sessions WHERE id = 'default' AND session_id = ?"
  ).bind(sessionId).first<any>();
  if (!row) throw new Error("browser_session_not_found");
  return puppeteer.connect(env.BROWSER, sessionId);
}

async function browserAction(request: Request, env: Env): Promise<Response> {
  let body: any;
  try { body = await request.json(); } catch { return json({ error: "invalid_json" }, 400); }
  const sessionId = String(body?.session_id || "");
  const action = String(body?.action || "");
  if (!sessionId || sessionId.length > 100) return json({ error: "invalid_session_id" }, 400);
  if (!["read", "navigate", "click", "type", "press", "scroll"].includes(action)) {
    return json({ error: "unsupported_browser_action" }, 400);
  }

  let browser: any;
  try {
    browser = await loadBrowserSession(env, sessionId);
    const pages = await browser.pages();
    const page = pages[0] || await browser.newPage();

    if (action === "read") {
      // Read only the page's rendered visible text. Input values and DOM HTML are not returned.
    } else if (action === "navigate") {
      if (!isSafeHttpsUrl(body.url)) return json({ error: "only_public_https_urls_allowed" }, 400);
      await page.goto(body.url, { waitUntil: "domcontentloaded", timeout: 20000 });
    } else if (action === "click") {
      const selector = String(body.selector || "");
      if (!selector || selector.length > 250) return json({ error: "invalid_selector" }, 400);
      const element = await page.$(selector);
      if (!element) return json({ error: "element_not_found" }, 404);
      await element.click({ timeout: 5000 });
    } else if (action === "type") {
      const selector = String(body.selector || "");
      const text = String(body.text || "");
      if (!selector || selector.length > 250 || !text || text.length > 500) return json({ error: "invalid_type_payload" }, 400);
      const element = await page.$(selector);
      if (!element) return json({ error: "element_not_found" }, 404);
      const field = await element.evaluate((el: any) => ({
        tag: String(el.tagName || "").toLowerCase(),
        type: String(el.type || "").toLowerCase(),
        name: String(el.name || ""),
        id: String(el.id || ""),
        aria: String(el.getAttribute("aria-label") || ""),
        placeholder: String(el.getAttribute("placeholder") || ""),
        autocomplete: String(el.getAttribute("autocomplete") || ""),
        editable: Boolean(el.isContentEditable) || ["input", "textarea"].includes(String(el.tagName || "").toLowerCase())
      }));
      const fieldLabel = [field.name, field.id, field.aria, field.placeholder, field.autocomplete].join(" ").toLowerCase();
      if (!field.editable || field.type === "password" ||
          /(password|passcode|one.?time|\botp\b|verification|security.?code|\bpin\b|\bcvv\b|\bcvc\b|card.?number)/i.test(fieldLabel)) {
        return json({ error: "sensitive_or_noneditable_field_blocked" }, 403);
      }
      await element.click();
      await element.type(text, { delay: 15 });
    } else if (action === "press") {
      const allowedKeys = new Set(["Enter", "Escape", "Tab", "ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight", "Home", "End", "PageUp", "PageDown"]);
      const key = String(body.key || "");
      if (!allowedKeys.has(key)) return json({ error: "key_not_allowed" }, 400);
      await page.keyboard.press(key);
    } else if (action === "scroll") {
      const dx = Number(body.dx || 0), dy = Number(body.dy || 0);
      if (!Number.isFinite(dx) || !Number.isFinite(dy) || Math.abs(dx) > 1500 || Math.abs(dy) > 2000) {
        return json({ error: "invalid_scroll_delta" }, 400);
      }
      await page.evaluate((x: number, y: number) => window.scrollBy(x, y), dx, dy);
    }

    const observation = await pageObservation(page);
    await env.DB.prepare("UPDATE browser_sessions SET updated_at = ? WHERE id = 'default' AND session_id = ?")
      .bind(Date.now(), sessionId).run();
    return json({ ok: true, action, ...observation });
  } catch (error) {
    const message = String((error as Error)?.message || "browser_error").slice(0, 250);
    if (/closed|session|target|browser/i.test(message)) {
      await env.DB.prepare("DELETE FROM browser_sessions WHERE id = 'default' AND session_id = ?").bind(sessionId).run();
    }
    return json({ error: message }, 502);
  } finally {
    try { await browser?.disconnect(); } catch { }
  }
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: "android-ai-operator-relay", browser: "cloudflare-browser-run", version: 2 });
    }
    if (!authorized(request, env)) return json({ error: "unauthorized" }, 401);

    if (request.method === "POST" && url.pathname === "/v1/commands") {
      let body: any;
      try { body = await request.json(); } catch { return json({ error: "invalid_json" }, 400); }
      const action = String(body?.action || "");
      if (!validPayload(action, body?.payload)) return json({ error: "invalid_or_unsupported_action_payload" }, 400);
      const id = crypto.randomUUID();
      await env.DB.prepare(
        "INSERT INTO commands (id, action, payload, status, created_at) VALUES (?, ?, ?, 'pending', ?)"
      ).bind(id, action, JSON.stringify(body.payload), Date.now()).run();
      return json({ ok: true, command_id: id, status: "pending" }, 201);
    }

    if (request.method === "GET" && url.pathname === "/v1/device/next") {
      const row = await env.DB.prepare(
        "SELECT id, action, payload FROM commands WHERE status = 'pending' ORDER BY created_at ASC LIMIT 1"
      ).first<any>();
      if (!row) return json({ command: null });
      const claim = await env.DB.prepare(
        "UPDATE commands SET status = 'delivered' WHERE id = ? AND status = 'pending'"
      ).bind(row.id).run();
      if (!claim.meta.changes) return json({ command: null });
      return json({ command: { id: row.id, action: row.action, payload: JSON.parse(row.payload) } });
    }

    if (request.method === "POST" && url.pathname === "/v1/device/result") {
      let body: any;
      try { body = await request.json(); } catch { return json({ error: "invalid_json" }, 400); }
      if (typeof body?.command_id !== "string" || typeof body?.success !== "boolean") {
        return json({ error: "invalid_result" }, 400);
      }
      const result = JSON.stringify({ success: body.success, message: String(body.message || "").slice(0, 300) });
      await env.DB.prepare(
        "UPDATE commands SET status = 'completed', result = ? WHERE id = ? AND status = 'delivered'"
      ).bind(result, body.command_id).run();
      return json({ ok: true });
    }

    if (request.method === "POST" && url.pathname === "/v1/browser/open") {
      let body: any;
      try { body = await request.json(); } catch { return json({ error: "invalid_json" }, 400); }
      if (!isSafeHttpsUrl(body?.url)) return json({ error: "only_public_https_urls_allowed" }, 400);
      let browser: any;
      try {
        const previous = await env.DB.prepare("SELECT session_id FROM browser_sessions WHERE id = 'default'").first<any>();
        if (previous?.session_id) {
          try {
            const oldBrowser = await puppeteer.connect(env.BROWSER, previous.session_id);
            await oldBrowser.close();
          } catch { }
          await env.DB.prepare("DELETE FROM browser_sessions WHERE id = 'default'").run();
        }
        browser = await puppeteer.launch(env.BROWSER, { keep_alive: 120000 });
        const page = await browser.newPage();
        await page.goto(body.url, { waitUntil: "domcontentloaded", timeout: 20000 });
        const sessionId = browser.sessionId();
        const observation = await pageObservation(page);
        await env.DB.prepare(
          "INSERT OR REPLACE INTO browser_sessions (id, session_id, created_at, updated_at) VALUES ('default', ?, ?, ?)"
        ).bind(sessionId, Date.now(), Date.now()).run();
        await browser.disconnect();
        browser = null;
        return json({ ok: true, session_id: sessionId, ...observation, free_tier_note: "Cloudflare Browser Run Free includes 10 browser-minutes per day; sessions expire after two minutes of inactivity." }, 201);
      } catch (error) {
        try { await browser?.close(); } catch { }
        return json({ error: String((error as Error)?.message || "browser_launch_failed").slice(0, 250) }, 502);
      }
    }

    if (request.method === "POST" && url.pathname === "/v1/browser/action") {
      return browserAction(request, env);
    }

    if (request.method === "POST" && url.pathname === "/v1/browser/close") {
      let body: any;
      try { body = await request.json(); } catch { return json({ error: "invalid_json" }, 400); }
      const sessionId = String(body?.session_id || "");
      const row = await env.DB.prepare(
        "SELECT session_id FROM browser_sessions WHERE id = 'default' AND session_id = ?"
      ).bind(sessionId).first<any>();
      if (!row) return json({ error: "browser_session_not_found" }, 404);
      try {
        const browser = await puppeteer.connect(env.BROWSER, sessionId);
        await browser.close();
      } catch { }
      await env.DB.prepare("DELETE FROM browser_sessions WHERE id = 'default' AND session_id = ?").bind(sessionId).run();
      return json({ ok: true, closed: true });
    }

    if (request.method === "GET" && url.pathname.startsWith("/v1/commands/")) {
      const id = url.pathname.split("/").pop() || "";
      const row = await env.DB.prepare(
        "SELECT id, action, status, result FROM commands WHERE id = ?"
      ).bind(id).first<any>();
      if (!row) return json({ error: "not_found" }, 404);
      return json({
        command_id: row.id,
        action: row.action,
        status: row.status,
        result: row.result ? JSON.parse(row.result) : null
      });
    }
    if (request.method === "GET" && url.pathname === "/v1/browser/status") {
      const row = await env.DB.prepare(
        "SELECT session_id, created_at, updated_at FROM browser_sessions WHERE id = 'default'"
      ).first<any>();
      return json({ active: !!row, session_id: row?.session_id || null, updated_at: row?.updated_at || null });
    }
    return json({ error: "not_found" }, 404);
  },
};
