# Gym Core (`com.gymcore.app`)

**Versión actual:** `2.20` (`versionCode: 22`)  
**Plataforma:** Android Nativo (Java 11 · `minSdk 24` · `compileSdk 37` · `targetSdk 37`)  
**Arquitectura:** Offline-First · MVVM · Room (`gym_core.db`, esquema `v12`) · Material Components  

---

## 1. Resumen General

**Gym Core** es una aplicación Android nativa con arquitectura **Offline-First** para el seguimiento integral de entrenamiento de fuerza e hipertrofia, distribución muscular, nutrición diaria y medidas corporales. Toda la experiencia central —rutinas, sesiones en vivo con minibarra persistente, editor total de sesiones históricas con recálculo automático de PRs, temporizador de descanso en segundo plano, récords personales (PRs), guía técnica biomecánica 1-a-1, mapa anatómico interactivo Frente/Espalda con series efectivas normalizadas, escáner dual de comida on-device sin internet ni claves de API, planificador semanal, medidas bilaterales con cálculo automático de % de grasa (Navy SEAL y Deurenberg), resumen semanal cruzado determinista sin IA y exportación ejecutiva— opera localmente sobre SQLite/Room (`gym_core.db`), complementada con copias de seguridad locales idempotentes y sincronización incremental opcional en Cloud Firestore.

---

## 2. Módulos y Funcionalidades Completas

### Entrenar, Sesión en Vivo y Editor de Historial (`WorkoutFragment`, `WorkoutActivity`, `WorkoutExerciseListController`, `WorkoutTimerController`, `LiveRoutineEditorDialog`, `EditPastSessionBottomSheet`, `PastSessionEditorEngine`, `ActiveWorkoutDraftStore`, `RestTimerService`, `ExploreRoutinesActivity`)
- **Gestión CRUD de rutinas con categorías y fecha/hora:** Crear, editar, renombrar, reordenar y eliminar rutinas con clasificación (`RoutineCategory`: *Fuerza*, *Hipertrofia*, *Push/Pull/Legs*, *Full Body*, *Cardio*, *Casa*), chips de filtro y fecha/hora editable (`dd MMM yyyy · HH:mm` mediante `DateTimeFormatHelper`).
- **Catálogo de rutinas precargadas (`ExploreRoutinesActivity`):** Explora **11 rutinas** en **5 categorías** (`assets/preset_routines.json`) con clonación a tu biblioteca local en un toque.
- **Sesiones en vivo, encabezado desplegable y filas compactas (`WorkoutActivity`, `WorkoutExerciseListController`):**
  - Sesiones guiadas por rutina o sesiones libres, con edición de metadatos (`WorkoutSessionMetadataDialog`) y drag & drop de ejercicios y series.
  - **Encabezado desplegable sin saltos de teclado:** Al deslizar hacia abajo en `NestedScrollView`, el encabezado grande se recorre suavemente hacia una barra compacta fija con nombre, cronómetro en vivo y botón **Terminar**; las transiciones de colapso se congelan mientras `WindowInsetsCompat.Type.ime()` está visible para evitar saltos al abrir el teclado.
  - **Alineación exacta (`SetColumnSpec`) y filas compactas:** Encabezados (`Serie`, `Ant.`, `kg/lb`, `Reps`, `✓`) y filas de series comparten pesos, márgenes y paddings idénticos con auto-ajuste uniforme (`8sp–11sp`) apto para fuentes grandes (`1.3x`). El número de serie y la etiqueta compacta de tipo (`Ef.`/`Cal.`/`Fallo`/`Drop`) se integran verticalmente centrados dentro de la columna `Serie` (`38dp`) para mantener la misma altura limpia en todos los renglones.
