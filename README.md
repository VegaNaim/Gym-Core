# Gym Core

**Gym Core** (`com.gymcore.app`) es una aplicación Android nativa **Offline-First** para entrenamiento de fuerza, análisis biomecánico y muscular, medidas corporales y nutrición. Funciona íntegramente sin conexión sobre **Room / SQLite** (`gym_core.db`) con migraciones estrictamente aditivas y sincronización opcional en la nube mediante **Firebase Auth + Cloud Firestore**.

- **Versión actual:** `2.39` (`versionCode 39`)
- **ID de aplicación:** `com.gymcore.app`
- **Compatibilidad Android:** `minSdk 24` (Android 7.0) · `targetSdk 37` / `compileSdk 37`
- **Base de datos local:** Room `2.6.1` procesado con **KSP `2.3.6`** (`gym_core.db`, esquema **versión 13**, 6 entidades, migraciones aditivas `3 → 13` sin `DROP TABLE`)
- **Lenguajes e interfaz:** **100 % Kotlin `2.3.10` + Jetpack Compose** (BOM `2024.12.01`, Material 3) — **153 archivos `.kt`** en producción (`0` archivos `.java` restantes) cubriendo capa de datos Room, repositorio, servicios, Billing, reportes, ViewModels, calculadoras, vistas vectoriales y pantallas Compose
- **Pruebas unitarias verificadas:** **100 % Kotlin** — **31 suites `.kt` / 130 pruebas JVM** (`testDebugUnitTest`, 0 fallos)
- **Identidad visual:** Estética minimalista de alto contraste con acentos **Neón** por módulo, scroll 100 % nativo sin barras visibles, selector **Sistema / Oscuro / Claro** (`ThemePreferences`) e **ícono dinámico de la app** (`AppIconSwitcher`)
- **Idiomas soportados:** Español (`es`, por defecto) e Inglés (`en`) con cambio dinámico en tiempo real

---

## Stack tecnológico

| Capa | Tecnologías y versiones reales en disco |
| :--- | :--- |
| **Lenguajes y Build** | **100 % Kotlin `2.3.10`** (JVM 11), Android Gradle Plugin `9.4.1`, `org.jetbrains.kotlin.plugin.compose`, **KSP `2.3.6`** (`ksp libs.room.compiler`) |
| **UI Declarativa y Tema** | Jetpack Compose BOM `2024.12.01` (`ui`, `material3`, `runtime-livedata`, `ui-tooling`), `GymCoreTheme` + `LocalGymCoreAccents` sincronizados con `colors.xml` / `values-night/colors.xml`, `ThemePreferences`, `GymHaptics` (`rememberHapticActions`), `GymOverflowMenu`, `GymBottomSheetHelper` |
| **Ícono dinámico** | `AppIconSwitcher` + `<activity-alias>` (`.MainActivityDark` / `.MainActivityLight` hacia `.SplashActivity`) + íconos adaptativos `ic_launcher_dark` / `ic_launcher_light` con capa `<monochrome>` (Android 13+) |
| **Arquitectura** | MVVM (`MainViewModel`, `WorkoutViewModel`, `NutritionViewModel`, `AnalyticsViewModel`), patrón `UiState` inmutable + `Actions` + `ComposeHost` (`DisposeOnViewTreeLifecycleDestroyed`) |
| **Persistencia local** | Room `2.6.1` (`gym_core.db`, v13, KSP), `ActiveWorkoutDraftStore` (SharedPreferences JSON con re-anclaje tras reinicio), `BackupManager` (respaldos JSON y exportación CSV vía SAF) |
| **Nube y Seguridad** | Firebase BoM `35.3.0` (`firebase-auth`, `firebase-firestore`), cursor incremental autoritativo `serverUpdatedAt` (`FieldValue.serverTimestamp()`), reglas `firestore.rules`, `androidx.security:security-crypto` |
| **App Links y Worker** | **Cloudflare Worker** (`cloudflare-worker/`, `gymcore-links` en `https://gymcore-links.gymcore-app.workers.dev`) sirviendo `/.well-known/assetlinks.json` (Android App Links con `autoVerify="true"`) y `/s?d=...` (OpenGraph + redirección a `gymcore://share?d=...`) |
| **Suscripciones y Pro** | **Google Play Billing `9.2.1`** (`gymcore_pro_monthly`, `gymcore_pro_yearly`, `BillingManager` con `enableAutoServiceReconnection()` y `QueryProductDetailsResult`) + `EntitlementsManager` con **override remoto de solo lectura desde Firestore** (`users/{uid}/account/entitlement`) |
| **Gráficas y Media** | `MPAndroidChart v3.1.0` (`LineChart`, `BarChart`, `RadarChart`), `BodyMuscleMapView`, `ExerciseVectorMotionView`, `Lottie 6.4.0`, `Glide 4.16.0` |
| **Visión on-device** | ML Kit Image Labeling `17.0.9` + perfilado HSV + catálogo offline (`foods_nutrition_db.json`) y arquitectura desacoplada para Gemini Nano (`com.google.mlkit:genai-prompt:1.0.0`) |
| **Exportación** | Reportes PDF vectoriales nativos sin cuadrículas (`PdfDocument`, Modo Claro y Modo Oscuro neón), Excel `.xlsx` multi-hoja (OpenXML) y tarjetas verticales PNG `1080×1920` (`StoryShareCardGenerator`) |

