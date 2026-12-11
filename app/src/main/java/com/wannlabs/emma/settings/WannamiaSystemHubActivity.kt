package com.wannlabs.emma.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.R
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme

enum class WannamiaHubTab(val key: String, val label: String, val icon: ImageVector) {
    ESIM("esim", "SIM & eSIM", Icons.Rounded.SimCard),
    VPN("vpn", "VPN & DNS", Icons.Rounded.VpnKey),
    ENCRYPTION("encryption", "Encryption", Icons.Rounded.EnhancedEncryption),
    TRANSFER("transfer", "Phone Transfer", Icons.Rounded.PhoneAndroid),
    DEV("dev", "Dev Mode", Icons.Rounded.Code)
}

/**
 * Unified Wannamia OS System & Security Control Hub:
 * SIM/eSIM Transfer, VPN & Encrypted Private DNS, Hardware Storage Encryption & AES-256 Vault,
 * Encrypted Phone-to-Phone Migration, and Privileged Developer Mode.
 */
class WannamiaSystemHubActivity : ComponentActivity() {

    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialKey = intent.getStringExtra(EXTRA_INITIAL_TAB).orEmpty()
        val initialTab = WannamiaHubTab.entries.firstOrNull { it.key == initialKey } ?: WannamiaHubTab.ESIM

        setContent {
            EmmaTheme {
                WannamiaSystemHubScreen(
                    initialTab = initialTab,
                    refreshTick = resumeTick.intValue,
                    onBack = { finish() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue += 1
    }

    companion object {
        const val EXTRA_INITIAL_TAB = "wannamia_hub_tab"

        fun launch(context: Context, tab: WannamiaHubTab = WannamiaHubTab.ESIM) {
            val intent = Intent(context, WannamiaSystemHubActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(EXTRA_INITIAL_TAB, tab.key)
            }
            runCatching { context.startActivity(intent) }
        }
    }
}

@Composable
private fun WannamiaSystemHubScreen(
    initialTab: WannamiaHubTab,
    refreshTick: Int,
    onBack: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(initialTab) }
    var localTick by remember { mutableIntStateOf(0) }
    val tick = refreshTick + localTick

    Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(EmmaColors.Surface)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = EmmaColors.TextPrimary)
                }
                Image(
                    painter = painterResource(id = R.drawable.ic_wannlabs_logo),
                    contentDescription = "Wannlabs",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(7.dp))
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Wannamia OS · System & Security", color = EmmaColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                    Text("eSIM · VPN · Storage Encryption · Transfer · Dev", color = EmmaColors.TextSecondary, fontSize = 11.sp)
                }
                IconButton(onClick = { localTick += 1 }) {
                    Icon(Icons.Rounded.Refresh, "Refresh", tint = EmmaColors.Amber)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WannamiaHubTab.entries.forEach { tab ->
                    val active = tab == selectedTab
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.Surface,
                        border = BorderStroke(
                            1.dp,
                            if (active) EmmaColors.Orange else EmmaColors.BorderSubtle
                        ),
                        onClick = { selectedTab = tab }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                tab.icon,
                                null,
                                tint = if (active) EmmaColors.Amber else EmmaColors.TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                tab.label,
                                color = if (active) EmmaColors.TextPrimary else EmmaColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                item {
                    when (selectedTab) {
                        WannamiaHubTab.ESIM -> WannamiaSimEsimSection(tick = tick, onRefresh = { localTick += 1 })
                        WannamiaHubTab.VPN -> WannamiaVpnDnsSection(tick = tick, onRefresh = { localTick += 1 })
                        WannamiaHubTab.ENCRYPTION -> WannamiaStorageEncryptionSection(tick = tick, onRefresh = { localTick += 1 })
                        WannamiaHubTab.TRANSFER -> WannamiaPhoneTransferSection(tick = tick, onRefresh = { localTick += 1 })
                        WannamiaHubTab.DEV -> WannamiaDevModeSection(tick = tick, onRefresh = { localTick += 1 })
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}