- **Edición de rutina en vivo sin pérdida de datos (`LiveRoutineEditorDialog`):** Permite renombrar la sesión y ejercicios, añadir, quitar y reordenar (`↑`/`↓`) durante el entrenamiento preservando bloques por `blockId` sin perder series registradas en Room ni valores escritos sin marcar. Solicita confirmación antes de quitar ejercicios con series registradas y, al finalizar, pregunta si actualizar la rutina base o guardar solo la sesión actual.
- **Editor Total de Sesiones Históricas (`EditPastSessionBottomSheet`, `PastSessionEditorEngine`):**
  - Accesible directamente desde el historial de sesiones en **Entrenar** (`WorkoutFragment`) y desde la tarjeta de historial editable en **Análisis** (`AnalyticsFragment`).
  - Permite corregir cualquier sesión completada con guardado atómico en Room (`updatedAt`, `isSynced = false`): nombre, categoría, fecha/hora de inicio, duración (`hh:mm:ss` o minutos) y hora de fin; renombrar, reordenar (`↑`/`↓`), eliminar con confirmación o añadir ejercicios nuevos (con autocompletado del catálogo y selector de grupo muscular para ejercicios personalizados); y editar/agregar/quitar series (peso en `KG`/`LB`, repeticiones, tipo de serie, estado completado `✓` y notas).
  - Al guardar, recalcula automáticamente los récords personales (`PrCalculator`) de los ejercicios afectados y refresca en vivo las gráficas de `Análisis`, el mapa anatómico de músculos y el resumen semanal cruzado.
- **Minibarra persistente y supervivencia ante cierre o reinicio (`ActiveWorkoutDraftStore`, `MainActivity`):**
  - El botón **Atrás** minimiza la sesión activa sin terminarla ni descartarla (**Terminar** y **Descartar** permanecen como acciones explícitas separadas).
  - La minibarra se muestra sobre `BottomNavigationView` en las 4 pestañas principales con nombre de sesión, cronómetro en vivo, botón **Pausar / Continuar** y regreso directo con un toque.
  - El borrador persistente guarda estado de pausa, anclas `SystemClock.elapsedRealtime()` + reloj de pared (re-anclándose automáticamente si el teléfono se reinicia), ejercicios, descansos y valores sin marcar. `WorkoutFragment` bloquea iniciar un segundo entrenamiento sin aviso previo.
- **Descanso en formato `mm:ss` y servicio en segundo plano (`WorkoutTimerController`, `WorkoutDialogsHelper`, `RestTimerService`):**
  - Campo editable de descanso por ejercicio en formato `mm:ss` (ej. `1:30`, sin sufijos `(seg)`/`(sec)`) más selector rápido `min : seg` con accesos directos (`0:45`, `1:00`, `1:30`, `2:00`, `3:00`).
  - `RestTimerService` continúa avisando en segundo plano con notificación persistente, alarma/vibración personalizable y retorno directo al borrador activo.
- **Tipos de serie, músculos personalizados, PRs y utilidades:** Series `NORMAL`, `WARMUP`, `FAILURE` y `DROPSET`; selector de grupo muscular principal y secundarios para ejercicios personalizados (`CustomExerciseMusclePickerDialog`, `CustomExerciseMuscleStore`, `ExerciseMuscleResolver`) al añadir o editar ejercicios; detección automática de PRs (`PrCalculator` con celebración Lottie y háptica); comparativa anterior (`ANT.`); calculadora de discos (`PlateCalculator`) y selector global `KG` / `LB`.

