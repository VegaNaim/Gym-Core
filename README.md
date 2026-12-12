# Gym Core

**Aplicación Android nativa en Java con arquitectura Offline-First para el seguimiento integral de entrenamiento de fuerza, guías técnicas animadas y nutrición diaria asistida por IA.**

- **Paquete (`applicationId`):** `com.gymcore.app`
- **Versión actual:** `2.6` (`versionCode: 8`)
- **Plataforma:** Android 7.0+ (`minSdk 24` · `compileSdk 37` · `targetSdk 37`)
- **Idiomas:** Español (`es`) e Inglés (`en`) con cambio en tiempo real
- **Base de datos local:** SQLite vía AndroidX Room (`gym_core.db`, esquema `v8`)

Gym Core opera de forma **Offline-First**: rutinas, plantillas precargadas, guías biomecánicas animadas, sesiones, series, historial y registro diario de nutrición funcionan al 100 % sin conexión mediante Room/SQLite, mientras que la sincronización en la nube con Firebase Firestore y el análisis multimodal de comidas por foto con Gemini Vision se ejecutan cuando existe conectividad.

---

## Características principales

### Entrenar (`WorkoutFragment` · `WorkoutActivity` · `RestTimerService`)
- **Gestión de rutinas y sesiones libres:** creación, edición rápida del nombre al tocar el título, editor completo de plantilla (añadir, renombrar, quitar y reordenar ejercicios con `↑`/`↓`), borrado lógico preservando historial e inicio de **Sesión libre** sin plantilla previa.
- **Sesión activa con cronómetro:** duración total en tiempo real (`HH:mm:ss`) y guardado persistente al finalizar.
- **Registro detallado de series:** cuatro tipos de serie (`SetType`): *Efectiva* (`NORMAL`), *Calentamiento* (`WARMUP`), *Al fallo* (`FAILURE`) y *Drop set* (`DROPSET`), notas por serie y comparativa automática frente a la última sesión del mismo ejercicio (`Ant.`).
- **Detección automática de Récords Personales (PRs) con celebración Lottie:** `PrCalculator` evalúa en tiempo real cada serie completada (excluyendo calentamiento) frente al historial en tres métricas: **peso máximo**, **1RM estimado** (fórmula de Epley: `peso × (1 + reps / 30)`) y **volumen de serie** (`peso × reps`). Al detectar un nuevo PR dispara un banner dorado, doble pulso háptico (`HapticFeedbackHelper.personalRecord`) y una animación no bloqueante de trofeo y confeti (`anim_pr_celebration.json`).
- **Temporizador de descanso configurable:** descanso numérico en segundos por ejercicio (`90 s` por defecto, rango `5–600 s`), barra inferior con controles rápidos (`-30s`, `-15s`, `-5s`, `+5s`, `+15s`, `+30s`, pausa/reanudación), configuración de tono/alarma/vibración/silencio y ejecución en primer plano mediante `RestTimerService` con notificación persistente (`-15s`, `+15s`, `Saltar`).
- **Reordenamiento y actualización de plantilla:** arrastrar y soltar (*drag & drop*) de ejercicios y series. Si una sesión proviene de una rutina guardada y se modifica su estructura, al terminar permite elegir entre *Actualizar rutina y finalizar*, *Solo finalizar sesión* o *Cancelar*.
- **Calculadora de discos y unidades globales:** `PlateCalculator` calcula discos por lado para barras estándar (`20 kg` / `45 lb`) y `UnitConverter` alterna globalmente entre `KG` y `LB` conservando el almacenamiento canónico en kilogramos.

