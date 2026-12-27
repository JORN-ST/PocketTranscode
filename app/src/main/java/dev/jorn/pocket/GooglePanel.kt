package dev.jorn.pocket

import android.accounts.Account
import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.credentials.*
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.*
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

internal object ExportSession {
    val token=AtomicReference<String?>()
}

@Composable
internal fun ComponentActivity.GooglePanel(result:Uri?,busy:Boolean) {
    val manager=remember{CredentialManager.create(this)}
    val scope=rememberCoroutineScope()
    val prefs=remember{getSharedPreferences("google",0)}
    var email by remember{mutableStateOf(prefs.getString("account",null))}
    var status by rememberSaveable{mutableStateOf("")}
    var processing by remember{mutableStateOf(false)}
    var source by rememberSaveable{mutableStateOf<Uri?>(null)}
    var desired by rememberSaveable{mutableStateOf<String?>(null)}
    val clientId=BuildConfig.GOOGLE_WEB_CLIENT_ID
    val scopes=remember{listOf(Scope("https://www.googleapis.com/auth/drive.file"))}
    val enabled=!busy&&!processing
    fun forget(){
        prefs.edit().remove("account").apply()
        email=null
        desired=null
        ExportSession.token.set(null)
        scope.launch {
            status=runCatching{manager.clearCredentialState(ClearCredentialStateRequest())}
                .fold({"Wylogowano"},{"Sesja lokalna zakończona"})
        }
    }
    fun send(to:Uri?,token:String?){
        val from=source?:return
        if(Native.state.value.busy || (token!=null && email!=desired)) {
            status="Spróbuj ponownie po zakończeniu bieżącego zadania."
            return
        }
        ExportSession.token.set(token)
        val service=Intent(this,ConversionService::class.java).setData(from).setAction("export")
        if(to!=null) service.putExtra("destination",to.toString())
        runCatching {startForegroundService(service)}.onFailure{
            ExportSession.token.set(null)
            status="Nie można rozpocząć eksportu."
        }
        source=null
    }
    fun authorized(grant:AuthorizationResult){
        processing=false
        val access=grant.accessToken
        if(access.isNullOrEmpty() || !grant.grantedScopes.contains(scopes.first().scopeUri)){
            status="Nie przyznano dostępu do plików aplikacji."
            return
        }
        status=""
        send(null,access)
    }
    val resolve=rememberLauncherForActivityResult(StartIntentSenderForResult()){r->
        processing=false
        if(r.resultCode==Activity.RESULT_OK && r.data!=null)
            runCatching { authorized(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(r.data)) }
                .onFailure{status="Nie udało się potwierdzić zgody."}
        else status="Anulowano zgodę na dostęp do Dysku."
    }
    val picker=rememberLauncherForActivityResult(StartActivityForResult()){r->
        val uri=r.data?.data
        if(r.resultCode==Activity.RESULT_OK && uri!=null) send(uri,null)
        else {source=null;status="Anulowano wybór folderu."}
    }
    fun choose(uri:Uri){
        source=uri
        status=""
        val type=contentResolver.getType(uri)?:"video/mp4"
        val ext=extensions.getOrNull(types.indexOf(type))?:"mp4"
        val destination=Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(type).putExtra(Intent.EXTRA_TITLE,"Pocket-${System.currentTimeMillis()}.$ext")
        runCatching { picker.launch(destination) }.onFailure {status="Brak systemowego selektora plików."}
    }
    var expanded by rememberSaveable{mutableStateOf(false)}
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        if(result!=null) {
            Button(enabled=enabled,modifier=Modifier.fillMaxWidth(),onClick={
                val share=Intent(Intent.ACTION_SEND).apply {
                    type=contentResolver.getType(result)?:"video/*"
                    setPackage("com.google.android.apps.docs")
                    putExtra(Intent.EXTRA_STREAM,result)
                    clipData=android.content.ClipData.newUri(contentResolver,"Film",result)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    startActivity(share)
                    status="Dokończ zapis i sprawdź stan przesyłania w aplikacji Dysk."
                } catch (_:android.content.ActivityNotFoundException) {
                    status="Brak aplikacji Dysk. Wybierz folder w systemowym oknie zapisu."
                } catch (_:SecurityException) {
                    status="Nie można przekazać filmu. Wybierz folder poniżej."
                }
            }) { Text("Otwórz w Dysku Google") }
            OutlinedButton(onClick={choose(result)},enabled=enabled,modifier=Modifier.fillMaxWidth()){
                Text("Zapisz kopię • wybierz Dysk Google")
            }
            Text("Wybierz Dysk w menu lokalizacji, a następnie konto i folder.",color=MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick={expanded=!expanded}){
            Text(if(expanded) "Konto Google  −" else "Konto Google  +")
        }
        if(expanded){
            if(clientId.isBlank()){
                Text("Logowanie w aplikacji wymaga konfiguracji OAuth. Możesz użyć konta w systemowym selektorze Dysku.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val current=email
                if(current!=null) Text(current,color=MaterialTheme.colorScheme.onSurface)
                OutlinedButton(enabled=enabled,onClick={
                    processing=true
                    scope.launch {
                        try {
                            val option=GetSignInWithGoogleOption.Builder(clientId).build()
                            val request=GetCredentialRequest.Builder().addCredentialOption(option).build()
                            val credential=manager.getCredential(this@GooglePanel,request).credential
                            require(credential is CustomCredential &&
                                credential.type==GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
                            val account=GoogleIdTokenCredential.createFrom(credential.data)
                            val address=requireNotNull(account.email)
                            require(address.isNotBlank())
                            prefs.edit().putString("account",address).apply()
                            email=address
                            status="Wybrano konto"
                        }catch(e:androidx.credentials.exceptions.GetCredentialCancellationException){
                            status="Anulowano logowanie"
                        }catch(e:Exception){status="Logowanie nie powiodło się. Sprawdź konto i OAuth."}
                        finally{processing=false}
                    }
                }){ Text(if(current==null)"Zaloguj się przez Google" else "Zmień konto Google") }
                if(current!=null){
                    val account=Account(current,"com.google")
                    if(result!=null){
                        Button(enabled=enabled,onClick={
                            source=result
                            desired=current
                            processing=true
                            val request=AuthorizationRequest.builder().setAccount(account).setRequestedScopes(scopes).build()
                            Identity.getAuthorizationClient(this@GooglePanel).authorize(request)
                                .addOnSuccessListener(this@GooglePanel){grant->
                                    val pending=grant.pendingIntent
                                    if(grant.hasResolution() && pending!=null)
                                        resolve.launch(IntentSenderRequest.Builder(pending).build())
                                    else authorized(grant)
                                }.addOnFailureListener(this@GooglePanel){processing=false;status="Odmowa dostępu do Dysku."}
                        }){Text("Wyślij na Mój dysk")}
                    }
                    Row {
                        TextButton(enabled=enabled,onClick={forget()}){Text("Wyloguj")}
                        TextButton(enabled=enabled,onClick={
                            processing=true
                            val request=RevokeAccessRequest.builder().setAccount(account).setScopes(scopes).build()
                            Identity.getAuthorizationClient(this@GooglePanel).revokeAccess(request)
                                .addOnSuccessListener(this@GooglePanel){processing=false;forget()}
                                .addOnFailureListener(this@GooglePanel){processing=false;status="Nie udało się cofnąć dostępu."}
                        }){Text("Odłącz Dysk")}
                    }
                }
            }
        }
        if(status.isNotBlank()) Text(status,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
