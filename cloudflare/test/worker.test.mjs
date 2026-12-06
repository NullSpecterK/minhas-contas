import test from "node:test";
import assert from "node:assert/strict";
import worker from "../worker.js";

const TOKEN = "test-token";
const ORIGIN = "https://minhas-contas-trilha-ciberseguranca.vercel.app";

function makeRequest(path, {
  method = "GET",
  body,
  token = TOKEN,
  origin = ORIGIN,
  ip = "203.0.113.10",
} = {}) {
  const headers = new Headers();
  if (token !== null) headers.set("X-Luna-Proxy-Token", token);
  if (origin !== null) headers.set("Origin", origin);
  if (ip !== null) headers.set("X-Luna-Client-IP", ip);
  if (body !== undefined) headers.set("Content-Type", "application/json");

  return new Request("https://worker.example" + path, {
    method,
    headers,
    body: body === undefined
      ? undefined
      : typeof body === "string"
        ? body
        : JSON.stringify(body),
  });
}

function mockEnv(reply) {
  return {
    LUNA_PROXY_TOKEN: TOKEN,
    AI: {
      run: async () => ({ response: typeof reply === "string" ? reply : JSON.stringify(reply) }),
    },
  };
}

test("health endpoint reports the configured model", async () => {
  const response = await worker.fetch(makeRequest("/health"), {});
  assert.equal(response.status, 200);
  const data = await response.json();
  assert.equal(data.ok, true);
  assert.equal(data.model, "@cf/google/gemma-4-26b-a4b-it");
});

test("answers CORS preflight without a response body", async () => {
  const response = await worker.fetch(
    makeRequest("/api/luna", { method: "OPTIONS" }),
    {},
  );
  assert.equal(response.status, 204);
  assert.equal(await response.text(), "");
  assert.equal(response.headers.get("Access-Control-Allow-Origin"), ORIGIN);
});

test("rejects a request without the server-to-server token", async () => {
  const response = await worker.fetch(
    makeRequest("/api/luna", {
      method: "POST",
      body: { message: "Oi", context: {}, history: [] },
      token: null,
    }),
    mockEnv({ reply: "Olá", action: null }),
  );
  assert.equal(response.status, 401);
});

test("blocks origins outside the allow-list", async () => {
  const response = await worker.fetch(
    makeRequest("/api/luna", {
      method: "POST",
      body: { message: "Oi", context: {}, history: [] },
      origin: "https://example.com",
    }),
    mockEnv({ reply: "Olá", action: null }),
  );
  assert.equal(response.status, 403);
});

test("preserves the frontend request/response contract and conversation history", async () => {
  let calledModel;
  let calledOptions;

  const env = {
    LUNA_PROXY_TOKEN: TOKEN,
    AI: {
      run: async (model, options) => {
        calledModel = model;
        calledOptions = options;
        return { response: JSON.stringify({ reply: "Você tem R$ 200 disponíveis hoje.", action: null }) };
      },
    },
  };

  const response = await worker.fetch(
    makeRequest("/api/luna", {
      method: "POST",
      body: {
        message: "Quanto tenho disponível?",
        context: { totals: { availableNow: 200 } },
        history: [
          { role: "user", content: "Oi" },
          { role: "assistant", content: "Olá!" },
          { role: "user", content: "Quanto tenho disponível?" },
        ],
      },
    }),
    env,
  );

  assert.equal(response.status, 200);
  const data = await response.json();
  assert.equal(data.reply, "Você tem R$ 200 disponíveis hoje.");
  assert.equal(data.action, null);
  assert.equal(calledModel, "@cf/google/gemma-4-26b-a4b-it");
  assert.equal(calledOptions.messages.at(-1).content, "Quanto tenho disponível?");
  assert.equal(calledOptions.messages.filter((m) =>
    m.role === "user" && m.content === "Quanto tenho disponível?"
  ).length, 1);
  assert.match(calledOptions.messages[0].content, /Ações: add_income/);
  assert.match(calledOptions.messages[1].content, /availableNow/);
  assert.deepEqual(calledOptions.chat_template_kwargs, { enable_thinking: false });
});

test("returns only validated action proposals", async () => {
  const valid = await worker.fetch(
    makeRequest("/api/luna", {
      method: "POST",
      ip: "203.0.113.21",
      body: { message: "Adicione uma conta de luz de 150 reais para o dia 10." },
    }),
    mockEnv({
      reply: "Posso sugerir adicionar a conta de luz de R$ 150 para o dia 10.",
      action: { type: "add_bill", name: "Conta de luz", amount: 150, day: 10 },
    }),
  );
  const validData = await valid.json();
  assert.deepEqual(validData.action, {
    type: "add_bill",
    name: "Conta de luz",
    amount: 150,
    day: 10,
  });

  const invalid = await worker.fetch(
    makeRequest("/api/luna", {
      method: "POST",
      ip: "203.0.113.22",
      body: { message: "Apague a conta." },
    }),
    mockEnv({
      reply: "Não posso apagar registros.",
      action: { type: "delete_bill", billName: "Conta de luz" },
    }),
  );
  const invalidData = await invalid.json();
  assert.equal(invalidData.action, null);
});

test("ignores malformed model JSON safely", async () => {
  const response = await worker.fetch(
    makeRequest("/api/luna", {
      method: "POST",
      ip: "203.0.113.23",
      body: { message: "Oi" },
    }),
    mockEnv("Isso não é JSON"),
  );
  assert.equal(response.status, 200);
  assert.equal((await response.json()).action, null);
});

test("validates malformed request JSON and truncates messages to the original limit", async () => {
  const malformed = await worker.fetch(
    makeRequest("/api/luna", {
      method: "POST",
      ip: "203.0.113.24",
      body: "{",
    }),
    mockEnv({ reply: "ok", action: null }),
  );
  assert.equal(malformed.status, 400);

  let submittedMessage;
  const env = {
    LUNA_PROXY_TOKEN: TOKEN,
    AI: {
      run: async (_model, options) => {
        submittedMessage = options.messages.at(-1).content;
        return { response: JSON.stringify({ reply: "Recebi sua mensagem.", action: null }) };
      },
    },
  };
  const tooLong = await worker.fetch(
    makeRequest("/api/luna", {
      method: "POST",
      ip: "203.0.113.25",
      body: { message: "x".repeat(801) },
    }),
    env,
  );
  assert.equal(tooLong.status, 200);
  assert.equal(submittedMessage.length, 800);
});

test("blocks oversized financial context", async () => {
  const response = await worker.fetch(
    makeRequest("/api/luna", {
      method: "POST",
      ip: "203.0.113.26",
      body: { message: "Resuma meu mês", context: { data: "x".repeat(12_100) } },
    }),
    mockEnv({ reply: "ok", action: null }),
  );
  assert.equal(response.status, 413);
});

test("enforces the per-client request limit", async () => {
  const ip = "203.0.113.27";
  const env = mockEnv({ reply: "ok", action: null });

  for (let index = 0; index < 12; index += 1) {
    const response = await worker.fetch(
      makeRequest("/api/luna", {
        method: "POST",
        ip,
        body: { message: "Oi " + index },
      }),
      env,
    );
    assert.equal(response.status, 200);
  }

  const limited = await worker.fetch(
    makeRequest("/api/luna", {
      method: "POST",
      ip,
      body: { message: "Mais uma mensagem" },
    }),
    env,
  );
  assert.equal(limited.status, 429);
});
