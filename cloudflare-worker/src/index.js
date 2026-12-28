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

function resolveLang(url, request) {
  const qp = (url.searchParams.get("lang") || "").toLowerCase();
  if (qp === "en") return "en";
  if (qp === "es") return "es";
  const accept = (request.headers.get("Accept-Language") || "").toLowerCase();
  return accept.startsWith("en") ? "en" : "es";
}

function renderLegalShell({ lang, titleEs, titleEn, descEs, descEn, bodyEs, bodyEn, path }) {
  const isEn = lang === "en";
  const title = isEn ? titleEn : titleEs;
  const desc = isEn ? descEn : descEs;
  const body = isEn ? bodyEn : bodyEs;
  const otherLang = isEn ? "es" : "en";
  const switchLabel = isEn ? "Ver en Español" : "View in English";

  return `<!DOCTYPE html>
<html lang="${isEn ? "en" : "es"}">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1" />
  <title>${escapeHtml(title)} · Gym Core</title>
  <meta name="description" content="${escapeHtml(desc)}" />
  <meta name="theme-color" content="#09090B" />
  <style>
    :root { color-scheme: dark; }
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      min-height: 100vh;
      background: #09090B;
      color: #F4F4F5;
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
      -webkit-font-smoothing: antialiased;
      padding: 28px 18px 56px;
      line-height: 1.6;
    }
    .wrap {
      max-width: 760px;
      margin: 0 auto;
    }
    header {
      display: flex;
      align-items: center;
      justify-content: space-between;
      gap: 12px;
      flex-wrap: wrap;
      margin-bottom: 24px;
    }
    .brand {
      display: inline-flex;
      align-items: center;
      gap: 10px;
      text-decoration: none;
      color: #FFFFFF;
      font-weight: 700;
      font-size: 17px;
    }
    .brand-dot {
      width: 10px;
      height: 10px;
      border-radius: 999px;
      background: #FFD600;
      display: inline-block;
    }
    .lang-btn {
      padding: 7px 14px;
      border-radius: 999px;
      border: 1px solid rgba(255, 214, 0, 0.35);
      background: rgba(255, 214, 0, 0.12);
      color: #FFD600;
      font-size: 13px;
      font-weight: 600;
      text-decoration: none;
    }
    .card {
      background: #141417;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 22px;
      padding: 28px 24px;
    }
    h1 {
      font-size: 26px;
      line-height: 1.25;
      color: #FFFFFF;
      margin-bottom: 8px;
    }
    .updated {
      font-size: 13px;
      color: #A1A1AA;
      margin-bottom: 22px;
    }
    h2 {
      font-size: 17px;
      color: #FFFFFF;
      margin-top: 22px;
      margin-bottom: 8px;
    }
    p, li {
      font-size: 15px;
      color: #D4D4D8;
      margin-bottom: 10px;
    }
    ul, ol {
      padding-left: 20px;
      margin-bottom: 12px;
    }
    .highlight {
      background: rgba(0, 245, 155, 0.08);
      border: 1px solid rgba(0, 245, 155, 0.28);
      border-radius: 14px;
      padding: 14px 16px;
      margin: 16px 0;
      color: #E4E4E7;
    }
    .danger {
      background: rgba(255, 46, 84, 0.08);
      border: 1px solid rgba(255, 46, 84, 0.30);
      border-radius: 14px;
      padding: 14px 16px;
      margin: 16px 0;
      color: #E4E4E7;
    }
    a.link { color: #FFD600; text-decoration: underline; }
    footer {
      margin-top: 24px;
      display: flex;
      gap: 16px;
      flex-wrap: wrap;
      font-size: 13px;
      color: #71717A;
    }
    footer a { color: #A1A1AA; text-decoration: none; }
    footer a:hover { color: #FFFFFF; }
  </style>
</head>
<body>
  <div class="wrap">
    <header>
      <a class="brand" href="/"><span class="brand-dot" aria-hidden="true"></span>Gym Core</a>
      <a class="lang-btn" href="${escapeHtml(path)}?lang=${otherLang}">${escapeHtml(switchLabel)}</a>
    </header>
    <main class="card">
      ${body}
    </main>
    <footer>
      <a href="/privacy?lang=${isEn ? "en" : "es"}">${isEn ? "Privacy Policy" : "Política de privacidad"}</a>
      <a href="/delete-account?lang=${isEn ? "en" : "es"}">${isEn ? "Delete Account" : "Eliminar cuenta"}</a>
      <span>© ${new Date().getUTCFullYear()} Gym Core (com.gymcore.app)</span>
    </footer>
  </div>
</body>
</html>`;
}