### Guía Técnica y Motor Gráfico Biomecánico (`ExerciseGuideBottomSheet`, `ExerciseVectorMotionView`, `ExerciseBiomechanicsRenderer`)
- **Catálogo bilingüe offline (`assets/exercises_catalog.json`, `v5`):** **56 ejercicios fundamentales** normalizados en **15 grupos musculares canónicos** (`MuscleGroup`: *Pecho*, *Espalda alta y dorsales*, *Espalda baja*, *Deltoides anterior*, *Deltoides lateral*, *Deltoides posterior*, *Bíceps*, *Tríceps*, *Antebrazos*, *Abdomen y core*, *Glúteos*, *Cuádriceps*, *Isquiotibiales*, *Aductores* y *Pantorrillas*) con `primaryMuscleGroup` y `secondaryMuscleGroups`, búsqueda tolerante a acentos y alias (`ExerciseCatalogMatcher`), pasos numerados de ejecución y consejos anti-lesiones.
- **Motor vectorial biomecánico 1-a-1 a 60 fps (`230dp`):** **56 escenas dedicadas (`MovementType`, biyección exacta 1-a-1 con el catálogo)** que diferencian visualmente mancuernas, barra olímpica, poleas, máquinas y peso corporal.
- **Cinemática articulada y marcadores visuales:** Extremidades resueltas mediante cinemática inversa de 2 huesos (`solveTwoBoneIK`), resaltado pulsante del músculo activo en verde esmeralda (`#10B981` claro / `#34D399` oscuro) en fase concéntrica, trayectoria punteada con flechas direccionales animadas (`#2563EB` claro / `#38BDF8` oscuro) y leyenda bilingüe integrada.

### Nutrición, Escáner Dual On-Device y Planificador Semanal (`NutritionFragment`, `FoodVisionRouter`, `GeminiNanoEngine`, `LabelingEngine`, `FoodScanBottomSheet`, `WeeklyMealPlanBottomSheet`)
- **Grupos de comidas personalizables sincronizados (`MealGroupEntity`, `MealGroupDao`):** Grupos base (*Desayuno*, *Comida*, *Cena*, *Snack*) más creación (`+ Nuevo grupo`), edición y eliminación segura con respaldo en Cloud Firestore.
- **Registro con fecha/hora editable y etiquetas (`MealLogEntity`, `MealTag`):** Selector de fecha/hora (`DatePickerDialog` y `TimePickerDialog`) y etiquetas (*Alta en proteína*, *Pre-entreno*, *Post-entreno*, *Ligera*, *Libre*) con filtro horizontal.
- **Gráfico anillo vectorial (`MacroRingView`):** Distribución animada de calorías, proteína, carbohidratos y grasas contra metas diarias configurables.
- **Arquitectura híbrida de visión local sin internet ni claves de API (`FoodVisionEngine`, `FoodVisionRouter`, `FoodPhotoAnalyzer`):**
  - **`GeminiNanoEngine` (API 26+, AICore):** Integrado mediante **ML Kit GenAI Prompt API** (`com.google.mlkit:genai-prompt:1.0.0`, `GenerativeModelFutures`) y aislado tras `@RequiresApi(26)` en `FoodVisionEngineFactory` para mantener `minSdk 24`. Solicita JSON compacto para hasta **4 alimentos por foto** dentro de `maxOutputTokens = 256` sin inventar macros, con timeout de `9 s`, validación estricta (`FoodVisionJsonValidator`), 1 reintento, bloqueo de concurrencia, cancelación por ciclo de vida, liberación segura del `Bitmap`, flujo de consentimiento/progreso para `DOWNLOADABLE` y diagnóstico exclusivo en debug (`GeminiNanoDiagnosticDialog`, `GeminiNanoDiagnosticProbe`).
  - **`LabelingEngine` (respaldo automático API 24+):** Usa **ML Kit Image Labeling** (`17.0.9`) + perfilado de color **HSV** (`FoodColorProfile`) con puerta estricta de confianza (`≥ 0.55f`), activándose automáticamente cuando `GeminiNanoEngine` no está disponible, falla, agota tiempo o cuota.
  - **Resolución nutricional transparente (`FoodCatalogResolver`, `OfflineFoodMatcher`, `FoodScanBottomSheet`):** Empareja contra **390 platillos e ingredientes bilingües** (`assets/foods_nutrition_db.json`) escalando macros por `estimatedGrams / servingGrams`, muestra el motor que respondió, aviso de cantidades estimadas, gramos editables por ítem con totales en vivo, alternativas del catálogo y estado de incertidumbre sin macros precargados.
- **Planificador Semanal de Comidas (`WeeklyMealPlanBottomSheet`, `WeeklyMealPlanCatalog`, `WeeklyMealPlanStore`):** Planes prearmados (*Déficit / Definición*, *Mantenimiento*, *Volumen Limpio*) y plantillas guardadas aplicables a cualquier fecha.