### Explorar Rutinas Precargadas (`ExploreRoutinesActivity` · `PresetRoutineLoader` · `preset_routines.json`)
- **Catálogo offline bilingüe:** 11 plantillas estructuradas en `app/src/main/assets/preset_routines.json` agrupadas en 5 categorías (*Fuerza / Hipertrofia*, *Push / Pull / Legs*, *Torso / Pierna*, *Full Body* y *Casa / Mancuernas*).
- **Metadatos y vista previa interactiva:** cada plantilla muestra categoría, nivel (*Principiante*, *Intermedio*, *Avanzado*), días por semana, descripción y un modal con el listado completo de ejercicios, series sugeridas, descanso en segundos y acceso directo a la guía técnica de cada ejercicio.
- **Clonación con un toque:** el botón **Guardar en mis rutinas** clona la rutina en Room (`MainViewModel` → `GymRepository.createRoutine`) generando un nuevo `UUID` y `updatedAt`, con retroalimentación háptica, lista para editar o entrenar offline y sincronizar con Firestore.

### Catálogo de Ejercicios con Demostración Visual Animada (`ExerciseGuideBottomSheet` · `ExerciseCatalogMatcher`)
- **Diccionario técnico offline (`exercises_catalog.json`):** 22 ejercicios principales de empuje, tirón, pierna, glúteo, core y peso corporal con nombres y alias en `es` y `en`, músculo principal, músculos secundarios, equipo requerido, 4 pasos de ejecución técnica y 1 consejo clave para evitar lesiones.
- **Emparejamiento inteligente (`ExerciseCatalogMatcher`):** normaliza acentos/signos y empareja nombres escritos libremente por el usuario, variantes en español/inglés, siglas (`RDL`, `OHP`) y el 100 % de los ejercicios incluidos en `preset_routines.json`. Para ejercicios personalizados fuera del catálogo, muestra una guía técnica general de fuerza.
- **Demostración biomecánica Lottie 100 % offline:** 8 animaciones vectoriales en bucle continuo embebidas en `assets/animations/` (`anim_press_horizontal`, `anim_press_vertical`, `anim_pull_vertical`, `anim_row_pull`, `anim_curl_arm`, `anim_squat`, `anim_hinge_deadlift`, `anim_core_plank`), adaptadas automáticamente a Modo Claro y Modo Oscuro mediante `LottieThemeHelper` y con fallback seguro vía Glide.
- **Acceso directo:** botón discreto de información (`ic_info`) en cada ejercicio activo dentro de `WorkoutActivity` y en cada ejercicio de la vista previa en `ExploreRoutinesActivity`, abriendo un `BottomSheetDialogFragment` con esquinas superiores de `20dp`.

### Nutrición y Analizador de Macros por Foto con IA (`NutritionFragment` · `FoodScanBottomSheet` · `FoodPhotoAnalyzer`)
- **Registro manual diario:** alimentos organizados en *Desayuno*, *Comida*, *Cena* y *Snack* (`MealType`), navegación por fechas (*Hoy*, *Ayer*, flechas y `DatePickerDialog`) y barras de progreso animadas para calorías, proteínas, carbohidratos y grasas frente a metas diarias personalizables por usuario (`SharedPreferences`, valores iniciales `2000 kcal`, `150 g` P, `250 g` C, `70 g` G).
- **Escáner de comidas por foto con IA (Gemini 2.5 Flash):**
  - Botón destacado esmeralda (**Escanear comida con IA / Scan meal with AI**) con selector para **Tomar foto** (`ActivityResultContracts.TakePicture` + `FileProvider` en `cache-path` `meal_photos/` + permiso `CAMERA` en tiempo de ejecución) o **Elegir de galería** (`ActivityResultContracts.GetContent`).
  - `FoodPhotoAnalyzer` decodifica con `inSampleSize`, redimensiona a máximo `1024px`, comprime en JPEG al `80%`, codifica en Base64 y envía una petición `POST` (`HttpURLConnection` en `ExecutorService`) a `gemini-2.5-flash:generateContent` con `responseMimeType: "application/json"` y `responseSchema` estricto en el idioma activo (`es`/`en`).
  - La clave de API se obtiene desde `EncryptedSharedPreferences` (`GeminiApiKeyStore`, cifrado AES-256) o desde `BuildConfig.GEMINI_API_KEY` (inyectado desde `local.properties`), con botón discreto de configuración dentro del modal del escáner.
  - `FoodScanBottomSheet` muestra miniatura redondeada con Glide, animación Lottie de escaneo (`anim_food_scan.json`), manejo claro de errores (sin conexión, clave ausente/inválida, límite de cuota o imagen sin comida), desglose de ingredientes detectados (`detectedItems`), campos editables de macros y selector de tiempo de comida para guardar directamente en Room (`MealLogEntity`) y sincronizar con Firestore.

