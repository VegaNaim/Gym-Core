# Gym Core

**Aplicación Android nativa en Java con arquitectura Offline-First para el seguimiento integral de entrenamiento de fuerza y nutrición diaria.**

- **Paquete (`applicationId`):** `com.gymcore.app`
- **Versión actual:** `2.3` (`versionCode: 5`)
- **Plataforma:** Android 7.0+ (`minSdk 24` · `compileSdk 37` · `targetSdk 37`)
- **Base de datos local:** SQLite vía AndroidX Room (`gym_core.db`, esquema `v8`)

Gym Core está diseñada para operar al 100 % sin conexión a internet: rutinas, sesiones, series, registros históricos y comidas se guardan de forma inmediata en la base de datos local Room y se sincronizan de manera incremental con Firebase Firestore cuando existe conectividad y permisos activos en la cuenta.

---

## Características principales

### Entrenar (`WorkoutFragment` · `WorkoutActivity` · `RestTimerService`)
- **Gestión de rutinas y sesiones libres:** creación, edición rápida del nombre al tocar el título, editor completo de plantilla (añadir, renombrar, quitar y reordenar ejercicios con `↑`/`↓`), borrado lógico preservando el historial de entrenamientos e inicio de **Sesión libre** sin plantilla previa.
- **Sesión activa con cronómetro:** seguimiento de duración total en tiempo real (`HH:mm:ss`) y guardado persistente de la sesión al finalizar.
- **Registro detallado de series:** soporte para cuatro tipos de serie (`SetType`): *Efectiva* (`NORMAL`), *Calentamiento* (`WARMUP`), *Al fallo* (`FAILURE`) y *Drop set* (`DROPSET`), además de notas por serie y comparativa automática frente a la última sesión registrada del mismo ejercicio (`Ant.`).
- **Detección automática de Récords Personales (PRs):** `PrCalculator` evalúa en tiempo real cada serie completada (excluyendo calentamiento) frente al historial del ejercicio en tres métricas: **peso máximo**, **1RM estimado** (fórmula de Epley: `peso × (1 + reps / 30)`) y **volumen de serie** (`peso × reps`), mostrando un banner destacado y respuesta háptica al superar un récord.
- **Temporizador de descanso configurable:** descanso en segundos por ejercicio (entrada numérica de hasta 3 dígitos, `90 s` por defecto, rango `5–600 s`), barra inferior con controles rápidos (`-30s`, `-15s`, `-5s`, `+5s`, `+15s`, `+30s`, pausa/reanudación), selección de tono/alarma/vibración/silencio y ejecución en primer plano mediante `RestTimerService` con notificación persistente y acciones directas (`-15s`, `+15s`, `Saltar`).
- **Reordenamiento y actualización de plantilla:** reordenamiento interactivo mediante arrastrar y soltar (*drag & drop*) de ejercicios y series dentro de la sesión. Si una sesión proviene de una rutina guardada y se modifica su estructura, al finalizar se ofrece elegir entre *Actualizar rutina y finalizar*, *Solo finalizar sesión* o *Cancelar*.
- **Calculadora de discos y unidades globales:** `PlateCalculator` calcula los discos por lado para barras estándar (`20 kg` o `45 lb`) y `UnitConverter` permite alternar globalmente entre `KG` y `LB` conservando el almacenamiento canónico en kilogramos.

### Nutrición (`NutritionFragment` · `NutritionViewModel` · `NutritionCalculator`)
- **Registro diario por comida:** clasificación de alimentos en cuatro momentos del día (`MealType`): *Desayuno*, *Comida*, *Cena* y *Snack*, con alta, edición y eliminación lógica.
- **Navegación por fecha:** cambio rápido entre días anteriores/siguientes, accesos directos *Hoy* / *Ayer* y selector de calendario (`DatePickerDialog`).
- **Metas diarias y seguimiento de macros:** cálculo automático de totales diarios y porcentajes de cumplimiento para calorías, proteínas, carbohidratos y grasas con barras de progreso animadas. Las metas se personalizan por usuario y se almacenan localmente en `SharedPreferences` (valores iniciales por defecto: `2000 kcal`, `150 g` proteínas, `250 g` carbohidratos y `70 g` grasas).

