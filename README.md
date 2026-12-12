# Gym Core

**Aplicación Android nativa en Java con arquitectura Offline-First para el entrenamiento de fuerza, guías biomecánicas vectoriales, nutrición diaria con reconocimiento de alimentos on-device, analítica histórica, exportación ejecutiva y sincronización incremental en la nube.**

- **Paquete (`applicationId`):** `com.gymcore.app`
- **Versión actual:** `2.10` (`versionCode: 12`)
- **Plataforma:** Android 7.0+ (`minSdk 24` · `compileSdk 37` · `targetSdk 37`)
- **Lenguaje:** Java nativo (`JavaVersion.VERSION_11`)
- **Idiomas:** Español (`es`) e Inglés (`en`) con cambio instantáneo en tiempo real (`361` claves sincronizadas)
- **Base de datos local:** SQLite vía AndroidX Room (`gym_core.db`, esquema `v8`)

Gym Core está diseñada bajo un enfoque **Offline-First**: la creación y ejecución de rutinas, el catálogo precargado, las guías técnicas animadas, el registro de series, el temporizador de descanso, la analítica histórica, los respaldos locales, la exportación a PDF/Excel y el escáner nutricional por foto con ML Kit funcionan al **100 % sin conexión a internet ni configuración técnica adicional**. Cuando existe conectividad y sesión autenticada, **Cloud Firestore** sincroniza de forma incremental las cuatro colecciones del usuario.

---

## Módulos y Funcionalidades Principales

### 1. Entrenar (`WorkoutFragment` · `WorkoutActivity` · `ExploreRoutinesActivity`)
- **Gestión CRUD de rutinas y sesiones libres:** creación, edición rápida del nombre al tocar el título, editor completo de plantilla (añadir, renombrar, eliminar y reordenar ejercicios), borrado lógico (*soft delete*) preservando el historial y sesiones libres sin plantilla previa.
- **Catálogo de rutinas precargadas (`ExploreRoutinesActivity` · `PresetRoutineLoader` · `preset_routines.json`):** `11` rutinas bilingües organizadas en `5` categorías (*Fuerza / Hipertrofia*, *Push / Pull / Legs*, *Torso / Pierna*, *Full Body* y *Casa / Mancuernas*) con filtro por categoría, nivel, días por semana, vista previa detallada de ejercicios y **clonación con un toque** hacia Room (`GymRepository.createRoutine`, generando nuevos `UUID` y `updatedAt`).
- **Cronómetro inmune a suspensión profunda (`WorkoutTimerController`):** el tiempo de sesión se calcula siempre sobre reloj monotónico mediante `(SystemClock.elapsedRealtime() - sessionStartElapsedRealtime - accumulatedPausedMillis) / 1000L`, evitando desfaces cuando la pantalla se apaga o el dispositivo entra en modo *Doze*.
- **Restauración de sesión activa al rotar o recrear proceso (`WorkoutActivity`):** persiste `sessionId`, `routineId`, `sessionName`, `sessionStartElapsedRealtime`, pausas y estructura en `onSaveInstanceState`. Al recrearse `WorkoutActivity`, retoma la sesión existente o la última sesión abierta sin finalizar en Room (`getLatestUnfinishedSession`), recargando ejercicios, series completadas, tipos de serie y notas. Si el usuario descarta la sesión, se marca como eliminada (`discardWorkoutSession`) para no reabrirla por error.
- **Arquitectura modular en sesión activa:** los diálogos de entrenamiento (edición de ejercicio, notas, selector de tipo de serie, calculadora de discos, confirmación de salida y actualización de rutina al terminar) viven en `WorkoutDialogsHelper`, y el control del cronómetro/descanso en `WorkoutTimerController`.
- **Temporizador de descanso en segundo plano (`RestTimerService`):** descanso numérico configurable por ejercicio (`5–600 s`, `90 s` por defecto), barra rápida (`-30s`, `-15s`, `-5s`, `+5s`, `+15s`, `+30s`, pausa/reanudación), alerta personalizable (tono/alarma, vibración o silencio) y *Foreground Service* (`specialUse`) con notificación interactiva (`-15s`, `+15s`, `Saltar`).
- **Tipos de serie, notas y comparativa (`ANT.`):** soporte para cuatro tipos (`SetType`): *Efectiva* (`NORMAL`), *Calentamiento* (`WARMUP`), *Al fallo* (`FAILURE`) y *Drop set* (`DROPSET`), notas por serie, comparativa automática frente a la última sesión del mismo ejercicio y actualización opcional de la plantilla si la estructura cambió durante el entrenamiento.
- **Récords Personales automáticos (`PrCalculator`):** evalúa en vivo cada serie completada (excluyendo calentamiento) frente al historial en tres métricas: **peso máximo**, **1RM estimado** (fórmula de Epley: `peso × (1 + reps / 30)`) y **volumen de serie** (`peso × reps`). Al detectar un nuevo PR dispara banner dorado, doble pulso háptico y celebración Lottie no bloqueante (`anim_pr_celebration.json`).
- **Calculadora de discos y unidades globales:** `PlateCalculator` desglosa los discos por lado para barras estándar (`20 kg` / `45 lb`), mientras `UnitConverter` alterna globalmente entre `KG` y `LB` conservando el almacenamiento canónico en kilogramos.

