package com.gymcore.app.nutrition;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class FoodPhotoAnalyzer {
    public static final String ENDPOINT_BASE =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent";
    public static final int MAX_IMAGE_DIMENSION = 1024;
    public static final int JPEG_QUALITY = 80;
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 35_000;

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    public interface Callback {
        void onSuccess(@NonNull FoodAnalysisResult result);

        void onError(@NonNull FoodAnalysisResult.FoodAnalysisException error);
    }

    public void analyzePhoto(@NonNull Context context, @NonNull Uri imageUri,
                             boolean english, @NonNull Callback callback) {
        Context appContext = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            try {
                String apiKey = GeminiApiKeyStore.getApiKey(appContext);
                if (apiKey.isEmpty()) {
                    postError(callback, new FoodAnalysisResult.FoodAnalysisException(
                            FoodAnalysisResult.ErrorType.MISSING_API_KEY,
                            "Gemini API key is not configured."));
                    return;
                }

                String base64Jpeg = encodeImageToBase64(appContext, imageUri);
                String requestJson = buildRequestBody(base64Jpeg, english);
                String responseBody = executePostRequest(apiKey, requestJson);
                FoodAnalysisResult result = FoodAnalysisResult.fromGeminiResponse(responseBody);
                postSuccess(callback, result);
            } catch (FoodAnalysisResult.FoodAnalysisException exception) {
                postError(callback, exception);
            } catch (Exception exception) {
                postError(callback, new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.SERVER_ERROR,
                        exception.getMessage() == null ? "Unexpected error" : exception.getMessage(),
                        exception));
            }
        });
    }

    private String encodeImageToBase64(Context context, Uri imageUri)
            throws FoodAnalysisResult.FoodAnalysisException {
        Bitmap decoded = null;
        Bitmap scaled = null;
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream stream = context.getContentResolver().openInputStream(imageUri)) {
                if (stream == null) {
                    throw new FoodAnalysisResult.FoodAnalysisException(
                            FoodAnalysisResult.ErrorType.IMAGE_ERROR, "Could not open image stream.");
                }
                BitmapFactory.decodeStream(stream, null, bounds);
            }

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.IMAGE_ERROR, "Invalid image dimensions.");
            }

            BitmapFactory.Options decodeOpts = new BitmapFactory.Options();
            decodeOpts.inSampleSize = calculateInSampleSize(
                    bounds.outWidth, bounds.outHeight, MAX_IMAGE_DIMENSION);

            try (InputStream stream = context.getContentResolver().openInputStream(imageUri)) {
                if (stream == null) {
                    throw new FoodAnalysisResult.FoodAnalysisException(
                            FoodAnalysisResult.ErrorType.IMAGE_ERROR, "Could not open image stream.");
                }
                decoded = BitmapFactory.decodeStream(stream, null, decodeOpts);
            }
            if (decoded == null) {
                throw new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.IMAGE_ERROR, "Could not decode image.");
            }

            Bitmap target = decoded;
            int width = decoded.getWidth();
            int height = decoded.getHeight();
            int maxDim = Math.max(width, height);
            if (maxDim > MAX_IMAGE_DIMENSION) {
                float scale = (float) MAX_IMAGE_DIMENSION / (float) maxDim;
                int targetW = Math.max(1, Math.round(width * scale));
                int targetH = Math.max(1, Math.round(height * scale));
                scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true);
                target = scaled;
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            if (!target.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, baos)) {
                throw new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.IMAGE_ERROR, "Could not compress JPEG.");
            }
            return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
        } catch (FoodAnalysisResult.FoodAnalysisException exception) {
            throw exception;
        } catch (IOException | SecurityException exception) {
            throw new FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.IMAGE_ERROR, exception.getMessage(), exception);
        } finally {
            if (scaled != null && scaled != decoded && !scaled.isRecycled()) {
                scaled.recycle();
            }
            if (decoded != null && !decoded.isRecycled()) {
                decoded.recycle();
            }
        }
    }

    static int calculateInSampleSize(int rawWidth, int rawHeight, int maxDim) {
        int sampleSize = 1;
        int maxSide = Math.max(rawWidth, rawHeight);
        while (maxSide / (sampleSize * 2) >= maxDim) {
            sampleSize *= 2;
        }
        return sampleSize;
    }

    public static String buildRequestBody(String base64Jpeg, boolean english) throws JSONException {
        String prompt = english
                ? "You are a sports nutritionist. Analyze the meal in this photo and estimate realistic total calories and macronutrients (protein, carbs, fat in grams) plus each visible food item. Respond strictly in English. If the image does not clearly depict food or a drink, set isFood to false."
                : "Eres un nutricionista deportivo. Analiza la comida de esta foto y estima de forma realista las calorías totales y macronutrientes (proteínas, carbohidratos y grasas en gramos), además de desglosar cada ingrediente visible. Responde estrictamente en español. Si la imagen no muestra claramente comida o bebida, establece isFood en false.";

        JSONObject textPart = new JSONObject();
        textPart.put("text", prompt);

        JSONObject inlineData = new JSONObject();
        inlineData.put("mime_type", "image/jpeg");
        inlineData.put("data", base64Jpeg);

        JSONObject imagePart = new JSONObject();
        imagePart.put("inline_data", inlineData);

        JSONArray parts = new JSONArray();
        parts.put(textPart);
        parts.put(imagePart);

        JSONObject content = new JSONObject();
        content.put("parts", parts);

        JSONArray contents = new JSONArray();
        contents.put(content);

        JSONObject generationConfig = new JSONObject();
        generationConfig.put("temperature", 0.2);
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", buildResponseSchema());

        JSONObject root = new JSONObject();
        root.put("contents", contents);
        root.put("generationConfig", generationConfig);
        return root.toString();
    }

    private static JSONObject buildResponseSchema() throws JSONException {
        JSONObject itemProperties = new JSONObject();
        itemProperties.put("name", schemaType("STRING"));
        itemProperties.put("portion", schemaType("STRING"));
        itemProperties.put("calories", schemaType("INTEGER"));
        itemProperties.put("proteinGrams", schemaType("NUMBER"));
        itemProperties.put("carbsGrams", schemaType("NUMBER"));
        itemProperties.put("fatGrams", schemaType("NUMBER"));

        JSONObject itemSchema = new JSONObject();
        itemSchema.put("type", "OBJECT");
        itemSchema.put("properties", itemProperties);
        itemSchema.put("required", new JSONArray(new String[]{
                "name", "portion", "calories", "proteinGrams", "carbsGrams", "fatGrams"
        }));

        JSONObject detectedItemsSchema = new JSONObject();
        detectedItemsSchema.put("type", "ARRAY");
        detectedItemsSchema.put("items", itemSchema);

        JSONObject properties = new JSONObject();
        properties.put("isFood", schemaType("BOOLEAN"));
        properties.put("foodName", schemaType("STRING"));
        properties.put("portionDescription", schemaType("STRING"));
        properties.put("calories", schemaType("INTEGER"));
        properties.put("proteinGrams", schemaType("NUMBER"));
        properties.put("carbsGrams", schemaType("NUMBER"));
        properties.put("fatGrams", schemaType("NUMBER"));
        properties.put("detectedItems", detectedItemsSchema);

        JSONObject rootSchema = new JSONObject();
        rootSchema.put("type", "OBJECT");
        rootSchema.put("properties", properties);
        rootSchema.put("required", new JSONArray(new String[]{
                "isFood", "foodName", "portionDescription",
                "calories", "proteinGrams", "carbsGrams", "fatGrams", "detectedItems"
        }));
        return rootSchema;
    }

    private static JSONObject schemaType(String type) throws JSONException {
        JSONObject obj = new JSONObject();
        obj.put("type", type);
        return obj;
    }

    private String executePostRequest(String apiKey, String requestJson)
            throws FoodAnalysisResult.FoodAnalysisException {
        HttpURLConnection connection = null;
        try {
            String fullUrl = ENDPOINT_BASE + "?key=" + URLEncoder.encode(apiKey, "UTF-8");
            connection = (HttpURLConnection) new URL(fullUrl).openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setRequestProperty("Accept", "application/json");

            byte[] payloadBytes = requestJson.getBytes(StandardCharsets.UTF_8);
            connection.setFixedLengthStreamingMode(payloadBytes.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(payloadBytes);
            }

            int statusCode = connection.getResponseCode();
            InputStream responseStream = statusCode >= 200 && statusCode < 300
                    ? connection.getInputStream()
                    : connection.getErrorStream();
            String responseBody = readStream(responseStream);

            if (statusCode >= 200 && statusCode < 300) {
                return responseBody;
            }
            if (statusCode == 401 || statusCode == 403
                    || (statusCode == 400 && responseBody.toLowerCase(Locale.US).contains("api key"))) {
                throw new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.INVALID_API_KEY, responseBody);
            }
            if (statusCode == 429) {
                throw new FoodAnalysisResult.FoodAnalysisException(
                        FoodAnalysisResult.ErrorType.RATE_LIMIT, responseBody);
            }
            throw new FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.SERVER_ERROR,
                    "HTTP " + statusCode + ": " + responseBody);
        } catch (FoodAnalysisResult.FoodAnalysisException exception) {
            throw exception;
        } catch (IOException exception) {
            throw new FoodAnalysisResult.FoodAnalysisException(
                    FoodAnalysisResult.ErrorType.NETWORK_ERROR, exception.getMessage(), exception);
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String readStream(InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString().trim();
    }

    private void postSuccess(Callback callback, FoodAnalysisResult result) {
        mainHandler.post(() -> callback.onSuccess(result));
    }

    private void postError(Callback callback, FoodAnalysisResult.FoodAnalysisException error) {
        mainHandler.post(() -> callback.onError(error));
    }
}
