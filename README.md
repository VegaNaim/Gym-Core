# Gym Core

**Gym Core** (`com.gymcore.app`) es una aplicación Android nativa **Offline-First** para entrenamiento de fuerza, análisis biomecánico y muscular, medidas corporales y nutrición con **IA 100 % on-device**. Opera sin conexión sobre **Room / SQLite** (`gym_core.db`) con migraciones estrictamente aditivas y sincronización opcional en la nube mediante **Firebase Auth + Cloud Firestore**.

- **Versión actual:** `2.39` (`versionCode 39`)
- **ID de aplicación:** `com.gymcore.app`
- **Compatibilidad Android:** `minSdk 24` (Android 7.0) · `targetSdk 37` / `compileSdk 37`
- **Base de datos local:** Room `2.6.1` procesado con **KSP `2.3.6`** (`gym_core.db`, esquema **versión 14**, 7 entidades, migraciones aditivas `3 → 14` sin `DROP TABLE` ni `fallbackToDestructiveMigration()`)
- **Lenguajes e interfaz:** **100 % Kotlin `2.3.10` + Jetpack Compose** (BOM `2024.12.01`, Material 3) — **178 archivos `.kt`** en producción (`0` archivos `.java` restantes)
- **Pruebas unitarias verificadas:** **41 suites / 187 pruebas JVM** (`testDebugUnitTest`, 0 fallos, 0 errores)
- **Compilación Release:** R8 activo con **`minifyEnabled true`** y **`shrinkResources true`** (`app/proguard-rules.pro`)
- **Identidad visual:** Estética minimalista de alto contraste con acentos **Neón** por módulo, scroll 100 % nativo sin barras visibles, selector **Sistema / Oscuro / Claro** (`ThemePreferences`) e **ícono dinámico de la app** (`AppIconSwitcher`)
- **Idiomas soportados:** Español (`es`, por defecto) e Inglés (`en`) con cambio dinámico en tiempo real
- **Correo público de soporte:** `support.gymcore.app@gmail.com`

---

## Stack tecnológico