### 2. Guía Técnica y Motor Gráfico Vectorial (`ExerciseGuideBottomSheet` · `ExerciseVectorMotionView`)
- **Catálogo técnico bilingüe offline (`exercises_catalog.json`):** `22` ejercicios base (empuje, tirón, pierna, glúteo, core y peso corporal) con nombres, alias en español e inglés, grupo muscular principal, músculos secundarios, equipo requerido, `4` pasos de ejecución técnica y `1` consejo clave de prevención de lesiones.
- **Emparejamiento inteligente (`ExerciseCatalogMatcher`):** normaliza acentos, puntuación, siglas (`RDL`, `OHP`) y variantes lingüísticas para asociar ejercicios escritos manualmente y todos los ejercicios de `preset_routines.json`, con guía general de fuerza como respaldo seguro.
- **Demostración biomecánica vectorial a 60 fps (`ExerciseVectorMotionView`):** vista personalizada acelerada por hardware (`Canvas` + `ValueAnimator`) que renderiza en bucle continuo trazos vectoriales nítidos adaptados a Modo Claro y Modo Oscuro, resaltando los grupos musculares activos en `9` patrones biomecánicos (`PRESS_HORIZONTAL`, `PRESS_VERTICAL`, `PULL_VERTICAL`, `ROW_PULL`, `CURL_ARM`, `SQUAT`, `HINGE_DEADLIFT`, `CORE_PLANK` y `GENERIC_DUMBBELL`). Accesible desde `WorkoutActivity` y `ExploreRoutinesActivity`.

### 3. Nutrición y Escáner de Macros por Foto On-Device (`NutritionFragment` · `FoodPhotoAnalyzer` · `FoodScanBottomSheet`)
- **Registro diario y metas personalizables:** comidas clasificadas en *Desayuno*, *Comida*, *Cena* y *Snack* (`MealType`), navegación por día (*Hoy*, *Ayer*, flechas vectoriales y selector de calendario) y metas configurables por usuario (por defecto `2000 kcal`, `150 g` proteína, `250 g` carbohidratos y `70 g` grasas).
- **Anillo vectorial de macronutrientes (`MacroRingView`):** componente personalizado (`Canvas` con trazos redondeados y `ValueAnimator`) que visualiza el reparto calórico de **Proteínas** (azul), **Carbohidratos** (verde) y **Grasas** (ámbar) tanto en el resumen diario de `NutritionFragment` como dentro de `FoodScanBottomSheet` y `SharePreviewBottomSheet`.
- **Reconocimiento instantáneo 100 % offline sin credenciales (`FoodPhotoAnalyzer` · `OfflineFoodMatcher` · `foods_nutrition_db.json`):**
  - Desde el botón **Analizar comida con foto**, el usuario elige **Tomar foto** (`ActivityResultContracts.TakePicture` + `FileProvider` en `cache/meal_photos/`) o **Elegir de galería** (`ActivityResultContracts.GetContent`).
  - El modelo embebido **Google ML Kit Image Labeling** (`17.0.9`) analiza el `Bitmap` en el dispositivo junto con un perfil cromático de la imagen y cruza las etiquetas detectadas contra la base nutricional local **`foods_nutrition_db.json` (`283` alimentos y platillos bilingües** en `7` categorías vectoriales: `PROTEIN`, `CARBS`, `VEGGIE_FRUIT`, `DAIRY`, `MEAL`, `DRINK`, `SNACK`).
  - Durante el análisis se muestra una retícula vectorial animada (`avd_scan_reticle.xml` + `ic_scan_reticle.xml`).
  - Al finalizar, ofrece las **3 mejores coincidencias** intercambiables con un toque, un **buscador offline instantáneo** sobre el catálogo completo, chips rápidos (*Pequeña*, *Normal*, *Grande*) y un **`Slider` interactivo de porción (`0.5x` a `3.0x`)** que recalcula calorías, macros y `MacroRingView` en tiempo real antes de guardar en Room (`MealLogEntity`).
  - **Enriquecimiento opcional solo en desarrollo:** no se solicita ni se incrusta ninguna clave de API en builds `release` (`BuildConfig.GEMINI_API_KEY = ""`). Únicamente en compilaciones `debug` con `GEMINI_API_KEY` configurada en `local.properties` y conectividad activa puede enriquecer resultados en segundo plano vía `gemini-3.5-flash-lite` con respaldo automático al resultado local de ML Kit.

