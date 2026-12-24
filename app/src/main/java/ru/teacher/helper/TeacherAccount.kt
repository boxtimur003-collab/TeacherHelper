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
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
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
    @Synchronized fun initialize() {
        if (initialized) return
        // Student reports must not remain in a persistent cache shared between accounts.
        memoryOnly = runCatching {
            FirebaseFirestore.getInstance().firestoreSettings =
                FirebaseFirestoreSettings.Builder()
                    .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build()).build()
        }.isSuccess
        initialized = true
    }
    fun cloudReady(): Boolean = BuildConfig.AUTH_ENABLED && memoryOnly
    fun auth(): FirebaseAuth? = if(!cloudReady()) null else runCatching { FirebaseAuth.getInstance() }.getOrNull()
    suspend fun signIn(context: Context) {
        check(BuildConfig.AUTH_ENABLED) { "Вход доступен в подписанной версии приложения." }
        val auth = auth() ?: error("Не удалось подключиться к сервису аккаунтов.")
        val manager = CredentialManager.create(context)
        val option = GetSignInWithGoogleOption.Builder(context.getString(R.string.default_web_client_id)).build()
        val result = manager.getCredential(context, GetCredentialRequest.Builder().addCredentialOption(option).build())
        val credential = result.credential
        check(credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) { "Google не вернул данные входа." }
        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
        val user = auth.signInWithCredential(GoogleAuthProvider.getCredential(token,null)).await().user
        if(user?.isEmailVerified != true) {
            auth.signOut()
            error("Не удалось подтвердить адрес Google.")
        }
    }
    suspend fun signOut(context: Context) {
        auth()?.signOut()
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }
    fun message(e: Throwable): String = when(e) {
        is GetCredentialCancellationException -> ""
        is NoCredentialException -> "На устройстве нет доступного Google-аккаунта. Добавьте его в настройках Android."
        is FirebaseNetworkException -> "Нет связи с сервисом входа. Проверьте интернет."
        is IllegalStateException -> e.message.orEmpty().take(120)
        else -> "Не удалось войти через Google. Проверьте интернет и обновление сервисов Google Play."
    }
}

@Composable
private fun accountUser(): FirebaseUser? {
    val auth = remember { TeacherAccount.auth() }
    var user by remember { mutableStateOf(auth?.currentUser) }
    DisposableEffect(auth) {
        val listener = FirebaseAuth.AuthStateListener { user = it.currentUser }
        auth?.addAuthStateListener(listener)
        onDispose { auth?.removeAuthStateListener(listener) }
    }
    return user
}

@Composable
internal fun TeacherAccountShortcut(onOpen: () -> Unit) {
    val user = accountUser()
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
    val user = accountUser()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    Text("Аккаунт", style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
    Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(user?.displayName ?: "Учитесь без регистрации",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.SemiBold)
            Text(user?.email ?: "Войдите через Google, чтобы получать и назначать работы. Словари, тесты и локальный ИИ доступны и без аккаунта.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
            if (user==null) {
                Button(onClick={
                    scope.launch {
                        busy=true; message=""
                        try { TeacherAccount.signIn(context) }
                        catch(e: CancellationException){throw e}
                        catch(e: Exception){message=TeacherAccount.message(e)}
                        finally{busy=false}
                    }
                }, modifier=Modifier.fillMaxWidth(),enabled=!busy && TeacherAccount.cloudReady()) {
                    if(busy) CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp)
                    else { Text("G",fontWeight=FontWeight.Bold);Spacer(Modifier.width(10.dp));Text("Войти через Google") }
                }
                if(!BuildConfig.AUTH_ENABLED) Text("Google-вход доступен только в подписанном релизе.", style=MaterialTheme.typography.bodySmall)
                else if(!TeacherAccount.cloudReady()) Text("Облачные работы временно недоступны. Локальные функции работают.",style=MaterialTheme.typography.bodySmall)
            } else {
                OutlinedButton(onClick={
                    scope.launch { busy=true;try { TeacherAccount.signOut(context) } finally{busy=false} }
                },enabled=!busy) { Text("Выйти из аккаунта") }
            }
            if(message.isNotEmpty()) Text(message,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall)
        }
    }
}