function renderPrivacyPage(lang, supportEmail) {
  const safeEmail = escapeHtml(supportEmail);
  return renderLegalShell({
    lang,
    path: "/privacy",
    titleEs: "Política de privacidad",
    titleEn: "Privacy Policy",
    descEs: "Política de privacidad oficial de Gym Core: almacenamiento local Room, Firebase opcional, Google Play Billing e IA 100 % on-device.",
    descEn: "Official Gym Core Privacy Policy: local Room storage, optional Firebase sync, Google Play Billing, and 100% on-device AI.",
    bodyEs: `
      <h1>Política de privacidad de Gym Core</h1>
      <p class="updated">Última actualización: diciembre 2026 · Aplicación: Gym Core (<code>com.gymcore.app</code>)</p>
      <div class="highlight">
        <strong>Principio offline-first y cero envío de medios a servidores:</strong> Gym Core funciona 100 % en tu dispositivo. Las fotografías de comidas y el texto libre analizados con IA local se procesan íntegramente en el teléfono y nunca se envían a servidores externos.
      </div>
      <h2>1. Datos almacenados localmente (Room / SQLite)</h2>
      <p>Tus rutinas, sesiones de entrenamiento, series, récords personales, comidas, grupos alimentarios y medidas corporales se guardan localmente en la base de datos privada de la app (<code>gym_core.db</code>).</p>
      <h2>2. Procesamiento de IA 100 % on-device</h2>
      <ul>
        <li><strong>Escáner de fotos:</strong> utiliza un clasificador embebido de alimentos y análisis vectorial HSV ejecutados localmente en el dispositivo. Ninguna imagen se sube a la nube ni se comparte con terceros.</li>
        <li><strong>Asistente de texto local (opcional):</strong> si decides descargar Gemma 3 1B en tu teléfono, toda la inferencia ocurre localmente sin enviar tus textos a servidores externos. Las calorías y macronutrientes provienen exclusivamente de la tabla nutricional local en Room.</li>
      </ul>
      <h2>3. Cuenta y sincronización opcional (Firebase Auth y Cloud Firestore)</h2>
      <p>Si inicias sesión voluntariamente, utilizamos <strong>Firebase Authentication</strong> (correo electrónico / identificador de usuario) y <strong>Cloud Firestore</strong> para respaldar y sincronizar únicamente tus datos de entrenamiento, nutrición y medidas bajo reglas estrictas de aislamiento por usuario (<code>users/{uid}</code>).</p>
      <h2>4. Suscripciones (Google Play Billing)</h2>
      <p>Las suscripciones de <strong>Gym Core Pro</strong> son procesadas íntegramente por Google Play y validadas contra la Google Play Developer API. Gym Core nunca tiene acceso ni almacena datos bancarios ni números de tarjeta.</p>
      <h2>5. Respaldos, exportación y control total</h2>
      <p>Puedes exportar tus datos en JSON, CSV, PDF o Excel (<code>.xlsx</code>) desde la app y eliminar tu cuenta junto con todos tus datos en la nube en cualquier momento desde <strong>Cuenta → Eliminar cuenta y datos</strong> o consultando <a class="link" href="/delete-account?lang=es">/delete-account</a>.</p>
      <h2>6. Licencias de terceros y avisos de IA</h2>
      <ul>
        <li><strong>Gemma 3 1B:</strong> Gemma is provided under and subject to the Gemma Terms of Use found at <a class="link" href="https://ai.google.dev/gemma/terms">ai.google.dev/gemma/terms</a>.</li>
        <li><strong>Google AIY Vision Classifier Food V1:</strong> distribuido bajo licencia Apache 2.0.</li>
        <li><strong>LiteRT / MediaPipe / MPAndroidChart / Glide / Lottie:</strong> componentes de código abierto bajo licencias Apache 2.0 / BSD / MIT.</li>
      </ul>
      <h2>7. Contacto</h2>
      <p>Para dudas sobre privacidad o solicitudes de datos, escribe a <a class="link" href="mailto:${safeEmail}">${safeEmail}</a>.</p>
    `,
    bodyEn: `
      <h1>Gym Core Privacy Policy</h1>
      <p class="updated">Last updated: December 2026 · App: Gym Core (<code>com.gymcore.app</code>)</p>
      <div class="highlight">
        <strong>Offline-first &amp; zero media uploads:</strong> Gym Core runs locally on your device. Meal photos and free-text entries analyzed by on-device AI are processed strictly on your phone and are never sent to external servers.
      </div>
      <h2>1. Local storage (Room / SQLite)</h2>
      <p>Your routines, workout sessions, sets, personal records, meals, meal groups, and body measurements are stored locally in the app's private database (<code>gym_core.db</code>).</p>
      <h2>2. 100% on-device AI processing</h2>
      <ul>
        <li><strong>Photo food scanner:</strong> uses an embedded food classifier and local HSV vector analysis on your device. Photos are never uploaded to any server or shared with third parties.</li>
        <li><strong>Optional local text assistant:</strong> if you choose to download Gemma 3 1B on your phone, inference runs completely on-device without transmitting your text. Calories and macros come strictly from the local Room nutrition table.</li>
      </ul>
      <h2>3. Optional account &amp; cloud sync (Firebase Auth &amp; Cloud Firestore)</h2>
      <p>If you choose to sign in, we use <strong>Firebase Authentication</strong> (email / user ID) and <strong>Cloud Firestore</strong> solely to back up and sync your workouts, nutrition logs, and body measurements under strict per-user isolation rules (<code>users/{uid}</code>).</p>
      <h2>4. Subscriptions (Google Play Billing)</h2>
      <p><strong>Gym Core Pro</strong> subscriptions are handled entirely by Google Play and verified against the Google Play Developer API. Gym Core never accesses or stores credit card or banking information.</p>
      <h2>5. Exports &amp; account deletion</h2>
      <p>You can export your data to JSON, CSV, PDF, or Excel (<code>.xlsx</code>) at any time, and permanently delete your account and cloud data from <strong>Account → Delete account and data</strong> or via <a class="link" href="/delete-account?lang=en">/delete-account</a>.</p>
      <h2>6. Third-party licenses &amp; AI notices</h2>
      <ul>
        <li><strong>Gemma 3 1B:</strong> Gemma is provided under and subject to the Gemma Terms of Use found at <a class="link" href="https://ai.google.dev/gemma/terms">ai.google.dev/gemma/terms</a>.</li>
        <li><strong>Google AIY Vision Classifier Food V1:</strong> distributed under the Apache License 2.0.</li>
        <li><strong>LiteRT / MediaPipe / MPAndroidChart / Glide / Lottie:</strong> open-source libraries under Apache 2.0 / BSD / MIT licenses.</li>
      </ul>
      <h2>7. Contact</h2>
      <p>For privacy questions or data requests, email <a class="link" href="mailto:${safeEmail}">${safeEmail}</a>.</p>
    `
  });
}