---

## Sistema visual minimalista, Neón y UX

- **Paleta Neón / Alto contraste (`Color.kt`, `colors.xml`, `values-night/colors.xml`):**
  - Fondos negro puro `#000000` / superficie `#08080A` con texto blanco nítido `#FFFFFF` en modo oscuro, y fondo `#FAFAFC` / superficie `#FFFFFF` con texto `#09090B` en modo claro.
  - Acentos semánticos por módulo: **Entrenar** (`#00B4FF` / `#0070F3`), **Nutrición** (`#00F59B` / `#00B86B`), **Análisis** (`#B55CFF` / `#7C2AE8`), **Cuenta / Pro** (`#FFD600` / `#E6A800`) y **Alerta / Destructivo** (`#FF2E54` / `#E11D48`).
- **Colores por tipo de serie (`SetTypeColors.kt`):**
  - **`Efectiva`** → Azul (`#00B4FF` oscuro / `#0070F3` claro), etiqueta completa sin abreviar.
  - **`Drop set`** → Morado (`#B55CFF` oscuro / `#7C2AE8` claro).
  - **`Calentamiento`** → Verde (`#00F59B` oscuro / `#00B86B` claro).
  - **`Al fallo`** → Naranja (`#FF7A00` oscuro / `#EA580C` claro).
- **Scroll limpio, formularios y gestos nativos:** Scroll 100 % nativo sin scrollbars visibles, cero cajas grises redundantes, placeholders limpios sin ejemplos `(ej. ...)`, cierre deslizable en un solo intento en todos los bottom sheets (`GymBottomSheetHelper`), flechas digitales limpias sin recuadro (`GymDigitalArrowButton`), menús contextuales de 3 puntos `⋮` (`GymOverflowMenu`) y **háptica unificada y deduplicada** en todos los controles pulsables (`GymHaptics` / `rememberHapticActions` + `HapticFeedbackHelper`).

---

## Módulos y funcionalidades

### 1. Entrenamiento, temporizador y cronómetro en vivo
- **`WorkoutHomeScreen.kt` + `WorkoutFragment.kt`:** Pantalla principal despejada con botón protagonista **Sesión libre**, resumen de actividad en cifras tabulares (`tnum`), **Explorar rutinas** (`ExploreRoutinesScreen.kt` + `preset_routines.json`), **Nueva rutina**, **Guía** e **Importar enlace**, filtros por categoría y tarjetas con botón **`Iniciar`** a todo lo ancho y menú **`⋮`**. Al tocar cualquier rutina guardada o registro histórico reciente se abre una **hoja de detalle limpia de solo lectura** (`RoutineDetailBottomSheet.kt` con acciones **`Editar`** / **`Iniciar`** y `PastSessionDetailBottomSheet.kt` con **`Cerrar`** / **`Editar`**).
- **Creación y edición de rutinas (`EditRoutineBottomSheet.kt` + `EditRoutineSheet.kt`):**
  - **Auto-scroll automático al añadir ejercicios:** Al agregar un ejercicio, la lista se desplaza suavemente (`LazyListState.animateScrollToItem`) hacia el nuevo bloque y el siguiente campo vacío `Nuevo ejercicio` por encima del teclado (`imePadding()`).
  - **Foco y teclado IME sin cursor flotante:** `SOFT_INPUT_ADJUST_NOTHING` en el diálogo combinado con `BringIntoViewRequester` en cada campo de texto para mantener etiqueta y campo visibles sobre el teclado sin desplazar el selector/gota de texto.
