package com.wannlabs.emma.api

import com.wannlabs.emma.auth.AuthRepository
import com.wannlabs.emma.core.EmmaConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class BillingPlanInfo(
    val id: String,
    val name: String,
    val tagline: String,
    val monthlyUsd: Int,
    val yearlyUsd: Int,
    val pointsPerMonth: Int,
    val badge: String? = null,
    val features: List<String> = emptyList()
) {
    fun priceUsd(interval: String): Int = if (interval == "year") yearlyUsd else monthlyUsd
}

data class CryptoGatewayConfig(
    val enabled: Boolean = true,
    val currencies: List<String> = listOf("BTC", "ETH", "USDT", "USDC", "SOL", "DAI"),
    val minBtcStandard: Double = 20.34
)

data class CryptoPriceEstimate(
    val usd: Double,
    val btc: Double?,
    val rate: Double?,
    val validHours: Int = 24,
    val belowBtcMin: Boolean = false,
    val minBtcStandard: Double = 20.34
)

data class ActiveSubscriptionItem(
    val id: String,
    val plan: String,
    val status: String,
    val provider: String,
    val currentPeriodEnd: String? = null
)

data class CheckoutSessionResult(
    val url: String,
    val invoiceId: String? = null,
    val isPortal: Boolean = false,
    val btcAmount: Double? = null,
    val belowBtcMin: Boolean = false
)

/**
 * Pure JVM-testable helper logic for Wannlabs Stripe + NOWPayments crypto billing.
 */
object WannlabsBillingHelper {
    val DEFAULT_PLANS: List<BillingPlanInfo> = listOf(
        BillingPlanInfo(
            id = "starter",
            name = "Starter",
            tagline = "Everyday private AI & phone assistant",
            monthlyUsd = 19,
            yearlyUsd = 190,
            pointsPerMonth = 300,
            features = listOf("300 AI points / month", "Olvie Voice & Chat", "All Wannlabs apps SSO")
        ),
        BillingPlanInfo(
            id = "pro",
            name = "Pro",
            tagline = "Heavy daily AI, writing & phone automation",
            monthlyUsd = 49,
            yearlyUsd = 490,
            pointsPerMonth = 800,
            features = listOf("800 AI points / month", "Priority fast AI lane", "Olvie Desktop Remote")
        ),
        BillingPlanInfo(
            id = "everything",
            name = "Everything",
            tagline = "Full Wannlabs suite + maximum daily speed",
            monthlyUsd = 59,
            yearlyUsd = 590,
            pointsPerMonth = 1000,
            badge = "Best Value",
            features = listOf("1,000 AI points / month", "All 18 Wannlabs apps", "Priority Olvie Voice + OCR")
        ),
        BillingPlanInfo(
            id = "business",
            name = "Business",
            tagline = "Teams, power builders & high-volume workflows",
            monthlyUsd = 149,
            yearlyUsd = 1490,
            pointsPerMonth = 2500,
            features = listOf("2,500 AI points / month", "Highest throughput lane", "Priority support")
        )
    )

    /**
     * NOWPayments enforces a minimum USD threshold for standard BTC invoices (~$20.34).
     * When the selected plan price is below that threshold and the user picked BTC,
     * omit payCurrency (returns null) so NOWPayments opens its multi-coin selector cleanly
     * instead of failing with a minimum-amount error.
     */
    fun resolvePayCurrencyForCheckout(
        selectedCurrency: String?,
        priceUsd: Int,
        minBtcStandard: Double
    ): String? {
        val clean = selectedCurrency?.trim()?.lowercase()?.takeIf { it.isNotBlank() && it != "any" }
            ?: return null
        if (clean == "btc" && priceUsd.toDouble() < minBtcStandard) {
            return null
        }
        return clean
    }