function renderDeleteAccountPage(lang, supportEmail) {
  const safeEmail = escapeHtml(supportEmail);
  return renderLegalShell({
    lang,
    path: "/delete-account",
    titleEs: "Eliminar cuenta y datos",
    titleEn: "Delete account and data",
    descEs: "Instrucciones oficiales para eliminar permanentemente tu cuenta de Gym Core y todos tus datos asociados.",
    descEn: "Official instructions to permanently delete your Gym Core account and all associated cloud data.",
    bodyEs: `
      <h1>Eliminar cuenta y datos de Gym Core</h1>
      <p class="updated">Aplicación: Gym Core (<code>com.gymcore.app</code>)</p>
      <div class="danger">
        <strong>Eliminación permanente:</strong> al eliminar tu cuenta se borran de forma definitiva todos tus documentos sincronizados en Cloud Firestore (rutinas, entrenamientos, series, comidas, grupos y medidas corporales) y tu cuenta de Firebase Authentication.
      </div>
      <h2>Opción 1: Eliminar directamente desde la app (inmediato)</h2>
      <ol>
        <li>Abre <strong>Gym Core</strong> en tu dispositivo Android con sesión iniciada.</li>
        <li>Ve a la pestaña <strong>Cuenta</strong> (cuarta pestaña en la barra inferior).</li>
        <li>Desplázate hasta la sección <strong>Preferencias y privacidad</strong> y toca <strong>Eliminar cuenta y datos</strong>.</li>
        <li>Confirma tu identidad (si usas correo y contraseña, ingresa tu contraseña actual) y confirma la eliminación.</li>
        <li>La app eliminará primero todos tus datos en Cloud Firestore y después tu cuenta de acceso. Si ocurre un error de conexión, la operación se detiene para evitar datos huérfanos y podrás reintentar.</li>
      </ol>
      <h2>Opción 2: Solicitar eliminación externa por correo</h2>
      <p>Si ya desinstalaste la app o no tienes acceso al dispositivo, envía un correo desde la dirección registrada a <a class="link" href="mailto:${safeEmail}?subject=Solicitud%20de%20eliminaci%C3%B3n%20de%20cuenta%20Gym%20Core">${safeEmail}</a> con el asunto <em>"Solicitud de eliminación de cuenta Gym Core"</em>.</p>
      <p>Procesaremos la eliminación completa de tu cuenta y documentos en Cloud Firestore en un plazo máximo de <strong>7 días hábiles</strong> y te enviaremos confirmación por correo.</p>
      <h2>Datos locales y suscripciones</h2>
      <ul>
        <li>Los datos guardados localmente en tu teléfono (<code>gym_core.db</code>) se eliminan al desinstalar la app o al elegir limpieza local durante el borrado.</li>
        <li>Si tienes una suscripción activa de <strong>Gym Core Pro</strong>, cancélala desde <strong>Google Play → Pagos y suscripciones</strong> para evitar renovaciones futuras.</li>
      </ul>
    `,
    bodyEn: `
      <h1>Delete Gym Core Account and Data</h1>
      <p class="updated">App: Gym Core (<code>com.gymcore.app</code>)</p>
      <div class="danger">
        <strong>Permanent deletion:</strong> deleting your account permanently removes all synced Cloud Firestore documents (routines, workout sessions, set logs, meals, meal groups, and body measurements) along with your Firebase Authentication account.
      </div>
      <h2>Option 1: Delete directly in the app (immediate)</h2>
      <ol>
        <li>Open <strong>Gym Core</strong> on your Android device while signed in.</li>
        <li>Go to the <strong>Account</strong> tab (fourth tab on the bottom navigation bar).</li>
        <li>Scroll to <strong>Preferences and privacy</strong> and tap <strong>Delete account and data</strong>.</li>
        <li>Confirm your identity (enter your current password if using email/password) and confirm deletion.</li>
        <li>The app deletes all Cloud Firestore records first and only then removes your Auth account. If a network error occurs, deletion is aborted safely so no orphaned cloud data remains.</li>
      </ol>
      <h2>Option 2: Request external deletion by email</h2>
      <p>If you uninstalled the app or lost access to your device, send an email from your registered address to <a class="link" href="mailto:${safeEmail}?subject=Gym%20Core%20Account%20Deletion%20Request">${safeEmail}</a> with the subject <em>"Gym Core Account Deletion Request"</em>.</p>
      <p>We will delete your Firebase Auth account and all Cloud Firestore records within <strong>7 business days</strong> and send confirmation by email.</p>
      <h2>Local data &amp; subscriptions</h2>
      <ul>
        <li>Local device data (<code>gym_core.db</code>) is removed when uninstalling the app or selecting local cleanup.</li>
        <li>If you have an active <strong>Gym Core Pro</strong> subscription, cancel it in <strong>Google Play → Payments &amp; subscriptions</strong> to stop future renewals.</li>
      </ul>
    `
  });
}