- **`ActiveWorkoutScreen.kt` + `WorkoutActivity.kt`:**
  - Barra superior fija que colapsa al hacer scroll (sin saltos al abrir el teclado IME), cronómetro de sesión editable manualmente (`hh:mm:ss`), calculadora de discos (`PlateCalculator`), selector `kg` / `lb`, editor en vivo (`LiveRoutineEditorDialog.kt`) y persistencia continua ante cierre o reinicio (`ActiveWorkoutDraftStore.kt`).
  - Tabla de series alineada (`Serie | Ant. | kg/lb | Reps | ✓`) con colores exactos por tipo de serie, detección automática de PR con celebración Lottie (`PrCalculator`), borrado de serie específica con renumeración automática y barra inferior dinámica condicional.
- **Temporizador y cronómetro integrados (`WorkoutDialogsHelper.kt` + `WorkoutTimerController.kt` + `RestTimerService.kt`):**
  - Modal unificado con selector segmentado **`Temporizador | Cronómetro`** (sin título redundante) sincronizado en vivo con `RestTimerService`.
  - **Temporizador:** Ruedas deslizables de **Minutos** y **Segundos** sincronizadas en tiempo real con la cuenta regresiva activa, ajustes en vivo **`-15`**, **`-5`**, **`+5`**, **`+15`**, **`+30`**, botón principal **`Iniciar`** y controles integrados **`Pausar` / `Reanudar`** y **`Reiniciar`** (detiene el servicio y limpia la notificación).
  - **Cronómetro:** Precisión en **centésimas (`00:00.00`)**, registro de vueltas (*splits* y total), y píldora compacta en la barra inferior con íconos vectoriales minimalistas (`ic_pause_minimal`, `ic_play_minimal`, `ic_close_minimal`).
  - **Notificaciones en vivo (`ActiveSessionNotificationHelper.kt`):** `ForegroundService` (`specialUse`) con notificaciones independientes para rutina activa (`4100`) y descanso (`4101`), acciones rápidas y soporte para **Android Live Updates (API 36+)**, HyperIsland, Now Bar y Fluid Cloud.

### 2. Guía técnica y catálogo biomecánico
- **`ExerciseGuideSheet.kt` + `ExerciseGuideBottomSheet.kt`:** Reproductor offline con prioridad `<motionType>.webp`/`.gif` (Glide), `<motionType>.json` (Lottie) y respaldo vectorial 60 fps (`ExerciseVectorMotionView`), visor a pantalla completa, pasos numerados, consejo anti-lesiones y asignación personalizada de músculos (`CustomExerciseMusclePickerDialog.kt` / `CustomExerciseMuscleStore.kt`).
- **Catálogo (`exercises_catalog.json` + `exercises_media/`):** 56 ejercicios con animaciones WebP embebidas (`56/56`), 15 grupos musculares normalizados (`MuscleGroup`) y atribución `Exercise data by RepDB (repdb.co)`.

### 3. Nutrición
- **`NutritionScreen.kt` + `NutritionFragment.kt`:** Navegación de fechas con flechas digitales limpias, metas diarias, **Plan semanal** (`WeeklyMealPlanBottomSheet.kt`), tarjeta protagonista de calorías y barras de macros, grupos de comida personalizables (`MealGroupEntity`) y menús **`⋮`** por grupo y alimento.
- **Escáner de macros por foto (`FoodScanBottomSheet.kt` + `FoodVision*`):** Procesamiento on-device sin internet combinando ML Kit Image Labeling, perfilado HSV y `foods_nutrition_db.json` (+350 alimentos), umbral de confianza y etiqueta visible del motor activo.

### 4. Análisis, mapa anatómico y editor histórico
- **`AnalyticsScreen.kt` + `AnalyticsFragment.kt`:**
  - **Barra unificada de periodo en formato apilado:** Filtros completos sin abreviaturas (**`7 Días`**, **`30 Días`**, **`3 Meses`**, **`1 Año`**, **`Todo`**) sincronizados entre entrenamiento, músculos y medidas corporales.
  - **Resumen semanal cruzado (`WeeklyCrossSummaryEngine.kt`):** Motor determinista sin IA en cuadrícula limpia de 2 columnas con hoja de detalle `WeeklySummaryDetailBottomSheet.kt`.
  - **Músculos trabajados:** Cálculo de series efectivas (`MuscleVolumeCalculator.kt`: primario `1.0`, secundario `0.5`, calentamiento `0`), **mapa anatómico interactivo** Hombre/Mujer Frente y Espalda (`BodyMuscleMapView.kt`), **`RadarChart`** de 6 ejes (`MPAndroidChart`), lista al 100 % del ancho y detalle `MuscleDetailSheet.kt`.
  - **Medidas corporales bilaterales (`BodyMeasurementEntity.kt` + `BodyFatCalculator.kt`):** Registro de peso, cuello, cintura, pecho, cadera, brazos/antebrazos/muslos/pantorrillas izquierdo y derecho, % de grasa **U.S. Navy SEAL** y **Deurenberg**, y promedio móvil de 7 días.
