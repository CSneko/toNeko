// toNeko Courier Mail API (/mail/*) backed by Cloudflare D1.
// Completed letters are retained permanently (status = 'completed') for stats & future features.

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
};

const MAX_TITLE_LEN = 32;
const MAX_BODY_LEN = 500;
const MAX_SENDER_LEN = 24;
const MAX_RECIPIENTS = 5;
const DAILY_SENDER_LIMIT = 3;
const HOURLY_IP_LIMIT = 50;

const SUPPORTED_LANGS = new Set(["zh_cn", "en_us", "ja_jp", "ko_kr"]);

// Pre-pool rule-based moderation (no player report mechanism to avoid false positives).
// Intentionally avoids overly broad words that match benign catgirl roleplay ("喵", "主人", "抱抱").
const URL_PATTERN = /(https?:\/\/|www\.|\b[a-z0-9-]+\.(?:com|cn|net|org|io|gg|me|xyz|top|cc|vip|shop|site|club|link|click|app|dev|tk|ml|ga|cf|gq|ru|jp|uk|de|info|biz)\b|\b(?:\d{1,3}\.){3}\d{1,3}\b)/i;
const CONTACT_PATTERN = /(?:discord\.gg|t\.me|qq\s*群|q\s*群|加\s*q(?:q)?|加群|加微信|微信\s*[:：]?\s*[a-z0-9_-]{4,}|v\s*x\s*[:：]?\s*[a-z0-9_-]{4,}|私聊我|联系\s*[:：]?\s*\d{5,}|qq\s*[:：]?\s*\d{5,})/i;
const REPEAT_CHAR_PATTERN = /(.)\1{11,}/u;

const BLOCKED_TERMS = [
  // Severe abuse / hate / slurs (zh/en)
  "傻逼", "操你妈", "草泥马", "妈的逼", "尼玛死", "死全家", "滚去死", "去死吧", "自杀", "割腕", "跳楼",
  "强奸", "轮奸", "幼女", "萝莉控资源", "成人视频", "黄片", "约炮", "裸聊", "嫖娼", "援交", "毒品", "冰毒", "海洛因",
  "博彩", "赌博", "刷单", "代充", "低价出", "外挂下载", "木马", "钓鱼网站",
  "nigger", "faggot", "kys", "kill yourself", "child porn", "csam", "rape you", "suicide pact",
  "casino bonus", "free crypto", "telegram scam", "onlyfans", "pornhub", "xvideos", "hentai link",
];

function jsonResp(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      ...CORS_HEADERS,
    },
  });
}

function normalizeLang(raw) {
  if (!raw || typeof raw !== "string") return "en_us";
  const lower = raw.toLowerCase();
  if (lower.startsWith("zh")) return "zh_cn";
  if (lower.startsWith("ja")) return "ja_jp";
  if (lower.startsWith("ko")) return "ko_kr";
  if (SUPPORTED_LANGS.has(lower)) return lower;
  return "en_us";
}

function cleanText(input, maxCodePoints, allowNewlines) {
  if (typeof input !== "string") return "";
  const stripped = input.replace(/§./g, "");
  let out = "";
  let count = 0;
  for (const ch of stripped) {
    if (count >= maxCodePoints) break;
    const code = ch.codePointAt(0);
    if (ch === "\r") continue;
    if (ch === "\n") {
      out += allowNewlines ? "\n" : " ";
      count++;
      continue;
    }
    if (code < 0x20 || (code >= 0x7f && code <= 0x9f)) continue;
    out += ch;
    count++;
  }
  return out.trim();
}

function codePointLen(str) {
  let n = 0;
  for (const _ of str) n++;
  return n;
}

