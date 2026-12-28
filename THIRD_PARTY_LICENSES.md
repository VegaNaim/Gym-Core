# Licencias de Terceros y Avisos de IA — Gym Core

Este documento inventaria los modelos de IA, bibliotecas de terceros y recursos multimedia incluidos o descargados opcionalmente en **Gym Core** (`com.gymcore.app`), junto con sus licencias y condiciones de uso comercial.

---

## 1. Modelos de Inteligencia Artificial On-Device

| Modelo | Ubicación / Distribución | Licencia | Uso comercial y requisitos |
| :--- | :--- | :--- | :--- |
| **Google AIY Vision Classifier Food V1** (`aiy_vision_classifier_food_V1.tflite` + `aiy_food_V1_labelmap.csv`) | Embebido en `app/src/main/assets/models/` (`21.15 MB`) | **Apache License 2.0** | **Permitido** con conservación de aviso de licencia y atribución (incluido en `PrivacyPolicySheet` y `/privacy`). |
| **Gemma 3 1B (INT8)** (`Gemma3-1B-IT_multi-prefill-seq_q8_ekv2048.task`) | Descarga opcional por Wi-Fi desde GitHub Releases (`ai-models-v1`) | **Gemma Terms of Use** (`https://ai.google.dev/gemma/terms`) | **Permitido** sujeto a: (1) incluir el aviso *"Gemma is provided under and subject to the Gemma Terms of Use found at ai.google.dev/gemma/terms"*, (2) respetar la Política de Uso Prohibido de Gemma, y (3) notificar cualquier modificación si se redistribuye. |

---

## 2. Recursos Multimedia de Ejercicios (Auditoría de Pre-Lanzamiento)

| Recurso | Ubicación | Estado de licencia en el repositorio | Acción recomendada antes de monetizar |
| :--- | :--- | :--- | :--- |
| **56 animaciones WebP de ejercicios** (`*.webp`) | `app/src/main/assets/exercises_media/` | **NO VERIFICADA EN REPO.** Commit inicial `76fb61b3` incluye la atribución en UI `Exercise data by RepDB (repdb.co)`, pero **no existe archivo de licencia ni comprobante comercial de RepDB en el repositorio**. | **Verificar términos comerciales vigentes de RepDB (`repdb.co`)** o reemplazar los 56 WebPs por animaciones propias / CC0 antes de monetizar con **Gym Core Pro** (nota: el renderizador vectorial propio `ExerciseVectorMotionView` ya funciona offline como alternativa 100 % propia). |
| **`ExerciseVectorMotionView` + `BodyMuscleMapView`** | `app/src/main/java/com/gymcore/app/ui/view/` | Código original del proyecto | 100 % propiedad del desarrollador. |

---

## 3. Bibliotecas Open-Source (Android / Kotlin)

| Biblioteca | Licencia |
| :--- | :--- |
| **Jetpack Compose, AndroidX Room, Lifecycle, Activity, Security Crypto** | Apache License 2.0 |
| **Kotlin Standard Library & Coroutines** | Apache License 2.0 |
| **Google AI Edge LiteRT (`2.5.0`) & LiteRT-LM (`0.21.0`)** | Apache License 2.0 |
| **Google MediaPipe Tasks GenAI (`0.10.25`)** | Apache License 2.0 |
| **Google ML Kit Image Labeling (`17.0.9`)** | Google APIs Terms of Service / Apache 2.0 |
| **Firebase Android SDK (Auth, Firestore)** | Apache License 2.0 |
| **Google Play Billing Library (`9.2.1`)** | Android Software Development Kit License |
| **MPAndroidChart (`v3.1.0`)** | Apache License 2.0 |
| **Glide (`4.16.0`)** | BSD, part MIT and Apache 2.0 |
| **Lottie Android (`6.4.0`)** | Apache License 2.0 |
| **Guava (`33.3.1-android`)** | Apache License 2.0 |