### Análisis, Mapa Anatómico y Medidas Corporales Bilaterales (`AnalyticsFragment`, `MuscleAnalysisSectionController`, `BodyMuscleMapView`, `MuscleDetailBottomSheet`, `BodyMeasurementsSectionController`, `BodyMeasurementEditorDialog`, `WeeklyCrossSummaryEngine`)
- **Resumen semanal cruzado determinista sin IA (`WeeklyCrossSummaryEngine`):** Cruza los últimos 7 días contra los 7 días anteriores en **volumen total** (excluyendo `WARMUP`), **fuerza estimada (1RM Epley)**, **peso corporal (media móvil 7d)**, **cintura**, **calorías diarias** y **proteína diaria**. Emite observaciones directas y accionables en `es`/`en` (p. ej. recomposición con cintura a la baja y 1RM al alza) e informa explícitamente las variables faltantes sin inventar tendencias ni emitir diagnósticos médicos, con accesos directos a *Músculos* y *Medidas corporales*.
- **Mapa anatómico interactivo Frente/Espalda y series efectivas (`BodyMuscleMapView`, `MuscleVolumeCalculator`, `MuscleDetailBottomSheet`):**
  - Regla explícita y visible en pantalla sobre los **15 grupos musculares normalizados (`MuscleGroup`)**: serie de trabajo del grupo **primario = `1.0`**, **secundario = `0.5`** y calentamiento (`WARMUP`) = **`0.0`**, filtrable por `7D`, `30D`, `3M` y `Todo`.
  - Siluetas vectoriales nativas de **Frente y Espalda** adaptadas a Modo Claro/Oscuro y coloreadas según la intensidad de series efectivas; tocar cualquier músculo (o barra del `HorizontalBarChart`) abre `MuscleDetailBottomSheet` con el desglose de ejercicios realizados y su evolución histórica por sesión.
  - Si existen ejercicios personalizados aún sin clasificar, muestra chips rápidos para asignarles grupo principal y secundarios al instante.
- **Analítica de entrenamiento e historial editable (`MPAndroidChart`, `EditPastSessionBottomSheet`):** Gráfica de barras de volumen por sesión (`BarChart`), curvas de peso máximo y 1RM estimado por ejercicio (`LineChart`), filtros por periodo (`DAY`, `WEEK`, `MONTH`, `YEAR`), historial de PRs, edición/borrado directo y sección de historial de entrenamientos completados con acceso directo al editor completo de sesiones.
- **Medidas corporales bilaterales y cálculo de % de grasa (`BodyMeasurementEntity`, `BodyMeasurementDao`, `BodyFatCalculator`, `AnthropometricProfileStore`):**
  - Registro, edición y borrado confirmado de **peso**, **cuello**, **cintura**, **pecho**, **cadera**, extremidades bilaterales (**brazo izq./der.**, **antebrazo izq./der.**, **muslo izq./der.**, **pantorrilla izq./der.**), **% de grasa corporal** (manual y automático) y notas, con fecha/hora editable y almacenamiento canónico en **kg** y **cm** (`UnitConverter`: `KG`/`LB` y `CM`/`IN`).
  - **Perfil antropométrico editable (`AnthropometricProfileStore`):** Género (`Masculino`/`Femenino`), estatura (`cm` o `ft/in`) y edad en años dentro del modal de medidas para calcular en tiempo real dos fórmulas explícitas de % de grasa corporal (`BodyFatCalculator`):
    1. **U.S. Navy / Navy SEAL (logarítmica `log10`):** basada en estatura, cuello, cintura y (en mujeres) cadera.
    2. **Clásica (Deurenberg):** basada en IMC (`peso / estatura²`), edad y género.
  - Gráfica interactiva (`LineChart`) en rangos `7D`, `30D`, `3M`, `1A` y `Todo`: **Peso** (registro diario + promedio móvil real de 7 días calendario), **extremidades bilaterales** (curva dual Izquierda vs. Derecha con comparativa `Δ`) y **% Grasa** (series simultáneas Navy SEAL, Clásica y Manual). Disponible siempre fuera del candado Pro de periodos avanzados.