| Capa | Tecnologías y versiones reales en disco |
| :--- | :--- |
| **Lenguajes y Build** | **100 % Kotlin `2.3.10`** (JVM 11), Android Gradle Plugin `9.4.1`, `org.jetbrains.kotlin.plugin.compose`, **KSP `2.3.6`** (`ksp libs.room.compiler`), R8 (`minifyEnabled true`, `shrinkResources true`) |
| **UI Declarativa y Tema** | Jetpack Compose BOM `2024.12.01` (`ui`, `material3`, `runtime-livedata`, `ui-tooling`), `GymCoreTheme` + `LocalGymCoreAccents` + `GymCoreAccentScope` / `SectionTextSelectionScope` (`LocalTextSelectionColors` dentro de `MaterialTheme`), sincronizados con `colors.xml` / `values-night/colors.xml` |
| **Modales y Foco/Teclado** | `GymComposeModalSheet` (`DialogFragment` 1:1 sin `CoordinatorLayout` ni `BottomSheetBehavior`), `GymTextInputFocusGuard` (`ClearFocusOnImeCloseAndUserDrag` + `rememberStableTextFieldValue`), `GymBottomSheetHelper`, `DialogInsetsHelper` (`windowIsFloating="false"`, `SOFT_INPUT_ADJUST_RESIZE`, `shortEdges`), `GymDatePickerDialog`, `GymTimePickerDialog` |
| **Ícono dinámico** | `AppIconSwitcher` + `<activity-alias>` (`.MainActivityDark` / `.MainActivityLight` hacia `.SplashActivity`) + íconos adaptativos `ic_launcher_dark` / `ic_launcher_light` con capa `<monochrome>` (Android 13+) |
| **Arquitectura** | MVVM (`MainViewModel`, `WorkoutViewModel`, `NutritionViewModel`, `AnalyticsViewModel`, `FoodScanViewModel`), patrón `UiState` inmutable + `Actions` + `ComposeHost` (`DisposeOnViewTreeLifecycleDestroyed`) |
| **Persistencia local** | Room `2.6.1` (`gym_core.db`, v14, KSP), `ActiveWorkoutDraftStore` (SharedPreferences JSON con re-anclaje tras reinicio), `BackupManager` (respaldos JSON y exportación CSV vía SAF) |
| **IA On-Device** | **Google AIY Vision Classifier Food V1** (`aiy_vision_classifier_food_V1.tflite`, `21.15 MB`, 2,024 platillos) + vectorización espacial HSV 3×3/textura con similitud coseno (`FoodVectorClassifierEngine`) sobre **LiteRT `2.5.0`**, motor LLM dual (**MediaPipe Tasks GenAI `0.10.25`** para `.task` + **LiteRT-LM `0.21.0`** para `.litertlm`), ML Kit Image Labeling `17.0.9` como respaldo y tabla determinista `nutrition_foods` en Room |
| **Nube y Seguridad** | Firebase BoM `35.3.0` (`firebase-auth`, `firebase-firestore`), cursor incremental `serverUpdatedAt`, reglas `firestore.rules`, `androidx.security:security-crypto:1.1.0-alpha06` |
| **Backend y App Links** | **Cloudflare Worker** (`cloudflare-worker/src/index.js`, `gymcore-links` en `BuildConfig.WORKER_BASE_URL` = `https://gymcore-links.gymcore-app.workers.dev`) |
| **Suscripciones y Pro** | **Google Play Billing `9.2.1`** (`gymcore_pro_monthly`, `gymcore_pro_yearly`), `BillingManager` + verificación en servidor (`SubscriptionVerifier.kt` → `POST /api/verify-subscription`) + `EntitlementsManager` (`users/{uid}/account/entitlement`) |
| **Gráficas y Media** | `MPAndroidChart v3.1.0` (`LineChart`, `BarChart`, `RadarChart`), `BodyMuscleMapView`, `ExerciseVectorMotionView`, `Lottie 6.4.0`, `Glide 4.16.0` |
| **Exportación** | Reportes PDF vectoriales (`PdfDocument`, Claro/Oscuro) con `PrintManager`, Excel `.xlsx` multi-hoja (OpenXML) y tarjetas verticales PNG `1080×1920` (`StoryShareCardGenerator`) |

---

## Módulos principales

### 1. Entrenar (`ui/workout/`)
- **`WorkoutHomeScreen.kt` + `WorkoutFragment.kt`:** botón **Sesión libre**, resumen de actividad en cifras tabulares (`tnum`), **Explorar rutinas** (`ExploreRoutinesScreen.kt` + `preset_routines.json`), **Nueva rutina**, **Guía** e **Importar enlace**, filtros por categoría y tarjetas con menú contextual `⋮`. Hojas de solo lectura (`RoutineDetailBottomSheet.kt`, `PastSessionDetailBottomSheet.kt`).
- **`ActiveWorkoutScreen.kt` + `WorkoutActivity.kt`:** cronómetro de sesión editable (`hh:mm:ss`), botón **`Editar rutina`** en la barra inferior, `TopRestTimerCard` con selector **`Temporizador | Cronómetro`** en acento azul de entrenamiento, calculadora de discos (`PlateCalculator`), selector `kg`/`lb`, editor en vivo (`LiveRoutineEditorDialog.kt`), persistencia ante reinicios (`ActiveWorkoutDraftStore.kt`), tabla de series sin abreviaturas y detección de PR (`PrCalculator`).
- **Editores de rutinas y sesiones (`EditRoutineBottomSheet.kt`, `EditRoutineSheet.kt`, `EditPastSessionBottomSheet.kt`, `EditPastSessionSheet.kt`):** migrados a `GymComposeModalSheet` (`DialogFragment` puro sin `CoordinatorLayout`) con protección `GymTextInputFocusGuard` para evitar que el teclado se trabe o que la gota del cursor flote desfasada.
- **Guía técnica (`ExerciseGuideSheet.kt`, `ExerciseGuideBottomSheet.kt`):** reproductor offline con prioridad WebP/GIF (Glide), JSON (Lottie) y respaldo vectorial propio **`ExerciseVectorMotionView`**. Incluye 56 animaciones WebP en `app/src/main/assets/exercises_media/`.
- **Temporizador y servicio en primer plano (`RestTimerService.kt`, `WorkoutTimerController.kt`, `ActiveSessionNotificationHelper.kt`):** inicia únicamente por acción explícita del usuario (`START_NOT_STICKY`), muestra controles rápidos en notificación (`-15 s`, `+15 s`, `Pausar/Reanudar`, `Saltar`) y se detiene con `stopSelf()` al finalizar o cancelar.

