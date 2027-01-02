package com.osei.browser.ui

import android.app.Application
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.ktx.auth
import com.google.firebase.ktx.Firebase
import com.osei.browser.data.FirestoreSyncRepository
import com.osei.browser.data.UserProfileData
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await

class AccountViewModel(application: Application) : AndroidViewModel(application) {
    private val auth = Firebase.auth
    private val firestoreRepo = FirestoreSyncRepository()

    private val _userState = MutableStateFlow(auth.currentUser)
    val userState: StateFlow<com.google.firebase.auth.FirebaseUser?> = _userState.asStateFlow()

    private val _profileState = MutableStateFlow<UserProfileData?>(null)
    val profileState: StateFlow<UserProfileData?> = _profileState.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _successMessage = MutableStateFlow<String?>(null)
    val successMessage: StateFlow<String?> = _successMessage.asStateFlow()

    private val _resendCooldownSeconds = MutableStateFlow(0)
    val resendCooldownSeconds: StateFlow<Int> = _resendCooldownSeconds.asStateFlow()
    private var lastResendAttemptAt = 0L

    init {
        auth.addAuthStateListener { firebaseAuth ->
            val u = firebaseAuth.currentUser
            _userState.value = u
            if (u != null) {
                viewModelScope.launch {
                    val fallback = UserProfileData(
                        uid = u.uid,
                        displayName = u.displayName?.takeIf { it.isNotBlank() }
                            ?: u.email?.substringBefore('@')
                            ?: "Osei User",
                        email = u.email ?: "",
                        photoURL = u.photoUrl?.toString() ?: ""
                    )
                    val loaded = runCatching { firestoreRepo.ensureProfileExists(fallback) }
                        .getOrElse { firestoreRepo.getProfile(u.uid) ?: fallback }
                    _profileState.value = loaded
                }
            } else {
                _profileState.value = null
            }
        }
    }

    fun clearMessages() {
        _errorMessage.value = null
        _successMessage.value = null
    }