### Compartir por Enlace y Exportación Ejecutiva (`ShareLinkCodec`, `SharePreviewBottomSheet`, `ReportExportManager`)
- **Enlaces interactivos compartibles:** Codificación/decodificación (`https://gymcore.app/s?d=...` y `gymcore://share?d=...`) con vista previa e importación directa en `SharePreviewBottomSheet`.
- **Exportación nativa offline:** Generación de reportes ejecutivos en PDF vectorial y Excel multipestaña (`.xlsx`) con `ReportExportManager`.

### Pro, Copias de Seguridad y Nube (`ProFragment`, `BillingManager`, `BackupManager`, `FirebaseSyncManager`)
- **Modelo Freemium (`BillingManager`, `EntitlementsManager`):** Suscripciones gestionadas mediante Google Play Billing (`7.1.1`).
- **Copias de seguridad locales idempotentes (`ProFragment`, `BackupManager` esquema `v5`):** *Guardar copia de seguridad*, *Restaurar copia de seguridad* (rutinas, sesiones, series, comidas, grupos de comidas, medidas corporales bilaterales con % de grasa Navy/Clásica y `customExerciseMuscles`, con deduplicación por `uuid`/firma y retrocompatibilidad con respaldos `v1`–`v4`) y *Descargar reporte en Excel / PDF*.
- **Sincronización incremental en Cloud Firestore (`FirebaseSyncManager`, `MealGroupFirestoreMapper`, `BodyMeasurementFirestoreMapper`):**
  - **6 colecciones aisladas por usuario:** `users/{userId}/routines`, `sessions`, `set_logs`, `meals`, `meal_groups` y `body_measurements` (incluyendo los 11 campos bilaterales, cuello y % grasa Navy/Clásica de `v12`).
  - Cada documento guarda `updatedAt` (resolución de conflictos *Last-Write-Wins*: `remote.updatedAt > local.updatedAt`) y `serverUpdatedAt: FieldValue.serverTimestamp()` como cursor autoritativo del servidor independiente del reloj local.

### Identidad Visual, Uniformidad UI y Multi-idioma
- **Soporte bilingüe en tiempo real (`LocaleHelper`):** Español e Inglés con **669 claves sincronizadas** en `values/strings.xml`, `values-es/strings.xml` y `values-en/strings.xml` (Tipo oración, `textAllCaps="false"`).
- **Scroll cómodo y uniformidad visual en toda la app:**
  - Todas las pantallas principales (`Entrenar`, `Nutrición`, `Análisis`, `Pro`, `Explorar rutinas`, `Entrenamiento activo`) y hojas inferiores integran encabezados, subtítulos y filtros dentro de `NestedScrollView` con márgenes laterales `18dp–20dp`, `lineSpacingMultiplier="1.15"` y `paddingBottom="96dp"` para despejar holgadamente la minibarra y la navegación inferior.
  - **Botones lado a lado y chips sin recortes:** Pares horizontales (p. ej. `Ver músculos` / `Medidas corporales`) estandarizados con altura flexible (`minHeight="46dp–48dp"`, `paddingVertical="10dp"`, `maxLines="2"`, `ellipsize="end"`, `gravity="center"`); todos los `HorizontalScrollView` de chips usan `clipToPadding="false"`, `paddingStart="2dp"`, `paddingEnd="20dp"` y chips con `14dp` de padding horizontal.
  - **Cajas de ejercicios y controles uniformes:** En `Editar rutina`, `LiveRoutineEditorDialog` y `EditPastSessionBottomSheet`, recuadros de nombre de ejercicio con `12dp` horizontal / `10dp` vertical (`maxLines="2"`) y botones `↑`/`↓`/`✕` de `36dp × 36dp` separados `6dp`, junto con íconos de cabecera estandarizados (`24dp` logo / `20dp` pestaña).