### 4. Análisis (`AnalyticsFragment` · `AnalyticsViewModel`)
- **Volumen por sesión (`BarChart`):** gráfica de barras interactiva con `MPAndroidChart` expresada en la unidad activa (`kg` o `lb × reps`), excluyendo series de calentamiento.
- **Evolución por ejercicio (`LineChart`):** tarjetas por ejercicio con curvas duales de **Peso máximo** y **1RM estimado**, indicadores de mejora (`+Peso`, `+Reps`, `+Series`, `+Volumen`) y tabla comparativa *Anterior vs. Actual* con edición o eliminación directa de series o registros históricos.
- **Filtros por periodo:** `DAY` y `WEEK` disponibles en el plan gratuito; `MONTH` y `YEAR` habilitados en Gym Core Pro (`EntitlementsManager`).

### 5. Compartir por Enlace Interactivo y Exportación Ejecutiva (`ShareLinkCodec` · `ReportExportManager`)
- **Enlaces compactos autocontenidos (`ShareLinkCodec`):** serializa paquetes de **Rutina (`ROUTINE`)**, **Récord Personal (`PR`)**, **Plan Nutricional del día (`NUTRITION`)** y **Resumen de Analítica (`ANALYTICS`)** en JSON UTF-8 comprimido con GZIP y codificado en Base64URL sin relleno (límite seguro de descompresión de `256 KB`).
- **Deep Links e importación directa (`ShareActionBottomSheet` · `SharePreviewBottomSheet`):**
  - Genera enlaces universales `https://gymcore.app/s?d=<payload>` y `gymcore://share?d=<payload>` acompañados de un resumen legible para compartir por cualquier app de mensajería.
  - `MainActivity` registra `<intent-filter>` para ambos esquemas y también permite pegar manualmente enlaces o tokens desde **Entrenar** o **Pro** (*Importar enlace*).
  - `SharePreviewBottomSheet` muestra una vista previa interactiva (con `MacroRingView` en planes de nutrición) y el botón **Guardar en mi cuenta** para clonar rutinas o comidas directamente en Room con nuevos `UUID` y sincronización en la nube.
- **Exportación nativa a PDF vectorial y Excel multipestaña (`ReportExportManager`):**
  - **PDF (`.pdf`):** documento A4 vectorial renderizado con `android.graphics.pdf.PdfDocument` (cabecera con identidad Gym Core, tablas estilizadas, barras de macros y tarjetas de PRs).
  - **Excel (`.xlsx`):** libro OpenXML multipestaña generado nativamente mediante `ZipOutputStream` (sin dependencias pesadas ni conflictos DEX), compatible con Microsoft Excel y Google Sheets.
  - **Entrega:** los archivos temporales se generan en `cache/exports/` y se exponen mediante `FileProvider` para compartir vía `ShareCompat` / `Intent.ACTION_SEND` o guardar directamente en la carpeta **Descargas** del dispositivo (`MediaStore`).