### Análisis (`AnalyticsFragment` · `AnalyticsViewModel`)
- **Volumen total por sesión:** gráfica de barras (`BarChart` de `MPAndroidChart`) en la unidad activa (`kg` o `lb × reps`), excluyendo series de calentamiento.
- **Progreso por ejercicio:** tarjetas individuales con gráfica lineal dual (`LineChart` con curvas Bézier) de **Peso máximo** y **1RM estimado**, insignias de mejora (`+Peso`, `+Reps`, `+Series`, `+Volumen`) y tabla comparativa *Anterior vs. Actual* con edición o borrado directo de series históricas.
- **Filtros por periodo:** *Día* y *Semana* gratis; *Mes* y *Año* incluidos en Gym Core Pro (`EntitlementsManager`).

### Soporte Multi-idioma en Tiempo Real (`LocaleHelper` · `values` / `values-es` / `values-en`)
- **Bilingüe completo (307 claves sincronizadas):** recursos independientes en `res/values/strings.xml`, `res/values-es/strings.xml` y `res/values-en/strings.xml`, con `res/xml/locales_config.xml` y `AppLocalesMetadataHolderService` (`autoStoreLocales=true`) para persistencia en Android 13+ y versiones anteriores.
- **Cambio instantáneo sin pérdida de estado:** `LocaleHelper` aplica `AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(...))`, accesible desde el encabezado de **Entrenar** (`ES`/`EN`), **Pro** (`Idioma` / `Language`) y **Auth**. `MainActivity` preserva la pestaña activa en `ViewPager2` y mantiene intactas la sesión y los datos locales; `RestTimerService` y `BillingManager` resuelven textos mediante contexto localizado.

### Pro, Respaldos y Sincronización (`ProFragment` · `BillingManager` · `BackupManager` · `FirebaseSyncManager`)
- **Autenticación:** correo y contraseña vía **Firebase Authentication** (`SplashActivity` → `AuthActivity` / `MainActivity`).
- **Modelo Freemium / Pro:** suscripciones de **Google Play Billing 7.1.1** (`gymcore_pro_monthly`, `gymcore_pro_yearly`), restauración de compras y estado persistido en `EncryptedSharedPreferences` (más interruptor de vista previa exclusivo en builds `DEBUG`).
  - **Gratis:** rutinas, entrenamientos, explorar rutinas, guías animadas, temporizador, calculadora de discos, nutrición (manual y escáner IA), analítica de *Día* y *Semana*, y respaldo inicial en la nube.
  - **Gym Core Pro:** todo lo anterior más analítica histórica de *Mes* y *Año* y sincronización continua en la nube.
- **Sincronización con Cloud Firestore:** `FirebaseSyncManager` realiza *merge* bidireccional por `uuid` y `updatedAt` (*Last-Write-Wins*; Firestore prevalece en empate exacto) con *tombstones* (`isDeleted`) sobre `users/{userId}/routines`, `users/{userId}/sessions`, `users/{userId}/set_logs` y `users/{userId}/meals`, añadiendo `SnapshotListeners` en tiempo real para usuarios Pro.
- **Respaldos locales (`BackupManager`):** exportación/importación JSON (`schemaVersion = 1`) y exportación CSV mediante Storage Access Framework (SAF).

### Sistema Visual y Motor Gráfico (`Theme.GymCore` · `UiHelper` · `BottomNavigationHelper` · `LottieThemeHelper`)
- **Paleta monocromática adaptativa (Claro / Oscuro):** sincronizada automáticamente con el sistema (`AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM`):
  - **Modo Claro:** fondo `#FAFAFA`, tarjetas `#FFFFFF`, bordes `#E4E4E7`, texto `#09090B`.
  - **Modo Oscuro:** fondo `#09090B`, tarjetas `#141417`, bordes `#27272A`, texto `#FAFAFA`.