- **Temas adaptativos Claro / Oscuro**, navegación `ViewPager2` + `BottomNavigationView` con acentos semánticos y retroalimentación háptica global (`HapticFeedbackHelper`).

---

## 3. Stack Tecnológico y Arquitectura del Proyecto

### Stack Principal
| Capa | Tecnología / Librería |
| :--- | :--- |
| Lenguaje y Build | Java 11 · Android SDK (`minSdk 24` · `compileSdk 37` · `targetSdk 37`) · Gradle `9.6.0` · AGP `9.4.1` |
| Persistencia Local | Room `2.6.1` (`gym_core.db`, versión `12`, 6 entidades/DAOs, migraciones aditivas `3 → 12`) |
| Arquitectura | MVVM (`ViewModel`, `LiveData`, repositorio local + sincronización incremental) |
| Nube y Pagos | Firebase BoM `35.3.0` (Auth + Cloud Firestore) · Google Services `4.6.0` · Google Play Billing `7.1.1` |
| IA y Visión On-Device | ML Kit GenAI Prompt API (`1.0.0`, Guava `33.3.1-android`, API 26+) · ML Kit Image Labeling (`17.0.9`) · Perfilado HSV |
| UI, Gráficas y Animación | Material Components `1.10.0` · `ViewPager2` · `MPAndroidChart` (`v3.1.0`) · Lottie (`6.4.0`) · Glide (`4.16.0`) · Canvas 60 fps |
| Pruebas Unitarias | JUnit `4.13.2` · `org.json:20240303` · `sqlite-jdbc:3.46.1.3` (migraciones reales en SQLite) |