### 6. Pro, Respaldos Completos y Sincronización Incremental (`ProFragment` · `BillingManager` · `BackupManager` · `FirebaseSyncManager`)
- **Autenticación:** inicio de sesión y registro con correo y contraseña mediante **Firebase Authentication** (`SplashActivity` → `AuthActivity` / `MainActivity`).
- **Modelo Freemium / Pro (`BillingManager` · `EntitlementsManager`):** suscripciones de **Google Play Billing `7.1.1`** (`gymcore_pro_monthly` y `gymcore_pro_yearly`), restauración de compras y estado cifrado con `EncryptedSharedPreferences` (más conmutador de vista previa exclusivo para builds `DEBUG`).
  - **Gratis:** rutinas, sesiones, explorar rutinas, guías vectoriales, temporizador de descanso, calculadora de discos, nutrición manual y escáner on-device ML Kit, compartir/exportar PDF y Excel, respaldos locales JSON/CSV, analítica de *Día* y *Semana* y respaldo inicial en la nube.
  - **Gym Core Pro:** todo lo anterior más analítica de *Mes* y *Año* y sincronización continua en tiempo real.
- **Respaldos locales completos (`BackupManager`, `SCHEMA_VERSION = 2`):** exportación e importación JSON incluyendo **`routines`, `sessions`, `set_logs` y `meals`** (con retrocompatibilidad total para archivos `v1` sin `"meals"` y fusión idempotente por `uuid`, firma de comida y `updatedAt`), además de exportación CSV (entrenamientos y comidas) mediante Storage Access Framework (SAF).
- **Sincronización incremental aislada en Cloud Firestore (`FirebaseSyncManager`):**
  - Sincroniza `users/{userId}/routines`, `sessions`, `set_logs` y `meals` mediante *merge* bidireccional *Last-Write-Wins* (`uuid` + `updatedAt` + *tombstones* `isDeleted`).
  - Cada colección opera de forma **aislada** con `Tasks.whenAllComplete(...)`, evitando que un fallo parcial en una colección bloquee a las demás.
  - Emplea **consultas incrementales** (`whereGreaterThan("updatedAt", lastSyncTimestamp)`) respaldadas por marcas de agua persistidas por usuario y colección en `SharedPreferences` (`cloud_sync_state_<userId>`), minimizando las lecturas remotas tanto en `syncAll()` como en los `SnapshotListeners` de usuarios Pro.

### 7. Experiencia Visual, Háptica Global y Multi-idioma
- **Soporte bilingüe en tiempo real (`LocaleHelper`):** `AppCompatDelegate.setApplicationLocales` respaldado por `res/xml/locales_config.xml` y `AppLocalesMetadataHolderService` (`autoStoreLocales=true`), con `361` cadenas sincronizadas en `values/`, `values-es/` y `values-en/`, accesible desde **Entrenar**, **Pro** y **Auth** sin perder la pestaña activa ni la sesión.
- **Diseño monocromático adaptativo (Modo Claro / Modo Oscuro):** sigue automáticamente al sistema (`AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM`) con Edge-to-Edge (`WindowInsetsControllerCompat` sincronizando el color de íconos de estado y navegación):
  - **Modo Claro:** fondo `#FAFAFA`, superficies `#FFFFFF`, bordes `#E4E4E7`, texto `#09090B`.
  - **Modo Oscuro:** fondo `#09090B`, superficies `#141417`, bordes `#27272A`, texto `#FAFAFA`.
- **Navegación fluida (`ViewPager2` + `BottomNavigationView` + `BottomNavigationHelper`):** deslizamiento horizontal entre las 4 pestañas principales con acentos semánticos armonizados en ícono, texto y píldora activa:
  - **Entrenar:** `#2563EB` (claro) / `#38BDF8` (oscuro)
  - **Nutrición:** `#059669` (claro) / `#34D399` (oscuro)
  - **Análisis:** `#7C3AED` (claro) / `#A78BFA` (oscuro)
  - **Pro:** `#D97706` (claro) / `#FBBF24` (oscuro)
- **Identidad vectorial, Lottie y háptica global (`HapticFeedbackHelper`):**
  - Ícono adaptativo vectorial minimalista de pesas con capa `<monochrome>` para Android 13+ y logo `ic_gym_core_logo.xml` adaptable a ambos temas.
  - Micro-vibración global (`HapticFeedbackHelper.enableGlobalTouchHaptics`) con *debounce* de `40 ms` (`12 ms` / `KEYBOARD_TAP`) aplicada recursivamente y sobre vistas dinámicas vía `ViewTreeObserver.OnGlobalLayoutListener`, más pulsos diferenciados para serie completada y PR.
  - Estados vacíos y celebraciones animadas con Lottie (`anim_empty_routines.json`, `anim_empty_meals.json`, `anim_pr_celebration.json`, `anim_food_scan.json`) y transiciones suaves entre pantallas (`fade_*` y `slide_*`).