- **Navegación fluida `ViewPager2` + `BottomNavigationView`:** deslizamiento horizontal con respuesta háptica (`CLOCK_TICK`) y acentos semánticos interpolados por pestaña (**Entrenar** `#2563EB`/`#38BDF8`, **Nutrición** `#059669`/`#34D399`, **Análisis** `#7C3AED`/`#A78BFA`, **Pro** `#D97706`/`#FBBF24`).
- **Lottie, micro-interacciones y transiciones:** estados vacíos animados (`anim_empty_routines.json`, `anim_empty_meals.json`), celebración de PR (`anim_pr_celebration.json`), escaneo IA (`anim_food_scan.json`), Edge-to-Edge (`WindowInsetsControllerCompat`), ícono adaptativo vectorial con `<monochrome>`, tipografía en Tipo oración (`textAllCaps="false"`), animación táctil en botones y transiciones suaves entre pantallas (`fade_in`/`fade_out` en Splash/Auth/Main y `slide_in_right`/`slide_out_left` en Workout/Explorar).

---

## Stack Tecnológico y Dependencias

| Categoría | Tecnología / Dependencia | Versión / Detalle real |
| :--- | :--- | :--- |
| **Lenguaje** | Java nativo | `JavaVersion.VERSION_11` |
| **Android SDK** | `minSdk` / `targetSdk` / `compileSdk` | `24` / `37` / `37` |
| **Build System** | Gradle Wrapper / AGP / Google Services | Gradle `9.6.0` · AGP `9.4.1` · Google Services `4.6.0` |
| **Persistencia Local** | AndroidX Room (`room-runtime`, `room-compiler`) | `2.6.1` (`gym_core.db`, esquema `v8`) |
| **Arquitectura** | MVVM (`AndroidViewModel`, `LiveData`, `MediatorLiveData`, `GymRepository`) | `androidx.appcompat:1.6.1` · `activity-ktx:1.8.0` |
| **UI y Navegación** | Material Components, ConstraintLayout, ViewPager2 | `material:1.10.0` · `constraintlayout:2.1.4` · `viewpager2:1.0.0` |
| **Gráficas, Animaciones e Imágenes** | MPAndroidChart · Lottie · Glide | `MPAndroidChart:v3.1.0` · `lottie:6.4.0` · `glide:4.16.0` |
| **IA Multimodal REST** | Gemini 2.5 Flash (`v1beta/models/gemini-2.5-flash:generateContent`) | `java.net.HttpURLConnection` + `ExecutorService` + JSON `responseSchema` |
| **Backend / Nube** | Firebase BoM (`firebase-auth`, `firebase-firestore`) | BoM `35.3.0` |
| **Pagos y Seguridad** | Google Play Billing · AndroidX Security Crypto | `billing:7.1.1` · `security-crypto:1.1.0-alpha06` (`EncryptedSharedPreferences`) |
| **Pruebas** | JUnit 4, org.json, AndroidX Test / Espresso | `junit:4.13.2` · `org.json:20240303` · `ext-junit:1.1.5` · `espresso-core:3.5.1` |

---

## Arquitectura del Proyecto y Estructura de Carpetas

### Flujo de datos Offline-First y Multimodal

