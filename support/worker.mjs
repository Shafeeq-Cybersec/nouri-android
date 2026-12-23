// Public policy and anonymous reason counts. No provider or diary access.
// Deploy with a private REPORTS namespace and an edge rate-limit binding.
const reasons = new Set(["Unsafe advice", "Offensive content", "Incorrect information", "Other"]);
const reply = status => Response.json({ accepted: status === 201 },
  { status, headers: { "Cache-Control": "no-store" } });

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    if (path !== "/reports") return env.ASSETS.fetch(request);
    if (request.method !== "POST") return reply(405);
    const type = request.headers.get("Content-Type")?.split(";")[0].trim();
    if (type !== "application/json") return reply(415);
    const length = Number(request.headers.get("Content-Length"));
    if (!Number.isSafeInteger(length) || length < 1 || length > 256) return reply(413);
    try {
      const key = request.headers.get("CF-Connecting-IP") ?? "unknown";
      if (!(await env.LIMITER.limit({key})).success) return reply(429);
      const data = await request.json().catch(() => null);
      if (!data || Object.keys(data).length !== 2 ||
          !["coach", "estimate"].includes(data.feature) || !reasons.has(data.reason)) return reply(400);
      const day = new Date().toISOString().slice(0, 10);
      await env.REPORTS.put(day + "/" + crypto.randomUUID(),
        JSON.stringify({feature: data.feature, reason: data.reason}), { expirationTtl: 30 * 86400 });
      return reply(201);
    } catch {
      return reply(503);
    }
  }
};
