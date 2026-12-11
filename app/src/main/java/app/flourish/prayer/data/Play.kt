package app.flourish.prayer.data

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.*
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

class Play(context: Context, updated: (BillingResult, List<Purchase>) -> Unit) {
    private val client = BillingClient.newBuilder(context.applicationContext)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .setListener { result, purchases -> updated(result, purchases.orEmpty()) }
        .build()

    suspend fun connect() {
        if (client.isReady) return
        suspendCancellableCoroutine { continuation ->
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    if (continuation.isActive) {
                        if (result.responseCode == BillingClient.BillingResponseCode.OK) continuation.resume(Unit)
                        else continuation.resumeWithException(IllegalStateException("Google Play Billing is unavailable."))
                    }
                }
                override fun onBillingServiceDisconnected() {
                    if (continuation.isActive) continuation.resumeWithException(IllegalStateException("Google Play disconnected."))
                }
            })
        }
    }

    suspend fun offer(): ProductDetails {
        connect()
        val query = QueryProductDetailsParams.newBuilder().setProductList(listOf(
            QueryProductDetailsParams.Product.newBuilder().setProductId(PRODUCT)
                .setProductType(BillingClient.ProductType.SUBS).build()
        )).build()
        return suspendCancellableCoroutine { c ->
            client.queryProductDetailsAsync(query) { result, products ->
                if (c.isActive) {
                    val item = products.productDetailsList.firstOrNull()
                    if (result.isOk() && item != null && item.baseOffers().isNotEmpty()) c.resume(item)
                    else c.resumeWithException(IllegalStateException("Flourish Supporter is not available in Google Play for this build."))
                }
            }
        }
    }

    suspend fun giftOffers(): Map<String, ProductDetails> {
        connect()
        val query = QueryProductDetailsParams.newBuilder().setProductList(listOf(
            QueryProductDetailsParams.Product.newBuilder().setProductId(SPONSOR_PRODUCT)
                .setProductType(BillingClient.ProductType.INAPP).build(),
            QueryProductDetailsParams.Product.newBuilder().setProductId(SUPPORT_PRODUCT)
                .setProductType(BillingClient.ProductType.INAPP).build()
        )).build()
        return suspendCancellableCoroutine { c ->
            client.queryProductDetailsAsync(query) { result, products ->
                if (c.isActive) {
                    if (result.isOk()) c.resume(products.productDetailsList.associateBy { it.productId })
                    else c.resumeWithException(IllegalStateException("One-time gifts are not available in Google Play for this build."))
                }
            }
        }
    }

    fun purchase(activity: Activity, item: ProductDetails, uid: String, offerToken: String? = null) {
        val token = offerToken ?: requireNotNull(item.baseOffer()?.offerToken)
        val details = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(item).setOfferToken(token).build()
        val obfuscated = MessageDigest.getInstance("SHA-256").digest(uid.toByteArray()).joinToString("") { "%02x".format(it) }
        val result = client.launchBillingFlow(activity, BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(details)).setObfuscatedAccountId(obfuscated).build())
        check(result.isOk()) { "Google Play could not open checkout." }
    }

    fun purchaseGift(activity: Activity, item: ProductDetails, uid: String? = null) {
        val details = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(item).build()
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(details))
        if (uid != null) {
            val obfuscated = MessageDigest.getInstance("SHA-256").digest(uid.toByteArray()).joinToString("") { "%02x".format(it) }
            params.setObfuscatedAccountId(obfuscated)
        }
        val result = client.launchBillingFlow(activity, params.build())
        check(result.isOk()) { "Google Play could not open checkout." }
    }

    suspend fun consume(purchaseToken: String) {
        connect()
        val params = ConsumeParams.newBuilder().setPurchaseToken(purchaseToken).build()
        suspendCancellableCoroutine { c ->
            client.consumeAsync(params) { result, _ ->
                if (c.isActive) {
                    if (result.isOk()) c.resume(Unit)
                    else c.resumeWithException(IllegalStateException("Could not finalize this gift in Google Play."))
                }
            }
        }
    }

    suspend fun owned(): List<Purchase> {
        connect()
        return suspendCancellableCoroutine { c ->
            client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()) { result, purchases ->
                if (c.isActive) {
                    if (result.isOk()) c.resume(purchases)
                    else c.resumeWithException(IllegalStateException("Could not read subscriptions from Google Play."))
                }
            }
        }
    }

    suspend fun ownedGifts(): List<Purchase> {
        connect()
        return suspendCancellableCoroutine { c ->
            client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { result, purchases ->
                if (c.isActive) {
                    if (result.isOk()) c.resume(purchases)
                    else c.resumeWithException(IllegalStateException("Could not read gifts from Google Play."))
                }
            }
        }
    }

    fun close() = client.endConnection()

    companion object {
        const val PRODUCT = "flourish_plus"
        const val SPONSOR_PRODUCT = "flourish_sponsor_month"
        const val SUPPORT_PRODUCT = "flourish_support_gift"
    }
}

internal fun BillingResult.isOk() = responseCode == BillingClient.BillingResponseCode.OK
internal fun ProductDetails.baseOffers(): List<ProductDetails.SubscriptionOfferDetails> =
    subscriptionOfferDetails.orEmpty()
        .filter { it.offerId == null }
        .sortedBy {
            when (it.pricingPhases.pricingPhaseList.lastOrNull()?.billingPeriod) {
                "P1M" -> 0
                "P1Y" -> 1
                else -> 2
            }
        }
internal fun ProductDetails.baseOffer() = baseOffers().firstOrNull()