```text
+-----------------------------------------------------------------------+
|  UI Layer                                                             |
|  MainActivity (ViewPager2 + BottomNavigationView)                     |
|   ├── WorkoutFragment    ├── NutritionFragment (+ FoodScanBottomSheet)|
|   ├── AnalyticsFragment  └── ProFragment                              |
|  WorkoutActivity · ExploreRoutinesActivity (+ ExerciseGuideBottomSheet|
|  AuthActivity · SplashActivity                                        |
+-------------------+-----------------------------------+---------------+
                    | observa LiveData / acciones       | foto JPEG Base64
                    v                                   v
+---------------------------------------+   +---------------------------+
|  ViewModel Layer (AndroidViewModel)   |   |  FoodPhotoAnalyzer        |
|  MainViewModel · WorkoutViewModel     |   |  (HttpURLConnection +     |
|  NutritionViewModel · AnalyticsVM     |   |   GeminiApiKeyStore)      |
+-------------------+-------------------+   +-------------+-------------+
                    | delega                              | HTTPS POST
                    v                                     v
+---------------------------------------+   +---------------------------+
|  GymRepository (Offline-First)        |   |  Gemini 2.5 Flash API     |
+---------+--------------------+--------+   |  (JSON responseSchema)    |
          | Room Executor (4)  | syncAll()  +---------------------------+
          v                    v
+-------------------+   +-------------------------------+
|  AppDatabase v8   |<->|  FirebaseSyncManager          |
|  (gym_core.db)    |   |  Merge por uuid + updatedAt   |
|  4 DAOs / Tables  |   |  + SnapshotListeners (Pro)    |
+-------------------+   +---------------+---------------+
                                        v
                        +-------------------------------+
                        |  Cloud Firestore              |
                        |  users/{uid}/routines         |
                        |  users/{uid}/sessions         |
                        |  users/{uid}/set_logs         |
                        |  users/{uid}/meals            |
                        +-------------------------------+
```

### Estructura de carpetas y assets