// ==================== Google Play Subscription Verification (RS256 WebCrypto) ====================

function base64UrlEncodeBytes(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

function base64UrlEncodeJson(obj) {
  return base64UrlEncodeBytes(new TextEncoder().encode(JSON.stringify(obj)));
}

function pemToArrayBuffer(pem) {
  const clean = pem
    .replace(/\\n/g, "\n")
    .replace(/-----BEGIN PRIVATE KEY-----/g, "")
    .replace(/-----END PRIVATE KEY-----/g, "")
    .replace(/\s+/g, "");
  const binary = atob(clean);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes.buffer;
}

async function getGoogleOAuthAccessToken(clientEmail, privateKeyPem, scope) {
  const nowSec = Math.floor(Date.now() / 1000);
  const header = base64UrlEncodeJson({ alg: "RS256", typ: "JWT" });
  const claimSet = base64UrlEncodeJson({
    iss: clientEmail,
    scope,
    aud: "https://oauth2.googleapis.com/token",
    iat: nowSec,
    exp: nowSec + 3600
  });
  const signingInput = `${header}.${claimSet}`;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemToArrayBuffer(privateKeyPem),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const signature = new Uint8Array(
    await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(signingInput))
  );
  const assertion = `${signingInput}.${base64UrlEncodeBytes(signature)}`;

  const tokenResp = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion
    })
  });
  if (!tokenResp.ok) {
    throw new Error(`OAuth token error HTTP ${tokenResp.status}`);
  }
  const tokenJson = await tokenResp.json();
  if (!tokenJson.access_token) {
    throw new Error("OAuth response missing access_token");
  }
  return tokenJson.access_token;
}