### 2. Nutrición (`ui/nutrition/`)
- **`NutritionScreen.kt` + `NutritionFragment.kt`:** registro diario con selector de fecha, objetivos de calorías y macronutrientes, grupos de comidas personalizables (`MealGroupEntity`) y etiquetas (`MealTag`).
- **Plan semanal (`WeeklyMealPlanBottomSheet.kt`):** plantillas reutilizables y carga masiva de comidas por día o semana.
- **Escáner de fotos offline (`FoodScanBottomSheet.kt`, `FoodScanSheet.kt`, `FoodScanViewModel.kt`, `FoodScanUiState.kt`):** alojado en `GymComposeModalSheet`, utiliza **Google AIY Vision Classifier Food V1** + vectorización espacial HSV (`FoodVectorClassifierEngine.kt`) con mapeo estricto a `nutrition_foods` en Room (390 alimentos), candidatos sugeridos, buscador en vivo, presets de porción y confirmación explícita antes de guardar.
- **Registro rápido por texto con IA on-device (`QuickTextMealBottomSheet.kt`, `QuickTextMealSheet.kt`, `OnDeviceLlmEngine.kt`, `GemmaTextMealParser.kt`):** opcional con **Gemma 3 1B (INT8)** descargable por Wi-Fi (`OnDeviceModelManager.kt`, `DeviceAiCapabilityDetector.kt`). Los macros siempre provienen de Room (`nutrition_foods`), nunca inventados por el LLM.

### 3. Análisis (`ui/analytics/`)
- **`AnalyticsScreen.kt` + `AnalyticsFragment.kt`:** barra unificada de periodo (`7 Días`, `30 Días`, `3 Meses`, `1 Año`, `Todo`), resumen semanal cruzado (`WeeklyCrossSummaryEngine.kt`), cálculo de series efectivas (`MuscleVolumeCalculator.kt`) e historial de sesiones.
- **Mapa muscular y radar (`BodyMuscleMapView.kt`, `MuscleDetailSheet.kt`, `MuscleDetailBottomSheet.kt`):** siluetas interactivas **Frente / Espalda** (Hombre / Mujer) y **RadarChart de 6 ejes** (`MPAndroidChart`).
- **Medidas corporales (`BodyMeasurementEditorActivity.kt`, `BodyMeasurementDetailActivity.kt`, `BodyMeasurementEditorDialog.kt`):** seguimiento bilateral (brazos, antebrazos, muslos, pantorrillas), torso, peso y cálculo dual de grasa corporal (**Navy SEAL / Deurenberg** en `BodyFatCalculator.kt`). El botón principal **Guardar** (`btnEditorSave`) y el botón **Editar** (`btnDetailEdit`) usan el **acento morado de Análisis** (`@color/accent_analytics`), al igual que los cursores, gotas de selección y `EditPastSessionBottomSheet` cuando se abre desde Análisis.

