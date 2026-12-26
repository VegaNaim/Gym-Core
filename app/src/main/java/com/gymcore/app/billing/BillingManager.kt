package com.gymcore.app.billing

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.gymcore.app.BuildConfig
import com.gymcore.app.R
import com.gymcore.app.utils.LocaleHelper
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.Collections
import kotlin.math.min

class BillingManager private constructor(context: Context) : PurchasesUpdatedListener {

    fun interface ProductDetailsResponseListener {
        fun onProductDetailsResponse(billingResult: BillingResult, products: List<ProductDetails>)
    }

    private val appContext: Context = context.applicationContext
    private val preferences: SharedPreferences = createSecurePreferences(appContext)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _isProUser = MutableLiveData<Boolean>()
    private val _billingMessage = MutableLiveData<String>()
    private val subscriptionProducts = HashMap<String, ProductDetails>()
    private val productDetailsListeners = mutableListOf<ProductDetailsResponseListener>()
    private val billingClient: BillingClient

    private var serviceReady = false
    private var connectionInProgress = false
    private var reconnectDelayMillis = 1_000L

    private val reconnectRunnable = Runnable { connect() }

    init {
        updateProState()
        billingClient = BillingClient.newBuilder(appContext)
            .setListener(this)
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
            )
            .enableAutoServiceReconnection()
            .build()
        connect()
    }

    val isProUser: LiveData<Boolean>
        get() = _isProUser

    val billingMessage: LiveData<String>
        get() = _billingMessage

    val subscriptionIds: List<String>
        get() = SUBSCRIPTION_IDS

    fun querySubscriptionProducts(listener: ProductDetailsResponseListener?) {
        if (listener != null) {
            productDetailsListeners.add(listener)
        }
        if (serviceReady) {
            queryProductDetails()
        } else {
            connect()
        }
    }

    fun launchSubscriptionPurchase(activity: Activity, productId: String) {
        val productDetails = subscriptionProducts[productId]
        if (!serviceReady || productDetails == null) {
            publishMessage(str(R.string.billing_plans_unavailable))
            querySubscriptionProducts(null)
            return
        }
        val offers = productDetails.subscriptionOfferDetails
        if (offers.isNullOrEmpty()) {
            publishMessage(str(R.string.billing_offer_unavailable))
            return
        }
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(productDetails)
            .setOfferToken(offers[0].offerToken)
            .build()
        val result = billingClient.launchBillingFlow(
            activity,
            BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(productParams))
                .build()
        )
        if (result.responseCode != BillingClient.BillingResponseCode.OK) {
            publishMessage(str(R.string.billing_launch_failed, result.debugMessage))
        }
    }

    fun restorePurchases() {
        if (!serviceReady) {
            publishMessage(str(R.string.billing_restoring))
            connect()
            return
        }
        queryActiveSubscriptions()
    }

    fun setDebugProOverride(enabled: Boolean) {
        if (!BuildConfig.DEBUG) {
            throw IllegalStateException("The Pro preview is available only in debug builds.")
        }
        preferences.edit().putBoolean(KEY_DEBUG_PRO, enabled).apply()
        updateProState()
    }

    val isDebugProOverrideEnabled: Boolean
        get() = BuildConfig.DEBUG && preferences.getBoolean(KEY_DEBUG_PRO, false)

    private fun connect() {
        if (serviceReady || connectionInProgress) return
        connectionInProgress = true
        billingClient.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(billingResult: BillingResult) {
                connectionInProgress = false
                if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                    serviceReady = true
                    reconnectDelayMillis = 1_000L
                    queryActiveSubscriptions()
                    if (productDetailsListeners.isNotEmpty()) {
                        queryProductDetails()
                    }
                } else {
                    scheduleReconnect()
                    publishMessage(str(R.string.billing_play_unavailable, billingResult.debugMessage))
                }
            }

            override fun onBillingServiceDisconnected() {
                serviceReady = false
                connectionInProgress = false
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (connectionInProgress || serviceReady) return
        val delay = reconnectDelayMillis
        reconnectDelayMillis = min(reconnectDelayMillis * 2, 60_000L)
        mainHandler.removeCallbacks(reconnectRunnable)
        mainHandler.postDelayed(reconnectRunnable, delay)
    }

    private fun queryActiveSubscriptions() {
        billingClient.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        ) { billingResult, purchases ->
            if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                Log.w(TAG, "Subscription query failed: ${billingResult.debugMessage}")
                return@queryPurchasesAsync
            }
            processPurchases(purchases)
        }
    }

    private fun queryProductDetails() {
        val products = SUBSCRIPTION_IDS.map { id ->
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(id)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(products)
            .build()
        billingClient.queryProductDetailsAsync(params) { billingResult, queryProductDetailsResult ->
            val productsResult = queryProductDetailsResult.productDetailsList
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                subscriptionProducts.clear()
                for (product in productsResult) {
                    subscriptionProducts[product.productId] = product
                }
                val unfetched = queryProductDetailsResult.unfetchedProductList
                if (unfetched.isNotEmpty()) {
                    Log.w(TAG, "Unfetched subscription products: ${unfetched.size}")
                }
            } else {
                Log.w(TAG, "Product query failed: ${billingResult.debugMessage}")
            }
            val listeners = ArrayList(productDetailsListeners)
            productDetailsListeners.clear()
            for (listener in listeners) {
                listener.onProductDetailsResponse(billingResult, ArrayList(subscriptionProducts.values))
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: List<Purchase>?) {
        when {
            billingResult.responseCode == BillingClient.BillingResponseCode.OK && purchases != null -> {
                processPurchases(purchases)
                publishMessage(str(R.string.billing_purchase_verifying))
            }
            billingResult.responseCode == BillingClient.BillingResponseCode.USER_CANCELED -> {
                publishMessage(str(R.string.billing_purchase_canceled))
            }
            billingResult.responseCode != BillingClient.BillingResponseCode.OK -> {
                publishMessage(str(R.string.billing_purchase_failed, billingResult.debugMessage))
            }
        }
    }

    private fun processPurchases(purchases: List<Purchase>) {
        var hasActiveSubscription = false
        for (purchase in purchases) {
            if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED ||
                Collections.disjoint(purchase.products, SUBSCRIPTION_IDS)
            ) {
                continue
            }
            hasActiveSubscription = true
            if (purchase.isAcknowledged) {
                saveProEntitlement(true)
            } else {
                acknowledgePurchase(purchase)
            }
        }
        if (!hasActiveSubscription) {
            saveProEntitlement(false)
        }
    }

    private fun acknowledgePurchase(purchase: Purchase) {
        val params = AcknowledgePurchaseParams.newBuilder()
            .setPurchaseToken(purchase.purchaseToken)
            .build()
        billingClient.acknowledgePurchase(params) { billingResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                saveProEntitlement(true)
                publishMessage(str(R.string.billing_pro_activated))
            } else {
                Log.e(TAG, "Purchase acknowledgment failed: ${billingResult.debugMessage}")
                publishMessage(str(R.string.billing_ack_failed))
            }
        }
    }

    private fun saveProEntitlement(entitled: Boolean) {
        preferences.edit().putBoolean(KEY_PRO_ENTITLED, entitled).apply()
        updateProState()
    }

    private fun updateProState() {
        val entitled = preferences.getBoolean(KEY_PRO_ENTITLED, false) ||
            (BuildConfig.DEBUG && preferences.getBoolean(KEY_DEBUG_PRO, false))
        _isProUser.postValue(entitled)
    }

    private fun publishMessage(message: String) {
        _billingMessage.postValue(message)
    }

    private fun str(resId: Int, vararg args: Any): String {
        val loc = LocaleHelper.localizedContext(appContext)
        return if (args.isEmpty()) loc.getString(resId) else loc.getString(resId, *args)
    }

    companion object {
        private const val TAG = "BillingManager"
        private const val PREFERENCES_NAME = "gymcore_billing_secure"
        private const val KEY_PRO_ENTITLED = "pro_entitled"
        private const val KEY_DEBUG_PRO = "debug_pro_override"
        private val SUBSCRIPTION_IDS: List<String> = listOf(
            "gymcore_pro_monthly",
            "gymcore_pro_yearly"
        )

        @Volatile
        private var instance: BillingManager? = null

        @JvmStatic
        fun getInstance(context: Context): BillingManager =
            instance ?: synchronized(this) {
                instance ?: BillingManager(context.applicationContext).also { instance = it }
            }

        private fun createSecurePreferences(context: Context): SharedPreferences = try {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                PREFERENCES_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (exception: GeneralSecurityException) {
            throw IllegalStateException("Could not initialize encrypted billing storage.", exception)
        } catch (exception: IOException) {
            throw IllegalStateException("Could not initialize encrypted billing storage.", exception)
        }
    }
}