async function resolveFirebaseUidFromBearer(authHeader, env) {
  if (!authHeader || !authHeader.startsWith("Bearer ")) return null;
  const idToken = authHeader.slice(7).trim();
  if (!idToken) return null;

  if (env.FIREBASE_WEB_API_KEY) {
    const resp = await fetch(
      `https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=${encodeURIComponent(env.FIREBASE_WEB_API_KEY)}`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ idToken })
      }
    );
    if (!resp.ok) return null;
    const data = await resp.json();
    const uid = data?.users?.[0]?.localId;
    return typeof uid === "string" && uid.length > 0 ? uid : null;
  }
  return null;
}

async function updateFirestoreEntitlement(uid, active, expiryTimeMillis, productId, env) {
  if (!uid || !env.FIREBASE_PROJECT_ID || !env.GOOGLE_PLAY_CLIENT_EMAIL || !env.GOOGLE_PLAY_PRIVATE_KEY) {
    return;
  }
  const accessToken = await getGoogleOAuthAccessToken(
    env.GOOGLE_PLAY_CLIENT_EMAIL,
    env.GOOGLE_PLAY_PRIVATE_KEY,
    "https://www.googleapis.com/auth/datastore"
  );
  const docUrl = `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(env.FIREBASE_PROJECT_ID)}/databases/(default)/documents/users/${encodeURIComponent(uid)}/account/entitlement`;
  await fetch(docUrl, {
    method: "PATCH",
    headers: {
      "Authorization": `Bearer ${accessToken}`,
      "Content-Type": "application/json"
    },
    body: JSON.stringify({
      fields: {
        proOverride: { booleanValue: Boolean(active) },
        productId: { stringValue: String(productId || "") },
        expiryTimeMillis: { integerValue: String(expiryTimeMillis || 0) },
        verifiedAtMillis: { integerValue: String(Date.now()) },
        source: { stringValue: "google_play_server_verified" }
      }
    })
  });
}