### 4. Cuenta / Pro (`ui/pro/`)
- **`ProScreen.kt` + `ProFragment.kt`:** perfil de Firebase Auth, estado del plan (**Gratis** / **Gym Core Pro**), **Sincronizar ahora** (`FirebaseSyncManager.kt`), respaldos JSON/CSV (`BackupManager.kt`), exportación PDF/Excel (`ReportExportManager.kt`), importación de enlaces (`ShareLinkCodec.kt`), selector de tema (**Sistema / Oscuro / Claro**), cambio dinámico de idioma (**ES / EN**), fila clicable de **Soporte y contacto** (`support.gymcore.app@gmail.com`), **Política de privacidad** (`PrivacyPolicySheet.kt`) y **Eliminar cuenta y datos**.
- **Sección `Asistente IA local` (`AiModelSettingsSection.kt`):** muestra compatibilidad de hardware (RAM/almacenamiento), descarga/borrado por Wi-Fi, importación local `.litertlm`/`.task` y acceso a `AiBenchmarkBottomSheet.kt` (protegido estrictamente detrás de `BuildConfig.DEBUG`).
- **Suscripciones (`billing/`):** `BillingManager.kt` (**Google Play Billing `9.2.1`**), `SubscriptionVerifier.kt` (validación contra el Worker con ventana de gracia offline acotada) y `EntitlementsManager.kt` (override remoto de solo lectura en `users/{uid}/account/entitlement`).

---

## Sistema visual y estabilidad UI

- **Colores de cursor y selección (`LocalTextSelectionColors`) por módulo:**
  - En `GymCoreTheme.kt`, `LocalTextSelectionColors` se provee **dentro** de `MaterialTheme(...)` mediante `moduleAccent` / `accentSelector` (y helpers `GymCoreAccentScope` / `SectionTextSelectionScope`) para evitar que Material 3 sobrescriba el acento.
  - Los `EditText` nativos aplican `UiHelper.applyModuleEditTextTint(...)` (`textCursorDrawable`, `textSelectHandle*` y `highlightColor`) junto con `cursor_workout.xml`, `cursor_nutrition.xml`, `cursor_analytics.xml` y `cursor_pro.xml`:
    - **Entrenar:** Azul (`#00B4FF` oscuro / `#0070F3` claro)
    - **Nutrición:** Verde (`#00F59B` oscuro / `#00B86B` claro)
    - **Análisis:** Morado (`#B55CFF` oscuro / `#7C2AE8` claro)
    - **Cuenta / Pro:** Amarillo / Dorado (`#FFD600` oscuro / `#E6A800` claro)
- **Protección de foco y teclado en modales y formularios desplazables:**
  - `GymComposeModalSheet.kt` + `ThemeOverlay.GymCore.ComposeModalSheetDialog` eliminan el desfase `CoordinatorLayout` / `BottomSheetBehavior` usando `DialogFragment` 1:1 (`MATCH_PARENT × MATCH_PARENT`, `shortEdges`) y una sola fuente de verdad para IME (`WindowInsets.navigationBars.union(WindowInsets.ime)`).
  - `GymTextInputFocusGuard.kt` provee `ClearFocusOnImeCloseAndUserDrag(interactionSource)` usando `collectIsDraggedAsState()` (solo limpia foco cuando el usuario arrastra físicamente o cuando el teclado se cierra, nunca por `BringIntoView` programático) y `rememberStableTextFieldValue(...)` para mantener estable la posición del cursor.

---

## Backend, privacidad y pre-lanzamiento (Google Play)

