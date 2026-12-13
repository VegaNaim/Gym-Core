# Gym Core (`com.gymcore.app`)

**Versión actual:** `2.11` (`versionCode: 13`)  
**Plataforma:** Android Nativo (Java 11 · `minSdk 24` · `compileSdk 37` · `targetSdk 37`)  
**Arquitectura:** Offline-First · MVVM · Room (`gym_core.db`, esquema `v9`) · Material Components  

---

## 1. Resumen General

**Gym Core** es una aplicación Android nativa enfocada en el registro integral de entrenamiento de fuerza, hipertrofia y nutrición diaria con diseño **Offline-First**. Toda la operación principal —rutinas, sesiones activas, temporizador de descanso, récords personales (PRs), catálogo técnico vectorial, escáner nutricional por foto, planificador semanal, analíticas y exportación de reportes— funciona completamente sin conexión a internet sobre SQLite/Room (`gym_core.db`), con respaldo local y sincronización opcional en la nube mediante Firebase Auth y Cloud Firestore.

---

## 2. Módulos y Funcionalidades Completas

### Entrenar (`WorkoutFragment`, `WorkoutActivity`, `ExploreRoutinesActivity`)
- **CRUD completo de rutinas con clasificación y fecha/hora:** Crear, editar, renombrar y eliminar rutinas asignando categoría (`RoutineCategory`: *Fuerza*, *Hipertrofia*, *Push/Pull/Legs*, *Full Body*, *Cardio*, *Casa*) y fecha/hora editable (`dd MMM yyyy · HH:mm` mediante `DateTimeFormatHelper`), además de chips de filtro por categoría en `WorkoutFragment`.
- **Catálogo de rutinas precargadas (`ExploreRoutinesActivity`):** Explora rutinas estructuradas desde `assets/preset_routines.json` y clónalas con un toque a tu biblioteca local.
- **Sesiones activas y libres (`WorkoutActivity`):** Soporta entrenamientos basados en rutina o sesiones libres, con edición de categoría y fecha/hora también en el historial de sesiones.
- **Cronómetro inmune a suspensión profunda:** Basado en `SystemClock.elapsedRealtime()` (`WorkoutTimerController`), garantizando precisión aunque el dispositivo entre en reposo o cambie la hora del sistema.
- **Persistencia ante rotación:** Restauración del estado de sesión activa al rotar pantalla o recrear la actividad (`onSaveInstanceState`).
- **Temporizador de descanso en segundo plano (`RestTimerService`):** Servicio en primer plano con notificación persistente y alarma sonora/vibración personalizable.
- **Tipos de serie, PRs y comparativa:** Soporte para series `NORMAL`, `WARMUP`, `FAILURE` y `DROPSET`; detección automática de récords personales (`PrCalculator` con animación Lottie); columna comparativa de rendimiento anterior (`ANT.`).
- **Calculadora de discos y unidades globales:** `PlateCalculator` para calcular discos por lado en barra y selector global `KG` / `LB`.

### Guía Técnica y Motor Vectorial (`ExerciseGuideBottomSheet`, `ExerciseVectorMotionView`)
- **Catálogo técnico bilingüe offline (`assets/exercises_catalog.json`):** Búsqueda inteligente (`ExerciseCatalogMatcher`) con instrucciones paso a paso, músculos principales y consejos de ejecución.
- **Motor vectorial animado (`ExerciseVectorMotionView`):** Demostraciones biomecánicas vectoriales renderizadas en Canvas sin depender de videos externos ni conexión a internet.

### Nutrición, Escáner por Foto y Planificador Semanal (`NutritionFragment`, `FoodPhotoAnalyzer`, `FoodScanBottomSheet`, `WeeklyMealPlanBottomSheet`)
- **CRUD completo de grupos de comidas (`MealGroupEntity`, `MealGroupDao`):** Grupos precargados (*Desayuno*, *Comida*, *Cena*, *Snack*) más creación (`+ Nuevo grupo`), edición/renombrado y eliminación segura de grupos personalizados (como *Pre-entreno*, *Post-entreno* o *Colación*).
- **Registro con fecha/hora editable y etiquetas (`MealLogEntity`, `MealTag`):** Cada comida muestra y permite editar fecha y hora exacta (`dd MMM yyyy · HH:mm` con `DatePickerDialog` y `TimePickerDialog`) y asignar etiquetas opcionales (*Alta en proteína*, *Pre-entreno*, *Post-entreno*, *Ligera*, *Libre*) con filtro rápido.
- **Visualización de macronutrientes (`MacroRingView`):** Gráfico anillo vectorial para calorías, proteína, carbohidratos y grasas, con metas diarias editables.
- **Escáner de comidas on-device (`FoodPhotoAnalyzer`, `OfflineFoodMatcher`, `FoodScanBottomSheet`):**
  - Reconocimiento 100 % local sin internet ni APIs externas mediante **ML Kit Image Labeling** combinado con análisis de **perfil de color HSV** (`FoodColorProfile`: `RED_SAUCE`, `GREEN_SAUCE`, `BROWN_BEAN_MEAT`, `GOLDEN_BAKED`, `WHITE_DAIRY`, `FRESH_GREEN`, `NEUTRAL`) sobre los píxeles centrales del `Bitmap`.
  - Base nutricional bilingüe `assets/foods_nutrition_db.json` con **390 platillos e ingredientes** (incluyendo gastronomía mexicana y latina detallada), selección rápida de los **5 mejores candidatos** en chips, **buscador instantáneo en vivo** y deslizador de porción.