### Árbol Actualizado de Paquetes y Recursos
```text
app/src/main/
├── assets/
│   ├── animations/                  # 12 animaciones Lottie (PR, escáner, patrones y estados vacíos)
│   ├── exercises_catalog.json       # v5: 56 ejercicios bilingües con 15 grupos normalizados y 56 motionTypes 1-a-1
│   ├── foods_nutrition_db.json      # 390 alimentos/platillos bilingües con colorProfile HSV
│   └── preset_routines.json         # 11 rutinas precargadas en 5 categorías
├── java/com/gymcore/app/
│   ├── MainActivity.java            # ViewPager2 + BottomNav + minibarra persistente
│   ├── WorkoutActivity.java         # Sesión en vivo, encabezado desplegable y borradores
│   ├── ExploreRoutinesActivity.java
│   ├── MainViewModel.java / WorkoutViewModel.java / NutritionViewModel.java / AnalyticsViewModel.java
│   ├── billing/ (BillingManager, EntitlementsManager)
│   ├── data/
│   │   ├── local/
│   │   │   ├── AppDatabase.java     # Room v12 (6 entidades, 6 DAOs)
│   │   │   ├── Migrations.java      # MIGRATION_3_4 .. MIGRATION_11_12 (solo aditivas)
│   │   │   ├── RoutineEntity / RoutineDao / RoutineCategory
│   │   │   ├── WorkoutSessionEntity / WorkoutSessionDao
│   │   │   ├── SetLogEntity / SetLogDao / SetType
│   │   │   ├── MealLogEntity / MealLogDao / MealTag / MealType
│   │   │   ├── MealGroupEntity / MealGroupDao
│   │   │   └── BodyMeasurementEntity / BodyMeasurementDao
│   │   └── repository/ (GymRepository, FirebaseSyncManager, MealGroupFirestoreMapper, BodyMeasurementFirestoreMapper)
│   ├── export/ (ReportExportManager)
│   ├── models/ (AnalyticsData, ExerciseGuide, ExerciseProgress, MuscleGroup, NutritionGoals, PeriodStats, PresetRoutine, Routine, SetLog)
│   ├── nutrition/
│   │   ├── FoodVisionEngine / FoodVisionRouter / FoodVisionEngineFactory
│   │   ├── GeminiNanoEngine (@RequiresApi 26) / LabelingEngine (API 24+)
│   │   ├── FoodVisionJsonValidator / FoodCatalogResolver / OfflineFoodMatcher
│   │   ├── FoodPhotoAnalyzer / FoodAnalysisResult / FoodCatalogItem / FoodCategory / FoodColorProfile
│   │   ├── GeminiNanoDiagnosticProbe (solo BuildConfig.DEBUG)
│   │   └── WeeklyMealPlanCatalog / WeeklyMealPlanStore
│   ├── service/ (RestTimerService)
│   ├── share/ (ShareLinkCodec)
│   ├── ui/
│   │   ├── analytics/ (BodyMeasurementsSectionController, BodyMeasurementEditorDialog, MuscleAnalysisSectionController, MuscleDetailBottomSheet)
│   │   ├── workout/ (ActiveWorkoutDraftStore, CustomExerciseMusclePickerDialog, EditPastSessionBottomSheet, LiveRoutineEditorDialog, WorkoutExerciseListController, WorkoutSessionMetadataDialog)
│   │   ├── view/ (BodyMuscleMapView, ExerciseVectorMotionView, ExerciseBiomechanicsRenderer, MacroRingView)
│   │   └── WorkoutFragment, NutritionFragment, AnalyticsFragment, ProFragment,
│   │       ExerciseGuideBottomSheet, FoodScanBottomSheet, WeeklyMealPlanBottomSheet,
│   │       ShareActionBottomSheet, SharePreviewBottomSheet, GeminiNanoDiagnosticDialog,
│   │       WorkoutTimerController, WorkoutDialogsHelper, MainPagerAdapter
│   ├── util/ (AnthropometricProfileStore, BackupManager, BodyFatCalculator, BodyMeasurementAnalytics,
│   │          CustomExerciseMuscleStore, DateTimeFormatHelper, ExerciseCatalogMatcher, ExerciseMuscleResolver,
│   │          MuscleVolumeCalculator, NutritionCalculator, PastSessionEditorEngine, PlateCalculator,
│   │          PrCalculator, PresetRoutineLoader, WeeklyCrossSummaryEngine)
│   └── utils/ (BottomNavigationHelper, HapticFeedbackHelper, LocaleHelper, LottieThemeHelper, UiHelper, UnitConverter)
└── res/
    ├── values/strings.xml           # 669 claves sincronizadas
    ├── values-es/strings.xml        # 669 claves sincronizadas
    └── values-en/strings.xml        # 669 claves sincronizadas
```

---

## 4. Compilación, Pruebas e Instalación

### Ejecutar pruebas unitarias
```powershell
.\gradlew.bat testDebugUnitTest --no-daemon
```

### Compilar pruebas y generar APK Release firmado
```powershell
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```