    fun parseCryptoConfig(jsonText: String): CryptoGatewayConfig {
        val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return CryptoGatewayConfig()
        val enabled = obj.optBoolean("enabled", true)
        val arr = obj.optJSONArray("currencies")
        val currencies = buildList {
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val c = arr.optString(i).trim().uppercase()
                    if (c.isNotBlank()) add(c)
                }
            }
        }.ifEmpty { listOf("BTC", "ETH", "USDT", "USDC", "SOL", "DAI") }
        val minBtc = obj.optDouble("minBtcStandard", 20.34).takeIf { !it.isNaN() && it > 0.0 } ?: 20.34
        return CryptoGatewayConfig(enabled = enabled, currencies = currencies, minBtcStandard = minBtc)
    }

    fun parseCryptoEstimate(jsonText: String, fallbackUsd: Double): CryptoPriceEstimate {
        val obj = runCatching { JSONObject(jsonText) }.getOrNull()
            ?: return CryptoPriceEstimate(usd = fallbackUsd, btc = null, rate = null)
        val btc = if (obj.has("btc") && !obj.isNull("btc")) obj.optDouble("btc").takeIf { !it.isNaN() && it > 0.0 } else null
        val rate = if (obj.has("rate") && !obj.isNull("rate")) obj.optDouble("rate").takeIf { !it.isNaN() && it > 0.0 } else null
        val validHours = obj.optInt("validHours", 24).coerceAtLeast(1)
        val belowMin = obj.optBoolean("belowBtcMin", false)
        val minBtc = obj.optDouble("minBtcStandard", 20.34).takeIf { !it.isNaN() && it > 0.0 } ?: 20.34
        return CryptoPriceEstimate(
            usd = obj.optDouble("usd", fallbackUsd),
            btc = btc,
            rate = rate,
            validHours = validHours,
            belowBtcMin = belowMin,
            minBtcStandard = minBtc
        )
    }

    fun parsePlansCatalog(jsonText: String): List<BillingPlanInfo> {
        val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return DEFAULT_PLANS
        val plansArr = obj.optJSONArray("plans") ?: return DEFAULT_PLANS
        val fallbackById = DEFAULT_PLANS.associateBy { it.id }
        val parsed = mutableListOf<BillingPlanInfo>()
        for (i in 0 until plansArr.length()) {
            val item = plansArr.optJSONObject(i) ?: continue
            val id = item.optString("id").trim().lowercase()
            if (id.isBlank()) continue
            val fb = fallbackById[id]
            val name = item.optString("name").ifBlank { fb?.name ?: id.replaceFirstChar { it.uppercase() } }
            val monthly = item.optInt("monthlyUsd", item.optInt("priceMonthly", fb?.monthlyUsd ?: 0))
            val yearly = item.optInt("yearlyUsd", item.optInt("priceYearly", fb?.yearlyUsd ?: (monthly * 10)))
            val pts = item.optInt("points", item.optInt("monthlyPoints", fb?.pointsPerMonth ?: 300))
            if (monthly <= 0) continue
            parsed.add(
                BillingPlanInfo(
                    id = id,
                    name = name,
                    tagline = item.optString("tagline").ifBlank { fb?.tagline ?: "Wannlabs Olvie subscription" },
                    monthlyUsd = monthly,
                    yearlyUsd = yearly,
                    pointsPerMonth = pts,
                    badge = fb?.badge,
                    features = fb?.features ?: listOf("$pts AI points / month", "Olvie Voice & Chat", "All Wannlabs apps")
                )
            )
        }
        return parsed.ifEmpty { DEFAULT_PLANS }
    }

    fun parseSubscriptions(jsonText: String): List<ActiveSubscriptionItem> {
        val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
        val arr: JSONArray = obj.optJSONArray("subscriptions") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                add(
                    ActiveSubscriptionItem(
                        id = s.optString("id"),
                        plan = s.optString("plan").ifBlank { s.optString("planName", "Wannlabs Plan") },
                        status = s.optString("status", "active"),
                        provider = s.optString("provider", "stripe"),
                        currentPeriodEnd = s.optString("currentPeriodEnd").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
        }
    }
}

/**
 * HTTP client connecting Emma Android directly to Wannlabs' Stripe & NOWPayments Crypto billing APIs
 * on https://build.wannlabs.com/api.
 */