- **Planificador Semanal de Comidas (`WeeklyMealPlanBottomSheet`, `WeeklyMealPlanCatalog`, `WeeklyMealPlanStore`):** Permite elegir planes prearmados (*Déficit / Definición*, *Mantenimiento*, *Volumen Limpio*) o guardar el menú de un día como plantilla propia y aplicarlo con un toque a cualquier fecha del calendario.

### Análisis (`AnalyticsFragment`)
- **Gráficas históricas interactivas con `MPAndroidChart`:** `LineChart` y `BarChart` para volumen, sesiones, progresión y calorías.
- **Filtros por periodo:** `DAY`, `WEEK`, `MONTH` y `YEAR`.
- **Historial de PRs y gestión directa:** Consulta de récords históricos y edición o borrado directo de registros.

### Compartir por Enlace y Exportación Ejecutiva (`ShareLinkCodec`, `SharePreviewBottomSheet`, `ReportExportManager`)
- **Enlaces interactivos compartibles:** Codificación/decodificación compacta (`https://gymcore.app/s?d=...` y `gymcore://share?d=...`) con vista previa e importación directa en `SharePreviewBottomSheet`.
- **Reportes nativos en PDF y Excel (`.xlsx`):** Generación sin conexión de reportes ejecutivos en PDF vectorial y libros Excel multipestaña (`ReportExportManager`), tanto por entidad como reporte completo de cuenta.

### Pro, Copias de Seguridad y Nube (`ProFragment`, `BillingManager`, `BackupManager`, `FirebaseSyncManager`)
- **Modelo Freemium (`BillingManager`, `EntitlementsManager`):** Integración con Google Play Billing (`7.1.1`) para desbloquear funciones Pro.
- **Copias de seguridad con lenguaje cotidiano (`ProFragment`, `BackupManager` esquema `v3`):**
  - *Guardar copia de seguridad* y *Restaurar copia de seguridad* (respaldo completo de rutinas, sesiones, series, comidas y grupos de comidas, retrocompatible con esquemas `v1` y `v2`).
  - *Descargar reporte en Excel / PDF* desde la misma sección sin jerga técnica.
- **Sincronización incremental en la nube (`FirebaseSyncManager`):** Aislada por usuario y colección en Cloud Firestore:
  - `users/{userId}/routines`
  - `users/{userId}/sessions`
  - `users/{userId}/set_logs`
  - `users/{userId}/meals`

### Identidad Visual y Multi-idioma
- **Soporte bilingüe en tiempo real (`LocaleHelper`):** Español e Inglés con **433 cadenas sincronizadas** en `values/strings.xml`, `values-es/strings.xml` y `values-en/strings.xml` (en Tipo oración, `textAllCaps="false"`).
- **Temas adaptativos Claro / Oscuro** y cabeceras con bloque de **ícono + título centrado a todo el ancho** en `fragment_workout.xml`, `fragment_nutrition.xml`, `fragment_analytics.xml`, `fragment_pro.xml`, `activity_workout.xml` y `activity_explore_routines.xml`.
- **Navegación y háptica:** `ViewPager2` + `BottomNavigationView` con acentos semánticos por pestaña y retroalimentación háptica global (`HapticFeedbackHelper`).

---

## 3. Stack Tecnológico y Estructura del Proyecto

### Stack Principal
| Capa | Tecnología / Librería |
| :--- | :--- |
| Lenguaje y Build | Java 11 · Gradle `9.6.0` · Android Gradle Plugin `9.4.1` |
| Persistencia Local | Room `2.6.1` (`gym_core.db`, versión `9`, 5 tablas/DAOs) |
| Arquitectura | MVVM (`ViewModel`, `LiveData`, repositorios locales y remotos) |
| Nube y Pagos | Firebase BoM `35.3.0` (Auth + Cloud Firestore) · Google Services `4.6.0` · Google Play Billing `7.1.1` |
| Visión / ML On-Device | ML Kit Image Labeling `17.0.9` + perfilador HSV nativo |
| UI, Gráficas y Animación | Material Components · `ViewPager2` · `MPAndroidChart` · Lottie · Glide |
| Pruebas Unitarias | JUnit · `sqlite-jdbc:3.46.1.3` (validación real de migraciones SQLite) |

