import test from "node:test";
import assert from "node:assert/strict";
import worker from "../worker.js";

const TOKEN = "test-token";
const ORIGIN = "https://minhas-contas-trilha-ciberseguranca.vercel.app";

function makeRequest(path, { method = "GET", body, token = TOKEN, origin = ORIGIN } = {}) {
  const headers = new Headers();
  if (token !== null) headers.set("X-Luna-Proxy-Token", token);
  if (origin !== null) headers.set("Origin", origin);
  if (body !== undefined) headers.set("Content-Type", "application/json");

  return new Request("https://worker.example" + path, {
    method,
    headers,
    body: body === undefined ? undefined : typeof body === "string" ? body : JSON.stringify(body),
  });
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
    { LUNA_PROXY_TOKEN: TOKEN, AI: { run: async () => ({ response: "oi" }) } },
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
    { LUNA_PROXY_TOKEN: TOKEN, AI: { run: async () => ({ response: "oi" }) } },
  );
  assert.equal(response.status, 403);
});

test("preserves the frontend request/response contract and avoids duplicate current message", async () => {
  let calledModel;
  let calledOptions;

  const env = {
    LUNA_PROXY_TOKEN: TOKEN,
    AI: {
      run: async (model, options) => {
        calledModel = model;
        calledOptions = options;
        return { response: "Você tem R$ 200 disponíveis hoje." };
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
  assert.equal(calledOptions.messages.filter((m) => m.role === "user" && m.content === "Quanto tenho disponível?").length, 1);
  assert.match(calledOptions.messages[0].content, /availableNow/);
});

test("validates malformed JSON and the 800 character limit", async () => {
  const env = { LUNA_PROXY_TOKEN: TOKEN, AI: { run: async () => ({ response: "ok" }) } };

  const malformed = await worker.fetch(
    makeRequest("/api/luna", { method: "POST", body: "{" }),
    env,
  );
  assert.equal(malformed.status, 400);

  const tooLong = await worker.fetch(
    makeRequest("/api/luna", { method: "POST", body: { message: "x".repeat(801) } }),
    env,
  );
  assert.equal(tooLong.status, 400);
});
