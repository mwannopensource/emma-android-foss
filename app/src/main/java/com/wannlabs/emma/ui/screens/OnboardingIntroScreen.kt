package com.wannlabs.emma.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CurrencyBitcoin
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.theme.EmmaColors
import kotlinx.coroutines.launch

data class IntroSlideSpec(
    val id: String,
    val badge: String,
    val title: String,
    val subtitle: String,
    val bullets: List<String>,
    val accentColorHex: Long
)

/**
 * Pure JVM-testable data definition for the 4-slide Emma Intro & Privacy Tour.
 */
object EmmaIntroSlides {
    val ALL: List<IntroSlideSpec> = listOf(
        IntroSlideSpec(
            id = "suite",
            badge = "SLIDE 1 OF 4 · WHAT EMMA DOES",
            title = "Meet Olvie — Your Private Android Suite",
            subtitle = "One clean, fast open-source app that replaces bloated stock tools with AI superpowers.",
            bullets = listOf(
                "Private AI Voice & Chat Assistant ready across your phone",
                "Split Foldable Keyboard built for Pixel Fold & phones with letter pop-ups",
                "Olvie Messages, Phone Dialer, Home Launcher, Files & Control Center"
            ),
            accentColorHex = 0xFFFF7A3D
        ),
        IntroSlideSpec(
            id = "zero_trackers",
            badge = "SLIDE 2 OF 4 · ZERO TRACKING",
            title = "Zero Trackers, Zero Ad SDKs, Open Source",
            subtitle = "Built cleanly for F-Droid and privacy-first Android users with nothing hidden underneath.",
            bullets = listOf(
                "Zero Google Play Services, zero analytics beacons, zero ad networks",
                "Built-in Secure Browser strips trackers and masks browser fingerprints",
                "100% open-source Android dependencies you can audit and verify"
            ),
            accentColorHex = 0xFF2DD4BF
        ),
        IntroSlideSpec(
            id = "on_device_control",
            badge = "SLIDE 3 OF 4 · YOUR DATA, YOUR RULES",
            title = "Encrypted Locally & Under Your Control",
            subtitle = "Sensitive data stays protected on your phone and every permission is strictly opt-in.",
            bullets = listOf(
                "AES-256 Android Keystore encryption for tokens, drafts & local settings",
                "Keyboard Privacy Shield auto-pauses learning in password & banking fields",
                "1-tap full writing data clear (PIPEDA compliant) anytime in Settings"
            ),
            accentColorHex = 0xFF38BDF8
        ),
        IntroSlideSpec(
            id = "private_billing",
            badge = "SLIDE 4 OF 4 · CARD OR CRYPTO",
            title = "Simple, Private Upgrades — Card or Crypto",
            subtitle = "Use core tools offline anytime, or unlock Cloud AI & Voice with flexible billing.",
            bullets = listOf(
                "Subscribe in seconds right inside the APK with Stripe (card)",
                "Or pay privately with Crypto via NOWPayments (BTC, ETH, USDT, USDC, SOL, DAI)",
                "Manage or cancel anytime — zero lock-in and instant plan activation"
            ),
            accentColorHex = 0xFFF59E0B
        )
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingIntroScreen(
    onFinish: () -> Unit,
    onOpenPlans: () -> Unit
) {
    val slides = EmmaIntroSlides.ALL
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { slides.size })
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(EmmaColors.BackgroundWarm, EmmaColors.Background))
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar: brand + Skip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Olvie by Wannlabs",
                    color = EmmaColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onFinish) {
                    Text(
                        text = if (pagerState.currentPage == slides.lastIndex) "Done" else "Skip",
                        color = EmmaColors.TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { pageIdx ->
                val slide = slides[pageIdx]
                val accent = Color(slide.accentColorHex)
                val icon: ImageVector = when (pageIdx) {
                    0 -> Icons.Rounded.AutoAwesome
                    1 -> Icons.Rounded.PrivacyTip
                    2 -> Icons.Rounded.EnhancedEncryption
                    else -> Icons.Rounded.CurrencyBitcoin
                }
                IntroSlideCard(slide = slide, icon = icon, accent = accent)
            }

            Spacer(Modifier.height(16.dp))

            // 4-dot progress indicator
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                slides.forEachIndexed { idx, s ->
                    val active = pagerState.currentPage == idx
                    val dotColor = if (active) Color(s.accentColorHex) else EmmaColors.Border
                    Box(
                        modifier = Modifier
                            .height(8.dp)
                            .width(if (active) 28.dp else 8.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            val isLast = pagerState.currentPage == slides.lastIndex
            if (isLast) {
                Button(
                    onClick = onFinish,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmmaColors.Orange,
                        contentColor = EmmaColors.OnAccent
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Get Started",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onOpenPlans,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 13.dp),
                    border = BorderStroke(1.dp, EmmaColors.Amber.copy(alpha = 0.65f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "View Plans (Stripe & Crypto)",
                        color = EmmaColors.Amber,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (pagerState.currentPage > 0) {
                        OutlinedButton(
                            onClick = {
                                scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 13.dp),
                            border = BorderStroke(1.dp, EmmaColors.Border),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "Back",
                                color = EmmaColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    Button(
                        onClick = {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = EmmaColors.Orange,
                            contentColor = EmmaColors.OnAccent
                        ),
                        modifier = Modifier.weight(if (pagerState.currentPage > 0) 1.5f else 1f)
                    ) {
                        Text(
                            text = "Next",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun IntroSlideCard(
    slide: IntroSlideSpec,
    icon: ImageVector,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = CircleShape,
                color = accent.copy(alpha = 0.16f),
                border = BorderStroke(1.5.dp, accent.copy(alpha = 0.55f)),
                modifier = Modifier.size(84.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
            ) {
                Text(
                    text = slide.badge,
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = slide.title,
                color = EmmaColors.TextPrimary,
                fontSize = 23.sp,
                fontWeight = FontWeight.ExtraBold,
                lineHeight = 29.sp,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = slide.subtitle,
                color = EmmaColors.TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(22.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                slide.bullets.forEach { bullet ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = bullet,
                                color = EmmaColors.TextPrimary,
                                fontSize = 13.5.sp,
                                lineHeight = 19.sp,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}