### Análisis (`AnalyticsFragment` · `AnalyticsViewModel`)
- **Volumen total por sesión:** gráfica de barras (`BarChart` de `MPAndroidChart`) que muestra la evolución del volumen efectivo (`kg` o `lb × reps`) por entrenamiento, excluyendo series de calentamiento.
- **Progreso por ejercicio:** tarjetas individuales con gráfica lineal dual (`LineChart` con curvas Bézier) para **Peso máximo** y **1RM estimado**, insignias de mejora (`+Peso`, `+Reps`, `+Series`, `+Volumen`) y tabla comparativa *Anterior vs. Actual* con edición o borrado directo de series históricas.
- **Filtros por periodo:** *Día* y *Semana* disponibles de forma gratuita; *Mes* y *Año* desbloqueados mediante Gym Core Pro (`EntitlementsManager`).

### Pro, Respaldos y Sincronización (`ProFragment` · `AuthActivity` · `BillingManager` · `BackupManager` · `FirebaseSyncManager`)
- **Autenticación de cuentas:** inicio de sesión y registro con correo y contraseña vía **Firebase Authentication** (`SplashActivity` → `AuthActivity` / `MainActivity`).
- **Modelo Freemium / Pro:** gestionado con **Google Play Billing 7.1.1** (`gymcore_pro_monthly` y `gymcore_pro_yearly`), restauración de compras y estado persistido de forma cifrada mediante `EncryptedSharedPreferences` (AES-256). En compilaciones `DEBUG` incluye un interruptor de vista previa para probar funciones Pro localmente.
  - **Gratis:** rutinas, entrenamientos, temporizador, calculadora de discos y nutrición ilimitados, analítica de *Día* y *Semana*, y respaldo inicial en la nube.
  - **Gym Core Pro:** todo lo anterior más analítica histórica de *Mes* y *Año* y sincronización continua en la nube.
- **Sincronización incremental con Cloud Firestore:** `FirebaseSyncManager` sincroniza las colecciones por cuenta `users/{userId}/routines`, `users/{userId}/sessions`, `users/{userId}/set_logs` y `users/{userId}/meals`, resolviendo conflictos por `uuid` y marca de tiempo `updatedAt` (*Last-Write-Wins*; Firestore prevalece en empate exacto) y propagando eliminaciones mediante *tombstones* (`isDeleted`). En cuentas Pro mantiene listeners en tiempo real (`addSnapshotListener`).
- **Respaldos locales portables (`BackupManager`):** exportación e importación mediante *Storage Access Framework* (SAF) en formato **JSON** (`schemaVersion = 1`, con deduplicación por `uuid` y firma lógica) y exportación tabular en **CSV** (`fecha,rutina,ejercicio,serie,tipo_serie,peso_kg,repeticiones,volumen_kg,notas`).

### Sistema Visual (`Theme.GymCore` · `UiHelper` · `BottomNavigationHelper`)
- **Paleta monocromática adaptativa (Claro / Oscuro):** sincronización automática con el tema del sistema (`AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM` en `GymCoreApplication`):
  - **Modo Claro (`res/values/colors.xml`):** fondo `#FAFAFA`, tarjetas `#FFFFFF`, bordes `#E4E4E7`, texto principal `#09090B`.
  - **Modo Oscuro (`res/values-night/colors.xml`):** fondo `#09090B`, tarjetas `#141417`, bordes `#27272A`, texto principal `#FAFAFA`.