El proyecto ejecuta **24 suites de pruebas unitarias (93 pruebas)** con 0 fallos:
- **`RoomMigrationTest`:** Valida sobre SQLite real (`sqlite-jdbc`) la cadena completa de migraciones de `gym_core.db` desde `v3` hasta `v12` (9 migraciones), asegurando cero `DROP TABLE`, preservación total de registros previos (incluyendo `armCm` y `thighCm` de `v11`) y verificación exacta de las 26 columnas y 2 índices de `body_measurements`.
- **`PastSessionEditorEngineTest`:** Valida parseo/formato de duración (`hh:mm:ss`, `mm:ss`, minutos y hora de fin), diff atómico de edición/agregado/borrado/renombrado de ejercicios y series, y recálculo automático de PRs excluyendo calentamiento (`WARMUP`).
- **`MuscleVolumeCalculatorTest`, `BodyFatCalculatorTest` y `WeeklyCrossSummaryEngineTest`:** Validan series efectivas (`1.0` primario / `0.5` secundario / `0.0` `WARMUP`), mapeo de ejercicios personalizados, ecuaciones exactas U.S. Navy SEAL (`log10`) y Clásica (Deurenberg) con protección ante dominios inválidos, conversiones `ft/in`, observaciones semanales cruzadas y reporte honesto de datos faltantes sin IA.
- **`ActiveWorkoutDraftStoreTest` y `WorkoutTimerControllerTest`:** Validan edición/reordenamiento en vivo sin pérdida de series ni borradores sin marcar, pausa/reanudación, minimizado/restauración ante cierre y reinicio del dispositivo, y formato/parseo `mm:ss`.
- **`BodyMeasurementAnalyticsTest` y `BodyMeasurementSyncTest`:** Validan el promedio móvil real de 7 días calendario, múltiples pesajes el mismo día, ventana previa de frontera, conversiones `kg/lb` y `cm/in`, y serialización Firestore de todos los campos bilaterales y de % grasa con `serverUpdatedAt`.
- **`BackupManagerTest`:** Valida exportación/importación JSON `v5` (incluyendo medidas bilaterales, % grasa Navy/Clásica y `customExerciseMuscles`), deduplicación idempotente por firma y retrocompatibilidad con respaldos `v1`–`v4`.
- **`ExerciseCatalogMatcherTest`:** Valida biyección 1-a-1 de los 56 ejercicios y sus 56 `MovementType`, grupos musculares normalizados (`primaryMuscleGroup` y `secondaryMuscleGroups` en `v5`), coherencia de equipo e invariantes anatómicos de `solveTwoBoneIK`.
- **`FoodVisionRouterTest`, `FoodPhotoAnalyzerParserTest` y `OfflineFoodMatcherTest`:** Validan enrutamiento dual (`GeminiNanoEngine` + `LabelingEngine`), JSON compacto de hasta 4 platillos, reintento único, escalado de macros, incertidumbre, concurrencia y perfilado HSV.
- Resto de suites: `MealGroupSyncTest`, `WeeklyMealPlanTest`, `ReportExportManagerTest`, `ShareLinkCodecTest`, `PrCalculatorTest`, `PlateCalculatorTest`, `NutritionCalculatorTest`, `PresetRoutineLoaderTest`, `EntitlementsManagerTest`, `ExampleUnitTest`.

### Despliegue de reglas de Firestore
```powershell
firebase deploy --only firestore:rules
```
Las reglas en `firestore.rules` protegen las **6 colecciones** (`routines`, `sessions`, `set_logs`, `meals`, `meal_groups` y `body_measurements`) bajo `users/{userId}` restringiendo acceso exclusivamente al propietario autenticado (`request.auth != null && request.auth.uid == userId`), con validación estricta de tipos y rangos en todos los campos de `body_measurements` (incluyendo medidas bilaterales, cuello y `%` de grasa Navy SEAL / Clásica).

### Instalación por ADB conservando datos del usuario
```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```
El flag `-r` actualiza la aplicación manteniendo intactos `gym_core.db` y las preferencias locales.

---

## 5. Reglas de Persistencia y Seguridad

1. **`applicationId` fijo:** Mantener siempre `com.gymcore.app` para garantizar actualizaciones sin pérdida de datos.
2. **Firma Release desde `local.properties`:** La llave (`gymcore-key.jks`), alias y contraseñas se cargan exclusivamente desde `local.properties` y nunca se versionan en el repositorio.
3. **Migraciones Room estrictamente aditivas:** Toda evolución de esquema en `Migrations.java` usa únicamente `ALTER TABLE ... ADD COLUMN` o `CREATE TABLE IF NOT EXISTS`. Queda prohibido `DROP TABLE` o `fallbackToDestructiveMigration()` en producción.
4. **Aislamiento y validación en la nube:** Ningún usuario puede leer o escribir fuera de su espacio `users/{userId}` en Cloud Firestore.
5. **Compatibilidad `minSdk 24` garantizada:** Las clases de ML Kit GenAI Prompt API (`@RequiresApi(26)`) se mantienen aisladas tras comprobaciones de `Build.VERSION.SDK_INT` y captura explícita de `Exception` y `LinkageError`.
