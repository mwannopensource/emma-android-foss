package com.wannlabs.emma.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.CurrencyBitcoin
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.api.ActiveSubscriptionItem
import com.wannlabs.emma.api.BillingPlanInfo
import com.wannlabs.emma.api.CryptoGatewayConfig
import com.wannlabs.emma.api.CryptoPriceEstimate
import com.wannlabs.emma.api.WannlabsBillingClient
import com.wannlabs.emma.api.WannlabsBillingHelper
import com.wannlabs.emma.core.AccountSnapshot
import com.wannlabs.emma.ui.theme.EmmaColors
import kotlinx.coroutines.launch
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubscriptionScreen(
    signedIn: Boolean,
    userEmail: String,
    account: AccountSnapshot,
    billingClient: WannlabsBillingClient,
    onRequestSignIn: () -> Unit,
    onRefreshAccount: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var plans by remember { mutableStateOf(WannlabsBillingHelper.DEFAULT_PLANS) }
    var cryptoCfg by remember { mutableStateOf(CryptoGatewayConfig()) }
    var activeSubs by remember { mutableStateOf<List<ActiveSubscriptionItem>>(emptyList()) }
    var selectedPlanId by remember { mutableStateOf("everything") }
    var interval by remember { mutableStateOf("month") } // "month" or "year"
    var selectedCoin by remember { mutableStateOf("BTC") }
    var estimate by remember { mutableStateOf<CryptoPriceEstimate?>(null) }
    var busyMethod by remember { mutableStateOf<String?>(null) } // "stripe", "crypto", "portal"
    var errorText by remember { mutableStateOf<String?>(null) }

    val selectedPlan = remember(plans, selectedPlanId) {
        plans.firstOrNull { it.id == selectedPlanId } ?: plans.first()
    }
    val activePriceUsd = selectedPlan.priceUsd(interval)

    LaunchedEffect(signedIn) {
        plans = billingClient.fetchPlans()
        cryptoCfg = billingClient.fetchCryptoConfig()
        if (signedIn) {
            activeSubs = billingClient.fetchActiveSubscriptions()
        }
    }

    LaunchedEffect(activePriceUsd) {
        estimate = billingClient.fetchCryptoEstimate(activePriceUsd)
    }

    fun launchExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure {
            Toast.makeText(context, "Couldn't open checkout page in browser.", Toast.LENGTH_LONG).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(EmmaColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(EmmaColors.Surface)
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = EmmaColors.TextPrimary)
            }
            Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                Text("Subscribe to Olvie", color = EmmaColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                Text("Pay with Stripe Card or NOWPayments Crypto", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
            }
            if (signedIn) {
                IconButton(onClick = {
                    onRefreshAccount()
                    scope.launch { activeSubs = billingClient.fetchActiveSubscriptions() }
                    Toast.makeText(context, "Refreshing subscription status…", Toast.LENGTH_SHORT).show()
                }) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh status", tint = EmmaColors.Teal)
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Current account / active subscription card
            if (signedIn) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = EmmaColors.Surface,
                    border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(userEmail.ifBlank { "Signed in to Wannlabs" }, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        val planSummary = when {
                            account.unlimited -> "Unlimited Plan Active"
                            account.points != null -> "${account.points} AI Points · Lane: ${account.emmaLane}"
                            else -> "Free Tier · Upgrade below for full AI & Voice"
                        }
                        Text(planSummary, color = EmmaColors.Teal, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        activeSubs.firstOrNull()?.let { sub ->
                            Text(
                                text = "Active: ${sub.plan} (${sub.status}) via ${sub.provider.uppercase(Locale.US)}",
                                color = EmmaColors.Amber,
                                fontSize = 12.sp
                            )
                        }
                        if (activeSubs.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            OutlinedButton(
                                onClick = {
                                    if (busyMethod != null) return@OutlinedButton
                                    busyMethod = "portal"
                                    errorText = null
                                    scope.launch {
                                        billingClient.openStripeBillingPortal().fold(
                                            onSuccess = { url -> launchExternalUrl(url) },
                                            onFailure = { e -> errorText = e.message }
                                        )
                                        busyMethod = null
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                border = BorderStroke(1.dp, EmmaColors.Border),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, null, tint = EmmaColors.TextPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Manage / Cancel Billing (Stripe Portal)", color = EmmaColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                    }
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = EmmaColors.SurfaceElevated,
                    border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Sign in to activate your plan", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                        Text(
                            text = "Browse plans below. When you're ready to subscribe with Stripe or Crypto, sign in or create your free Wannlabs account in seconds.",
                            color = EmmaColors.TextSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                        Button(
                            onClick = onRequestSignIn,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Sign In / Create Account", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                    }
                }
            }

            // Monthly vs Yearly toggle
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("month" to "Monthly", "year" to "Yearly (2 Months Free)").forEach { (key, label) ->
                    val sel = interval == key
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (sel) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.Surface,
                        border = BorderStroke(1.dp, if (sel) EmmaColors.Orange else EmmaColors.BorderSubtle),
                        onClick = { interval = key },
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 6.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (sel) EmmaColors.Amber else EmmaColors.TextSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Plan Cards
            plans.forEach { plan ->
                val selected = plan.id == selectedPlan.id
                val price = plan.priceUsd(interval)
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (selected) EmmaColors.SurfaceElevated else EmmaColors.Surface,
                    border = BorderStroke(if (selected) 1.6.dp else 1.dp, if (selected) EmmaColors.Orange else EmmaColors.BorderSubtle),
                    onClick = { selectedPlanId = plan.id },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(plan.name, color = EmmaColors.TextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                            if (!plan.badge.isNullOrBlank()) {
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = EmmaColors.Orange.copy(alpha = 0.22f)
                                ) {
                                    Text(
                                        text = plan.badge,
                                        color = EmmaColors.Amber,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "$$price/${if (interval == "year") "yr" else "mo"}",
                                color = if (selected) EmmaColors.Amber else EmmaColors.TextPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp
                            )
                        }
                        Text(plan.tagline, color = EmmaColors.TextSecondary, fontSize = 12.5.sp)
                        Spacer(Modifier.height(2.dp))
                        plan.features.forEach { feat ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = EmmaColors.Teal, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(feat, color = EmmaColors.TextPrimary, fontSize = 12.5.sp)
                            }
                        }
                    }
                }
            }

            // Payment Actions Card (Stripe + NOWPayments Crypto)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = EmmaColors.Surface,
                border = BorderStroke(1.dp, EmmaColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Selected: ${selectedPlan.name} · $$activePriceUsd/${if (interval == "year") "yr" else "mo"}",
                            color = EmmaColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        estimate?.btc?.let { btcAmt ->
                            Text(
                                text = String.format(Locale.US, "≈ %.5f BTC", btcAmt),
                                color = EmmaColors.Amber,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // 1. Pay with Card (Stripe)
                    Button(
                        onClick = {
                            if (!signedIn) {
                                onRequestSignIn()
                                return@Button
                            }
                            if (busyMethod != null) return@Button
                            busyMethod = "stripe"
                            errorText = null
                            scope.launch {
                                billingClient.createStripeCheckout(selectedPlan.id, interval).fold(
                                    onSuccess = { res -> launchExternalUrl(res.url) },
                                    onFailure = { e -> errorText = e.message }
                                )
                                busyMethod = null
                            }
                        },
                        enabled = busyMethod == null,
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (busyMethod == "stripe") {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = EmmaColors.OnAccent)
                        } else {
                            Icon(Icons.Rounded.CreditCard, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (signedIn) "Subscribe with Card (Stripe)" else "Sign In to Pay with Stripe",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 1
                            )
                        }
                    }

                    // 2. Pay with Crypto (NOWPayments)
                    if (cryptoCfg.enabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Or pay privately with Crypto (NOWPayments)",
                                color = EmmaColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                cryptoCfg.currencies.forEach { coin ->
                                    val isSel = selectedCoin.equals(coin, ignoreCase = true)
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (isSel) EmmaColors.Teal.copy(alpha = 0.22f) else EmmaColors.SurfaceElevated,
                                        border = BorderStroke(1.dp, if (isSel) EmmaColors.Teal else EmmaColors.BorderSubtle),
                                        onClick = { selectedCoin = coin }
                                    ) {
                                        Text(
                                            text = coin,
                                            color = if (isSel) EmmaColors.Teal else EmmaColors.TextSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            }

                            val btcBelowMin = selectedCoin.equals("BTC", ignoreCase = true) &&
                                activePriceUsd.toDouble() < cryptoCfg.minBtcStandard
                            if (btcBelowMin) {
                                Text(
                                    text = "Note: Starter monthly ($19) is slightly below the BTC network minimum (~$${String.format(Locale.US, "%.2f", cryptoCfg.minBtcStandard)}). NOWPayments will let you pick USDT, USDC, SOL, ETH, or DAI seamlessly, or switch to Yearly for direct BTC.",
                                    color = EmmaColors.Amber,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    if (!signedIn) {
                                        onRequestSignIn()
                                        return@OutlinedButton
                                    }
                                    if (busyMethod != null) return@OutlinedButton
                                    busyMethod = "crypto"
                                    errorText = null
                                    scope.launch {
                                        billingClient.createCryptoCheckout(
                                            planId = selectedPlan.id,
                                            interval = interval,
                                            selectedCurrency = selectedCoin,
                                            priceUsd = activePriceUsd,
                                            minBtcStandard = cryptoCfg.minBtcStandard
                                        ).fold(
                                            onSuccess = { res -> launchExternalUrl(res.url) },
                                            onFailure = { e -> errorText = e.message }
                                        )
                                        busyMethod = null
                                    }
                                },
                                enabled = busyMethod == null,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                border = BorderStroke(1.2.dp, EmmaColors.Teal.copy(alpha = 0.75f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (busyMethod == "crypto") {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = EmmaColors.Teal)
                                } else {
                                    Icon(Icons.Rounded.CurrencyBitcoin, null, tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (signedIn) "Pay with $selectedCoin (NOWPayments)" else "Sign In to Pay with Crypto",
                                        color = EmmaColors.Teal,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    if (!errorText.isNullOrBlank()) {
                        Text(errorText.orEmpty(), color = EmmaColors.Danger, fontSize = 12.5.sp)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