---

## Stack Tecnológico y Dependencias

| Categoría | Tecnología / Dependencia | Versión / Detalle real |
| :--- | :--- | :--- |
| **Lenguaje** | Java nativo | `JavaVersion.VERSION_11` |
| **Android SDK** | `minSdk` / `targetSdk` / `compileSdk` | `24` / `37` / `37` |
| **Build System** | Gradle Wrapper · AGP · Google Services | Gradle `9.6.0` · AGP `9.4.1` · Google Services `4.6.0` |
| **Persistencia Local** | AndroidX Room (`room-runtime`, `room-compiler`) | `2.6.1` (`gym_core.db`, esquema `v8`, 4 tablas) |
| **Arquitectura** | MVVM (`AndroidViewModel`, `LiveData`, `Transformations`, `GymRepository`) | `androidx.appcompat:1.6.1` · `activity-ktx:1.8.0` |
| **UI y Navegación** | Material Components, ConstraintLayout, ViewPager2 | `material:1.10.0` · `constraintlayout:2.1.4` · `viewpager2:1.0.0` |
| **Visión Artificial On-Device** | Google ML Kit Image Labeling | `com.google.mlkit:image-labeling:17.0.9` (+ catálogo local `283` alimentos) |
| **Gráficas, Animaciones e Imágenes** | MPAndroidChart · Lottie · Glide · Canvas Vectorial | `MPAndroidChart:v3.1.0` · `lottie:6.4.0` · `glide:4.16.0` |
| **Exportación y Deep Links** | PDF nativo · OpenXML `.xlsx` · GZIP/Base64URL | `android.graphics.pdf.PdfDocument` · `ZipOutputStream` · `ShareLinkCodec` |
| **Backend / Nube** | Firebase BoM (`firebase-auth`, `firebase-firestore`) | BoM `35.3.0` |
| **Pagos y Cifrado** | Google Play Billing · AndroidX Security Crypto | `billing:7.1.1` · `security-crypto:1.1.0-alpha06` (`EncryptedSharedPreferences`) |
| **Pruebas** | JUnit 4 · `org.json` · AndroidX Test / Espresso | `junit:4.13.2` · `org.json:20240303` · `ext-junit:1.1.5` · `espresso-core:3.5.1` |

---

## Arquitectura y Estructura de Carpetas

### Flujo de datos Offline-First, On-Device ML y Nube

```text
+------------------------------------------------------------------------------+
|  Capa UI (Activities, Fragments, BottomSheets y Vistas Vectoriales)          |
|  MainActivity (ViewPager2 + BottomNavigationView + Deep Links)               |
|   ├── WorkoutFragment        ├── NutritionFragment (+ FoodScanBottomSheet)   |
|   ├── AnalyticsFragment      └── ProFragment (+ ShareAction / SharePreview)  |
|  WorkoutActivity (+ WorkoutTimerController + WorkoutDialogsHelper)           |
|  ExploreRoutinesActivity (+ ExerciseGuideBottomSheet / ExerciseVectorMotion) |
|  AuthActivity · SplashActivity                                               |
+-----------------------+--------------------------------+---------------------+
                        | LiveData / acciones            | foto JPEG / export
                        v                                v
+-----------------------------------------+   +--------------------------------+
|  Capa ViewModel (AndroidViewModel)      |   |  Servicios Locales Especiales  |
|  MainViewModel · WorkoutViewModel       |   |  • FoodPhotoAnalyzer (ML Kit + |
|  NutritionViewModel · AnalyticsVM       |   |    foods_nutrition_db.json)    |
+-----------------------+-----------------+   |  • ShareLinkCodec (GZIP+B64URL)|
                        | delega              |  • ReportExportManager (PDF/   |
                        v                     |    XLSX) · RestTimerService    |
+-----------------------------------------+   +--------------------------------+
|  GymRepository (Fuente única de verdad) |
+------------+---------------------+------+
             | Room Executor (4)   | syncAll() aislado (Tasks.whenAllComplete)
             v                     v
+-------------------------+   +-----------------------------------------+
|  AppDatabase v8         |<->|  FirebaseSyncManager                    |
|  (gym_core.db)          |   |  • Consultas incrementales (updatedAt)  |
|  4 DAOs / 4 Entidades   |   |  • Merge LWW por uuid + tombstones      |
|  (BackupManager v2)     |   |  • SnapshotListeners (usuarios Pro)     |
+-------------------------+   +--------------------+--------------------+
                                                   v
                              +-----------------------------------------+
                              |  Cloud Firestore (firestore.rules)      |
                              |  users/{uid}/routines                   |
                              |  users/{uid}/sessions                   |
                              |  users/{uid}/set_logs                   |
                              |  users/{uid}/meals                      |
                              +-----------------------------------------+
```

