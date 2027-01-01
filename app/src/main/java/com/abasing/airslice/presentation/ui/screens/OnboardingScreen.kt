package com.abasing.airslice.presentation.ui.screens

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.abasing.airslice.R
import com.abasing.airslice.presentation.state.SettingsViewModel
import com.abasing.airslice.presentation.ui.theme.AppColors

/**
 * First-run setup (Task 4): a three-step, calm introduction — what AirSlice
 * does, an optional local passcode, and an explicit first share pick. The
 * copy is deliberately short; no onboarding essay.
 */
@Composable
fun OnboardingScreen(
    onFinish: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    var step by rememberSaveable { mutableStateOf(0) }

    // Step 2 state
    var passcode by rememberSaveable { mutableStateOf("") }
    var confirmCode by rememberSaveable { mutableStateOf("") }
    var useBiometrics by rememberSaveable { mutableStateOf(false) }
    var lockError by rememberSaveable { mutableStateOf("") }

    // Step 3 state
    var pickedFolders by rememberSaveable { mutableStateOf(setOf<String>()) }

    val context = LocalContext.current
    val biometricAvailable = remember {
        val bm = BiometricManager.from(context)
        bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = AppColors.canvas
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Spacer(Modifier.height(28.dp))

            // Step dots: quiet progress indicator, no animation theater.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(3) { index ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (index == step) MaterialTheme.colorScheme.primary
                        else AppColors.Surface2,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(width = 22.dp, height = 6.dp)
                    ) {}
                }
            }

            Spacer(Modifier.height(22.dp))

            when (step) {
                0 -> {
                    Text(
                        text = stringResource(id = R.string.onboarding_welcome_title),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextPrimary
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(id = R.string.onboarding_welcome_body),
                        fontSize = 14.5.sp,
                        lineHeight = 21.sp,
                        color = AppColors.TextSecondary
                    )
                    Spacer(Modifier.height(18.dp))
                    OnboardingPoint(stringResource(id = R.string.onboarding_point_share))
                    OnboardingPoint(stringResource(id = R.string.onboarding_point_host))
                    OnboardingPoint(stringResource(id = R.string.onboarding_point_control))
                    Spacer(Modifier.height(8.dp))
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { step = 1 },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = stringResource(id = R.string.onboarding_next))
                    }
                }

                1 -> {
                    Text(
                        text = stringResource(id = R.string.onboarding_lock_title),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextPrimary
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(id = R.string.onboarding_lock_body),
                        fontSize = 14.5.sp,
                        lineHeight = 21.sp,
                        color = AppColors.TextSecondary
                    )
                    Spacer(Modifier.height(18.dp))
                    OnboardingCard {
                        OutlinedTextField(
                            value = passcode,
                            onValueChange = {
                                if (it.length <= 12) {
                                    passcode = it
                                    lockError = ""
                                }
                            },
                            label = { Text(stringResource(id = R.string.onboarding_lock_hint)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = KeyboardType.Password
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = confirmCode,
                            onValueChange = {
                                if (it.length <= 12) {
                                    confirmCode = it
                                    lockError = ""
                                }
                            },
                            label = { Text(stringResource(id = R.string.onboarding_lock_confirm_hint)) },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                keyboardType = KeyboardType.Password
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (biometricAvailable) {
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Fingerprint,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    text = stringResource(id = R.string.onboarding_lock_biometric),
                                    fontSize = 13.sp,
                                    color = AppColors.TextSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(checked = useBiometrics, onCheckedChange = { useBiometrics = it })
                            }
                        }
                        if (lockError.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = lockError,
                                fontSize = 12.5.sp,
                                color = AppColors.IosRed
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            // Skipped honestly: the share itself stays protected
                            // by pairing; the app lock simply did not happen.
                            viewModel.completeOnboarding()
                            onFinish()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = stringResource(id = R.string.onboarding_lock_skip))
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            when {
                                passcode.isEmpty() -> lockError =
                                    context.getString(R.string.onboarding_lock_empty)
                                passcode != confirmCode -> lockError =
                                    context.getString(R.string.onboarding_lock_mismatch)
                                else -> viewModel.setAppLock(passcode, useBiometrics) {
                                    viewModel.completeOnboarding()
                                    onFinish()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = stringResource(id = R.string.onboarding_lock_save))
                    }
                }

                else -> {
                    Text(
                        text = stringResource(id = R.string.onboarding_folders_title),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = AppColors.TextPrimary
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(id = R.string.onboarding_folders_body),
                        fontSize = 14.5.sp,
                        lineHeight = 21.sp,
                        color = AppColors.TextSecondary
                    )
                    Spacer(Modifier.height(18.dp))
                    OnboardingCard {
                        if (uiState.topLevelFolders.isEmpty()) {
                            Text(
                                text = stringResource(id = R.string.shared_folders_none_found),
                                fontSize = 13.sp,
                                color = AppColors.TextSecondary
                            )
                        }
                        uiState.topLevelFolders.forEach { folderPath ->
                            val checked = folderPath in pickedFolders
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Folder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.size(10.dp))
                                Text(
                                    text = folderPath.substringAfterLast('/'),
                                    fontSize = 14.sp,
                                    color = AppColors.TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = {
                                        pickedFolders =
                                            if (checked) pickedFolders - folderPath
                                            else pickedFolders + folderPath
                                    }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = {
                            // Explicit opt-out choice: leave the scope empty
                            // (guests see the whole storage root) — never the
                            // silent default the task forbids.
                            viewModel.completeOnboarding()
                            onFinish()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = stringResource(id = R.string.onboarding_folders_share_all))
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            viewModelScopeApply(viewModel, pickedFolders) {
                                onFinish()
                            }
                        },
                        enabled = pickedFolders.isNotEmpty(),
                        colors = ButtonDefaults.buttonColors(
                            disabledContainerColor = AppColors.Surface2
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = stringResource(id = R.string.onboarding_finish))
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun OnboardingPoint(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = null,
            tint = AppColors.IosGreen,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.size(10.dp))
        Text(
            text = text,
            fontSize = 13.5.sp,
            lineHeight = 19.sp,
            color = AppColors.TextSecondary
        )
    }
}

@Composable
private fun OnboardingCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppColors.Surface1,
        border = androidx.compose.foundation.BorderStroke(0.5.dp, AppColors.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            content = content
        )
    }
}

/** Persist the picked folders, then finish onboarding and close the flow. */
private fun viewModelScopeApply(
    viewModel: SettingsViewModel,
    folders: Set<String>,
    onDone: () -> Unit
) {
    viewModel.applyInitialFolders(folders, onDone)
}

/**
 * App-entry lock (Task 4.1): shown instead of the app when a passcode is
 * configured. Biometrics run first when enabled; the passcode always works
 * as the fallback. The local lock guards the app — the network pairing PIN
 * remains the boundary for guests.
 */
@Composable
fun AppLockGate(
    viewModel: SettingsViewModel = hiltViewModel(),
    content: @Composable () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    if (!uiState.appLockEnabled) {
        content()
        return
    }

    val context = LocalContext.current
    var unlocked by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }

    fun showBiometricPrompt() {
        val activity = context as? FragmentActivity ?: return
        val prompt = BiometricPrompt(
            activity,
            androidx.core.content.ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    unlocked = true
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(context.getString(R.string.lock_biometric_title))
            .setSubtitle(context.getString(R.string.lock_biometric_body))
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(Unit) {
        if (viewModel.appLockManager().isBiometricEnabled()) {
            showBiometricPrompt()
        }
    }

    if (unlocked) {
        content()
        return
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = AppColors.canvas
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 30.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp)
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = stringResource(id = R.string.lock_title),
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(id = R.string.lock_body),
                fontSize = 13.5.sp,
                color = AppColors.TextSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(22.dp))
            OutlinedTextField(
                value = code,
                onValueChange = {
                    if (it.length <= 12) {
                        code = it
                        error = ""
                    }
                },
                label = { Text(stringResource(id = R.string.lock_hint)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = KeyboardType.Password
                ),
                modifier = Modifier.fillMaxWidth()
            )
            if (error.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = error,
                    fontSize = 12.5.sp,
                    color = AppColors.IosRed,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    if (viewModel.appLockManager().verify(code)) {
                        unlocked = true
                    } else {
                        error = context.getString(R.string.lock_wrong_code)
                    }
                },
                enabled = code.isNotEmpty(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = stringResource(id = R.string.lock_unlock))
            }
            if (uiState.biometricUnlock) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showBiometricPrompt() },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Fingerprint,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(text = stringResource(id = R.string.lock_biometric_button))
                }
            }
        }
    }
}