    fun signUp(name: String, email: String, pass: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _loading.value = true
            clearMessages()
            try {
                val res = auth.createUserWithEmailAndPassword(email.trim(), pass).await()
                res.user?.let { u ->
                    val profile = UserProfileData(
                        uid = u.uid,
                        displayName = name.trim().ifBlank { "Osei User" },
                        email = email.trim()
                    )
                    firestoreRepo.saveProfile(profile)
                    try { u.sendEmailVerification().await() } catch (_: Exception) {}
                    _profileState.value = profile
                    _successMessage.value = "Account created! Verification email sent."
                    onDone()
                }
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Sign up failed."
            } finally {
                _loading.value = false
            }
        }
    }

    fun signIn(email: String, pass: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _loading.value = true
            clearMessages()
            try {
                auth.signInWithEmailAndPassword(email.trim(), pass).await()
                _successMessage.value = "Signed in successfully."
                onDone()
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Sign in failed."
            } finally {
                _loading.value = false
            }
        }
    }

    fun sendPasswordReset(email: String, onDone: () -> Unit) {
        viewModelScope.launch {
            _loading.value = true
            clearMessages()
            try {
                auth.sendPasswordResetEmail(email.trim()).await()
                _successMessage.value = "Password reset email sent."
                onDone()
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Password reset failed."
            } finally {
                _loading.value = false
            }
        }
    }

    fun resendVerification() {
        if (_resendCooldownSeconds.value > 0 || _loading.value) return
        val current = auth.currentUser
        if (current == null) {
            _errorMessage.value = "Please sign in before requesting an email verification link."
            return
        }
        viewModelScope.launch {
            _loading.value = true
            clearMessages()
            lastResendAttemptAt = SystemClock.elapsedRealtime()
            _resendCooldownSeconds.value = 60
            launch {
                while (_resendCooldownSeconds.value > 0) {
                    delay(1_000)
                    _resendCooldownSeconds.value = (_resendCooldownSeconds.value - 1).coerceAtLeast(0)
                }
            }
            try {
                current.sendEmailVerification().await()
                _successMessage.value = "Verification email sent. Check your inbox and spam folder."
            } catch (e: Exception) {
                val detail = (e.message ?: e.localizedMessage ?: "").lowercase()
                _errorMessage.value = if (
                    detail.contains("too many") || detail.contains("blocked all requests") ||
                    detail.contains("unusual activity") || detail.contains("quota")
                ) {
                    "Firebase has temporarily limited verification requests from this device. Please wait before trying again; do not keep tapping Resend."
                } else {
                    "Could not send the verification email. Please try again after the cooldown."
                }
            } finally {
                _loading.value = false
            }
        }
    }

    fun refreshVerification(onRefreshed: () -> Unit) {
        viewModelScope.launch {
            _loading.value = true
            clearMessages()
            try {
                auth.currentUser?.reload()?.await()
                _userState.value = auth.currentUser
                if (auth.currentUser?.isEmailVerified == true) {
                    _successMessage.value = "Email is verified!"
                } else {
                    _errorMessage.value = "Email not verified yet. Check your inbox."
                }
                onRefreshed()
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Failed to refresh verification."
            } finally {
                _loading.value = false
            }
        }
    }

    fun updateProfile(displayName: String, bio: String, engine: String, sync: Boolean) {
        val u = auth.currentUser ?: return
        viewModelScope.launch {
            _loading.value = true
            clearMessages()
            try {
                val current = _profileState.value
                val safeDisplayName = displayName.trim().ifBlank {
                    u.email?.substringBefore('@') ?: "Osei User"
                }
                val updated = UserProfileData(
                    uid = u.uid,
                    displayName = safeDisplayName,
                    email = u.email ?: "",
                    photoURL = current?.photoURL ?: "",
                    bio = bio.trim(),
                    preferredSearchEngine = engine,
                    syncEnabled = sync
                )
                firestoreRepo.saveProfile(updated)
                _profileState.value = updated
                _successMessage.value = "Profile updated."
            } catch (e: Exception) {
                _errorMessage.value = e.localizedMessage ?: "Failed to update profile."
            } finally {
                _loading.value = false
            }
        }
    }

    fun signOut() {
        auth.signOut()
        _profileState.value = null
        _successMessage.value = "Signed out."
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    viewModel: AccountViewModel,
    onBack: () -> Unit
) {
    val user by viewModel.userState.collectAsState()
    val profile by viewModel.profileState.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.errorMessage.collectAsState()
    val success by viewModel.successMessage.collectAsState()
    val resendCooldown by viewModel.resendCooldownSeconds.collectAsState()

    var mode by remember { mutableStateOf<AuthMode>(AuthMode.SIGN_IN) }

    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var nameInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    var editName by remember { mutableStateOf("") }
    var editBio by remember { mutableStateOf("") }
    var editEngine by remember { mutableStateOf("duckduckgo") }
    var editSync by remember { mutableStateOf(true) }

    LaunchedEffect(profile) {
        profile?.let {
            editName = it.displayName
            editBio = it.bio
            editEngine = it.preferredSearchEngine
            editSync = it.syncEnabled
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (user == null) "Osei Browser Account" else "Account & Sync") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            error?.let {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(it, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 13.sp)
                    }
                }
            }

            success?.let {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(it, color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 13.sp)
                    }
                }
            }

            if (user == null) {
                // Auth Tabs
                TabRow(selectedTabIndex = when (mode) {
                    AuthMode.SIGN_IN -> 0
                    AuthMode.SIGN_UP -> 1
                    AuthMode.FORGOT -> 2
                }) {
                    Tab(
                        selected = mode == AuthMode.SIGN_IN,
                        onClick = { mode = AuthMode.SIGN_IN; viewModel.clearMessages() },
                        text = { Text("Sign In") }
                    )
                    Tab(
                        selected = mode == AuthMode.SIGN_UP,
                        onClick = { mode = AuthMode.SIGN_UP; viewModel.clearMessages() },
                        text = { Text("Register") }
                    )
                    Tab(
                        selected = mode == AuthMode.FORGOT,
                        onClick = { mode = AuthMode.FORGOT; viewModel.clearMessages() },
                        text = { Text("Reset") }
                    )
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = when (mode) {
                                AuthMode.SIGN_IN -> "Sign in to sync bookmarks & history"
                                AuthMode.SIGN_UP -> "Create your Osei Browser account"
                                AuthMode.FORGOT -> "Reset your account password"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )

                        if (mode == AuthMode.SIGN_UP) {
                            OutlinedTextField(
                                value = nameInput,
                                onValueChange = { nameInput = it },
                                label = { Text("Full Name") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        OutlinedTextField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            label = { Text("Email Address") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (mode != AuthMode.FORGOT) {
                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it },
                                label = { Text("Password (min 8 chars)") },
                                singleLine = true,
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = null)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Button(
                            onClick = {
                                when (mode) {
                                    AuthMode.SIGN_IN -> viewModel.signIn(emailInput, passwordInput) { onBack() }
                                    AuthMode.SIGN_UP -> viewModel.signUp(nameInput, emailInput, passwordInput) { mode = AuthMode.SIGN_IN }
                                    AuthMode.FORGOT -> viewModel.sendPasswordReset(emailInput) { mode = AuthMode.SIGN_IN }
                                }
                            },
                            enabled = !loading && emailInput.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (loading) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = MaterialTheme.colorScheme.onPrimary)
                            } else {
                                Text(
                                    when (mode) {
                                        AuthMode.SIGN_IN -> "Sign In"
                                        AuthMode.SIGN_UP -> "Create Account"
                                        AuthMode.FORGOT -> "Send Reset Link"
                                    }
                                )
                            }
                        }
                    }
                }
            } else {
                // Signed In Account Panel
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = (profile?.displayName?.take(1) ?: user?.email?.take(1) ?: "O").uppercase(),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp
                                )
                            }
                            Column {
                                Text(profile?.displayName ?: user?.displayName ?: "Osei User", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Text(user?.email ?: "", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Email Verified:", fontSize = 13.sp)
                            if (user?.isEmailVerified == true) {
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text("Verified", modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedButton(
                                        onClick = { viewModel.resendVerification() },
                                        enabled = !loading && resendCooldown == 0,
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Text(if (resendCooldown > 0) "Resend (${resendCooldown}s)" else "Resend", fontSize = 11.sp)
                                    }
                                    Button(onClick = { viewModel.refreshVerification {} }, modifier = Modifier.height(32.dp)) {
                                        Text("Check", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Profile & Sync Settings
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Cloud Sync & Profile Settings", fontWeight = FontWeight.Bold, fontSize = 15.sp)

                        OutlinedTextField(
                            value = editName,
                            onValueChange = { editName = it },
                            label = { Text("Display Name") },
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = editBio,
                            onValueChange = { editBio = it },
                            label = { Text("Bio / Note") },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Enable Cloud Sync", fontSize = 14.sp)
                            Switch(
                                checked = editSync,
                                onCheckedChange = { editSync = it }
                            )
                        }

                        Button(
                            onClick = { viewModel.updateProfile(editName, editBio, editEngine, editSync) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Save Profile")
                        }
                    }
                }

                OutlinedButton(
                    onClick = { viewModel.signOut() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Sign Out")
                }
            }
        }
    }
}

enum class AuthMode {
    SIGN_IN, SIGN_UP, FORGOT
}