- **Navegación fluida con `ViewPager2` + `BottomNavigationView`:** las cuatro secciones principales conviven dentro de `MainActivity` con deslizamiento horizontal, transformación sutil de página, respuesta háptica (`HapticFeedbackConstants.CLOCK_TICK`) y acentos semánticos dinámicos en ícono, etiqueta y píldora activa (`12%` de opacidad con mezcla de color interpolada al deslizar):
  - **Entrenar:** `#2563EB` (claro) / `#38BDF8` (oscuro)
  - **Nutrición:** `#059669` (claro) / `#34D399` (oscuro)
  - **Análisis:** `#7C3AED` (claro) / `#A78BFA` (oscuro)
  - **Pro:** `#D97706` (claro) / `#FBBF24` (oscuro)
- **Integración nativa con Android:** soporte Edge-to-Edge (`EdgeToEdge.enable` + `WindowInsetsControllerCompat` + padding seguro para *display cutout* y teclado), ícono adaptativo vectorial con variante `<monochrome>` para Android 13+, tipografía en tipo oración (`textAllCaps="false"`), micro-animaciones de pulsación/transición (`UiHelper`) y selector vectorial unificado para series completadas (`bg_checkbox_selector.xml`).

---

## Stack Tecnológico y Librerías

| Categoría | Tecnología / Dependencia | Versión / Detalle real |
| :--- | :--- | :--- |
| **Lenguaje** | Java nativo | `JavaVersion.VERSION_11` |
| **Android SDK** | `minSdk` / `targetSdk` / `compileSdk` | `24` / `37` / `37` |
| **Build System** | Gradle Wrapper / Android Gradle Plugin / Google Services | Gradle `9.6.0` · AGP `9.4.1` · Google Services `4.6.0` |
| **Persistencia Local** | AndroidX Room (`room-runtime`, `room-compiler`) | `2.6.1` (`gym_core.db`, esquema `v8`) |
| **Arquitectura** | MVVM (`AndroidViewModel`, `LiveData`, `MediatorLiveData`, `GymRepository`) | `androidx.appcompat:1.6.1` · `activity-ktx:1.8.0` |
| **UI y Navegación** | Material Components, ConstraintLayout, ViewPager2 | `com.google.android.material:material:1.10.0` (tema `Theme.MaterialComponents.DayNight.NoActionBar` con indicador activo estilo M3) · `constraintlayout:2.1.4` · `viewpager2:1.0.0` |
| **Gráficas** | MPAndroidChart (JitPack) | `com.github.PhilJay:MPAndroidChart:v3.1.0` |
| **Backend / Nube** | Firebase BoM (`firebase-auth`, `firebase-firestore`) | BoM `35.3.0` |
| **Pagos y Seguridad** | Google Play Billing · AndroidX Security Crypto | `billing:7.1.1` · `security-crypto:1.1.0-alpha06` |
| **Pruebas** | JUnit 4, org.json, AndroidX Test / Espresso | `junit:4.13.2` · `org.json:20240303` · `ext-junit:1.1.5` · `espresso-core:3.5.1` |

---

## Arquitectura del Proyecto y Estructura de Carpetas

### Flujo de datos Offline-First

```text
+-------------------------------------------------------------------+
|  UI Layer                                                         |
|  MainActivity (ViewPager2 + BottomNavigationView)                 |
|   ├── WorkoutFragment    ├── NutritionFragment                    |
|   ├── AnalyticsFragment  └── ProFragment                          |
|  WorkoutActivity · AuthActivity · SplashActivity                  |
+-------------------------------+-----------------------------------+
                                | observa LiveData / envía acciones
                                v
+-------------------------------------------------------------------+
|  ViewModel Layer (AndroidViewModel)                               |
|  MainViewModel · WorkoutViewModel · NutritionViewModel ·          |
|  AnalyticsViewModel                                               |
+-------------------------------+-----------------------------------+
                                | delega operaciones
                                v
+-------------------------------------------------------------------+
|  Repository Layer                                                 |
|  GymRepository (orquestación, analítica, metas y respaldos)       |
+---------------+-------------------------------+-------------------+
                | lecturas/escrituras           | dispara syncAll()
                | en ExecutorService (4 hilos)  | al finalizar cambios
                v                               v
+-------------------------------+   +-------------------------------+
|  Room / SQLite (Fuente única  |   |  FirebaseSyncManager          |
|  de verdad local)             |<->|  Merge bidireccional por      |
|  AppDatabase (gym_core.db v8) |   |  uuid + updatedAt + tombstones|
|   • RoutineDao                |   |  + SnapshotListeners (Pro)    |
|   • WorkoutSessionDao         |   +---------------+---------------+
|   • SetLogDao                 |                   |
|   • MealLogDao                |                   v
+-------------------------------+   +-------------------------------+
                                    |  Cloud Firestore              |
                                    |  users/{uid}/routines         |
                                    |  users/{uid}/sessions         |
                                    |  users/{uid}/set_logs         |
                                    |  users/{uid}/meals            |
                                    +-------------------------------+
```

