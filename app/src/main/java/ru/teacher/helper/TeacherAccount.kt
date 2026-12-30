package ru.teacher.helper

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.*
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import ru.teacher.helper.TeacherLoginDiagnostics.Issue
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

internal object TeacherAccount {
    private var initialized = false
    @Volatile private var memoryOnly = false
    private val readiness = TeacherAccountReadiness(
        BuildConfig.AUTH_ENABLED,
        { runCatching { FirebaseAuth.getInstance() }.getOrNull() },
        { memoryOnly }
    )
    @Synchronized fun initialize() {
        if (initialized) return
        if (!BuildConfig.AUTH_ENABLED) { initialized = true; return }
        // Student reports must not remain in a persistent cache shared between accounts.
        memoryOnly = runCatching {
            FirebaseFirestore.getInstance().firestoreSettings =
                FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
        }.isSuccess
        initialized = true
    }
    fun cloudReady(): Boolean = readiness.cloudReady()
    fun auth(): FirebaseAuth? = readiness.auth()
    fun accountIssue(authAvailable: Boolean): Issue? = readiness.accountIssue(authAvailable)
    fun accountUiState() = readiness.uiState()
    private class LoginFailure(val issue: Issue): Exception()
    private fun credentialIssue(e: Exception): Issue = when(e) {
        is NoCredentialException -> Issue.NO_CREDENTIAL
        is GetCredentialProviderConfigurationException -> Issue.PROVIDER_CONFIG
        is GetCredentialUnsupportedException -> Issue.UNSUPPORTED
        is GetCredentialInterruptedException -> Issue.INTERRUPTED
        else -> Issue.GOOGLE_OTHER
    }
    suspend fun signIn(context: Context, auth: FirebaseAuth) {
        if(!BuildConfig.AUTH_ENABLED) throw LoginFailure(Issue.RELEASE_REQUIRED)
        val result = try {
            val manager = CredentialManager.create(context)
            val option = GetSignInWithGoogleOption.Builder(context.getString(R.string.default_web_client_id)).build()
            manager.getCredential(context, GetCredentialRequest.Builder().addCredentialOption(option).build())
        } catch(e: CancellationException) { throw e }
          catch(e: GetCredentialCancellationException) { throw e }
          catch(e: Exception) { throw LoginFailure(credentialIssue(e)) }
        val credential = result.credential
        if(credential !is CustomCredential || credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
            throw LoginFailure(Issue.GOOGLE_RESPONSE)
        val token = try { GoogleIdTokenCredential.createFrom(credential.data).idToken }
            catch(e: CancellationException) { throw e }
            catch(e: Exception) { throw LoginFailure(Issue.GOOGLE_RESPONSE) }
        if(token.isBlank()) throw LoginFailure(Issue.GOOGLE_RESPONSE)
        val user = try { auth.signInWithCredential(GoogleAuthProvider.getCredential(token,null)).await().user }
            catch(e: CancellationException) { throw e }
            catch(e: FirebaseNetworkException) { throw LoginFailure(Issue.NETWORK) }
            catch(e: FirebaseTooManyRequestsException) { throw LoginFailure(Issue.RATE_LIMIT) }
            catch(e: FirebaseAuthException) { throw LoginFailure(TeacherLoginDiagnostics.firebase(e.errorCode)) }
            catch(e: Exception) { throw LoginFailure(Issue.FIREBASE_OTHER) }
        if(user?.isEmailVerified != true) {
            auth.signOut()
            throw LoginFailure(Issue.UNVERIFIED)
        }
    }
    suspend fun signOut(context: Context, auth: FirebaseAuth) {
        auth.signOut()
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }
    fun message(e: Throwable): String = when(e) {
        is GetCredentialCancellationException -> ""
        is LoginFailure -> e.issue.userMessage()
        else -> Issue.UNEXPECTED.userMessage()
    }
}

@Composable
private fun accountUser(auth: FirebaseAuth?): FirebaseUser? {
    var user by remember(auth) { mutableStateOf(auth?.currentUser) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { user = it.currentUser }
        auth?.addAuthStateListener(listener)
        onDispose { auth?.removeAuthStateListener(listener) }
    }
    return user
}

@Composable
internal fun TeacherAccountShortcut(onOpen: () -> Unit) {
    val user = accountUser(TeacherAccount.auth())
    val colors = MaterialTheme.colorScheme
    Surface(color = colors.surface, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(12.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
            Surface(shape=CircleShape,color=colors.primaryContainer,modifier=Modifier.size(38.dp)) {
                Box(contentAlignment=Alignment.Center) { Text(user?.displayName?.trim()?.firstOrNull()?.uppercase() ?: "G", color=colors.primary, fontWeight=FontWeight.Bold) }
            }
            Column(Modifier.weight(1f)) {
                Text(user?.displayName ?: "Войти в TeacherHelper", fontWeight=FontWeight.SemiBold)
                Text(if(user==null) "Google · для обмена заданиями" else "Аккаунт и настройки", style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            }
            Text("›",color=colors.primary)
        }
    }
}

@Composable
internal fun TeacherAccountCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf(TeacherAccount.accountUiState()) }
    val auth = account.auth
    val user = accountUser(auth)
    val canSignIn = account.canSignIn
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    Text("Аккаунт", style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(user?.displayName ?: "Учитесь без регистрации",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
            Text(user?.email ?: "Войдите через Google, чтобы получать и назначать работы. Словари, тесты и локальный ИИ доступны и без аккаунта.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if (user==null) {
                Button(onClick={
                    if(!busy && auth != null) {
                        busy=true; message=""
                        scope.launch {
                            try { TeacherAccount.signIn(context, auth) }
                            catch(e: CancellationException){throw e}
                            catch(e: Exception){message=TeacherAccount.message(e)}
                            finally{busy=false}
                        }
                    }
                }, modifier=Modifier.fillMaxWidth(),enabled=!busy && canSignIn) {
                    if(busy) CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp)
                    else { Text("G",fontWeight=FontWeight.Bold);Spacer(Modifier.width(10.dp));Text("Войти через Google") }
                }
                if (account.canRetry) {
                    OutlinedButton(onClick={
                        message=""
                        account=TeacherAccount.accountUiState()
                    },modifier=Modifier.fillMaxWidth(),enabled=!busy) { Text("Повторить подключение") }
                }
            } else {
                OutlinedButton(onClick={
                    auth?.let { active -> scope.launch { busy=true;try { TeacherAccount.signOut(context, active) } finally{busy=false} } }
                },enabled=!busy && auth!=null) { Text("Выйти из аккаунта") }
            }
            account.issue?.let { issue ->
                Text(issue.userMessage(),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if(message.isNotEmpty()) Text(message,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        }
    }
}
