const ASSET_LINKS = [
  {
    relation: ["delegate_permission/common.handle_all_urls"],
    target: {
      namespace: "android_app",
      package_name: "com.gymcore.app",
      sha256_cert_fingerprints: [
        "38:0B:DB:08:59:62:BC:87:E2:01:03:23:F1:A0:AC:37:4A:ED:AF:4B:BA:C6:49:80:FF:81:D4:B3:65:5C:07:4C",
        "7A:EF:C6:2D:09:70:87:5F:A3:A6:3F:01:9E:64:36:FD:69:F2:20:F2:04:ED:DD:AD:77:DB:BB:F5:66:50:23:72"
      ]
    }
  }
];

function escapeHtml(value) {
  return String(value ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function decodeBase64UrlToBytes(token) {
  const clean = token.replace(/\s+/g, "").replace(/-/g, "+").replace(/_/g, "/");
  const padLen = (4 - (clean.length % 4)) % 4;
  const padded = clean + "=".repeat(padLen);
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

async function tryDecodePayloadMeta(token) {
  const fallback = {
    title: "Compartido desde Gym Core",
    subtitle: "Enlace interactivo de entrenamiento y nutrición",
    description: "Abre este enlace en Gym Core para ver e importar el contenido compartido.",
    badge: "Gym Core"
  };

  if (!token || token.length < 12 || token.length > 32768) {
    return fallback;
  }

  try {
    const compressed = decodeBase64UrlToBytes(token);
    const stream = new Blob([compressed])
      .stream()
      .pipeThrough(new DecompressionStream("gzip"));
    const jsonText = await new Response(stream).text();
    if (!jsonText || jsonText.length > 262144) {
      return fallback;
    }

    const data = JSON.parse(jsonText);
    const type = String(data.t || "").toUpperCase();
    const name = String(data.n || "").trim();
    const dateLabel = String(data.dt || "").trim();
    const periodLabel = String(data.pd || "").trim();

    if (type === "ROUTINE") {
      const count = Array.isArray(data.ex) ? data.ex.length : 0;
      const title = name || "Rutina compartida";
      const description = count > 0
        ? `Rutina con ${count} ${count === 1 ? "ejercicio" : "ejercicios"} lista para importar en Gym Core.`
        : "Abre este enlace para importar esta rutina en Gym Core.";
      return {
        title,
        subtitle: "Rutina de entrenamiento",
        description,
        badge: "Rutina"
      };
    }

    if (type === "PR") {
      const title = name ? `PR · ${name}` : "Récord personal";
      const weight = Number(data.w);
      const reps = Number(data.rp);
      const unit = String(data.u || "KG").toLowerCase();
      const description = Number.isFinite(weight) && weight > 0 && Number.isFinite(reps) && reps > 0
        ? `Récord personal registrado: ${weight} ${unit} × ${reps} reps en Gym Core.`
        : "Récord personal compartido desde Gym Core.";
      return {
        title,
        subtitle: "Récord personal",
        description,
        badge: "PR"
      };
    }

    if (type === "NUTRITION") {
      const title = dateLabel ? `Nutrición · ${dateLabel}` : "Plan de nutrición";
      const kcal = Number(data.kc);
      const protein = Number(data.pr);
      const description = Number.isFinite(kcal) && kcal > 0
        ? `${Math.round(kcal)} kcal${Number.isFinite(protein) && protein > 0 ? ` · ${Math.round(protein)} g proteína` : ""} compartidos desde Gym Core.`
        : "Resumen nutricional compartido desde Gym Core.";
      return {
        title,
        subtitle: "Nutrición diaria",
        description,
        badge: "Nutrición"
      };
    }

    if (type === "ANALYTICS") {
      const title = periodLabel ? `Análisis · ${periodLabel}` : "Resumen de análisis";
      const sessions = Number(data.sc);
      const description = Number.isFinite(sessions) && sessions > 0
        ? `${sessions} ${sessions === 1 ? "sesión completada" : "sesiones completadas"} compartidas desde Gym Core.`
        : "Resumen de progreso compartido desde Gym Core.";
      return {
        title,
        subtitle: "Progreso y estadísticas",
        description,
        badge: "Análisis"
      };
    }

    if (type === "SESSION") {
      const exList = Array.isArray(data.sx) ? data.sx : [];
      const totalSets = exList.reduce((acc, ex) => acc + (Array.isArray(ex.st) ? ex.st.length : 0), 0);
      const title = name || "Entrenamiento compartido";
      const subtitle = dateLabel ? `Entrenamiento realizado · ${dateLabel}` : "Entrenamiento realizado";
      const description = exList.length > 0
        ? `${exList.length} ${exList.length === 1 ? "ejercicio" : "ejercicios"} · ${totalSets} ${totalSets === 1 ? "serie ejecutada" : "series ejecutadas"} en Gym Core.`
        : "Abre este enlace en Gym Core para ver e importar este entrenamiento.";
      return {
        title,
        subtitle,
        description,
        badge: "Entrenamiento"
      };
    }

    return fallback;
  } catch {
    return fallback;
  }
}

function renderSharePage(meta, rawToken, canonicalUrl) {
  const safeTitle = escapeHtml(meta.title);
  const safeSubtitle = escapeHtml(meta.subtitle);
  const safeDescription = escapeHtml(meta.description);
  const safeBadge = escapeHtml(meta.badge);
  const safeCanonical = escapeHtml(canonicalUrl);
  const encodedToken = encodeURIComponent(rawToken || "");
  const deepLink = rawToken ? `gymcore://share?d=${encodedToken}` : "gymcore://share";
  const safeDeepLink = escapeHtml(deepLink);
  const jsDeepLink = JSON.stringify(deepLink);

  return `<!DOCTYPE html>
<html lang="es">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>${safeTitle} · Gym Core</title>
  <meta name="description" content="${safeDescription}" />
  <meta name="theme-color" content="#09090B" />
  <meta property="og:type" content="website" />
  <meta property="og:site_name" content="Gym Core" />
  <meta property="og:title" content="${safeTitle}" />
  <meta property="og:description" content="${safeDescription}" />
  <meta property="og:url" content="${safeCanonical}" />
  <meta name="twitter:card" content="summary" />
  <meta name="twitter:title" content="${safeTitle}" />
  <meta name="twitter:description" content="${safeDescription}" />
  <style>
    :root { color-scheme: dark; }
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 24px;
      background: #09090B;
      color: #FFFFFF;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
      -webkit-font-smoothing: antialiased;
    }
    .card {
      width: 100%;
      max-width: 420px;
      background: #141417;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 24px;
      padding: 28px 24px;
      text-align: center;
      box-shadow: 0 20px 50px rgba(0, 0, 0, 0.45);
    }
    .badge {
      display: inline-block;
      padding: 6px 12px;
      border-radius: 999px;
      background: rgba(56, 189, 248, 0.14);
      color: #38BDF8;
      font-size: 12px;
      font-weight: 600;
      letter-spacing: 0.04em;
      text-transform: uppercase;
      margin-bottom: 16px;
    }
    h1 {
      font-size: 22px;
      line-height: 1.3;
      font-weight: 700;
      color: #FFFFFF;
      margin-bottom: 8px;
      word-break: break-word;
    }
    .subtitle {
      font-size: 13px;
      color: #A1A1AA;
      margin-bottom: 14px;
    }
    .desc {
      font-size: 15px;
      line-height: 1.5;
      color: #D4D4D8;
      margin-bottom: 24px;
    }
    .btn {
      display: block;
      width: 100%;
      padding: 14px 20px;
      border-radius: 14px;
      background: #38BDF8;
      color: #09090B;
      font-size: 15px;
      font-weight: 700;
      text-decoration: none;
      transition: opacity 0.15s ease, transform 0.15s ease;
    }
    .btn:active {
      opacity: 0.88;
      transform: scale(0.99);
    }
    .hint {
      margin-top: 16px;
      font-size: 12px;
      color: #71717A;
      line-height: 1.45;
    }
  </style>
</head>
<body>
  <main class="card">
    <span class="badge">${safeBadge}</span>
    <h1>${safeTitle}</h1>
    <p class="subtitle">${safeSubtitle}</p>
    <p class="desc">${safeDescription}</p>
    <a class="btn" id="open-app" href="${safeDeepLink}">Abrir en Gym Core</a>
    <p class="hint">Si la app no se abre automáticamente, toca el botón superior para continuar en Gym Core.</p>
  </main>
  ${rawToken ? `<script>
    (function () {
      var target = ${jsDeepLink};
      setTimeout(function () {
        window.location.href = target;
      }, 250);
    })();
  </script>` : ""}
</body>
</html>`;
}

function renderWelcomePage() {
  return `<!DOCTYPE html>
<html lang="es">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>Gym Core</title>
  <meta name="description" content="Entrenamiento de fuerza, análisis muscular y nutrición offline-first." />
  <meta name="theme-color" content="#09090B" />
  <meta property="og:type" content="website" />
  <meta property="og:site_name" content="Gym Core" />
  <meta property="og:title" content="Gym Core" />
  <meta property="og:description" content="Entrenamiento de fuerza, análisis muscular y nutrición offline-first." />
  <style>
    :root { color-scheme: dark; }
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 24px;
      background: #09090B;
      color: #FFFFFF;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
    }
    .card {
      width: 100%;
      max-width: 420px;
      background: #141417;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 24px;
      padding: 32px 24px;
      text-align: center;
    }
    .dot {
      display: inline-block;
      width: 10px;
      height: 10px;
      border-radius: 999px;
      background: #38BDF8;
      margin-bottom: 14px;
    }
    h1 {
      font-size: 26px;
      font-weight: 700;
      margin-bottom: 10px;
    }
    p {
      font-size: 15px;
      line-height: 1.5;
      color: #A1A1AA;
    }
  </style>
</head>
<body>
  <main class="card">
    <span class="dot" aria-hidden="true"></span>
    <h1>Gym Core</h1>
    <p>Entrenamiento de fuerza, mapa anatómico y nutrición en Android.</p>
  </main>
</body>
</html>`;
}

export default {
  async fetch(request) {
    const url = new URL(request.url);
    const path = url.pathname;

    if (path === "/.well-known/assetlinks.json") {
      return new Response(JSON.stringify(ASSET_LINKS, null, 2), {
        status: 200,
        headers: {
          "Content-Type": "application/json; charset=utf-8",
          "Cache-Control": "public, max-age=3600",
          "Access-Control-Allow-Origin": "*"
        }
      });
    }

    if (path === "/s" || path === "/s/") {
      const token = (url.searchParams.get("d") || "").trim();
      const meta = await tryDecodePayloadMeta(token);
      const html = renderSharePage(meta, token, url.toString());
      return new Response(html, {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "public, max-age=300"
        }
      });
    }

    return new Response(renderWelcomePage(), {
      status: 200,
      headers: {
        "Content-Type": "text/html; charset=utf-8",
        "Cache-Control": "public, max-age=3600"
      }
    });
  }
};