1. **Lectura reactiva local:** las pantallas observan `LiveData` expuestos por los `ViewModel`, respaldados directamente por los DAOs de Room (`RoutineDao`, `WorkoutSessionDao`, `SetLogDao`, `MealLogDao`). La UI responde instantáneamente sin esperar a la red.
2. **Escritura local garantizada:** las mutaciones se ejecutan en `AppDatabase.databaseWriteExecutor` (pool de 4 hilos) asignando `uuid`, `updatedAt = System.currentTimeMillis()`, `isSynced = false` y `isDeleted` para borrados lógicos.
3. **Sincronización en segundo plano:** `FirebaseSyncManager` se invoca al reanudar `MainActivity`, al crear/modificar/eliminar rutinas o comidas, al importar respaldos y al terminar una sesión. Si la cuenta es **Pro**, además mantiene listeners en tiempo real (`addSnapshotListener`) sobre las 4 colecciones de Firestore; si es **Gratis**, ejecuta únicamente el respaldo inicial en la nube.
4. **Aislamiento multiusuario:** la base local `gym_core.db` se asigna a la primera cuenta de Firebase que inicia sesión en el dispositivo; cuentas posteriores reciben su propio archivo de base de datos (`gym_core_<uid>.db`).

### Estructura de carpetas

```text
Gym Core/
├── app/
│   ├── build.gradle                     # Configuración Android, versión, firma y dependencias
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml      # Activities, permisos y RestTimerService (FGS)
│       │   ├── java/com/gymcore/app/
│       │   │   ├── GymCoreApplication.java          # Tema del sistema (MODE_NIGHT_FOLLOW_SYSTEM)
│       │   │   ├── SplashActivity.java              # Redirección inicial según sesión Firebase
│       │   │   ├── AuthActivity.java                # Login y registro Email/Password
│       │   │   ├── MainActivity.java                # Contenedor ViewPager2 + BottomNavigationView
│       │   │   ├── WorkoutActivity.java             # Sesión activa, PRs, drag & drop, descanso
│       │   │   ├── AnalyticsActivity.java           # Host standalone de AnalyticsFragment
│       │   │   ├── NutritionActivity.java           # Host standalone de NutritionFragment
│       │   │   ├── ProUpgradeActivity.java          # Host standalone de ProFragment
│       │   │   ├── MainViewModel.java               # Estado reactivo de rutinas
│       │   │   ├── WorkoutViewModel.java            # Gestión de sesión activa y series
│       │   │   ├── NutritionViewModel.java          # Estado de fecha, comidas y metas
│       │   │   ├── AnalyticsViewModel.java          # Estado de periodos y analítica
│       │   │   ├── billing/
│       │   │   │   ├── BillingManager.java          # Google Play Billing + EncryptedSharedPreferences
│       │   │   │   └── EntitlementsManager.java     # Matriz de acceso Gratis vs. Pro
│       │   │   ├── data/
│       │   │   │   ├── local/                       # AppDatabase, Migrations, DAOs, Entities,
│       │   │   │   │                                # MealType y SetType
│       │   │   │   └── repository/
│       │   │   │       ├── GymRepository.java       # Repositorio principal Offline-First
│       │   │   │       └── FirebaseSyncManager.java # Sincronización bidireccional Firestore
│       │   │   ├── database/
│       │   │   │   └── GymCoreDbHelper.java         # Facade síncrona sobre AppDatabase
│       │   │   ├── models/                          # POJOs de dominio (Routine, SetLog,
│       │   │   │                                    # AnalyticsData, ExerciseProgress,
│       │   │   │                                    # NutritionGoals, PeriodStats)
│       │   │   ├── service/
│       │   │   │   └── RestTimerService.java        # Foreground Service del temporizador de descanso
│       │   │   ├── ui/                              # MainPagerAdapter y 4 Fragments principales
│       │   │   │                                    # (Workout, Nutrition, Analytics, Pro)
│       │   │   ├── util/                            # BackupManager, NutritionCalculator,
│       │   │   │                                    # PlateCalculator, PrCalculator
│       │   │   ├── utils/                           # BottomNavigationHelper, UiHelper,
│       │   │   │                                    # UnitConverter, HapticFeedbackHelper
│       │   │   └── views/
│       │   │       └── ProgressChartView.java       # Vista personalizada auxiliar de progreso
│       │   └── res/
│       │       ├── anim/                            # Transiciones deslizantes de Activities
│       │       ├── color/ y color-night/            # Selectores de color de navegación Claro/Oscuro
│       │       ├── drawable/                        # Tarjetas, inputs, diálogos, checkbox, íconos vectoriales
│       │       ├── layout/                          # Layouts de Activities, Fragments y Toast
│       │       ├── menu/                            # bottom_navigation_menu.xml (4 pestañas)
│       │       ├── mipmap-*/                        # Ícono adaptativo vectorial + densidades + monochrome
│       │       ├── values/                          # colors.xml y themes.xml (Modo Claro)
│       │       ├── values-night/                    # colors.xml y themes.xml (Modo Oscuro)
│       │       └── xml/                             # backup_rules.xml y data_extraction_rules.xml
│       └── test/java/com/gymcore/app/               # Pruebas unitarias JUnit (6 suites / 16 tests)
├── gradle/
│   ├── libs.versions.toml                           # Catálogo centralizado de versiones
│   └── wrapper/gradle-wrapper.properties            # Gradle 9.6.0
├── build.gradle / settings.gradle / gradle.properties
├── firebase.json / firestore.rules                  # Configuración y reglas de seguridad Firestore
└── FIREBASE_SETUP.md                                # Guía rápida de proyecto Firebase
```