- **Cloudflare Worker (`cloudflare-worker/src/index.js`, `gymcore-links`):**
  - `GET /.well-known/assetlinks.json`: verificación de **Android App Links** para `com.gymcore.app`.
  - `GET /s?d=...`: vista previa OpenGraph y redirección a `gymcore://share?d=...`.
  - `GET /privacy` (`?lang=es|en`): Política de privacidad bilingüe con avisos de IA (Gemma Terms of Use y Apache 2.0) y correo `support.gymcore.app@gmail.com`. Cabecera **`Cache-Control: no-store, no-cache, must-revalidate`**.
  - `GET /delete-account` (`?lang=es|en`): instrucciones oficiales de eliminación de cuenta y solicitud por correo. Cabecera **`Cache-Control: no-store, no-cache, must-revalidate`**.
  - `POST /api/verify-subscription`: firma JWT **RS256** con WebCrypto (`GOOGLE_PLAY_CLIENT_EMAIL`, `GOOGLE_PLAY_PRIVATE_KEY`), consulta la **Google Play Developer API v3** (`subscriptionsv2`), valida `SUBSCRIPTION_STATE_ACTIVE` / `SUBSCRIPTION_STATE_IN_GRACE_PERIOD`, `expiryTime` y `acknowledgementState`, y opcionalmente refleja el estado verificado en Firestore (`users/{uid}/account/entitlement`) cuando se reciben `Authorization: Bearer <firebaseIdToken>`, `FIREBASE_PROJECT_ID` y `FIREBASE_WEB_API_KEY`.
- **Correo público de soporte:** `support.gymcore.app@gmail.com` (configurado en `values*/strings.xml`, visible y clicable `mailto:` en `ProScreen.kt` y `PrivacyPolicySheet.kt`, y usado como fallback de `env.SUPPORT_EMAIL` en `cloudflare-worker/src/index.js`).
- **Reglas de Cloud Firestore (`firestore.rules`):** aislamiento por `request.auth.uid == userId`, `allow delete` en `/users/{userId}`, validación estricta en `body_measurements`, y `account/entitlement` de solo lectura para el cliente (`create, update: if false`).
- **Licencias y avisos de terceros (`THIRD_PARTY_LICENSES.md`):**
  - Documenta **Google AIY Vision Classifier Food V1** (Apache 2.0), **Gemma 3 1B** (`Gemma Terms of Use` en `https://ai.google.dev/gemma/terms`) y todas las bibliotecas open-source.
  - **Nota pendiente de pre-lanzamiento:** los **56 WebPs de ejercicios** en `app/src/main/assets/exercises_media/` tienen atribución en UI a **RepDB (`repdb.co`)**, pero **no existe archivo de licencia ni comprobante comercial en el repositorio**. Antes de monetizar Gym Core Pro se debe verificar su licencia comercial o migrar definitivamente al renderizador vectorial propio **`ExerciseVectorMotionView`**.
- **Pre-lanzamiento en Google Play (`docs/PLAY_CONSOLE_PRELAUNCH.md`):**
  - Declaración exacta ES/EN de `foregroundServiceType="specialUse"` (`workout_rest_timer` en `RestTimerService.kt`), guion del video de 15 segundos, comandos `wrangler secret put` y checklist final antes de enviar a revisión.

---

## Comandos útiles

### Pruebas unitarias (41 suites / 187 pruebas JVM)
```powershell
.\gradlew.bat testDebugUnitTest --no-daemon
```
Reportes XML: `app\build\test-results\testDebugUnitTest\*.xml`

### Compilación Release con R8 (`minifyEnabled true`, `shrinkResources true`)
```powershell
# APK Release firmado
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon

# Android App Bundle (AAB) para Google Play Console
.\gradlew.bat bundleRelease --no-daemon
```
- APK generado: `app\build\outputs\apk\release\app-release.apk`
- Mapping R8 para Play Console: `app\build\outputs\mapping\release\mapping.txt`

### Instalación por ADB (sin pérdida de datos)
```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```

### Despliegue del Cloudflare Worker y secrets
```powershell
cd cloudflare-worker
npx wrangler secret put SUPPORT_EMAIL
npx wrangler secret put GOOGLE_PLAY_CLIENT_EMAIL
npx wrangler secret put GOOGLE_PLAY_PRIVATE_KEY
npx wrangler secret put FIREBASE_PROJECT_ID
npx wrangler secret put FIREBASE_WEB_API_KEY
npx wrangler deploy
```

### Despliegue de reglas de Cloud Firestore
```powershell
firebase deploy --only firestore:rules
```
