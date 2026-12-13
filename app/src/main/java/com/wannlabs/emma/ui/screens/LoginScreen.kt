package com.wannlabs.emma.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.R
import com.wannlabs.emma.ui.EmmaUiState
import com.wannlabs.emma.ui.theme.EmmaColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    state: EmmaUiState,
    onPasswordLogin: (String, String) -> Unit,
    onSignUp: (String, String) -> Unit = { _, _ -> },
    onGoogleLogin: () -> Unit = {},
    onVerifyMfa: (String) -> Unit,
    onSendOtp: (String) -> Unit,
    onVerifyOtp: (String, String) -> Unit,
    onSwitchKeyboard: () -> Unit = {},
    onOpenOfflineTool: (String) -> Unit = {},
    onOpenPlans: () -> Unit = {},
    onOpenIntro: () -> Unit = {},
    onBack: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var authMode by remember { mutableStateOf("password") } // "password", "signup", "otp"

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = EmmaColors.Orange,
        unfocusedBorderColor = EmmaColors.Border,
        focusedTextColor = EmmaColors.TextPrimary,
        unfocusedTextColor = EmmaColors.TextPrimary,
        focusedLabelColor = EmmaColors.Amber,
        unfocusedLabelColor = EmmaColors.TextSecondary,
        cursorColor = EmmaColors.Amber
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(EmmaColors.BackgroundWarm, EmmaColors.Background))
            )
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_wannlabs_logo),
                contentDescription = "Wannlabs Logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(76.dp).clip(RoundedCornerShape(20.dp))
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Olvie by Wannlabs",
                color = EmmaColors.TextPrimary,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Your personal Android AI assistant",
                color = EmmaColors.TextSecondary,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(28.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = EmmaColors.Surface,
                border = BorderStroke(1.dp, EmmaColors.Border)
            ) {
                Column(modifier = Modifier.padding(22.dp)) {
                    when {
                        state.mfaFactorId != null -> {
                            Text(
                                text = "Two-Factor Verification",
                                color = EmmaColors.TextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Enter the 6-digit code from your authenticator app.",
                                color = EmmaColors.TextSecondary,
                                fontSize = 14.sp
                            )
                            Spacer(Modifier.height(16.dp))
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it.filter(Char::isDigit).take(6) },
                                label = { Text("6-digit code") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(16.dp))
                            PrimaryActionButton(
                                label = "Verify & Continue",
                                loading = state.authLoading,
                                onClick = { onVerifyMfa(code) }
                            )
                            TextButton(onClick = { code = ""; onBack() }) {
                                Text("Back to sign in", color = EmmaColors.Amber)
                            }
                        }

                        state.otpSentToEmail != null -> {
                            Text(
                                text = "Check your email",
                                color = EmmaColors.TextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Enter the code sent to ${state.otpSentToEmail}.",
                                color = EmmaColors.TextSecondary,
                                fontSize = 14.sp
                            )
                            Spacer(Modifier.height(16.dp))
                            OutlinedTextField(
                                value = code,
                                onValueChange = { code = it.trim().take(12) },
                                label = { Text("Email code") },
                                singleLine = true,
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(16.dp))
                            PrimaryActionButton(
                                label = "Sign in",
                                loading = state.authLoading,
                                onClick = { onVerifyOtp(state.otpSentToEmail, code) }
                            )
                            TextButton(onClick = { code = ""; onBack() }) {
                                Text("Use a different method", color = EmmaColors.Amber)
                            }
                        }

                        else -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ModePill("Sign In", authMode == "password", Modifier.weight(1f)) { authMode = "password" }
                                ModePill("Email Code", authMode == "otp", Modifier.weight(1f)) { authMode = "otp" }
                                ModePill("Create", authMode == "signup", Modifier.weight(1f)) { authMode = "signup" }
                            }
                            Spacer(Modifier.height(16.dp))
                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                label = { Text("Email") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (authMode != "otp") {
                                Spacer(Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text(if (authMode == "signup") "Password (8+ chars)" else "Password") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    colors = fieldColors,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(Modifier.height(18.dp))
                            PrimaryActionButton(
                                label = when (authMode) {
                                    "otp" -> "Send Login Code"
                                    "signup" -> "Create Wannlabs Account"
                                    else -> "Sign in with Wannlabs"
                                },
                                loading = state.authLoading,
                                onClick = {
                                    when (authMode) {
                                        "otp" -> onSendOtp(email)
                                        "signup" -> onSignUp(email, password)
                                        else -> onPasswordLogin(email, password)
                                    }
                                }
                            )
                        }
                    }

                    if (!state.authError.isNullOrBlank()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = state.authError,
                            color = EmmaColors.Danger,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            // Offline guarantee & quick phone tools + 1-tap Switch Keyboard (never locked out if signed out!)
            Text(
                text = "Olvie Keyboard, Phone, Messages, Camera, Files & Settings always work offline — even when signed out.",
                color = EmmaColors.TextSecondary,
                fontSize = 11.5.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            Spacer(Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = EmmaColors.Surface,
                    border = BorderStroke(1.dp, EmmaColors.Border),
                    onClick = onSwitchKeyboard
                ) {
                    Row(modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Keyboard, null, tint = EmmaColors.Amber, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Switch Keyboard", color = EmmaColors.TextPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                listOf(
                    "ar" to "AR Glasses",
                    "messages" to "Messages",
                    "phone" to "Phone",
                    "settings" to "Settings",
                    "passkeys" to "Passkeys",
                    "camera" to "Camera",
                    "files" to "Files"
                ).forEach { (key, label) ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                        onClick = { onOpenOfflineTool(key) }
                    ) {
                        Text(label, color = EmmaColors.TextSecondary, fontSize = 11.5.sp, modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp))
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onOpenPlans) {
                    Text("Plans (Stripe & Crypto)", color = EmmaColors.Amber, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
                Text("·", color = EmmaColors.TextSecondary)
                TextButton(onClick = onOpenIntro) {
                    Text("Privacy & Intro Tour", color = EmmaColors.Teal, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun ModePill(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) EmmaColors.Orange.copy(alpha = 0.2f) else EmmaColors.SurfaceElevated,
        border = BorderStroke(1.dp, if (selected) EmmaColors.Orange else EmmaColors.BorderSubtle),
        onClick = onClick
    ) {
        Box(
            modifier = Modifier.padding(vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) EmmaColors.Amber else EmmaColors.TextSecondary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
        }
    }
}

@Composable
private fun PrimaryActionButton(label: String, loading: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = !loading,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = EmmaColors.Orange,
            contentColor = EmmaColors.OnAccent
        )
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = EmmaColors.OnAccent
            )
        } else {
            Text(label, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}