- **Vista detallada y editor total de sesiones históricas (`PastSessionDetailBottomSheet.kt`, `EditPastSessionSheet.kt`, `EditPastSessionBottomSheet.kt`, `PastSessionEditorEngine.kt`):** Al tocar una sesión histórica en **Entrenar** o **Análisis** se muestra su vista de detalle de solo lectura con acceso directo a la edición completa de nombre, categoría, fecha/hora, duración, ejercicios, series, tipos y notas, con recálculo automático de PRs y sincronización.

### 5. Cuenta, suscripciones y override remoto en Firestore
- **`ProScreen.kt` + `ProFragment.kt` (pestaña `Cuenta` / `Account`):**
  - Perfil de Firebase Auth, insignia **Gratis** / **Gym Core Pro**, botón **Sincronizar ahora**, respaldos JSON/CSV (`BackupManager.kt`), exportación de reportes PDF/Excel, importación de enlaces compartidos (`ShareLinkCodec.kt`), selector de tema, idioma y política de privacidad formal (`PrivacyPolicySheet.kt`).
- **Google Play Billing v9 (`BillingManager.kt`, `com.android.billingclient:billing:9.2.1`):** Suscripciones `gymcore_pro_monthly` y `gymcore_pro_yearly` con `PendingPurchasesParams`, reconexión automática (`enableAutoServiceReconnection()`), consulta tipada (`QueryProductDetailsResult`), reconocimiento (*acknowledge*), caché cifrada offline (`EncryptedSharedPreferences`) y restauración de compras.
- **Override remoto de cortesía (`EntitlementsManager.kt` + `FirebaseSyncManager.kt` + `firestore.rules`):**
  - Controlado exclusivamente desde servidor en el documento de solo lectura `users/{uid}/account/entitlement` (`allow read` solo para el dueño, `allow write: if false`).
  - Campos soportados: `pro` (`Boolean`), `planLabel` (`String`, opcional, ej. `"Founder Pro"`) y `expiresAt` (`Long` en ms epoch o `Timestamp`; `0` o ausente = permanente).
  - Se consulta automáticamente al iniciar sesión, al abrir **Cuenta** y al pulsar **Sincronizar ahora** (`Source.DEFAULT` con timeout corto de `5 s`), desbloqueando en vivo la insignia **Gym Core Pro**, la sincronización continua y los periodos **3 Meses**, **1 Año** y **Todo** sin alterar el estado de Play Billing. Al cerrar sesión (`MainActivity.signOut()`), se limpia únicamente el override local.

### 6. Enlaces compartibles, Android App Links y exportación PDF/Excel
- **Cloudflare Worker y Android App Links (`cloudflare-worker/`, `AndroidManifest.xml`, `ShareLinkCodec.kt`, `ShareActionBottomSheet.kt`):**
  - Worker `gymcore-links` desplegado en `https://gymcore-links.gymcore-app.workers.dev` (`cloudflare-worker/wrangler.toml` y `cloudflare-worker/src/index.js`) con HTTPS válido y sin servidor externo:
    - `GET /.well-known/assetlinks.json`: sirve el manifiesto de verificación de **Android App Links** (`android:autoVerify="true"`) para `com.gymcore.app` con las huellas SHA-256 de producción y depuración.
    - `GET /s?d=...`: decodifica de forma segura el payload GZIP/Base64URL para generar metadatos OpenGraph (`og:title`, `og:description`, `og:type`, `theme-color`) en WhatsApp/Telegram y muestra una tarjeta oscura (`#09090B` / `#141417`, botón `#38BDF8`) con redirección suave a `gymcore://share?d=...`.
    - `GET /`: página mínima de bienvenida `200 OK`.
  - **Compartir limpio (`ShareActionBottomSheet.kt`):** Etiqueta clara **`Compartir enlace`** / **`Share link`** sin recortes, envío del **enlace HTTPS puro** (`https://gymcore-links.gymcore-app.workers.dev/s?d=<payload>`) sin bloques de texto verbosos, adjuntando `Intent.EXTRA_TITLE` y miniatura para el Android Share Sheet. Al importar mantiene compatibilidad total con `https://gymcore-links.gymcore-app.workers.dev/s?d=...`, `gymcore://share?d=...` y enlaces heredados de `gymcore.app`.