### Árbol de paquetes, recursos y assets

```text
Gym Core/
├── app/
│   ├── build.gradle                     # SDK 24/37, v2.10 (code 12), firma release y dependencias
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml      # Activities, Deep Links (gymcore://, https://), FGS, FileProvider
│       │   ├── assets/
│       │   │   ├── preset_routines.json             # 11 rutinas precargadas bilingües (5 categorías)
│       │   │   ├── exercises_catalog.json           # 22 guías técnicas bilingües con alias y tips
│       │   │   ├── foods_nutrition_db.json          # 283 alimentos/platillos bilingües para ML Kit offline
│       │   │   └── animations/                      # 12 JSON Lottie (PR, estados vacíos, escaneo y biomecánica)
│       │   ├── java/com/gymcore/app/
│       │   │   ├── GymCoreApplication.java          # Tema automático del sistema (MODE_NIGHT_FOLLOW_SYSTEM)
│       │   │   ├── SplashActivity.java              # Arranque inicial y redirección según sesión Firebase
│       │   │   ├── AuthActivity.java                # Autenticación Firebase + selector de idioma
│       │   │   ├── MainActivity.java                # ViewPager2 + BottomNavigationView + receptor Deep Links
│       │   │   ├── WorkoutActivity.java             # Sesión activa con recuperación en Room/onSaveInstanceState
│       │   │   ├── ExploreRoutinesActivity.java     # Catálogo offline de rutinas precargadas
│       │   │   ├── AnalyticsActivity.java / NutritionActivity.java / ProUpgradeActivity.java
│       │   │   ├── MainViewModel.java / WorkoutViewModel.java / NutritionViewModel.java / AnalyticsViewModel.java
│       │   │   ├── billing/
│       │   │   │   ├── BillingManager.java          # Google Play Billing 7.1.1 + EncryptedSharedPreferences
│       │   │   │   └── EntitlementsManager.java     # Matriz de permisos Gratis vs. Pro
│       │   │   ├── data/
│       │   │   │   ├── local/                       # AppDatabase (v8), Migrations (3→8), 4 DAOs, 4 Entities,
│       │   │   │   │                                # MealType y SetType
│       │   │   │   └── repository/                  # GymRepository y FirebaseSyncManager (incremental)
│       │   │   ├── export/
│       │   │   │   └── ReportExportManager.java     # Generador nativo de PDF vectorial y Excel (.xlsx)
│       │   │   ├── models/                          # Routine, SetLog, PresetRoutine, ExerciseGuide,
│       │   │   │                                    # AnalyticsData, ExerciseProgress, NutritionGoals, PeriodStats
│       │   │   ├── nutrition/
│       │   │   │   ├── FoodPhotoAnalyzer.java       # Motor on-device ML Kit (+ enriquecimiento debug opcional)
│       │   │   │   ├── OfflineFoodMatcher.java      # Emparejador visual/cromático/textual sobre 283 alimentos
│       │   │   │   ├── FoodAnalysisResult.java      # Resultado nutricional, parser JSON y errores tipados
│       │   │   │   ├── FoodCatalogItem.java         # Modelo de ítem nutricional bilingüe
│       │   │   │   └── FoodCategory.java            # 7 categorías con íconos vectoriales y acentos semánticos
│       │   │   ├── service/
│       │   │   │   └── RestTimerService.java        # Foreground Service del temporizador de descanso
│       │   │   ├── share/
│       │   │   │   └── ShareLinkCodec.java          # Códec puro Java (JSON + GZIP + Base64URL) para enlaces
│       │   │   ├── ui/
│       │   │   │   ├── MainPagerAdapter.java        # Adaptador de las 4 pestañas principales
│       │   │   │   ├── WorkoutFragment.java / NutritionFragment.java / AnalyticsFragment.java / ProFragment.java
│       │   │   │   ├── WorkoutTimerController.java  # Cronómetro inmune a Doze (elapsedRealtime) + control descanso
│       │   │   │   ├── WorkoutDialogsHelper.java    # Diálogos modulares de WorkoutActivity
│       │   │   │   ├── ExerciseGuideBottomSheet.java# Modal de técnica + demostración vectorial
│       │   │   │   ├── FoodScanBottomSheet.java     # Modal escáner ML Kit, top 3, buscador y slider de porción
│       │   │   │   ├── ShareActionBottomSheet.java  # Selector: enlace interactivo, PDF y Excel (.xlsx)
│       │   │   │   ├── SharePreviewBottomSheet.java # Vista previa e importación de enlaces compartidos
│       │   │   │   └── view/
│       │   │   │       ├── ExerciseVectorMotionView.java # Motor biomecánico vectorial en Canvas (60 fps)
│       │   │   │       └── MacroRingView.java       # Gráfico anillo vectorial animado de macros
│       │   │   ├── util/                            # BackupManager (v2), ExerciseCatalogMatcher, PresetRoutineLoader,
│       │   │   │                                    # NutritionCalculator, PlateCalculator, PrCalculator
│       │   │   ├── utils/                           # BottomNavigationHelper, HapticFeedbackHelper, LocaleHelper,
│       │   │   │                                    # LottieThemeHelper, UiHelper, UnitConverter
│       │   │   └── views/
│       │   │       └── ProgressChartView.java       # Vista auxiliar de progreso
│       │   └── res/
│       │       ├── anim/ y animator/                # Transiciones de pantalla y animadores de retícula escáner
│       │       ├── color/ y color-night/            # Selectores de color de navegación Claro/Oscuro
│       │       ├── drawable/                        # Vectores de alimentos, compartir, PDF/Excel, retícula AVD y UI
│       │       ├── layout/                          # Activities, Fragments, BottomSheets y Toast personalizado
│       │       ├── menu/bottom_navigation_menu.xml  # 4 pestañas localizadas
│       │       ├── mipmap-*/                        # Ícono adaptativo vectorial + densidades + monochrome
│       │       ├── values/                          # strings.xml (361 claves), colors.xml, themes.xml (Claro), ids.xml
│       │       ├── values-es/ y values-en/          # strings.xml completos sincronizados (361 claves cada uno)
│       │       ├── values-night/                    # colors.xml y themes.xml (Oscuro)
│       │       └── xml/                             # file_paths.xml (meal_photos/, exports/), locales_config.xml, backup
│       ├── test/java/com/gymcore/app/               # 13 suites JUnit / 46 pruebas unitarias
│       └── androidTest/java/com/gymcore/app/        # Prueba instrumentada base
├── gradle/
│   ├── libs.versions.toml                           # Catálogo centralizado de versiones
│   └── wrapper/gradle-wrapper.properties            # Gradle 9.6.0
├── build.gradle / settings.gradle / gradle.properties
├── firebase.json / firestore.rules / FIREBASE_SETUP.md
└── README.md
```

