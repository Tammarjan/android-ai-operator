export interface Env {
  DB: D1Database;
  OPERATOR_SHARED_KEY: string;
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
  const value = request.headers.get("Authorization") || "";
  return value === `Bearer ${env.OPERATOR_SHARED_KEY}` && env.OPERATOR_SHARED_KEY.length >= 32;
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    const url = new URL(request.url);

    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: "android-ai-operator-relay", version: 1 });
    }

    if (!authorized(request, env)) return json({ error: "unauthorized" }, 401);

    if (request.method === "POST" && url.pathname === "/v1/commands") {
      let body: any;
      try { body = await request.json(); } catch { return json({ error: "invalid_json" }, 400); }
      const allowed = new Set(["tap", "swipe", "type_text", "press_back", "open_url", "scroll"]);
      if (!body || !allowed.has(body.action) || typeof body.payload !== "object" || body.payload === null) {
        return json({ error: "unsupported_action_or_payload" }, 400);
      }
      const id = crypto.randomUUID();
      await env.DB.prepare(
        "INSERT INTO commands (id, action, payload, status, created_at) VALUES (?, ?, ?, 'pending', ?)"
      ).bind(id, body.action, JSON.stringify(body.payload), Date.now()).run();
      return json({ ok: true, command_id: id, status: "pending" }, 201);
    }

    if (request.method === "GET" && url.pathname === "/v1/device/next") {
      const row = await env.DB.prepare(
        "SELECT id, action, payload FROM commands WHERE status = 'pending' ORDER BY created_at ASC LIMIT 1"
      ).first<any>();
      if (!row) return json({ command: null });
      await env.DB.prepare("UPDATE commands SET status = 'delivered' WHERE id = ? AND status = 'pending'").bind(row.id).run();
      return json({ command: { id: row.id, action: row.action, payload: JSON.parse(row.payload) } });
    }

    if (request.method === "POST" && url.pathname === "/v1/device/result") {
      let body: any;
      try { body = await request.json(); } catch { return json({ error: "invalid_json" }, 400); }
      if (typeof body?.command_id !== "string" || typeof body?.success !== "boolean") {
        return json({ error: "invalid_result" }, 400);
      }
      const result = JSON.stringify({ success: body.success, message: String(body.message || "").slice(0, 500) });
      await env.DB.prepare("UPDATE commands SET status = 'completed', result = ? WHERE id = ?")
        .bind(result, body.command_id).run();
      return json({ ok: true });
    }

    if (request.method === "GET" && url.pathname.startsWith("/v1/commands/")) {
      const id = url.pathname.split("/").pop() || "";
      const row = await env.DB.prepare("SELECT id, action, status, result FROM commands WHERE id = ?").bind(id).first<any>();
      if (!row) return json({ error: "not_found" }, 404);
      return json({ command_id: row.id, action: row.action, status: row.status, result: row.result ? JSON.parse(row.result) : null });
    }

    return json({ error: "not_found" }, 404);
  },
};
