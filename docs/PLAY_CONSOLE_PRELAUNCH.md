# Guía de Pre-Lanzamiento en Google Play Console — Gym Core

Este documento reúne las declaraciones exactas para **Google Play Console** y el checklist técnico para desplegar el backend de verificación de suscripciones y reglas de seguridad antes de publicar **Gym Core** (`com.gymcore.app`).

---

## 1. Declaración de Servicio en Primer Plano (`specialUse`)

En `AndroidManifest.xml`, el único servicio que utiliza `foregroundServiceType="specialUse"` es:
- **Servicio:** `com.gymcore.app.service.RestTimerService`
- **Propiedad:** `android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE = "workout_rest_timer"`
- **Comportamiento verificado en código:** solo arranca mediante acción explícita del usuario (`ACTION_START`, `ACTION_SW_START` o sesión de entrenamiento activa) con `START_NOT_STICKY`, y ejecuta `stopSelf()` inmediatamente al terminar o cancelar el temporizador si no hay sesión activa.

### Texto exacto para Play Console (Español)
> Gym Core utiliza un servicio en primer plano de tipo `specialUse` (`workout_rest_timer`) exclusivamente cuando el usuario inicia manualmente una sesión de entrenamiento o un temporizador de descanso entre series. El servicio mantiene visible una notificación en vivo con cuenta regresiva segundo a segundo y controles rápidos (`-15 s`, `+15 s`, `Pausar/Reanudar`, `Saltar`) mientras el usuario cambia de aplicación o bloquea la pantalla en el gimnasio, y se detiene automáticamente con `stopSelf()` al finalizar o cancelar el descanso/entrenamiento.

### Exact text for Play Console (English)
> Gym Core uses a `specialUse` foreground service (`workout_rest_timer`) strictly when the user explicitly starts an active workout session or an inter-set rest timer. The service keeps a live second-by-second countdown notification visible with quick actions (`-15s`, `+15s`, `Pause/Resume`, `Skip`) while the user switches apps or locks the screen at the gym, and stops immediately via `stopSelf()` once the timer or workout ends or is cancelled.

### Guion para el video demostrativo de 15 segundos (requisito de Play Console)
1. **(0–3 s):** Abre Gym Core en **Entrenar** y pulsa **Sesión libre** (o una rutina).
2. **(3–6 s):** Toca el **Temporizador** de descanso y pulsa **Iniciar** (p. ej. `01:00`).
3. **(6–11 s):** Minimiza la app (botón Inicio) y baja la cortina de notificaciones mostrando la cuenta regresiva en vivo + los botones `+15 s` y `Saltar`.
4. **(11–15 s):** Pulsa **Saltar** en la notificación y muestra que la notificación desaparece inmediatamente al detenerse el servicio.

---

## 2. Configuración del Servidor de Validación de Suscripciones (Cloudflare Worker)

El endpoint `POST /api/verify-subscription` en `cloudflare-worker/src/index.js` valida los `purchaseToken` directamente contra la **Google Play Developer API v3** (`subscriptionsv2`) usando JWT RS256 (WebCrypto) y actualiza opcionalmente `users/{uid}/account/entitlement` en Cloud Firestore.

### Paso A: Crear cuenta de servicio en Google Cloud / Play Console
1. En **Google Cloud Console**, crea una cuenta de servicio (p. ej. `gymcore-billing-verifier@<proyecto>.iam.gserviceaccount.com`) y genera una llave JSON.
2. Habilita la **Google Play Android Developer API** (`androidpublisher.googleapis.com`).
3. En **Google Play Console → Usuarios y permisos → Invitar nuevos usuarios**, agrega el correo de la cuenta de servicio y concédele permisos de **Ver datos financieros / Gestionar pedidos y suscripciones** únicamente sobre la app `com.gymcore.app`.

### Paso B: Cargar secrets y desplegar el Cloudflare Worker
Desde `cloudflare-worker/`:

```powershell
cd cloudflare-worker

# 1. Correo real de soporte para /privacy y /delete-account
npx wrangler secret put SUPPORT_EMAIL

# 2. Credenciales de la cuenta de servicio de Google Play Developer API
npx wrangler secret put GOOGLE_PLAY_CLIENT_EMAIL
npx wrangler secret put GOOGLE_PLAY_PRIVATE_KEY

# 3. Opcional: reflejar el estado verificado en Firestore users/{uid}/account/entitlement
npx wrangler secret put FIREBASE_PROJECT_ID
npx wrangler secret put FIREBASE_WEB_API_KEY

# 4. Desplegar Worker
npx wrangler deploy
```

### Paso C: Verificar endpoints públicos tras el despliegue
- `https://gymcore-links.gymcore-app.workers.dev/privacy` → HTTP 200 (usar como URL de Política de Privacidad en Play Console).
- `https://gymcore-links.gymcore-app.workers.dev/delete-account` → HTTP 200 (usar como URL de Eliminación de Cuenta en Data Safety de Play Console).
- `https://gymcore-links.gymcore-app.workers.dev/.well-known/assetlinks.json` → HTTP 200 (Android App Links).

---

## 3. Checklist Final de Despliegue antes de Enviar a Revisión

- [ ] Desplegar reglas actualizadas de Firestore: `firebase deploy --only firestore:rules`.
- [ ] Configurar `SUPPORT_EMAIL` y secrets de Google Play en Cloudflare Worker y ejecutar `npx wrangler deploy`.
- [ ] Verificar términos comerciales de los 56 WebPs de RepDB (ver `THIRD_PARTY_LICENSES.md`) o usar renders propios/vectoriales antes de activar pagos en producción.
- [ ] Subir el AAB firmado (`.\gradlew.bat bundleRelease --no-daemon`) con `minifyEnabled true` y `shrinkResources true` + archivo `mapping.txt` (`app\build\outputs\mapping\release\mapping.txt`) para desofuscación en Play Console.
- [ ] Completar Data Safety con las URLs `/privacy` y `/delete-account` y adjuntar el video de 15 s para `specialUse`.
