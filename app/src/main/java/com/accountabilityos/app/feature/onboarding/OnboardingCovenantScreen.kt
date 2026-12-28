package com.accountabilityos.app.feature.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.accountabilityos.app.core.designsystem.*
import com.accountabilityos.app.core.strings.LocalAppStrings
import com.accountabilityos.domain.model.UserProfile
import com.accountabilityos.domain.usecase.ValidateGoalAndHabitRulesUseCase
import kotlinx.coroutines.delay

private enum class AuthScreenMode {
    SIGN_UP,
    LOG_IN,
    FORGOT_PASSWORD
}

@Composable
fun OnboardingCovenantScreen(
    currentUser: UserProfile,
    isSupabaseConfigured: Boolean = false,
    isAuthLoading: Boolean = false,
    otpSentForEmail: String? = null,
    unverifiedLoginEmail: String? = null,
    resendCooldownUntilEpochMs: Long = 0L,
    authDeepLinkBannerMessage: String? = null,
    authDeepLinkErrorIsRecovery: Boolean = false,
    isPasswordRecoveryReady: Boolean = false,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onToggleLanguage: () -> Unit,
    onSignUpWithEmailLink: (
        fullName: String,
        email: String,
        password: String,
        groupCode: String
    ) -> Unit = { _, _, _, _ -> },
    onResendVerificationLink: (email: String) -> Unit = {},
    onDismissDeepLinkBanner: () -> Unit = {},
    onRequestPasswordResetLink: (email: String) -> Unit = {},
    onCompletePasswordResetAfterDeepLink: (newPassword: String) -> Unit = {},
    onRequestSignUpOtp: (fullName: String, email: String) -> Unit = { _, _ -> },
    onCompleteSignUpWithOtp: (
        fullName: String,
        email: String,
        otpCode: String,
        password: String,
        groupCode: String
    ) -> Unit = { _, _, _, _, _ -> },
    onLoginWithPassword: (email: String, password: String, groupCode: String) -> Unit = { _, _, _ -> },
    onRequestPasswordResetOtp: (email: String) -> Unit = {},
    onCompletePasswordResetWithOtp: (email: String, otpCode: String, newPassword: String) -> Unit = { _, _, _ -> },
    onClearOtpState: () -> Unit = {},
    onEnterOfflineOrSolo: (fullName: String, email: String, groupCode: String) -> Unit = { _, _, _ -> },
    onAcceptCovenant: (fullName: String, email: String, incomeBdt: Long) -> Unit = { _, _, _ -> }
) {
    val strings = LocalAppStrings.current
    val validator = remember { ValidateGoalAndHabitRulesUseCase() }

    var mode by remember { mutableStateOf(AuthScreenMode.SIGN_UP) }
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var groupCode by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var resendRemainingSec by remember { mutableIntStateOf(0) }

    LaunchedEffect(resendCooldownUntilEpochMs) {
        while (true) {
            val rem = ((resendCooldownUntilEpochMs - System.currentTimeMillis() + 999L) / 1000L)
                .toInt()
                .coerceAtLeast(0)
            resendRemainingSec = rem
            if (rem <= 0) break
            delay(1_000L)
        }
    }

    LaunchedEffect(isPasswordRecoveryReady) {
        if (isPasswordRecoveryReady) {
            mode = AuthScreenMode.FORGOT_PASSWORD
            password = ""
        }
    }

    LaunchedEffect(authDeepLinkBannerMessage, authDeepLinkErrorIsRecovery) {
        if (authDeepLinkBannerMessage != null && authDeepLinkErrorIsRecovery) {
            mode = AuthScreenMode.FORGOT_PASSWORD
        }
    }

    val linkSentActive = otpSentForEmail != null && otpSentForEmail.equals(email.trim(), ignoreCase = true)

    Scaffold(
        containerColor = WarmAlabaster,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Header + Language Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = ForestEmerald,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = strings.appTitle,
                        style = MaterialTheme.typography.titleLarge
                    )
                }
                OutlinedButton(
                    onClick = onToggleLanguage,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Language,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (strings.isBangla) "EN" else "বাংলা")
                }
            }

            // 2. Mode Selector (Sign Up | Log In)
            if (mode != AuthScreenMode.FORGOT_PASSWORD) {
                SegmentedTabRow(
                    options = listOf(
                        if (strings.isBangla) "নতুন সাইন-আপ" else "Sign Up",
                        if (strings.isBangla) "লগইন (পাসওয়ার্ড)" else "Log In"
                    ),
                    selectedIndex = if (mode == AuthScreenMode.SIGN_UP) 0 else 1,
                    onSelect = { idx ->
                        onClearOtpState()
                        password = ""
                        mode = if (idx == 0) AuthScreenMode.SIGN_UP else AuthScreenMode.LOG_IN
                    }
                )
            }

            // 2.5 Expired / Invalid Deep-Link Notice Banner (e.g., otp_expired)
            if (!authDeepLinkBannerMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AntiqueGoldSoft,
                    border = BorderStroke(1.dp, AntiqueGold),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.MarkEmailUnread,
                                contentDescription = null,
                                tint = AntiqueGoldDark,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = authDeepLinkBannerMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = CharcoalInk,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!authDeepLinkErrorIsRecovery && email.isNotBlank() && validator.isValidEmailFormat(email)) {
                                TextButton(
                                    enabled = !isAuthLoading && resendRemainingSec == 0,
                                    onClick = { onResendVerificationLink(email) }
                                ) {
                                    Text(
                                        text = if (resendRemainingSec > 0) {
                                            if (strings.isBangla) "অপেক্ষা করুন (${resendRemainingSec} সে.)"
                                            else "Wait (${resendRemainingSec}s)"
                                        } else {
                                            if (strings.isBangla) "নতুন লিংক পাঠান" else "Resend Link"
                                        },
                                        color = ForestEmeraldDark
                                    )
                                }
                            }
                            TextButton(onClick = onDismissDeepLinkBanner) {
                                Text(if (strings.isBangla) "বুঝেছি" else "Dismiss", color = WarmSlate)
                            }
                        }
                    }
                }
            }

            // 3. Main Auth Card
            AccountabilityCard(topAccentColor = ForestEmerald) {
                when (mode) {
                    AuthScreenMode.SIGN_UP -> {
                        Text(
                            text = if (strings.isBangla) {
                                "নতুন অ্যাকাউন্ট তৈরি করুন"
                            } else {
                                "Create Your Account"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (strings.isBangla) {
                                "নাম, ইমেইল ও পাসওয়ার্ড দিয়ে সাইন-আপ করুন — ইমেইলের ভেরিফিকেশন লিংকে ১ ক্লিকেই অ্যাকাউন্ট চালু হয়ে যাবে। গ্রুপ কোড না থাকলে ঘরটি খালি রাখুন।"
                            } else {
                                "Sign up with your name, email & password — tap the verification link in your email to activate instantly. Leave Group Code blank if solo."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = WarmSlate
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            enabled = !linkSentActive && !isAuthLoading,
                            label = { Text(strings.nameLabel) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            enabled = !linkSentActive && !isAuthLoading,
                            label = { Text(strings.emailLabel) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        PasswordField(
                            value = password,
                            onValueChange = { password = it },
                            enabled = !linkSentActive && !isAuthLoading,
                            label = if (strings.isBangla) "পাসওয়ার্ড সেট করুন (কমপক্ষে ৬ অক্ষর)" else "Set Password (min 6 chars)",
                            showPassword = showPassword,
                            onToggleShow = { showPassword = !showPassword }
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = groupCode,
                            onValueChange = { groupCode = it.uppercase() },
                            enabled = !isAuthLoading,
                            label = {
                                Text(
                                    if (strings.isBangla) "গ্রুপ কোড (ঐচ্ছিক — যেমন: AOS-80P)"
                                    else "Group Invite Code (Optional)"
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (linkSentActive) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                color = ForestEmeraldSoft,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (strings.isBangla) {
                                        "✉️ $otpSentForEmail ঠিকানায় ভেরিফিকেশন লিংক পাঠানো হয়েছে!\n• এই ফোনে Gmail খুলে 'Confirm email address' লিংকে ক্লিক করলেই অটোমেটিক অ্যাপে লগইন হয়ে যাবে।\n• অন্য ফোন বা পিসিতে লিংকে ক্লিক করে থাকলে নিচের বাটনে চাপুন:"
                                    } else {
                                        "✉️ Verification link sent to $otpSentForEmail!\n• Tap 'Confirm email address' on this phone to auto-login.\n• If you verified on another device/PC, tap below to sign in:"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ForestEmeraldDark,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))

                            EmeraldPrimaryButton(
                                text = if (isAuthLoading) {
                                    if (strings.isBangla) "লগইন হচ্ছে..." else "Signing in..."
                                } else {
                                    if (strings.isBangla) "ভেরিফাই করেছি — এখন লগইন করুন" else "I've Verified — Log In Now"
                                },
                                onClick = {
                                    if (isAuthLoading) return@EmeraldPrimaryButton
                                    onLoginWithPassword(email, password, groupCode)
                                }
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !isAuthLoading && resendRemainingSec == 0,
                                onClick = { onResendVerificationLink(email) }
                            ) {
                                Text(
                                    text = if (resendRemainingSec > 0) {
                                        if (strings.isBangla) "নতুন লিংক পাঠাতে অপেক্ষা করুন (${resendRemainingSec} সে.)"
                                        else "Resend link available in ${resendRemainingSec}s"
                                    } else {
                                        if (strings.isBangla) "আবার ভেরিফিকেশন লিংক পাঠান (Resend)"
                                        else "Resend Verification Link"
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (strings.isBangla) {
                                    "টিপস: নতুন লিংক পাঠালে আগের ইমেইলের লিংক বাতিল হয়ে যায় — সবসময় সর্বশেষ ইমেইলের লিংকে ক্লিক করুন।"
                                } else {
                                    "Tip: Sending a new link invalidates older ones — always tap the link in your latest email."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = WarmSlate
                            )
                            TextButton(
                                onClick = {
                                    if (!isAuthLoading) onClearOtpState()
                                },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) {
                                Text(if (strings.isBangla) "ভুল ইমেইল? পরিবর্তন করুন" else "Wrong email? Edit")
                            }
                        } else {
                            Spacer(modifier = Modifier.height(14.dp))
                            EmeraldPrimaryButton(
                                text = if (isAuthLoading) {
                                    if (strings.isBangla) "তৈরি হচ্ছে..." else "Creating account..."
                                } else {
                                    if (strings.isBangla) "অ্যাকাউন্ট তৈরি ও ভেরিফিকেশন লিংক পাঠান" else "Sign Up & Send Verification Link"
                                },
                                onClick = {
                                    if (isAuthLoading) return@EmeraldPrimaryButton
                                    val nameEmailErr = validator.validateSignUpOtpRequestInput(fullName, email, strings.isBangla)
                                    val passErr = if (password.length < 6) {
                                        if (strings.isBangla) "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।"
                                        else "Password must be at least 6 characters."
                                    } else null
                                    val err = nameEmailErr ?: passErr
                                    if (err != null) {
                                        validationError = err
                                    } else if (!isSupabaseConfigured) {
                                        validationError = if (strings.isBangla) {
                                            "Supabase URL ও Anon Key এখনো local.properties-এ যুক্ত করা হয়নি। নিচে 'অফলাইনে শুরু করুন' বাটনে চাপুন।"
                                        } else {
                                            "Supabase URL & Anon Key are not configured yet. Tap 'Continue Offline' below."
                                        }
                                    } else {
                                        onSignUpWithEmailLink(fullName, email, password, groupCode)
                                    }
                                }
                            )
                        }
                    }

                    AuthScreenMode.LOG_IN -> {
                        Text(
                            text = if (strings.isBangla) "পাসওয়ার্ড দিয়ে লগইন করুন" else "Log In with Password",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            enabled = !isAuthLoading,
                            label = { Text(strings.emailLabel) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        PasswordField(
                            value = password,
                            onValueChange = { password = it },
                            enabled = !isAuthLoading,
                            label = if (strings.isBangla) "পাসওয়ার্ড" else "Password",
                            showPassword = showPassword,
                            onToggleShow = { showPassword = !showPassword }
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = groupCode,
                            onValueChange = { groupCode = it.uppercase() },
                            enabled = !isAuthLoading,
                            label = {
                                Text(
                                    if (strings.isBangla) "নতুন গ্রুপ কোড (ঐচ্ছিক)"
                                    else "Join Group Code (Optional)"
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        EmeraldPrimaryButton(
                            text = if (isAuthLoading) {
                                if (strings.isBangla) "লগইন হচ্ছে..." else "Signing in..."
                            } else {
                                if (strings.isBangla) "লগইন করুন" else "Log In"
                            },
                            onClick = {
                                if (isAuthLoading) return@EmeraldPrimaryButton
                                val err = validator.validatePasswordLoginInput(email, password, strings.isBangla)
                                if (err != null) {
                                    validationError = err
                                } else if (!isSupabaseConfigured) {
                                    validationError = if (strings.isBangla) {
                                        "Supabase প্রজেক্ট কী এখনো যুক্ত হয়নি। নিচে 'অফলাইনে শুরু করুন' বাটনে চাপুন।"
                                    } else {
                                        "Supabase keys not set yet. Use 'Continue Offline' below."
                                    }
                                } else {
                                    onLoginWithPassword(email, password, groupCode)
                                }
                            }
                        )

                        if (!unverifiedLoginEmail.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = AntiqueGoldSoft,
                                border = BorderStroke(1.dp, AntiqueGold),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (strings.isBangla) {
                                            "ইমেইল ($unverifiedLoginEmail) এখনো ভেরিফাই হয়নি বা আগের লিংক এক্সপায়ার হয়েছে?"
                                        } else {
                                            "Email ($unverifiedLoginEmail) not verified yet or previous link expired?"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CharcoalInk
                                    )
                                    OutlinedButton(
                                        modifier = Modifier.fillMaxWidth(),
                                        enabled = !isAuthLoading && resendRemainingSec == 0,
                                        onClick = { onResendVerificationLink(unverifiedLoginEmail) }
                                    ) {
                                        Text(
                                            text = if (resendRemainingSec > 0) {
                                                if (strings.isBangla) "নতুন লিংক পাঠাতে অপেক্ষা করুন (${resendRemainingSec} সে.)"
                                                else "Resend available in ${resendRemainingSec}s"
                                            } else {
                                                if (strings.isBangla) "নতুন ভেরিফিকেশন লিংক পাঠান (Resend)"
                                                else "Resend Verification Link"
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        TextButton(
                            onClick = {
                                onClearOtpState()
                                password = ""
                                mode = AuthScreenMode.FORGOT_PASSWORD
                            },
                            modifier = Modifier.align(Alignment.End)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LockReset,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (strings.isBangla) "পাসওয়ার্ড ভুলে গেছেন? (Forgot Password)" else "Forgot Password?")
                        }
                    }

                    AuthScreenMode.FORGOT_PASSWORD -> {
                        if (isPasswordRecoveryReady) {
                            Text(
                                text = if (strings.isBangla) "নতুন পাসওয়ার্ড সেট করুন" else "Set New Password",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (strings.isBangla) {
                                    "রিসেট লিংক ভেরিফাই হয়েছে ✓ এখন আপনার নতুন পাসওয়ার্ড লিখুন:"
                                } else {
                                    "Reset link verified ✓ Enter your new password below:"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ForestEmeraldDark
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            PasswordField(
                                value = password,
                                onValueChange = { password = it },
                                enabled = !isAuthLoading,
                                label = if (strings.isBangla) "নতুন পাসওয়ার্ড (কমপক্ষে ৬ অক্ষর)" else "New Password (min 6 chars)",
                                showPassword = showPassword,
                                onToggleShow = { showPassword = !showPassword }
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            EmeraldPrimaryButton(
                                text = if (isAuthLoading) {
                                    if (strings.isBangla) "সেভ হচ্ছে..." else "Saving..."
                                } else {
                                    if (strings.isBangla) "নতুন পাসওয়ার্ড সেভ করুন" else "Save New Password"
                                },
                                onClick = {
                                    if (isAuthLoading) return@EmeraldPrimaryButton
                                    if (password.length < 6) {
                                        validationError = if (strings.isBangla) {
                                            "পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে।"
                                        } else {
                                            "Password must be at least 6 characters."
                                        }
                                    } else {
                                        onCompletePasswordResetAfterDeepLink(password)
                                    }
                                }
                            )
                        } else {
                            Text(
                                text = if (strings.isBangla) "পাসওয়ার্ড রিসেট করুন" else "Reset Password",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (strings.isBangla) {
                                    "আপনার ইমেইলে রিসেট লিংক যাবে। ফোনে ইমেইল থেকে লিংকে ক্লিক করলেই এই অ্যাপ খুলে নতুন পাসওয়ার্ড সেট করার ঘর চলে আসবে।"
                                } else {
                                    "We'll send a reset link to your email. Tap the link on your phone to open the app and set a new password."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = WarmSlate
                            )
                            Spacer(modifier = Modifier.height(10.dp))

                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it },
                                enabled = !linkSentActive && !isAuthLoading,
                                label = { Text(strings.emailLabel) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (linkSentActive) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    color = ForestEmeraldSoft,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = if (strings.isBangla) {
                                            "✉️ $otpSentForEmail ঠিকানায় পাসওয়ার্ড রিসেট লিংক পাঠানো হয়েছে। ফোনে Gmail খুলে লিংকে ক্লিক করুন!"
                                        } else {
                                            "✉️ Password reset link sent to $otpSentForEmail. Open your email on this phone and tap the link!"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ForestEmeraldDark,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedButton(
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !isAuthLoading && resendRemainingSec == 0,
                                    onClick = { onRequestPasswordResetLink(email) }
                                ) {
                                    Text(
                                        text = if (resendRemainingSec > 0) {
                                            if (strings.isBangla) "আবার রিসেট লিংক পাঠাতে অপেক্ষা করুন (${resendRemainingSec} সে.)"
                                            else "Resend reset link in ${resendRemainingSec}s"
                                        } else {
                                            if (strings.isBangla) "আবার রিসেট লিংক পাঠান (Resend)"
                                            else "Resend Reset Link"
                                        }
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        if (!isAuthLoading) onClearOtpState()
                                    },
                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                ) {
                                    Text(
                                        text = if (strings.isBangla) "ইমেইল পরিবর্তন করুন" else "Change email",
                                        color = WarmSlate
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.height(12.dp))
                                EmeraldPrimaryButton(
                                    text = if (isAuthLoading) {
                                        if (strings.isBangla) "পাঠানো হচ্ছে..." else "Sending..."
                                    } else {
                                        if (strings.isBangla) "ইমেইলে রিসেট লিংক পাঠান" else "Send Reset Link"
                                    },
                                    onClick = {
                                        if (isAuthLoading) return@EmeraldPrimaryButton
                                        if (!validator.isValidEmailFormat(email)) {
                                            validationError = if (strings.isBangla) "সঠিক ইমেইল লিখুন।" else "Enter a valid email."
                                        } else if (!isSupabaseConfigured) {
                                            validationError = if (strings.isBangla) "Supabase কী এখনো যুক্ত হয়নি।" else "Supabase not configured yet."
                                        } else {
                                            onRequestPasswordResetLink(email)
                                        }
                                    }
                                )
                            }

                            TextButton(
                                onClick = {
                                    onClearOtpState()
                                    mode = AuthScreenMode.LOG_IN
                                }
                            ) {
                                Text(if (strings.isBangla) "← লগইনে ফিরে যান" else "← Back to Log In")
                            }
                        }
                    }
                }
            }

            // 4. 100% Offline / Solo Entry Card (Works without internet!)
            AccountabilityCard(
                containerColor = AntiqueGoldSoft,
                borderColor = AntiqueGold
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudOff,
                        contentDescription = null,
                        tint = AntiqueGoldDark
                    )
                    Text(
                        text = if (strings.isBangla) {
                            "ইন্টারনেট ছাড়া অফলাইনে ব্যবহার"
                        } else {
                            "Use Offline Without Internet"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = AntiqueGoldDark
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (strings.isBangla) {
                        "ইন্টারনেট সংযোগ না থাকলেও সব ডেটা আপনার ফোনে লোকালি সেভ হবে। পরে নেট ও ক্লাউড লগইন করলে স্বয়ংক্রিয়ভাবে আপলোড ও ডাউনলোড হবে।"
                    } else {
                        "Everything saves locally on your device without internet and syncs automatically once connected."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = CharcoalInk
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        val effectiveName = fullName.trim().ifBlank { currentUser.fullName }
                        val effectiveEmail = email.trim().ifBlank { currentUser.email }
                        onEnterOfflineOrSolo(effectiveName, effectiveEmail, groupCode)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (strings.isBangla) {
                            "অফলাইন / সোলো মোডে অ্যাপে প্রবেশ করুন →"
                        } else {
                            "Continue Offline / Solo Mode →"
                        },
                        fontWeight = FontWeight.SemiBold,
                        color = ForestEmeraldDark
                    )
                }
            }
        }
    }

    ValidationWarningPopup(
        message = validationError,
        onDismiss = { validationError = null }
    )
}

@Composable
private fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean = true,
    label: String,
    showPassword: Boolean,
    onToggleShow: () -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = onToggleShow) {
                Icon(
                    imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = "Toggle password visibility"
                )
            }
        },
        modifier = Modifier.fillMaxWidth()
    )
}