---

## Configuración, Pruebas e Instalación

### Requisitos previos
1. **JDK:** Java 17 o superior recomendado para ejecutar Gradle `9.6.0` / AGP `9.4.1` (compilación dirigida a Java 11).
2. **Android SDK:** Android Studio reciente o SDK Command-Line Tools con **Platform SDK 37** instalado y `sdk.dir` configurado en `local.properties`.
3. **Firebase (`app/google-services.json`):**
   - Registra el paquete `com.gymcore.app` en tu proyecto de Firebase y coloca `google-services.json` en `app/google-services.json` (archivo excluido en `.gitignore`).
   - Habilita **Email/Password** en Firebase Authentication y crea una base de datos **Cloud Firestore**.
   - Despliega las reglas incluidas en [`firestore.rules`](firestore.rules) (que autorizan explícitamente `routines`, `sessions`, `set_logs` y `meals` únicamente para el `uid` autenticado):
     ```powershell
     firebase deploy --only firestore:rules
     ```
4. **Firma Release en `local.properties` (ignorado por Git):**
   ```properties
   RELEASE_STORE_FILE=ruta/a/gymcore-key.jks
   RELEASE_STORE_PASSWORD=tu_store_password
   RELEASE_KEY_ALIAS=tu_key_alias
   RELEASE_KEY_PASSWORD=tu_key_password

   # Opcional (solo builds debug; nunca se inyecta en APK release):
   # GEMINI_API_KEY=tu_api_key_de_desarrollo
   ```