```text
Gym Core/
├── app/
│   ├── build.gradle                     # SDK 24/37, v2.6 (code 8), GEMINI_API_KEY, firma y dependencias
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml      # Activities, permisos (CAMERA, FGS), FileProvider y AppLocales
│       │   ├── assets/
│       │   │   ├── preset_routines.json             # 11 rutinas precargadas bilingües (5 categorías)
│       │   │   ├── exercises_catalog.json           # 22 guías técnicas bilingües con alias y tips
│       │   │   └── animations/                      # 12 animaciones Lottie 5.7.4 vectoriales offline:
│       │   │       ├── anim_press_horizontal.json   #   • 8 demostraciones biomecánicas de ejercicios
│       │   │       ├── anim_press_vertical.json     #   • anim_pr_celebration.json (trofeo + confeti PR)
│       │   │       ├── anim_pull_vertical.json      #   • anim_empty_routines.json / anim_empty_meals.json
│       │   │       ├── anim_row_pull.json           #   • anim_food_scan.json (escáner IA)
│       │   │       ├── anim_curl_arm.json
│       │   │       ├── anim_squat.json
│       │   │       ├── anim_hinge_deadlift.json
│       │   │       ├── anim_core_plank.json
│       │   │       ├── anim_pr_celebration.json
│       │   │       ├── anim_empty_routines.json
│       │   │       ├── anim_empty_meals.json
│       │   │       └── anim_food_scan.json
│       │   ├── java/com/gymcore/app/
│       │   │   ├── GymCoreApplication.java          # Tema automático (MODE_NIGHT_FOLLOW_SYSTEM)
│       │   │   ├── SplashActivity.java              # Redirección inicial con fade suave
│       │   │   ├── AuthActivity.java                # Login/registro Firebase + selector de idioma
│       │   │   ├── MainActivity.java                # ViewPager2 + BottomNavigationView (conserva tab)
│       │   │   ├── WorkoutActivity.java             # Sesión activa, PR Lottie, guías, drag & drop, descanso
│       │   │   ├── ExploreRoutinesActivity.java     # Catálogo de rutinas precargadas con filtros y clonación
│       │   │   ├── AnalyticsActivity.java / NutritionActivity.java / ProUpgradeActivity.java
│       │   │   ├── MainViewModel.java / WorkoutViewModel.java / NutritionViewModel.java / AnalyticsViewModel.java
│       │   │   ├── billing/
│       │   │   │   ├── BillingManager.java          # Google Play Billing + EncryptedSharedPreferences
│       │   │   │   └── EntitlementsManager.java     # Matriz de acceso Gratis vs. Pro
│       │   │   ├── data/
│       │   │   │   ├── local/                       # AppDatabase (v8), Migrations, DAOs, Entities, MealType, SetType
│       │   │   │   └── repository/                  # GymRepository y FirebaseSyncManager
│       │   │   ├── database/GymCoreDbHelper.java    # Facade síncrona sobre AppDatabase
│       │   │   ├── models/                          # Routine, SetLog, PresetRoutine, ExerciseGuide,
│       │   │   │                                    # AnalyticsData, ExerciseProgress, NutritionGoals, PeriodStats
│       │   │   ├── nutrition/
│       │   │   │   ├── FoodPhotoAnalyzer.java       # Cliente multimodal Gemini 2.5 Flash (HttpURLConnection)
│       │   │   │   ├── FoodAnalysisResult.java      # Modelo de resultado, parser JSON y errores tipados
│       │   │   │   └── GeminiApiKeyStore.java       # Almacenamiento cifrado de API Key + fallback BuildConfig
│       │   │   ├── service/RestTimerService.java    # Foreground Service del temporizador de descanso
│       │   │   ├── ui/                              # MainPagerAdapter, 4 Fragments principales,
│       │   │   │                                    # ExerciseGuideBottomSheet y FoodScanBottomSheet
│       │   │   ├── util/                            # BackupManager, ExerciseCatalogMatcher, PresetRoutineLoader,
│       │   │   │                                    # NutritionCalculator, PlateCalculator, PrCalculator
│       │   │   ├── utils/                           # BottomNavigationHelper, LocaleHelper, LottieThemeHelper,
│       │   │   │                                    # UiHelper, UnitConverter, HapticFeedbackHelper
│       │   │   └── views/ProgressChartView.java     # Vista auxiliar de progreso
│       │   └── res/
│       │       ├── anim/                            # slide_in/out_* y fade_in/out
│       │       ├── color/ y color-night/            # Selectores de color de navegación Claro/Oscuro
│       │       ├── drawable/                        # Tarjetas, inputs, diálogos, bottom sheets, checkbox e íconos
│       │       ├── layout/                          # Activities, Fragments, BottomSheets y Toast personalizado
│       │       ├── menu/bottom_navigation_menu.xml  # 4 pestañas localizadas
│       │       ├── mipmap-*/                        # Ícono adaptativo vectorial + densidades + monochrome
│       │       ├── values/                          # strings.xml (ES default), colors.xml, themes.xml (Claro)
│       │       ├── values-es/                       # strings.xml (ES explícito, 307 claves)
│       │       ├── values-en/                       # strings.xml (EN completo, 307 claves)
│       │       ├── values-night/                    # colors.xml y themes.xml (Oscuro)
│       │       └── xml/                             # file_paths.xml, locales_config.xml, backup/extraction rules
│       └── test/java/com/gymcore/app/               # 9 suites JUnit / 27 pruebas unitarias
├── gradle/
│   ├── libs.versions.toml                           # Catálogo centralizado de versiones
│   └── wrapper/gradle-wrapper.properties            # Gradle 9.6.0
├── build.gradle / settings.gradle / gradle.properties
├── firebase.json / firestore.rules / FIREBASE_SETUP.md
└── README.md
```

---

## Configuración del Entorno, Compilación, Pruebas e Instalación

### Requisitos previos
1. **JDK:** Java 17 o superior recomendado para ejecutar Gradle `9.6.0` / AGP `9.4.1` (compilación dirigida a Java 11).
2. **Android SDK:** Android Studio reciente o SDK Command-Line Tools con **Platform SDK 37** instalado y `sdk.dir` en `local.properties`.
3. **Firebase (`app/google-services.json`):**
   - Registra el paquete `com.gymcore.app` en Firebase y coloca `google-services.json` en `app/google-services.json` (ignorado por Git).
   - Habilita **Email/Password** en Firebase Authentication, crea Cloud Firestore y despliega reglas:
     ```powershell
     firebase deploy --only firestore:rules
     ```
     > **Nota:** `firestore.rules` permite por defecto `routines`, `sessions` y `set_logs` bajo `users/{userId}/{collection}/{documentId}`. Para habilitar también el respaldo remoto de `meals` en Firestore, añade `'meals'` a la lista de colecciones permitidas.
