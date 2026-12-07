const ALLOWED_ORIGINS = new Set([
  "https://minhas-contas-trilha-ciberseguranca.vercel.app",
  "https://minhas-contas-zeta.vercel.app",
  "https://minhas-contas.vercel.app",
]);

const RATE_LIMIT = 12;
const RATE_WINDOW_MS = 60_000;
const RATE_BUCKETS = globalThis.__lunaProxyRateBuckets ||
  (globalThis.__lunaProxyRateBuckets = new Map());

function isAllowedOrigin(origin) {
  if (ALLOWED_ORIGINS.has(origin)) return true;

  // VERCEL_URL is the unique host assigned to this deployment.
  const deploymentHost = process.env.VERCEL_URL;
  return Boolean(deploymentHost && origin === "https://" + deploymentHost);
}

function sendJson(res, status, payload) {
  res.setHeader("Content-Type", "application/json; charset=utf-8");
  res.setHeader("Cache-Control", "no-store, max-age=0");
  res.setHeader("X-Content-Type-Options", "nosniff");
  return res.status(status).json(payload);
}

function checkRateLimit(ip, now = Date.now()) {
  const key = String(ip || "unknown").slice(0, 80);
  const bucket = RATE_BUCKETS.get(key) || { start: now, count: 0 };

  if (now - bucket.start >= RATE_WINDOW_MS) {
    bucket.start = now;
    bucket.count = 0;
  }

  bucket.count += 1;
  RATE_BUCKETS.set(key, bucket);

  if (RATE_BUCKETS.size > 1000) {
    for (const [clientIp, item] of RATE_BUCKETS) {
      if (now - item.start > RATE_WINDOW_MS * 2) RATE_BUCKETS.delete(clientIp);
    }
  }

  return bucket.count <= RATE_LIMIT;
}

async function readBody(req) {
  return new Promise((resolve, reject) => {
    let raw = "";
    let size = 0;

    req.on("data", (chunk) => {
      size += chunk.length;
      if (size > 18_000) {
        reject(new Error("payload_too_large"));
        req.destroy();
        return;
      }
      raw += chunk.toString("utf8");
    });

    req.on("end", () => {
      try {
        resolve(JSON.parse(raw || "{}"));
      } catch {
        reject(new Error("invalid_json"));
      }
    });

    req.on("error", reject);
  });
}

module.exports = async function handler(req, res) {
  const origin = req.headers.origin || "";

  if (req.method === "OPTIONS") {
    if (!isAllowedOrigin(origin)) {
      return sendJson(res, 403, { error: "Origem não permitida." });
    }

    res.setHeader("Access-Control-Allow-Origin", origin);
    res.setHeader("Vary", "Origin");
    res.setHeader("Access-Control-Allow-Methods", "POST, OPTIONS");
    res.setHeader("Access-Control-Allow-Headers", "Content-Type");
    res.statusCode = 204;
    return res.end();
  }

  if (req.method !== "POST") {
    res.setHeader("Allow", "POST, OPTIONS");
    return sendJson(res, 405, { error: "Método não permitido." });
  }

  if (!isAllowedOrigin(origin)) {
    return sendJson(res, 403, { error: "Origem não permitida." });
  }

  res.setHeader("Access-Control-Allow-Origin", origin);
  res.setHeader("Vary", "Origin");

  const clientIp = String(
    req.headers["x-real-ip"] ||
    req.headers["x-forwarded-for"] ||
    "unknown"
  ).split(",")[0].trim();

  if (!checkRateLimit(clientIp)) {
    return sendJson(res, 429, {
      error: "Você enviou várias mensagens seguidas. Espere um minuto e tente novamente.",
    });
  }

  const workerUrl = process.env.LUNA_WORKER_URL;
  const proxyToken = process.env.LUNA_PROXY_TOKEN;

  if (!workerUrl || !proxyToken) {
    return sendJson(res, 503, {
      error: "A conexão segura da Luna ainda não está configurada. Tente novamente mais tarde.",
    });
  }

  let payload;
  try {
    if (typeof req.body === "string") {
      payload = JSON.parse(req.body);
    } else if (
      req.body &&
      typeof req.body === "object" &&
      !Buffer.isBuffer(req.body)
    ) {
      payload = req.body;
    } else {
      payload = await readBody(req);
    }
  } catch (error) {
    if (error?.message === "payload_too_large") {
      return sendJson(res, 413, { error: "A mensagem ficou muito grande. Tente resumir." });
    }
    if (error?.message === "invalid_json" || error instanceof SyntaxError) {
      return sendJson(res, 400, { error: "O pedido enviado não está em um formato válido." });
    }
    return sendJson(res, 400, { error: "Não consegui ler a mensagem enviada." });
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

  if (Buffer.byteLength(body, "utf8") > 18_000) {
    return sendJson(res, 413, { error: "A mensagem ficou muito grande. Tente resumir." });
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
        "X-Luna-Client-IP": clientIp,
      },
      body,
      signal: AbortSignal.timeout(25_000),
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
    // Never log financial data, messages, or the shared proxy token.
    return sendJson(res, 502, {
      error: "Não consegui conectar à Luna agora. Tente novamente em alguns instantes.",
    });
  }
};