---

## Configuración del Entorno, Compilación e Instalación

### Requisitos previos
1. **JDK:** Java 17 o superior recomendado para ejecutar Gradle `9.6.0` / AGP `9.4.1` (el código se compila con compatibilidad Java 11).
2. **Android SDK:** Android Studio reciente o Android Command-Line Tools con **Platform SDK 37** instalado y `sdk.dir` configurado en `local.properties`.
3. **Configuración de Firebase (`app/google-services.json`):**
   - Crea o selecciona un proyecto en Firebase y registra la app Android con paquete `com.gymcore.app`.
   - Descarga `google-services.json` y colócalo en `app/google-services.json` (excluido en `.gitignore`).
   - Habilita el proveedor **Email/Password** en Firebase Authentication y crea una base **Cloud Firestore**.
   - Despliega las reglas de seguridad con Firebase CLI:
     ```powershell
     firebase deploy --only firestore:rules
     ```
     > **Nota:** `firestore.rules` permite por defecto las colecciones `routines`, `sessions` y `set_logs` bajo `users/{userId}/{collection}/{documentId}`. Dado que `FirebaseSyncManager` también sincroniza `meals`, añade `'meals'` a la lista de colecciones permitidas en Firestore si deseas habilitar el respaldo remoto del registro de nutrición.