4. **Firma Release y API Key de Gemini (`local.properties`, ignorado por Git):**
   ```properties
   RELEASE_STORE_FILE=ruta/a/gymcore-key.jks
   RELEASE_STORE_PASSWORD=tu_store_password
   RELEASE_KEY_ALIAS=tu_key_alias
   RELEASE_KEY_PASSWORD=tu_key_password

   # Opcional: API Key por defecto para el escáner IA de comidas (también configurable desde la app)
   GEMINI_API_KEY=tu_api_key_de_gemini
   ```

### Comandos de pruebas, compilación e instalación (Windows PowerShell)

1. **Ejecutar las 9 suites de pruebas unitarias (27 tests):**
   (`EntitlementsManagerTest`, `BackupManagerTest`, `NutritionCalculatorTest`, `PlateCalculatorTest`, `PrCalculatorTest`, `PresetRoutineLoaderTest`, `ExerciseCatalogMatcherTest`, `FoodPhotoAnalyzerParserTest`, `ExampleUnitTest`)
   ```powershell
   .\gradlew.bat testDebugUnitTest
   ```

2. **Ejecutar pruebas y compilar el APK firmado de lanzamiento (Release):**
   ```powershell
   .\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
   ```
   El APK resultante se genera en:
   ```text
   app\build\outputs\apk\release\app-release.apk
   ```

3. **Instalar vía ADB conservando datos locales y sesión activa:**
   ```powershell
   adb install -r app\build\outputs\apk\release\app-release.apk
   ```
   El flag `-r` realiza una actualización *in-place* preservando `gym_core.db`, preferencias de idioma/unidad, metas nutricionales, clave cifrada de Gemini y sesión autenticada (requiere firmar con la misma llave release instalada).

---

## Reglas de Persistencia y Migración

Para evitar cualquier pérdida de historial de entrenamientos o nutrición al actualizar la app:

1. **`applicationId` inmutable:** conservar siempre `"com.gymcore.app"` en `app/build.gradle`.
2. **Llave de firma única:** firmar todas las versiones release con el mismo keystore (`RELEASE_STORE_FILE` / `RELEASE_KEY_ALIAS`) para permitir actualizaciones directas con `adb install -r`.
3. **Migraciones Room incrementales sin `DROP TABLE`:** `AppDatabase` (`v8`) no emplea `fallbackToDestructiveMigration()`. Toda evolución del esquema vive en `com.gymcore.app.data.local.Migrations` mediante sentencias no destructivas:

| Migración | Cambio aplicado sin pérdida de datos |
| :--- | :--- |
| `MIGRATION_3_4` | Añade `uuid`, `updatedAt`, `isSynced` e `isDeleted` + índices únicos en `routines`, `sessions` y `set_logs`, generando UUID v4 para registros previos. |
| `MIGRATION_4_5` | Añade `routine_uuid` (en `sessions`) y `session_uuid` (en `set_logs`) poblando referencias desde las llaves locales existentes. |
| `MIGRATION_5_6` | Añade `set_type` en `set_logs` con valor por defecto `'NORMAL'`. |
| `MIGRATION_6_7` | Añade `notes` en `set_logs` con valor por defecto `''`. |
| `MIGRATION_7_8` | Crea la tabla `meal_logs` y su índice único `index_meal_logs_uuid` para el módulo de nutrición. |

4. **Borrado lógico (*Soft Delete*) y aislamiento multiusuario:** las tablas `routines`, `sessions`, `set_logs` y `meal_logs` marcan eliminaciones con `isDeleted = 1` + `updatedAt`; la base `gym_core.db` se asigna a la primera cuenta de Firebase autenticada y cuentas adicionales reciben su archivo independiente (`gym_core_<uid>.db`).