### Árbol de Paquetes y Recursos
```text
app/src/main/
├── assets/
│   ├── exercises_catalog.json       # Catálogo técnico bilingüe offline
│   ├── foods_nutrition_db.json      # 390 alimentos/platillos bilingües con colorProfile
│   └── preset_routines.json         # Rutinas precargadas clonables
├── java/com/gymcore/app/
│   ├── MainActivity.java
│   ├── data/
│   │   ├── local/
│   │   │   ├── AppDatabase.java     # Room v9 (5 entidades, 5 DAOs)
│   │   │   ├── Migrations.java      # MIGRATION_3_4 .. MIGRATION_8_9 (solo aditivas)
│   │   │   ├── RoutineEntity.java / RoutineDao.java / RoutineCategory.java
│   │   │   ├── WorkoutSessionEntity.java / WorkoutSessionDao.java
│   │   │   ├── SetLogEntity.java / SetLogDao.java
│   │   │   ├── MealLogEntity.java / MealLogDao.java / MealTag.java
│   │   │   └── MealGroupEntity.java / MealGroupDao.java
│   │   ├── backup/BackupManager.java
│   │   ├── export/ReportExportManager.java
│   │   ├── share/ShareLinkCodec.java
│   │   └── sync/FirebaseSyncManager.java
│   ├── nutrition/
│   │   ├── FoodColorProfile.java
│   │   ├── FoodPhotoAnalyzer.java
│   │   ├── OfflineFoodMatcher.java
│   │   ├── NutritionCalculator.java
│   │   ├── WeeklyMealPlanCatalog.java
│   │   └── WeeklyMealPlanStore.java
│   ├── billing/
│   │   ├── BillingManager.java
│   │   └── EntitlementsManager.java
│   ├── service/
│   │   └── RestTimerService.java
│   ├── ui/
│   │   ├── workout/ (WorkoutFragment, WorkoutActivity, ExploreRoutinesActivity, ...)
│   │   ├── nutrition/ (NutritionFragment, FoodScanBottomSheet, WeeklyMealPlanBottomSheet, MacroRingView)
│   │   ├── analytics/ (AnalyticsFragment, ...)
│   │   ├── pro/ (ProFragment)
│   │   ├── guide/ (ExerciseGuideBottomSheet, ExerciseVectorMotionView)
│   │   └── share/ (SharePreviewBottomSheet)
│   └── util/
│       ├── DateTimeFormatHelper.java
│       ├── HapticFeedbackHelper.java
│       ├── LocaleHelper.java
│       ├── PlateCalculator.java
│       ├── PrCalculator.java
│       └── WorkoutTimerController.java
└── res/
    ├── values/strings.xml           # 433 claves sincronizadas
    ├── values-es/strings.xml        # 433 claves sincronizadas
    └── values-en/strings.xml        # 433 claves sincronizadas
```

---

## 4. Compilación, Pruebas e Instalación

### Compilar y ejecutar pruebas unitarias + APK Release firmado
```powershell
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```

El proyecto cuenta con **15 suites de pruebas unitarias (54 pruebas)**, incluyendo **`RoomMigrationTest`**, que valida sobre SQLite real (`sqlite-jdbc`) la cadena completa de migraciones de `gym_core.db` desde `v3` hasta `v9` verificando la preservación de tablas, columnas y registros existentes.

Suites incluidas en `app/src/test/java/com/gymcore/app/`:
- `RoomMigrationTest` · `WeeklyMealPlanTest` · `OfflineFoodMatcherTest` · `FoodPhotoAnalyzerParserTest`
- `BackupManagerTest` · `ReportExportManagerTest` · `ShareLinkCodecTest` · `WorkoutTimerControllerTest`
- `PrCalculatorTest` · `PlateCalculatorTest` · `NutritionCalculatorTest` · `ExerciseCatalogMatcherTest`
- `PresetRoutineLoaderTest` · `EntitlementsManagerTest` · `ExampleUnitTest`

### Despliegue de reglas de Firestore
```powershell
firebase deploy --only firestore:rules
```
Las reglas en `firestore.rules` restringen lectura y escritura en `users/{userId}/{collection}` (`routines`, `sessions`, `set_logs`, `meals`) exclusivamente al usuario autenticado (`request.auth != null && request.auth.uid == userId`).

### Instalación por ADB conservando datos del usuario
```powershell
adb install -r app\build\outputs\apk\release\app-release.apk
```
El flag `-r` actualiza la aplicación manteniendo intacta la base de datos local `gym_core.db` y las preferencias del usuario.

---

## 5. Reglas de Persistencia y Seguridad

1. **`applicationId` inmutable:** Mantener siempre `com.gymcore.app` para garantizar actualizaciones sobre instalaciones existentes sin pérdida de datos.
2. **Firma Release centralizada:** La configuración de firma (`gymcore-key.jks`, alias y contraseñas) se lee desde `local.properties` y nunca debe versionarse en el repositorio.
3. **Migraciones Room estrictamente aditivas:** Toda evolución de `AppDatabase` debe implementarse en `Migrations.java` usando únicamente `ALTER TABLE ... ADD COLUMN` o `CREATE TABLE IF NOT EXISTS`. Está prohibido usar `DROP TABLE` o `fallbackToDestructiveMigration()` en producción.
4. **Aislamiento de datos en la nube:** Ningún usuario puede leer ni escribir documentos fuera de su propio árbol `users/{userId}` en Cloud Firestore.
