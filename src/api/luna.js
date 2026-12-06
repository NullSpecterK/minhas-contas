const ALLOWED_ORIGINS = new Set([
  "https://minhas-contas-trilha-ciberseguranca.vercel.app",
  "https://minhas-contas-zeta.vercel.app",
  "https://minhas-contas.vercel.app",
]);

function sendJson(res, status, payload) {
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.setHeader("Cache-Control", "no-store");
  res.setHeader("X-Content-Type-Options", "nosniff");
  return res.status(status).json(payload);
}

module.exports = async function handler(req, res) {
  const origin = req.headers.origin;

  if (origin) {
    if (!ALLOWED_ORIGINS.has(origin)) {
      return sendJson(res, 403, { error: "Origem não permitida." });
    }
    res.setHeader("Access-Control-Allow-Origin", origin);
    res.setHeader("Vary", "Origin");
  }

  res.setHeader("Access-Control-Allow-Methods", "POST, OPTIONS");
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");

  if (req.method === "OPTIONS") {
    return res.status(204).end();
  }

  if (req.method !== "POST") {
    res.setHeader("Allow", "POST, OPTIONS");
    return sendJson(res, 405, { error: "Método não permitido." });
  }

  const workerUrl = process.env.LUNA_WORKER_URL;
  const proxyToken = process.env.LUNA_PROXY_TOKEN;

  if (!workerUrl || !proxyToken) {
    return sendJson(res, 503, {
      error: "A Luna ainda não foi configurada no servidor. Tente novamente mais tarde.",
    });
  }

  let payload = req.body;
  if (typeof payload === "string") {
    try {
      payload = JSON.parse(payload);
    } catch {
      return sendJson(res, 400, { error: "O pedido enviado não está em um formato válido." });
    }
  }

  if (!payload || typeof payload !== "object" || Array.isArray(payload)) {
    return sendJson(res, 400, { error: "Não consegui ler a mensagem enviada." });
  }

  let body;
  try {
    body = JSON.stringify(payload);
  } catch {
    return sendJson(res, 400, { error: "Não consegui ler a mensagem enviada." });
  }

  if (Buffer.byteLength(body, "utf8") > 64 * 1024) {
    return sendJson(res, 413, { error: "A mensagem enviada é muito grande." });
  }

  let target;
  try {
    target = new URL(workerUrl);
    if (target.protocol !== "https:") throw new Error("HTTPS required");
  } catch {
    return sendJson(res, 500, { error: "A configuração da Luna está inválida." });
  }

  try {
    const upstream = await fetch(target.toString(), {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-Luna-Proxy-Token": proxyToken,
      },
      body,
      signal: AbortSignal.timeout(55_000),
    });

    const raw = await upstream.text();
    let result;
    try {
      result = JSON.parse(raw);
    } catch {
      result = { error: "A Luna retornou uma resposta inválida." };
    }

    return sendJson(res, upstream.status, result);
  } catch {
    // Never log the financial request body or the shared proxy secret.
    return sendJson(res, 502, {
      error: "Não consegui conectar à Luna agora. Tente novamente em alguns instantes.",
    });
  }
};
