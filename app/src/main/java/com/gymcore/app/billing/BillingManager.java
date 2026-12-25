package com.gymcore.app.billing;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

import com.android.billingclient.api.AcknowledgePurchaseParams;
import com.android.billingclient.api.BillingClient;
import com.android.billingclient.api.BillingClientStateListener;
import com.android.billingclient.api.BillingFlowParams;
import com.android.billingclient.api.BillingResult;
import com.android.billingclient.api.PendingPurchasesParams;
import com.android.billingclient.api.ProductDetails;
import com.android.billingclient.api.Purchase;
import com.android.billingclient.api.PurchasesUpdatedListener;
import com.android.billingclient.api.QueryProductDetailsParams;
import com.android.billingclient.api.QueryPurchasesParams;
import com.gymcore.app.BuildConfig;
import com.gymcore.app.R;
import com.gymcore.app.utils.LocaleHelper;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class BillingManager implements PurchasesUpdatedListener {
    private static final String TAG = "BillingManager";
    private static final String PREFERENCES_NAME = "gymcore_billing_secure";
    private static final String KEY_PRO_ENTITLED = "pro_entitled";
    private static final String KEY_DEBUG_PRO = "debug_pro_override";
    private static final List<String> SUBSCRIPTION_IDS =
            Collections.unmodifiableList(Arrays.asList(
                    "gymcore_pro_monthly", "gymcore_pro_yearly"));
    private static volatile BillingManager instance;

    private final Context appContext;
    private final BillingClient billingClient;
    private final SharedPreferences preferences;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final MutableLiveData<Boolean> isProUser = new MutableLiveData<>();
    private final MutableLiveData<String> billingMessage = new MutableLiveData<>();
    private final Map<String, ProductDetails> subscriptionProducts = new HashMap<>();
    private final List<ProductDetailsResponseListener> productDetailsListeners = new ArrayList<>();

    private boolean serviceReady;
    private boolean connectionInProgress;
    private long reconnectDelayMillis = 1_000L;
    public static BillingManager getInstance(@NonNull Context context) {
        BillingManager result = instance;
        if (result == null) {
            synchronized (BillingManager.class) {
                result = instance;
                if (result == null) {
                    result = new BillingManager(context.getApplicationContext());
                    instance = result;
                }
            }
        }
        return result;
    }

    private BillingManager(Context context) {
        this.appContext = context.getApplicationContext();
        preferences = createSecurePreferences(appContext);
        updateProState();
        billingClient = BillingClient.newBuilder(context)
                .setListener(this)
                .enablePendingPurchases(PendingPurchasesParams.newBuilder()
                        .enableOneTimeProducts()
                        .build())
                .build();
        connect();
    }

    private static SharedPreferences createSecurePreferences(Context context) {
        try {
            MasterKey masterKey = new MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build();
            return EncryptedSharedPreferences.create(
                    context,
                    PREFERENCES_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            );
        } catch (GeneralSecurityException | IOException exception) {
            throw new IllegalStateException("Could not initialize encrypted billing storage.", exception);
        }
    }

    public LiveData<Boolean> getIsProUser() {
        return isProUser;
    }

    public LiveData<String> getBillingMessage() {
        return billingMessage;
    }

    public List<String> getSubscriptionIds() {
        return SUBSCRIPTION_IDS;
    }

    public void querySubscriptionProducts(ProductDetailsResponseListener listener) {
        if (listener != null) {
            productDetailsListeners.add(listener);
        }
        if (serviceReady) {
            queryProductDetails();
        } else {
            connect();
        }
    }

    public void launchSubscriptionPurchase(Activity activity, String productId) {
        ProductDetails productDetails = subscriptionProducts.get(productId);
        if (!serviceReady || productDetails == null) {
            publishMessage(str(R.string.billing_plans_unavailable));
            querySubscriptionProducts(null);
            return;
        }
        List<ProductDetails.SubscriptionOfferDetails> offers =
                productDetails.getSubscriptionOfferDetails();
        if (offers == null || offers.isEmpty()) {
            publishMessage(str(R.string.billing_offer_unavailable));
            return;
        }
        BillingFlowParams.ProductDetailsParams productParams =
                BillingFlowParams.ProductDetailsParams.newBuilder()
                        .setProductDetails(productDetails)
                        .setOfferToken(offers.get(0).getOfferToken())
                        .build();
        BillingResult result = billingClient.launchBillingFlow(activity,
                BillingFlowParams.newBuilder()
                        .setProductDetailsParamsList(Collections.singletonList(productParams))
                        .build());
        if (result.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            publishMessage(str(R.string.billing_launch_failed, result.getDebugMessage()));
        }
    }

    public void restorePurchases() {
        if (!serviceReady) {
            publishMessage(str(R.string.billing_restoring));
            connect();
            return;
        }
        queryActiveSubscriptions();
    }

    public void setDebugProOverride(boolean enabled) {
        if (!BuildConfig.DEBUG) {
            throw new IllegalStateException("The Pro preview is available only in debug builds.");
        }
        preferences.edit().putBoolean(KEY_DEBUG_PRO, enabled).apply();
        updateProState();
    }

    public boolean isDebugProOverrideEnabled() {
        return BuildConfig.DEBUG && preferences.getBoolean(KEY_DEBUG_PRO, false);
    }

    private void connect() {
        if (serviceReady || connectionInProgress) {
            return;
        }
        connectionInProgress = true;
        billingClient.startConnection(new BillingClientStateListener() {
            @Override
            public void onBillingSetupFinished(@NonNull BillingResult billingResult) {
                connectionInProgress = false;
                if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                    serviceReady = true;
                    reconnectDelayMillis = 1_000L;
                    queryActiveSubscriptions();
                    if (!productDetailsListeners.isEmpty()) {
                        queryProductDetails();
                    }
                } else {
                    scheduleReconnect();
                    publishMessage(str(R.string.billing_play_unavailable,
                            billingResult.getDebugMessage()));
                }
            }

            @Override
            public void onBillingServiceDisconnected() {
                serviceReady = false;
                connectionInProgress = false;
                scheduleReconnect();
            }
        });
    }

    private void scheduleReconnect() {
        if (connectionInProgress || serviceReady) {
            return;
        }
        long delay = reconnectDelayMillis;
        reconnectDelayMillis = Math.min(reconnectDelayMillis * 2, 60_000L);
        mainHandler.removeCallbacks(reconnectRunnable);
        mainHandler.postDelayed(reconnectRunnable, delay);
    }

    private final Runnable reconnectRunnable = this::connect;

    private void queryActiveSubscriptions() {
        billingClient.queryPurchasesAsync(
                QueryPurchasesParams.newBuilder()
                        .setProductType(BillingClient.ProductType.SUBS)
                        .build(),
                (billingResult, purchases) -> {
                    if (billingResult.getResponseCode() != BillingClient.BillingResponseCode.OK) {
                        Log.w(TAG, "Subscription query failed: " + billingResult.getDebugMessage());
                        return;
                    }
                    processPurchases(purchases);
                });
    }

    private void queryProductDetails() {
        List<QueryProductDetailsParams.Product> products = new ArrayList<>();
        for (String id : SUBSCRIPTION_IDS) {
            products.add(QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(id)
                    .setProductType(BillingClient.ProductType.SUBS)
                    .build());
        }
        QueryProductDetailsParams params = QueryProductDetailsParams.newBuilder()
                .setProductList(products)
                .build();
        billingClient.queryProductDetailsAsync(params, (billingResult, productsResult) -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                subscriptionProducts.clear();
                for (ProductDetails product : productsResult) {
                    subscriptionProducts.put(product.getProductId(), product);
                }
            } else {
                Log.w(TAG, "Product query failed: " + billingResult.getDebugMessage());
            }
            List<ProductDetailsResponseListener> listeners =
                    new ArrayList<>(productDetailsListeners);
            productDetailsListeners.clear();
            for (ProductDetailsResponseListener listener : listeners) {
                listener.onProductDetailsResponse(billingResult,
                        new ArrayList<>(subscriptionProducts.values()));
            }
        });
    }

    @Override
    public void onPurchasesUpdated(@NonNull BillingResult billingResult,
                                   @Nullable List<Purchase> purchases) {
        if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK
                && purchases != null) {
            processPurchases(purchases);
            publishMessage(str(R.string.billing_purchase_verifying));
        } else if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.USER_CANCELED) {
            publishMessage(str(R.string.billing_purchase_canceled));
        } else if (billingResult.getResponseCode() != BillingClient.BillingResponseCode.OK) {
            publishMessage(str(R.string.billing_purchase_failed, billingResult.getDebugMessage()));
        }
    }

    private void processPurchases(List<Purchase> purchases) {
        boolean hasActiveSubscription = false;
        for (Purchase purchase : purchases) {
            if (purchase.getPurchaseState() != Purchase.PurchaseState.PURCHASED
                    || Collections.disjoint(purchase.getProducts(), SUBSCRIPTION_IDS)) {
                continue;
            }
            hasActiveSubscription = true;
            if (purchase.isAcknowledged()) {
                saveProEntitlement(true);
            } else {
                acknowledgePurchase(purchase);
            }
        }
        if (!hasActiveSubscription) {
            saveProEntitlement(false);
        }
    }

    private void acknowledgePurchase(Purchase purchase) {
        AcknowledgePurchaseParams params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.getPurchaseToken())
                .build();
        billingClient.acknowledgePurchase(params, billingResult -> {
            if (billingResult.getResponseCode() == BillingClient.BillingResponseCode.OK) {
                saveProEntitlement(true);
                publishMessage(str(R.string.billing_pro_activated));
            } else {
                Log.e(TAG, "Purchase acknowledgment failed: "
                        + billingResult.getDebugMessage());
                publishMessage(str(R.string.billing_ack_failed));
            }
        });
    }

    private void saveProEntitlement(boolean entitled) {
        preferences.edit().putBoolean(KEY_PRO_ENTITLED, entitled).apply();
        updateProState();
    }

    private void updateProState() {
        boolean entitled = preferences.getBoolean(KEY_PRO_ENTITLED, false)
                || (BuildConfig.DEBUG && preferences.getBoolean(KEY_DEBUG_PRO, false));
        isProUser.postValue(entitled);
    }

    private void publishMessage(String message) {
        billingMessage.postValue(message);
    }

    private String str(int resId, Object... args) {
        Context loc = LocaleHelper.localizedContext(appContext);
        return args.length == 0 ? loc.getString(resId) : loc.getString(resId, args);
    }

    public interface ProductDetailsResponseListener {
        void onProductDetailsResponse(BillingResult billingResult, List<ProductDetails> products);
    }
}