class WannlabsBillingClient(
    private val authRepository: AuthRepository,
    private val httpClient: OkHttpClient
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchPlans(): List<BillingPlanInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${EmmaConfig.API_BASE_URL}/public/wannlabs-plans")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching WannlabsBillingHelper.DEFAULT_PLANS
                WannlabsBillingHelper.parsePlansCatalog(resp.body?.string().orEmpty())
            }
        }.getOrDefault(WannlabsBillingHelper.DEFAULT_PLANS)
    }

    suspend fun fetchCryptoConfig(): CryptoGatewayConfig = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${EmmaConfig.API_BASE_URL}/public/crypto-config")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching CryptoGatewayConfig()
                WannlabsBillingHelper.parseCryptoConfig(resp.body?.string().orEmpty())
            }
        }.getOrDefault(CryptoGatewayConfig())
    }

    suspend fun fetchCryptoEstimate(amountUsd: Int): CryptoPriceEstimate = withContext(Dispatchers.IO) {
        val usdDouble = amountUsd.toDouble()
        runCatching {
            val req = Request.Builder()
                .url("${EmmaConfig.API_BASE_URL}/public/crypto-estimate?amount=$amountUsd")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching CryptoPriceEstimate(usdDouble, null, null)
                WannlabsBillingHelper.parseCryptoEstimate(resp.body?.string().orEmpty(), usdDouble)
            }
        }.getOrDefault(CryptoPriceEstimate(usdDouble, null, null))
    }

    suspend fun fetchActiveSubscriptions(): List<ActiveSubscriptionItem> = withContext(Dispatchers.IO) {
        val token = authRepository.getValidAccessToken() ?: return@withContext emptyList()
        runCatching {
            val req = Request.Builder()
                .url("${EmmaConfig.API_BASE_URL}/account/subscriptions")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                WannlabsBillingHelper.parseSubscriptions(resp.body?.string().orEmpty())
            }
        }.getOrDefault(emptyList())
    }

    suspend fun createStripeCheckout(planId: String, interval: String): Result<CheckoutSessionResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = authRepository.getValidAccessToken()
                    ?: error("Please sign in to your Wannlabs account first.")
                val payload = JSONObject()
                    .put("plan", planId)
                    .put("interval", interval)
                    .toString()
                val req = Request.Builder()
                    .url("${EmmaConfig.API_BASE_URL}/account/checkout")
                    .header("Authorization", "Bearer $token")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    val obj = runCatching { JSONObject(raw) }.getOrNull()
                    if (!resp.isSuccessful) {
                        error(obj?.optString("error")?.takeIf { it.isNotBlank() } ?: "Stripe checkout failed (${resp.code})")
                    }
                    val url = obj?.optString("url").orEmpty()
                    if (url.isBlank()) error("No checkout URL returned by server.")
                    CheckoutSessionResult(
                        url = url,
                        isPortal = obj?.optBoolean("portal", false) == true
                    )
                }
            }
        }

    suspend fun createCryptoCheckout(
        planId: String,
        interval: String,
        selectedCurrency: String?,
        priceUsd: Int,
        minBtcStandard: Double
    ): Result<CheckoutSessionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val token = authRepository.getValidAccessToken()
                ?: error("Please sign in to your Wannlabs account first.")
            val effectiveCurrency = WannlabsBillingHelper.resolvePayCurrencyForCheckout(
                selectedCurrency = selectedCurrency,
                priceUsd = priceUsd,
                minBtcStandard = minBtcStandard
            )
            val bodyJson = JSONObject()
                .put("plan", planId)
                .put("interval", interval)
            if (effectiveCurrency != null) {
                bodyJson.put("payCurrency", effectiveCurrency)
            }
            val req = Request.Builder()
                .url("${EmmaConfig.API_BASE_URL}/account/crypto/checkout")
                .header("Authorization", "Bearer $token")
                .post(bodyJson.toString().toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrNull()
                if (!resp.isSuccessful) {
                    error(obj?.optString("error")?.takeIf { it.isNotBlank() } ?: "Crypto checkout failed (${resp.code})")
                }
                val url = obj?.optString("url").orEmpty()
                if (url.isBlank()) error("No NOWPayments invoice URL returned.")
                CheckoutSessionResult(
                    url = url,
                    invoiceId = obj?.optString("id")?.takeIf { it.isNotBlank() },
                    btcAmount = obj?.optDouble("btcAmount")?.takeIf { !it.isNaN() && it > 0.0 },
                    belowBtcMin = obj?.optBoolean("belowBtcMin", false) == true
                )
            }
        }
    }

    suspend fun openStripeBillingPortal(): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val token = authRepository.getValidAccessToken()
                ?: error("Please sign in to manage billing.")
            val req = Request.Builder()
                .url("${EmmaConfig.API_BASE_URL}/account/billing-portal")
                .header("Authorization", "Bearer $token")
                .post("{}".toRequestBody(jsonMedia))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val obj = runCatching { JSONObject(raw) }.getOrNull()
                if (!resp.isSuccessful) {
                    error(obj?.optString("error")?.takeIf { it.isNotBlank() } ?: "Billing portal unavailable (${resp.code})")
                }
                obj?.optString("url")?.takeIf { it.isNotBlank() }
                    ?: error("No billing portal URL returned.")
            }
        }
    }
}