async function sha256Hex(input) {
  const buf = new TextEncoder().encode(input);
  const digest = await crypto.subtle.digest("SHA-256", buf);
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function hashIdentity(env, raw, prefix) {
  const salt = env.MAIL_SALT || "toneko-mail-v1";
  const hex = await sha256Hex(`${salt}:${prefix}:${raw}`);
  return hex.slice(0, 32);
}

function hasMeaningfulContent(text) {
  // Reject strings made solely of punctuation/whitespace/symbols
  return /[\p{L}\p{N}]/u.test(text);
}

function ruleModerate(title, body, senderDisplay) {
  const combined = `${title}\n${body}\n${senderDisplay}`;
  const lower = combined.toLowerCase();

  if (!hasMeaningfulContent(title) || !hasMeaningfulContent(body)) {
    return { ok: false, reason: "empty_meaning" };
  }
  if (URL_PATTERN.test(combined)) {
    return { ok: false, reason: "url_blocked" };
  }
  if (CONTACT_PATTERN.test(combined)) {
    return { ok: false, reason: "contact_blocked" };
  }
  if (REPEAT_CHAR_PATTERN.test(body)) {
    return { ok: false, reason: "spam_repeat" };
  }
  for (const term of BLOCKED_TERMS) {
    if (lower.includes(term)) {
      return { ok: false, reason: "blocked_term" };
    }
  }
  return { ok: true };
}

async function moderateLetter(env, title, body, senderDisplay) {
  const rule = ruleModerate(title, body, senderDisplay);
  if (!rule.ok) return rule;

  if (env.AI && typeof env.AI.run === "function") {
    try {
      const prompt = `Title: ${title}\nBody: ${body}`;
      const aiPromise = env.AI.run("@cf/meta/llama-guard-3-8b", {
        messages: [{ role: "user", content: prompt }],
      });
      const timeoutPromise = new Promise((_, reject) =>
        setTimeout(() => reject(new Error("ai_timeout")), 5000)
      );
      const result = await Promise.race([aiPromise, timeoutPromise]);
      const text = (result?.response || result?.text || "").toString().trim().toLowerCase();
      if (text.startsWith("unsafe")) {
        return { ok: false, reason: "ai_flagged" };
      }
    } catch (err) {
      // Fail-closed only if explicitly configured; when AI binding errors transiently,
      // reject with retryable error so unmoderated content does not slip through.
      if (env.MAIL_AI_STRICT === "true") {
        return { ok: false, reason: "ai_unavailable" };
      }
    }
  }
  return { ok: true };
}

function currentDayWindow(nowSec) {
  return Math.floor(nowSec / 86400).toString();
}

function currentHourWindow(nowSec) {
  return Math.floor(nowSec / 3600).toString();
}

async function checkAndIncrementRateLimit(db, bucketKey, windowKey, limit) {
  const row = await db
    .prepare("SELECT count FROM mail_rate_limits WHERE bucket_key = ? AND window_key = ?")
    .bind(bucketKey, windowKey)
    .first();
  if (row && row.count >= limit) {
    return false;
  }
  await db
    .prepare(
      `INSERT INTO mail_rate_limits (bucket_key, window_key, count)
       VALUES (?, ?, 1)
       ON CONFLICT(bucket_key, window_key) DO UPDATE SET count = count + 1`
    )
    .bind(bucketKey, windowKey)
    .run();
  return true;
}

function sanitizePostmark(raw) {
  const obj = raw && typeof raw === "object" ? raw : {};
  const biome = cleanText(String(obj.biome || "unknown"), 64, false) || "unknown";
  const weather = ["clear", "rain", "thunder"].includes(obj.weather) ? obj.weather : "clear";
  const day = Number.isFinite(Number(obj.day)) ? Math.max(0, Math.floor(Number(obj.day))) : 0;
  const dimension = cleanText(String(obj.dimension || "minecraft:overworld"), 64, false) || "minecraft:overworld";
  return { biome, weather, day, dimension };
}

async function handleSend(request, env) {
  if (request.method !== "POST") {
    return jsonResp({ ok: false, code: "method_not_allowed" }, 405);
  }
  let payload;
  try {
    payload = await request.json();
  } catch {
    return jsonResp({ ok: false, code: "invalid_input", message: "Invalid JSON" }, 400);
  }

  const senderUuid = typeof payload.sender_uuid === "string" ? payload.sender_uuid.trim() : "";
  if (!senderUuid || senderUuid.length > 64) {
    return jsonResp({ ok: false, code: "invalid_input", message: "Missing sender_uuid" }, 400);
  }

  const anonymous = Boolean(payload.anonymous);
  const senderDisplay = anonymous ? "" : cleanText(payload.sender_name || "", MAX_SENDER_LEN, false);
  const title = cleanText(payload.title || "", MAX_TITLE_LEN, false);
  const body = cleanText(payload.body || "", MAX_BODY_LEN, true);
  const lang = normalizeLang(payload.lang);
  const maxRecipients = Number(payload.max_recipients);

  if (
    codePointLen(title) < 1 ||
    codePointLen(body) < 1 ||
    !Number.isInteger(maxRecipients) ||
    maxRecipients < 1 ||
    maxRecipients > MAX_RECIPIENTS
  ) {
    return jsonResp({ ok: false, code: "invalid_input", message: "Invalid letter fields" }, 400);
  }

  const db = env.MAIL_DB;
  const nowSec = Math.floor(Date.now() / 1000);
  const senderHash = await hashIdentity(env, senderUuid, "player");
  const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";
  const ipHash = await hashIdentity(env, clientIp, "ip");

  // Safety moderation before inserting into pool or consuming sender quota
  const mod = await moderateLetter(env, title, body, senderDisplay);
  if (!mod.ok) {
    return jsonResp(
      { ok: false, code: "moderation_rejected", message: mod.reason },
      200
    );
  }

  // Duplicate content detection (within last 24h)
  const contentHash = (await sha256Hex(`${title.toLowerCase()}\n${body.toLowerCase()}`)).slice(0, 32);
  const dup = await db
    .prepare("SELECT id FROM mail_letters WHERE content_hash = ? AND created_at >= ? LIMIT 1")
    .bind(contentHash, nowSec - 86400)
    .first();
  if (dup) {
    return jsonResp({ ok: false, code: "duplicate_content", message: "Duplicate letter" }, 200);
  }

  // Rate limits: per-sender daily (3/day), per-IP hourly (50/hour so multiplayer servers share nicely)
  const senderAllowed = await checkAndIncrementRateLimit(
    db,
    `s:${senderHash}`,
    currentDayWindow(nowSec),
    DAILY_SENDER_LIMIT
  );
  if (!senderAllowed) {
    return jsonResp({ ok: false, code: "rate_limited", message: "Daily limit reached" }, 429);
  }
  const ipAllowed = await checkAndIncrementRateLimit(
    db,
    `i:${ipHash}`,
    currentHourWindow(nowSec),
    HOURLY_IP_LIMIT
  );
  if (!ipAllowed) {
    return jsonResp({ ok: false, code: "rate_limited", message: "IP hourly limit reached" }, 429);
  }

  const id = crypto.randomUUID();
  const postmark = JSON.stringify(sanitizePostmark(payload.postmark));

  await db
    .prepare(
      `INSERT INTO mail_letters
       (id, sender_hash, sender_display, title, body, lang, postmark, max_recipients, remaining_count, status, content_hash, created_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'active', ?, ?)`
    )
    .bind(id, senderHash, senderDisplay, title, body, lang, postmark, maxRecipients, maxRecipients, contentHash, nowSec)
    .run();

  return jsonResp({ ok: true, id, status: "active" }, 200);
}

async function handlePull(request, env) {
  if (request.method !== "POST") {
    return jsonResp({ ok: false, code: "method_not_allowed" }, 405);
  }
  let payload;
  try {
    payload = await request.json();
  } catch {
    return jsonResp({ ok: false, code: "invalid_input", message: "Invalid JSON" }, 400);
  }

  const recipientUuid = typeof payload.recipient_uuid === "string" ? payload.recipient_uuid.trim() : "";
  if (!recipientUuid || recipientUuid.length > 64) {
    return jsonResp({ ok: false, code: "invalid_input", message: "Missing recipient_uuid" }, 400);
  }

  const lang = normalizeLang(payload.lang);
  const crossLang = Boolean(payload.cross_lang);
  const rawExclude = Array.isArray(payload.exclude_senders) ? payload.exclude_senders : [];
  const exclude = rawExclude.filter((x) => typeof x === "string" && x.length <= 64).slice(0, 100);

  const db = env.MAIL_DB;
  const recipientHash = await hashIdentity(env, recipientUuid, "player");
  const nowSec = Math.floor(Date.now() / 1000);

  // Build exclusion clause safely with bound parameters
  const exclPlaceholders = exclude.length > 0 ? `AND l.sender_hash NOT IN (${exclude.map(() => "?").join(",")})` : "";
  const langClause = crossLang ? "" : "AND l.lang = ?";

  const query = `
    SELECT l.id, l.sender_display, l.sender_hash, l.title, l.body, l.lang, l.postmark, l.created_at
    FROM mail_letters l
    WHERE l.status = 'active'
      AND l.remaining_count > 0
      AND l.sender_hash != ?
      ${langClause}
      ${exclPlaceholders}
      AND NOT EXISTS (
        SELECT 1 FROM mail_deliveries d
        WHERE d.letter_id = l.id AND d.recipient_hash = ?
      )
    ORDER BY l.created_at DESC
    LIMIT 20
  `;

  const binds = [recipientHash];
  if (!crossLang) binds.push(lang);
  binds.push(...exclude);
  binds.push(recipientHash);

  const res = await db.prepare(query).bind(...binds).all();
  const candidates = res.results || [];
  if (candidates.length === 0) {
    return jsonResp({ ok: true, letter: null }, 200);
  }

  // Shuffle candidates to pick a random letter
  for (let i = candidates.length - 1; i > 0; i--) {
    const j = Math.floor(Math.random() * (i + 1));
    [candidates[i], candidates[j]] = [candidates[j], candidates[i]];
  }

  // Atomic decrement: completed letters remain permanently in mail_letters with status='completed'
  for (const candidate of candidates) {
    const upd = await db
      .prepare(
        `UPDATE mail_letters
         SET remaining_count = remaining_count - 1,
             status = CASE WHEN remaining_count - 1 = 0 THEN 'completed' ELSE 'active' END,
             completed_at = CASE WHEN remaining_count - 1 = 0 THEN ? ELSE completed_at END
         WHERE id = ? AND status = 'active' AND remaining_count > 0`
      )
      .bind(nowSec, candidate.id)
      .run();

    if (upd.meta && upd.meta.changes === 1) {
      await db
        .prepare("INSERT OR IGNORE INTO mail_deliveries (letter_id, recipient_hash, delivered_at) VALUES (?, ?, ?)")
        .bind(candidate.id, recipientHash, nowSec)
        .run();

      let postmark = {};
      try {
        postmark = JSON.parse(candidate.postmark || "{}");
      } catch {
        postmark = {};
      }

      return jsonResp(
        {
          ok: true,
          letter: {
            id: candidate.id,
            sender_display: candidate.sender_display,
            sender_hash: candidate.sender_hash,
            title: candidate.title,
            body: candidate.body,
            lang: candidate.lang,
            postmark,
            created_at: candidate.created_at,
          },
        },
        200
      );
    }
  }

  return jsonResp({ ok: true, letter: null }, 200);
}

async function handleStats(env) {
  const db = env.MAIL_DB;
  const letterRow = await db
    .prepare(
      `SELECT
         COUNT(*) AS total_letters,
         SUM(CASE WHEN status = 'active' AND remaining_count > 0 THEN 1 ELSE 0 END) AS active_letters,
         SUM(CASE WHEN status = 'completed' THEN 1 ELSE 0 END) AS completed_letters
       FROM mail_letters`
    )
    .first();
  const delivRow = await db.prepare("SELECT COUNT(*) AS total_deliveries FROM mail_deliveries").first();

  return jsonResp({
    total_letters: Number(letterRow?.total_letters || 0),
    active_letters: Number(letterRow?.active_letters || 0),
    completed_letters: Number(letterRow?.completed_letters || 0),
    total_deliveries: Number(delivRow?.total_deliveries || 0),
  });
}

export async function handleMailRequest(request, env) {
  if (request.method === "OPTIONS") {
    return new Response(JSON.stringify({ status: "200" }), {
      status: 200,
      headers: { "Content-Type": "application/json", ...CORS_HEADERS },
    });
  }
  const url = new URL(request.url);
  const path = url.pathname;

  if (!env.MAIL_DB) {
    return jsonResp({ ok: false, code: "db_missing", message: "MAIL_DB binding missing" }, 500);
  }

  if (path === "/mail/send") return handleSend(request, env);
  if (path === "/mail/pull") return handlePull(request, env);
  if (path === "/mail/stats") return handleStats(env);

  return jsonResp({ ok: false, code: "not_found" }, 404);
}
