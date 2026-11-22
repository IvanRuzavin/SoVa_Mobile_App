/**
 * SoVa backend: a Cloudflare Worker sitting between the app and the Claude API,
 * so the API key never ships inside the APK.
 *
 * Every request must carry a Firebase ID token (Authorization: Bearer <token>)
 * of one of the ALLOWED_EMAILS users.
 *
 *   POST /suggest-product    { name: string, categories: string[], shops: string[] }
 */
import Anthropic from "@anthropic-ai/sdk";
import { createRemoteJWKSet, jwtVerify } from "jose";

export interface Env {
  ANTHROPIC_API_KEY: string;
  FIREBASE_PROJECT_ID: string;
  ALLOWED_EMAILS: string;
}

const MODEL = "claude-opus-5-5";

const GOOGLE_JWKS = createRemoteJWKSet(
  new URL("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com"),
);

class HttpError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

const json = (data: unknown, status = 200) =>
  new Response(JSON.stringify(data), { status, headers: { "Content-Type": "application/json" } });

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    try {
      const url = new URL(request.url);
      if (request.method === "GET" && url.pathname === "/") return json({ ok: true, service: "sova-backend" });
      if (request.method !== "POST") throw new HttpError(405, "Method not allowed");

      await verifyUser(request, env);
      const body: unknown = await request.json().catch(() => {
        throw new HttpError(400, "Invalid JSON body");
      });
      const client = new Anthropic({ apiKey: env.ANTHROPIC_API_KEY });

      switch (url.pathname) {
        case "/suggest-product":
          return json(await suggestProduct(client, body));
        default:
          throw new HttpError(404, "Not found");
      }
    } catch (e) {
      if (e instanceof HttpError) return json({ error: e.message }, e.status);
      if (e instanceof Anthropic.RateLimitError) return json({ error: "AI is busy, try again in a minute" }, 503);
      if (e instanceof Anthropic.APIError) {
        console.error("Claude API error", e.status, e.message);
        return json({ error: `AI service error (${e.status ?? "network"})` }, 502);
      }
      console.error(e);
      return json({ error: "Internal error" }, 500);
    }
  },
};

async function verifyUser(request: Request, env: Env): Promise<void> {
  const header = request.headers.get("Authorization") ?? "";
  const token = header.startsWith("Bearer ") ? header.slice(7) : "";
  if (!token) throw new HttpError(401, "Missing token");
  let email: string;
  try {
    const { payload } = await jwtVerify(token, GOOGLE_JWKS, {
      issuer: `https://securetoken.google.com/${env.FIREBASE_PROJECT_ID}`,
      audience: env.FIREBASE_PROJECT_ID,
    });
    email = String(payload.email ?? "").toLowerCase();
  } catch {
    throw new HttpError(401, "Invalid or expired token");
  }
  const allowed = env.ALLOWED_EMAILS.split(",").map((s) => s.trim().toLowerCase()).filter(Boolean);
  if (!allowed.includes(email)) throw new HttpError(403, "Not allowed");
}

/** One Claude call constrained to a JSON schema; returns the parsed object. */
async function askJson<T>(
  client: Anthropic,
  opts: {
    system: string;
    content: Anthropic.Beta.Messages.BetaContentBlockParam[];
    schema: Record<string, unknown>;
    effort: "low" | "medium";
  },
): Promise<T> {
  const response = await client.beta.messages.create({
    model: MODEL,
    max_tokens: 16000,
    // On a safety decline, the API retries the request on a fallback model inside the same call.
    betas: ["server-side-fallback-2026-07-01"],
    fallbacks: "default",
    system: opts.system,
    output_config: { effort: opts.effort, format: { type: "json_schema", schema: opts.schema } },
    messages: [{ role: "user", content: opts.content }],
  });
  if (response.stop_reason === "refusal") throw new HttpError(422, "The AI declined this request");
  if (response.stop_reason === "max_tokens") throw new HttpError(502, "The AI response was cut off");
  const text = response.content.flatMap((b) => (b.type === "text" ? [b.text] : [])).join("");
  try {
    return JSON.parse(text) as T;
  } catch {
    throw new HttpError(502, "The AI returned an invalid response");
  }
}

// ---------- /suggest-product ----------

interface ProductSuggestion {
  category: string;
  shops: string[];
}

async function suggestProduct(client: Anthropic, body: unknown): Promise<ProductSuggestion> {
  const { name, categories, shops } = (body ?? {}) as Record<string, unknown>;
  const isStringList = (v: unknown, max: number): v is string[] =>
    Array.isArray(v) && v.length > 0 && v.length <= max && v.every((s) => typeof s === "string" && s.length <= 50);
  if (typeof name !== "string" || !name.trim() || name.length > 100) throw new HttpError(400, "Invalid product name");
  if (!isStringList(categories, 30) || !isStringList(shops, 10)) throw new HttpError(400, "Invalid categories or shops");

  return askJson<ProductSuggestion>(client, {
    system: `You help a couple in Belgrade, Serbia organise their grocery list. Product names may be in Serbian or English.
Pick the single best category for the product.
For shops: return an empty list for everyday groceries that every supermarket chain carries.
Only list specific shops when the product is something only some of these chains are known to carry (for example a store's own brand).`,
    effort: "low",
    schema: {
      type: "object",
      additionalProperties: false,
      required: ["category", "shops"],
      properties: {
        category: { type: "string", enum: categories },
        shops: { type: "array", items: { type: "string", enum: shops } },
      },
    },
    content: [{ type: "text", text: `Product: ${name.trim()}\nShops: ${shops.join(", ")}` }],
  });
}