4. **Firma de Release (`local.properties`):**
   - `app/build.gradle` lee las credenciales del keystore desde `local.properties` (ignorado por Git). Agrega las siguientes claves apuntando a tu archivo `.jks`:
     ```properties
     RELEASE_STORE_FILE=ruta/a/gymcore-key.jks
     RELEASE_STORE_PASSWORD=tu_store_password
     RELEASE_KEY_ALIAS=tu_key_alias
     RELEASE_KEY_PASSWORD=tu_key_password
     ```
   - Si no se define `RELEASE_STORE_FILE`, `assembleRelease` compilará un APK sin firmar.

### Comandos de pruebas, compilación e instalación (Windows PowerShell)

1. **Ejecutar pruebas unitarias** (`EntitlementsManagerTest`, `BackupManagerTest`, `NutritionCalculatorTest`, `PlateCalculatorTest`, `PrCalculatorTest`, `ExampleUnitTest`):
   ```powershell
   .\gradlew.bat testDebugUnitTest
   ```

2. **Compilar el APK de lanzamiento (Release):**
   ```powershell
   .\gradlew.bat assembleRelease --no-daemon
   ```
   El APK resultante se genera en:
   ```text
   app\build\outputs\apk\release\app-release.apk
   ```

3. **Ejecutar pruebas y generar Release en un solo paso:**
   ```powershell
   .\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
   ```

4. **Instalar vía ADB conservando datos locales y sesión activa:**
   ```powershell
   adb install -r app\build\outputs\apk\release\app-release.apk
   ```
   El flag `-r` realiza una actualización *in-place* preservando `gym_core.db`, preferencias de unidades, metas nutricionales y sesión autenticada (requiere que el APK esté firmado con la misma llave de release que la versión instalada).

---

## Reglas de Persistencia y Migración

Para garantizar que ninguna actualización de Gym Core provoque pérdida del historial de entrenamientos ni de nutrición del usuario, el proyecto aplica de forma estricta las siguientes reglas:

1. **`applicationId` inmutable:** mantener siempre `applicationId "com.gymcore.app"` en `app/build.gradle`. Modificarlo genera una aplicación distinta en Android y deja inaccesible la base de datos previa.
2. **Llave de firma única:** todas las compilaciones de producción deben firmarse con el mismo keystore (`RELEASE_STORE_FILE` / `RELEASE_KEY_ALIAS`) para permitir actualizaciones directas con `adb install -r` o distribución sin desinstalación previa.
3. **Migraciones Room incrementales sin `DROP TABLE`:** `AppDatabase` no utiliza `fallbackToDestructiveMigration()`. Toda evolución del esquema se implementa mediante clases `Migration` explícitas en `com.gymcore.app.data.local.Migrations` usando únicamente sentencias no destructivas (`ALTER TABLE`, `CREATE TABLE IF NOT EXISTS`, índices únicos sobre `uuid` y relleno de referencias):

| Migración | Cambio aplicado sin pérdida de datos |
| :--- | :--- |
| `MIGRATION_3_4` | Añade `uuid`, `updatedAt`, `isSynced` e `isDeleted` + índices únicos en `routines`, `sessions` y `set_logs`, generando UUID v4 para registros existentes. |
| `MIGRATION_4_5` | Añade relaciones portables `routine_uuid` (en `sessions`) y `session_uuid` (en `set_logs`) poblando los valores desde las llaves locales existentes. |
| `MIGRATION_5_6` | Añade la columna `set_type` en `set_logs` con valor por defecto `'NORMAL'`. |
| `MIGRATION_6_7` | Añade la columna `notes` en `set_logs` con valor por defecto `''`. |
| `MIGRATION_7_8` | Crea la tabla `meal_logs` y su índice único `index_meal_logs_uuid` para el módulo de nutrición. |

4. **Borrado lógico (*Soft Delete*):** las tablas `routines`, `sessions`, `set_logs` y `meal_logs` marcan eliminaciones con `isDeleted = 1` y actualizan `updatedAt`, protegiendo la integridad histórica y permitiendo propagar eliminaciones de forma segura al sincronizar con Cloud Firestore o restaurar respaldos JSON.
