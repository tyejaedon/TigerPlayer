package com.tigerplayer.ui.library

import android.os.Build
import androidx.annotation.RequiresExtension
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.tigerplayer.ui.KeyboardTestTags
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.tigerplayer.engine.CleartextNotAcknowledgedException
import com.tigerplayer.ui.player.PlayerViewModel
import com.tigerplayer.ui.theme.WitcherIcons
import com.tigerplayer.ui.theme.bounceClick
import com.tigerplayer.ui.theme.glassEffect

@RequiresExtension(extension = Build.VERSION_CODES.TIRAMISU, version = 15)
@Composable
fun NavidromeLoginScreen(
    viewModel: PlayerViewModel,
    onLoginSuccess: () -> Unit,
    onBackClick: () -> Unit
) {
    var serverUrl by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    // Set only when NetworkEngine rejects an unencrypted server address pending explicit
    // user acknowledgement (issue #47) - see CleartextNotAcknowledgedException.
    var pendingCleartextUrl by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    fun attemptConnect(allowCleartext: Boolean) {
        isLoading = true
        errorMessage = null

        scope.launch {
            viewModel.connectToNavidrome(serverUrl, username, password, allowCleartext)
                .onSuccess {
                    // The library is already refreshing in the background!
                    onLoginSuccess()
                }
                .onFailure { error ->
                    if (error is CleartextNotAcknowledgedException) {
                        pendingCleartextUrl = error.url
                    } else {
                        errorMessage = error.message ?: "Authentication failed"
                    }
                }
            isLoading = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        // --- 1. Top Bar ---
        Box(modifier = Modifier.fillMaxSize()) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.padding(16.dp).statusBarsPadding()
            ) {
                Icon(WitcherIcons.Back, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
            }
        }

        // --- 2. The Login "Terminal" Card ---
        Column(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .testTag(KeyboardTestTags.NAVIDROME_LOGIN_CARD)
                .glassEffect(MaterialTheme.shapes.extraLarge)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.4f), MaterialTheme.shapes.extraLarge)
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = WitcherIcons.Cloud, // Use a cloud or server icon
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(64.dp)
            )

            Text(
                text = "LINK ARCHIVE",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                letterSpacing = 2.sp,
                modifier = Modifier.padding(vertical = 16.dp)
            )

            // Server URL Input
            LoginField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                label = "Server URL",
                placeholder = "https://192.168.1.100:4533",
                modifier = Modifier.testTag(KeyboardTestTags.NAVIDROME_SERVER_URL),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                )
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Username Input
            LoginField(
                value = username,
                onValueChange = { username = it },
                label = "Username",
                modifier = Modifier.testTag(KeyboardTestTags.NAVIDROME_USERNAME),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(
                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                )
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Password Input (Masked)
            LoginField(
                value = password,
                onValueChange = { password = it },
                label = "Password",
                isPassword = true,
                modifier = Modifier.testTag(KeyboardTestTags.NAVIDROME_PASSWORD),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        keyboardController?.hide()
                        if (!isLoading && serverUrl.isNotBlank() && username.isNotBlank()) {
                            attemptConnect(allowCleartext = false)
                        }
                    }
                )
            )

            errorMessage?.let { message ->
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 16.dp)
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            // --- THE RITUAL BUTTON (Executes the MD5 Ping) ---
            Button(
                onClick = { attemptConnect(allowCleartext = false) },
                enabled = !isLoading && serverUrl.isNotBlank() && username.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .bounceClick { },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = CircleShape
            ) {
                if (isLoading) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(24.dp))
                } else {
                    Text("INITIATE SYNC", fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    }

    // --- CLEARTEXT ACKNOWLEDGEMENT (issues #47, #549) ---
    // Option A: network_security_config.xml permits cleartext so user-entered LAN/RFC1918
    // Navidrome servers can connect; OkHttp enforces HTTPS-only everywhere else and restricts
    // HTTP strictly to the host:port consented here (blocking redirects to other HTTP hosts).
    pendingCleartextUrl?.let { url ->
        AlertDialog(
            onDismissRequest = { pendingCleartextUrl = null },
            title = { Text("Unencrypted connection") },
            text = {
                Text(
                    "\"$url\" is not using HTTPS. Your Navidrome username and password will be " +
                        "sent in plain text over the network. Only continue if this server is on " +
                        "a network you trust."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingCleartextUrl = null
                    attemptConnect(allowCleartext = true)
                }) { Text("Connect anyway") }
            },
            dismissButton = {
                TextButton(onClick = { pendingCleartextUrl = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun LoginField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    isPassword: Boolean = false,
    modifier: Modifier = Modifier,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)) },
        placeholder = { if (placeholder.isNotEmpty()) Text(placeholder) },
        visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface
        ),
        singleLine = true
    )
}
