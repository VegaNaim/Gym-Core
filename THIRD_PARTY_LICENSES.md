# Licencias de Terceros y Avisos de IA — Gym Core

Este documento inventaria los modelos de IA, bibliotecas de terceros y recursos multimedia incluidos o descargados opcionalmente en **Gym Core** (`com.gymcore.app`), junto con sus licencias y condiciones de uso comercial.

---

## 1. Modelos de Inteligencia Artificial On-Device

| Modelo | Ubicación / Distribución | Licencia | Uso comercial y requisitos |
| :--- | :--- | :--- | :--- |
| **Google AIY Vision Classifier Food V1** (`aiy_vision_classifier_food_V1.tflite` + `aiy_food_V1_labelmap.csv`) | Embebido en `app/src/main/assets/models/` (`21.15 MB`) | **Apache License 2.0** | **Permitido** con conservación de aviso de licencia y atribución (incluido en `PrivacyPolicySheet` y `/privacy`). |
| **Gemma 3 1B (INT8)** (`Gemma3-1B-IT_multi-prefill-seq_q8_ekv2048.task`) | Descarga opcional por Wi-Fi desde GitHub Releases (`ai-models-v1`) | **Gemma Terms of Use** (`https://ai.google.dev/gemma/terms`) | **Permitido** sujeto a: (1) incluir el aviso *"Gemma is provided under and subject to the Gemma Terms of Use found at ai.google.dev/gemma/terms"*, (2) respetar la Política de Uso Prohibido de Gemma, y (3) notificar cualquier modificación si se redistribuye. |

---

## 2. Recursos Multimedia de Ejercicios (100 % Propios)

| Recurso | Ubicación | Estado de licencia | Notas |
| :--- | :--- | :--- | :--- |
| **`ExerciseVectorMotionView` + `ExerciseBiomechanicsRenderer` + `BodyMuscleMapView`** | `app/src/main/java/com/gymcore/app/ui/view/` | **Código y arte vectorial 100 % originales del proyecto** | Las 56 demostraciones biomecánicas de ejercicios se renderizan en tiempo real con cinemática inversa de 2 huesos (60 fps, adaptadas a Modo Claro/Oscuro, con pausa/reproducción y zoom). |
| **56 animaciones WebP heredadas de RepDB (`*.webp`)** | *Eliminadas del repositorio* | **No incluidas en el APK/AAB** | Se eliminaron los 56 `.webp` externos de `app/src/main/assets/exercises_media/` y la atribución `credits_repdb_attribution`. Ya no existe ninguna dependencia multimedia de RepDB en Gym Core. |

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