async function handleVerifySubscription(request, env) {
  let body;
  try {
    body = await request.json();
  } catch {
    return new Response(JSON.stringify({ valid: false, error: "Invalid JSON body" }), {
      status: 400,
      headers: { "Content-Type": "application/json; charset=utf-8" }
    });
  }

  const packageName = String(body?.packageName || "").trim();
  const purchaseToken = String(body?.purchaseToken || "").trim();
  const requestedProductId = String(body?.productId || "").trim();

  if (packageName !== "com.gymcore.app" || !purchaseToken) {
    return new Response(JSON.stringify({ valid: false, active: false, error: "Invalid packageName or purchaseToken" }), {
      status: 400,
      headers: { "Content-Type": "application/json; charset=utf-8" }
    });
  }

  if (!env?.GOOGLE_PLAY_CLIENT_EMAIL || !env?.GOOGLE_PLAY_PRIVATE_KEY) {
    return new Response(JSON.stringify({ valid: false, error: "Server verification secrets not configured" }), {
      status: 503,
      headers: { "Content-Type": "application/json; charset=utf-8" }
    });
  }

  try {
    const accessToken = await getGoogleOAuthAccessToken(
      env.GOOGLE_PLAY_CLIENT_EMAIL,
      env.GOOGLE_PLAY_PRIVATE_KEY,
      "https://www.googleapis.com/auth/androidpublisher"
    );
    const playUrl = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${encodeURIComponent(packageName)}/purchases/subscriptionsv2/tokens/${encodeURIComponent(purchaseToken)}`;
    const playResp = await fetch(playUrl, {
      method: "GET",
      headers: { "Authorization": `Bearer ${accessToken}` }
    });

    if (playResp.status === 404 || playResp.status === 410) {
      return new Response(JSON.stringify({
        valid: false,
        active: false,
        expiryTimeMillis: 0,
        subscriptionState: "SUBSCRIPTION_STATE_EXPIRED",
        productId: requestedProductId
      }), {
        status: 200,
        headers: { "Content-Type": "application/json; charset=utf-8" }
      });
    }

    if (!playResp.ok) {
      return new Response(JSON.stringify({ valid: false, error: `Google Play API HTTP ${playResp.status}` }), {
        status: 502,
        headers: { "Content-Type": "application/json; charset=utf-8" }
      });
    }

    const sub = await playResp.json();
    const subscriptionState = String(sub?.subscriptionState || "SUBSCRIPTION_STATE_UNSPECIFIED");
    const lineItems = Array.isArray(sub?.lineItems) ? sub.lineItems : [];
    let maxExpiryMs = 0;
    let resolvedProductId = requestedProductId;
    for (const item of lineItems) {
      if (item?.expiryTime) {
        const parsed = Date.parse(item.expiryTime);
        if (Number.isFinite(parsed) && parsed > maxExpiryMs) {
          maxExpiryMs = parsed;
        }
      }
      if (!resolvedProductId && item?.productId) {
        resolvedProductId = String(item.productId);
      }
    }

    const isActiveState =
      subscriptionState === "SUBSCRIPTION_STATE_ACTIVE" ||
      subscriptionState === "SUBSCRIPTION_STATE_IN_GRACE_PERIOD";
    const notExpired = maxExpiryMs === 0 || maxExpiryMs > Date.now();
    const active = isActiveState && notExpired;

    const uid = await resolveFirebaseUidFromBearer(request.headers.get("Authorization"), env);
    if (uid) {
      try {
        await updateFirestoreEntitlement(uid, active, maxExpiryMs, resolvedProductId, env);
      } catch {
        // Best-effort Firestore mirror; response still returns verified Google Play state
      }
    }

    return new Response(JSON.stringify({
      valid: true,
      active,
      expiryTimeMillis: maxExpiryMs,
      subscriptionState,
      acknowledgementState: String(sub?.acknowledgementState || ""),
      productId: resolvedProductId
    }), {
      status: 200,
      headers: { "Content-Type": "application/json; charset=utf-8" }
    });
  } catch (err) {
    return new Response(JSON.stringify({ valid: false, error: String(err?.message || "Verification error") }), {
      status: 502,
      headers: { "Content-Type": "application/json; charset=utf-8" }
    });
  }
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
    .links {
      margin-top: 20px;
      display: flex;
      justify-content: center;
      gap: 16px;
      font-size: 13px;
    }
    .links a {
      color: #FFD600;
      text-decoration: none;
    }
  </style>
</head>
<body>
  <main class="card">
    <span class="dot" aria-hidden="true"></span>
    <h1>Gym Core</h1>
    <p>Entrenamiento de fuerza, mapa anatómico y nutrición en Android.</p>
    <div class="links">
      <a href="/privacy">Política de privacidad</a>
      <a href="/delete-account">Eliminar cuenta</a>
    </div>
  </main>
</body>
</html>`;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;
    const supportEmail = (env && env.SUPPORT_EMAIL && String(env.SUPPORT_EMAIL).trim())
      ? String(env.SUPPORT_EMAIL).trim()
      : "support.gymcore.app@gmail.com";

    if (path === "/api/verify-subscription" && request.method === "POST") {
      return handleVerifySubscription(request, env);
    }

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

    if (path === "/privacy" || path === "/privacy/") {
      const lang = resolveLang(url, request);
      return new Response(renderPrivacyPage(lang, supportEmail), {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store, no-cache, must-revalidate"
        }
      });
    }

    if (path === "/delete-account" || path === "/delete-account/") {
      const lang = resolveLang(url, request);
      return new Response(renderDeleteAccountPage(lang, supportEmail), {
        status: 200,
        headers: {
          "Content-Type": "text/html; charset=utf-8",
          "Cache-Control": "no-store, no-cache, must-revalidate"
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