### Comandos de pruebas, compilación e instalación (Windows PowerShell)

1. **Ejecutar las 13 suites de pruebas unitarias (46 pruebas):**
   - `BackupManagerTest` (3) · `EntitlementsManagerTest` (3) · `ExampleUnitTest` (1) · `ExerciseCatalogMatcherTest` (4) · `FoodPhotoAnalyzerParserTest` (6) · `NutritionCalculatorTest` (3) · `OfflineFoodMatcherTest` (5) · `PlateCalculatorTest` (4) · `PrCalculatorTest` (3) · `PresetRoutineLoaderTest` (1) · `ReportExportManagerTest` (3) · `ShareLinkCodecTest` (5) · `WorkoutTimerControllerTest` (5)
   ```powershell
   .\gradlew.bat testDebugUnitTest
   ```

2. **Ejecutar todas las pruebas y compilar el APK firmado de lanzamiento (Release):**
   ```powershell
   .\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
   ```
   El APK firmado resultante se genera en:
   ```text
   app\build\outputs\apk\release\app-release.apk
   ```

3. **Instalar o actualizar vía ADB conservando datos locales y sesión activa:**
   ```powershell
   adb install -r app\build\outputs\apk\release\app-release.apk
   ```
   El indicador `-r` realiza una actualización *in-place* preservando `gym_core.db`, sesiones, historial de comidas, preferencias de idioma/unidad, metas nutricionales y sesión autenticada (requiere la misma firma release instalada previamente).

---

## Reglas de Persistencia y Seguridad

Para garantizar actualizaciones seguras sin pérdida de datos y sin exposición de secretos:

1. **`applicationId` inmutable:** mantener siempre `"com.gymcore.app"` en `app/build.gradle`.
2. **Llave de firma única fuera de Git:** leer `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` y `RELEASE_KEY_PASSWORD` exclusivamente desde `local.properties` (ignorado en `.gitignore`), reutilizando siempre la misma llave release para permitir actualizaciones directas con `adb install -r`.
3. **Protección de credenciales y secretos:**
   - `local.properties` y `app/google-services.json` permanecen fuera del control de versiones (`.gitignore`).
   - En `buildTypes.release` y `defaultConfig`, `BuildConfig.GEMINI_API_KEY` se fuerza a `""`, garantizando que jamás se empaquete una clave privada de IA en el APK de distribución; el análisis de alimentos opera de forma primaria y privada en el dispositivo mediante **ML Kit**.
   - El estado de suscripción Pro se almacena cifrado mediante `EncryptedSharedPreferences` (`AES256_GCM`).
   - `firestore.rules` restringe todas las lecturas y escrituras de `routines`, `sessions`, `set_logs` y `meals` al propietario autenticado (`request.auth != null && request.auth.uid == userId`).
4. **Migraciones Room incrementales sin `DROP TABLE`:** `AppDatabase` (`v8`) no usa `fallbackToDestructiveMigration()`. Todo cambio de esquema se implementa mediante migraciones no destructivas en `com.gymcore.app.data.local.Migrations`:

| Migración | Cambio aplicado sin pérdida de datos |
| :--- | :--- |
| `MIGRATION_3_4` | Añade `uuid`, `updatedAt`, `isSynced` e `isDeleted` + índices únicos en `routines`, `sessions` y `set_logs`, generando UUID v4 para registros existentes. |
| `MIGRATION_4_5` | Añade `routine_uuid` (en `sessions`) y `session_uuid` (en `set_logs`) poblando referencias desde las llaves locales existentes. |
| `MIGRATION_5_6` | Añade `set_type` en `set_logs` con valor por defecto `'NORMAL'`. |
| `MIGRATION_6_7` | Añade `notes` en `set_logs` con valor por defecto `''`. |
| `MIGRATION_7_8` | Crea la tabla `meal_logs` y su índice único `index_meal_logs_uuid` para el módulo de nutrición. |

5. **Borrado lógico (*Soft Delete*) y aislamiento multiusuario:** las 4 tablas (`routines`, `sessions`, `set_logs` y `meal_logs`) registran eliminaciones mediante `isDeleted = 1` + `updatedAt` para propagar *tombstones* sin pérdida accidental. La base `gym_core.db` queda asignada a la primera cuenta de Firebase autenticada en el dispositivo y cualquier cuenta adicional recibe su base aislada (`gym_core_<uid>.db`).