- **PDF vectorial nativo (`ReportExportManager.kt` — `PdfDocument`, Modo Claro y Modo Oscuro neón):**
  - Encabezado limpio con **`Gym Core`** a la izquierda, subtítulo **`Reporte de entrenamiento y nutrición`** debajo y la fecha/hora (`MMMM`) una sola vez a la derecha.
  - Tablas digitales limpias sin cuadrículas ni líneas verticales pesadas.
  - **Rutinas:** Columnas `#`, `Ejercicio`, `Series`, `Repeticiones` y `Descanso` (sin columna vacía de peso).
  - **Sesiones de entrenamiento:** Encabezado por ejercicio (nombre completo + volumen total) seguido de **una fila individual por cada serie** (`Serie`, `Tipo`, `Peso`, `Reps`, `Volumen`) en el orden real de ejecución.
  - **Paginación automática sin títulos huérfanos:** Verifica espacio para título + encabezado de columnas + al menos 2 filas antes de comenzar cada bloque.
- **Excel `.xlsx` multi-hoja rediseñado (`ReportExportManager.kt`, OpenXML):**
  - Hojas separadas por dominio (`Resumen`, `Rutinas`, `Entrenamientos`, `Nutricion`, `Ejercicios`, `Sesiones`, `Records PR`) con **un registro por fila** (sin celdas amontonadas).
  - Anchos de columna calculados automáticamente con margen generoso, ajuste de texto (`wrapText="1"`), alturas de fila cómodas, rayado cebra, bordes limpios, alineación numérica a la derecha, filas separadoras entre bloques y **encabezado inmovilizado (`freezePane`)**.

---

## Persistencia local y sincronización

- **Base de datos Room (`gym_core.db`, v13):**
  - Entidades: `RoutineEntity`, `WorkoutSessionEntity`, `SetLogEntity`, `MealLogEntity`, `MealGroupEntity`, `BodyMeasurementEntity`.
  - Migraciones aditivas verificadas en `Migrations.kt`: **`3 → 13`** (`MIGRATION_3_4` hasta `MIGRATION_12_13`), sin `DROP TABLE` ni `fallbackToDestructiveMigration()`.
- **Sincronización incremental (`FirebaseSyncManager.kt`):**
  - Fusión bidireccional idempotente por `uuid` / `updatedAt` con cursores autoritativos de servidor `serverUpdatedAt`, manejo explícito de red/timeouts y liberación garantizada del candado `isSyncing`.
- **Reglas de seguridad (`firestore.rules`):**
  - Aislamiento estricto por usuario en `users/{userId}/` (`routines`, `sessions`, `set_logs`, `meals`, `meal_groups`, `body_measurements` con validación de rangos y tipos, y `account/entitlement` de solo lectura).

---

## Pruebas, compilación e instalación por ADB

### Ejecutar pruebas unitarias y compilar APK Release firmado (Windows PowerShell)
```powershell
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```
- **Suites y pruebas verificadas en `app/src/test/`:** **31 suites `.kt` / 130 pruebas JVM** (`0` fallos, `0` errores, `0` omitidas), incluyendo `RoomMigrationTest`, `EntitlementsManagerTest`, `FirebaseSyncLifecycleTest`, `ReportExportManagerTest`, `WorkoutTimerControllerTest`, `PastSessionEditorEngineTest`, `BodyFatCalculatorTest`, `MuscleVolumeCalculatorTest`, `WeeklyCrossSummaryEngineTest`, `BackupManagerTest` y `FoodVisionRouterTest`.
- **APK Release generado:** `app\build\outputs\apk\release\app-release.apk`
- **Reportes JUnit XML:** `app\build\test-results\testDebugUnitTest\*.xml`

### Instalación por ADB sin pérdida de datos
Usa `-r` para actualizar sobre la instalación existente conservando intacta la base de datos `gym_core.db` (requiere el mismo `applicationId` y la misma llave `gymcore-key.jks`):
```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```

### Despliegue de reglas de Cloud Firestore
```powershell
firebase deploy --only firestore:rules
```

---

## Reglas críticas de integridad y seguridad

1. **Identificador y firma inmutables:** Mantener siempre `applicationId "com.gymcore.app"` y firmar todos los builds de producción con la misma llave `gymcore-key.jks` configurada vía `local.properties`.
2. **Cero pérdida de datos en `gym_core.db`:** Toda evolución del esquema de Room debe agregarse como migración aditiva en `Migrations.kt` sin `DROP TABLE` ni `fallbackToDestructiveMigration()`.
3. **Secretos fuera del repositorio:** Nunca versionar `local.properties`, `gymcore-key.jks`, contraseñas ni claves privadas (`BuildConfig.GEMINI_API_KEY` permanece vacío en release).
4. **Sin credenciales ni overrides hardcodeados:** El acceso de cortesía a Pro se controla exclusivamente desde Cloud Firestore (`users/{uid}/account/entitlement`).
