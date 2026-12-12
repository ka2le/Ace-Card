package dev.kalle.discgolf

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class CourseReadFailure(val message: String, val connection: Boolean)
internal fun courseReadFailure(error: Exception, detail: String) = CourseReadFailure(
    if (error is ChatFailure && error.status in 200..299) (if (AppLanguage.swedish) "Modellen gav ett svar som inte gick att använda. Utkastet finns kvar. $detail" else "The model returned an unusable response. Your draft was kept. $detail") else detail,
    !(error is ChatFailure && error.status in 200..299) && error !is org.json.JSONException
)

data class ChatAccount(val client: String, val label: String, val signedIn: Boolean)
data class ChatState(
    val accounts: List<ChatAccount> = emptyList(), val active: String = "", val models: List<ChatModel> = emptyList(),
    val model: String = ChatProtocol.DEFAULT_MODEL, val text: String = "", val messages: List<ChatMessage> = emptyList(),
    val busy: Boolean = false, val signingIn: Boolean = false, val allowed: Boolean = false,
    val status: String = "", val error: String = "", val welcome: Boolean = false, val retryClient: String = ""
) {
    val modelReady get() = allowed && models.any { it.slug == model }
}

class ChatWorkbench(context: Context, private val scope: CoroutineScope,
    private val onOutput: (String, String) -> Unit = { _, _ -> },
) {
    val state = MutableStateFlow(ChatState())
    private val storage=ChatCredentials(context)
    private var records=JSONObject()
    private var ready=false
    private var foreground=false
    private val loginForeground=MutableStateFlow(false)
    private var work: Job?=null
    private var login: Job?=null
    private var epoch=0
    private val storageGate=Mutex()
    private val http=OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(20,TimeUnit.SECONDS).readTimeout(45,TimeUnit.SECONDS).callTimeout(120,TimeUnit.SECONDS).build()
    init {
        scope.launch {
            try {
                records=withContext(Dispatchers.IO) { storage.load().also(storage::save) }; ready=true
                publishAccounts()
                if(foreground && state.value.allowed) refreshModels()
            } catch(_: Exception) { state.value=state.value.copy(error="Cannot open protected ChatGPT credentials") }
        }
    }
    private fun accounts()=records.getJSONArray("accounts")
    private fun account(client: String=state.value.active): JSONObject? = (0 until accounts().length()).map { accounts().getJSONObject(it) }.firstOrNull { it.getString("client_id")==client }
    private fun publishAccounts() {
        val active=records.optString("active")
        val a=account(active)
        state.value=state.value.copy(accounts=(0 until accounts().length()).map { i ->
            val row=accounts().getJSONObject(i)
            ChatAccount(row.getString("client_id"),row.getString("label"),row.optString("access_token").isNotBlank())
        },active=active,allowed=a?.let { permitted(it) && it.optString("access_token").isNotBlank() }==true,
            model=a?.optString("model",ChatProtocol.DEFAULT_MODEL) ?: ChatProtocol.DEFAULT_MODEL,retryClient=records.optString("pending_login"))
    }
    private fun permitted(a: JSONObject)=a.optString("scope").split(' ').contains("chatgpt.tokens.use.direct")
    private suspend fun save() = withContext(NonCancellable) {
        storageGate.withLock { val snapshot=JSONObject(records.toString()); withContext(Dispatchers.IO) { storage.save(snapshot) } }
    }
    private fun failureMessage(t: Throwable): String {
        // Never show arbitrary response bodies, URLs, headers, tokens, or prompts in diagnostics.
        return when(t) {
            is ChatFailure -> if (t.param in listOf("reasoning", "reasoning.effort") &&
                t.code in listOf("unsupported_value", "unsupported_parameter", "invalid_parameter", "invalid_value"))
                (if (AppLanguage.swedish) "Det går inte att stänga av resonemang för ${state.value.model}. Välj en kompatibel modell." else "Thinking off is unavailable for ${state.value.model} · choose a compatible model")
                else t.message.orEmpty()
            is java.net.SocketTimeoutException -> "Connection timed out; try again"
            is java.net.UnknownHostException -> "DNS lookup failed; check the connection and try again"
            is javax.net.ssl.SSLException -> "Secure connection failed; check the connection and try again"
            is java.net.ConnectException -> "Cannot reach OpenAI; check the connection and try again"
            is IOException -> "Connection failed; try again"
            is IllegalArgumentException, is IllegalStateException -> t.message.orEmpty().take(180)
            else -> "ChatGPT request failed"
        }
    }
    private fun failure(t: Throwable) {
        state.value=state.value.copy(error=failureMessage(t),status="Failed")
    }
    private suspend fun <T> loginStep(name: String, block: suspend ()->T): T {
        state.value=state.value.copy(status=name)
        try { return block() }
        catch(t: CancellationException) { throw t }
        catch(t: Throwable) {
            failure(t)
            state.value=state.value.copy(error="${retainedMessage(name)} · ${retainedMessage(state.value.error)}")
            throw LoginStepFailure()
        }
    }
    private class LoginStepFailure: Exception()
    private suspend fun <T> request(req: Request, body: (Response)->T): T = suspendCancellableCoroutine { pending ->
        val call=http.newCall(req)
        pending.invokeOnCancellation { call.cancel() }
        call.enqueue(object: Callback {
            override fun onFailure(call: Call,e: IOException) { if(pending.isActive) pending.resumeWithException(e) }
            override fun onResponse(call: Call,response: Response) {
                try { val result=response.use(body); if(pending.isActive) pending.resume(result) }
                catch(t: Throwable) { if(pending.isActive) pending.resumeWithException(t) }
            }
        })
    }
    private fun json(response: Response): JSONObject {
        val source=response.body?.source() ?: error(uiText("Empty response", "Tomt svar"))
        require(!source.request(1048577)) { uiText("Response too large", "Svaret är för stort") }
        val content=source.readUtf8()
        val parsed=runCatching { JSONObject(content) }.getOrElse { JSONObject() }
        if(!response.isSuccessful) {
            val code=parsed.optJSONObject("error")?.optString("code").orEmpty().ifBlank { parsed.optString("error").takeIf { !it.startsWith("{") }.orEmpty() }
            throw ChatFailure(response.code,code.filter { it.isLetterOrDigit() || it=='_' }.take(100),response.header("x-request-id").orEmpty().take(100))
        }
        return parsed
    }
    private suspend fun get(url: String, token: String?=null): JSONObject = request(Request.Builder().url(url).apply { if(token!=null) header("Authorization","Bearer $token") }.build(),::json)
    private suspend fun form(url: String, values: Map<String,String>): JSONObject = request(Request.Builder().url(url)
        .post(FormBody.Builder().apply { values.forEach { (k,v)->add(k,v) } }.build()).build(),::json)
    private suspend fun discovery(): JSONObject = get("${ChatProtocol.ISSUER}/.well-known/openid-configuration").also {
        require(it.getString("issuer")==ChatProtocol.ISSUER) { uiText("Invalid identity provider", "Ogiltig identitetsleverantör") }
        listOf("jwks_uri","revocation_endpoint").forEach { field ->
            val url=it.getString(field).toHttpUrl()
            require(url.scheme=="https" && url.host=="auth.openai.com" && url.port==443 && url.username.isEmpty() && url.password.isEmpty()) { uiText("Invalid identity endpoint", "Ogiltig adress för identitetstjänsten") }
        }
    }
    private suspend fun identity(token: String, client: String, nonce: String?, subject: String?=null): JSONObject {
        val discovery=discovery()
        return ChatProtocol.validateIdentity(token,get(discovery.getString("jwks_uri")),client,nonce,subject)
    }
    private fun updateTokens(a: JSONObject,tokens: JSONObject) {
        require(tokens.getString("token_type").equals("Bearer",true)) { uiText("Unsupported token type", "Tokentypen stöds inte") }
        require(tokens.getString("access_token").isNotBlank()) { uiText("Missing access token", "Åtkomsttoken saknas") }
        a.put("access_token",tokens.getString("access_token"))
        if(tokens.has("refresh_token")) a.put("refresh_token",tokens.getString("refresh_token"))
        if(tokens.has("id_token")) a.put("id_token",tokens.getString("id_token"))
        if(tokens.has("scope")) a.put("scope",tokens.getString("scope"))
        a.put("expires_at",System.currentTimeMillis()+tokens.getLong("expires_in")*1000)
        a.put("earliest_refresh_at",tokens.optLong("earliest_refresh_at",0))
    }
    private suspend fun access(): String {
        val a=account() ?: error(uiText("Continue with ChatGPT first", "Fortsätt med ChatGPT först"))
        check(permitted(a)) { uiText("ChatGPT plan permission needed; continue with ChatGPT", "Behörighet för ChatGPT-abonnemanget krävs. Fortsätt med ChatGPT.") }
        check(a.optString("access_token").isNotBlank()) { uiText("Continue with ChatGPT again", "Fortsätt med ChatGPT igen") }
        if(a.optLong("expires_at") < System.currentTimeMillis()+60000) {
            check(a.optString("refresh_token").isNotBlank()) { uiText("Continue with ChatGPT again", "Fortsätt med ChatGPT igen") }
            try {
                val tokens=form("${ChatProtocol.ISSUER}/api/accounts/oauth/token",mapOf("grant_type" to "refresh_token","client_id" to a.getString("client_id"),"refresh_token" to a.getString("refresh_token"),"resource" to ChatProtocol.RESOURCE))
                if(tokens.has("id_token")) identity(tokens.getString("id_token"),a.getString("client_id"),null,a.getString("subject"))
                updateTokens(a,tokens); save(); publishAccounts()
            } catch(t: ChatFailure) {
                if(t.code in listOf("invalid_grant","invalid_refresh_token","token_expired","refresh_token_expired","refresh_token_invalidated","refresh_token_reused")) {
                    clearTokens(a); save(); publishAccounts()
                }
                throw t
            }
        }
        check(permitted(a)) { uiText("ChatGPT plan usage is not enabled", "Åtkomst via ChatGPT-abonnemanget är inte aktiverad") }
        return a.getString("access_token")
    }
    private fun clearTokens(a: JSONObject) { listOf("access_token","refresh_token","id_token","expires_at","scope").forEach(a::remove) }
    fun text(value: String) { state.value=state.value.copy(text=value.take(4000)) }
    fun foreground() { foreground=true; loginForeground.value=true; if(ready && state.value.allowed && state.value.models.isEmpty()) refreshModels() }
    fun background() { foreground=false; loginForeground.value=false; stop() } // Only the loopback listener waits in the background.
    fun stop() {
        epoch++; work?.cancel()
        state.value=state.value.copy(busy=false,messages=state.value.messages.map { if(it.status=="streaming") it.copy(status="stopped") else it },status=if(state.value.busy) "Stopped" else state.value.status)
    }
    fun cancelLogin() {
        if(!state.value.signingIn) return
        login?.cancel(); state.value=state.value.copy(signingIn=false,status="Sign-in canceled")
    }
    private fun persist(block: ()->Unit = {}) { scope.launch { try { save(); block() } catch(t: Exception) { failure(t) } } }
    fun welcomeSeen() { records.put("welcome_seen",true); state.value=state.value.copy(welcome=false); persist() }
    fun select(client: String) {
        if(!ready || state.value.signingIn || state.value.busy || work?.isActive==true) return
        stop(); records.put("active",client); publishAccounts()
        state.value=state.value.copy(models=emptyList(),messages=emptyList(),error="",status="")
        persist { if(state.value.allowed) refreshModels() }
    }
    fun model(slug: String) {
        if(state.value.busy || state.value.models.none { it.slug==slug }) return
        account()?.put("model",slug); state.value=state.value.copy(model=slug)
        persist()
    }
    fun clear() { if(!state.value.busy) state.value=state.value.copy(messages=emptyList(),error="",status="") }
    private fun run(block: suspend ()->Unit): Boolean {
        if(!ready || !foreground || state.value.busy || state.value.signingIn || work?.isActive==true) return false
        state.value=state.value.copy(busy=true,error="")
        val generation=epoch
        work=scope.launch {
            try { block() } catch(t: CancellationException) { throw t } catch(t: Throwable) { failure(t) }
            finally { if(epoch==generation) state.value=state.value.copy(busy=false) }
        }
        return true
    }
    fun refreshModels() = run {
        state.value=state.value.copy(status="Loading models…")
        val choices=ChatProtocol.models(get("${ChatProtocol.RESOURCE}/models",access()))
        val selected=state.value.model.takeIf { wanted -> choices.any { it.slug==wanted } }
            ?: choices.firstOrNull { it.slug==ChatProtocol.DEFAULT_MODEL }?.slug.orEmpty()
        state.value=state.value.copy(models=choices,model=selected,status=if(choices.isEmpty()) "No models available" else if(selected.isEmpty()) "Choose a model · GPT-6 Luna unavailable" else "Models loaded")
    }
    fun send() {
        if(state.value.text.isBlank() || state.value.models.none { it.slug==state.value.model }) return
        run {
            val previous=state.value.messages.filter { it.status=="completed" }
            val input=ChatMessage("user",state.value.text.trim())
            val history=previous+input
            val payload=ChatProtocol.request(state.value.model,history)
            val token=access()
            val generation=epoch
            state.value=state.value.copy(text="",messages=(history+ChatMessage("assistant","","streaming")),status="Sent")
            try {
                val reply=reply(payload,token) { text ->
                    scope.launch(Dispatchers.Main) {
                        if(epoch==generation && state.value.messages.lastOrNull()?.status=="streaming") {
                            state.value=state.value.copy(status="Received",messages=state.value.messages.dropLast(1)+state.value.messages.last().copy(text=text))
                        }
                    }
                }
                state.value=state.value.copy(status="Completed",messages=state.value.messages.dropLast(1)+state.value.messages.last().copy(text=reply,status="completed"))
            } catch(t: Throwable) {
                state.value=state.value.copy(messages=state.value.messages.map { if(it.status=="streaming") it.copy(status="failed") else it })
                throw t
            }
        }
    }
    internal fun importCourse(prompt: String, images: List<String>, onReply: (String)->Unit, onFailure: (CourseReadFailure)->Unit, instructions: String): Boolean {
        if (!state.value.allowed || state.value.models.none { it.slug==state.value.model }) return false
        return run {
            try {
                val payload=ChatProtocol.request(state.value.model,listOf(ChatMessage("user",prompt, images = images)),instructions)
                onReply(reply(payload,access(),finalOnly=true) {})
            } catch (e: CancellationException) {
                onFailure(CourseReadFailure(uiText("Reading stopped. Your draft was kept; tap Read course to try again.", "Läsningen avbröts. Utkastet finns kvar. Tryck på Läs av bana för att försöka igen."), false))
                throw e
            } catch (e: Exception) {
                onFailure(courseReadFailure(e, failureMessage(e)))
            }
        }
    }

    internal suspend fun robotReply(
        client: String, model: String, history: List<ChatMessage>, instructions: String,
        onText: (String) -> Unit,
    ): String {
        val current = state.value
        check(ready && foreground && !current.busy && !current.signingIn && work?.isActive != true) {
            uiText("ChatGPT is busy or unavailable.", "ChatGPT är upptaget eller otillgängligt.")
        }
        check(current.allowed && current.active == client && current.models.any { it.slug == model }) {
            uiText("Choose an available ChatGPT model.", "Välj en tillgänglig ChatGPT-modell.")
        }
        val generation = epoch
        work = currentCoroutineContext().job
        state.value = current.copy(busy = true, error = "")
        try {
            val payload = ChatProtocol.request(model, history, instructions)
            return reply(payload, access(), finalOnly = true, onText = onText)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            throw IllegalStateException(failureMessage(failure), failure)
        } finally {
            if (epoch == generation) {
                work = null
                state.value = state.value.copy(busy = false)
            }
        }
    }

    private suspend fun reply(payload: JSONObject, token: String, finalOnly: Boolean=false, onText: (String)->Unit): String =
        request(Request.Builder().url("${ChatProtocol.RESOURCE}/responses").header("Authorization","Bearer $token")
            .header("Accept","text/event-stream").post(payload.toString().toRequestBody("application/json".toMediaType())).build()) { response ->
            var raw = ""
            var status = "partial"
            try {
                ChatResponses.read(response, finalOnly) { text -> raw = text; onText(text) }.also {
                    raw = it; status = "completed"
                }
            } finally { onOutput(raw, status) }
        }
    fun signIn(client: String?, openBrowser: (String)->Unit) {
        if(!ready || state.value.busy || state.value.signingIn || !foreground || work?.isActive==true || login?.isActive==true) return
        state.value=state.value.copy(signingIn=true,error="",status="Continue in browser; return here after sign-in")
        login=scope.launch {
            try {
                withTimeout(300000) {
                    val selected=client?.let { account(it) }
                    val verifier=ChatProtocol.random(); val nonce=ChatProtocol.random(); val antiCsrf=ChatProtocol.random()
                    val listener=withContext(Dispatchers.IO) { ChatLoginHandoff() }
                    val redirect=listener.redirect
                    try {
                        val url="${ChatProtocol.ISSUER}/api/accounts/authorize".toHttpUrl().newBuilder()
                            .addQueryParameter("client_id",client ?: "dynamic_agent_client").addQueryParameter("ext_agent_host_id",records.getString("host"))
                            .addQueryParameter("response_type","code").addQueryParameter("redirect_uri",redirect).addQueryParameter("scope",ChatProtocol.SCOPES)
                            .addQueryParameter("resource",ChatProtocol.RESOURCE).addQueryParameter("state",antiCsrf).addQueryParameter("nonce",nonce)
                            .addQueryParameter("code_challenge_method","S256").addQueryParameter("code_challenge",ChatProtocol.challenge(verifier))
                        if(client==null) url.addQueryParameter("agent_name_hint","Discgolf")
                        else if(selected?.optString("id_token").orEmpty().isNotBlank()) url.addQueryParameter("id_token_hint",selected!!.getString("id_token"))
                        if(selected!=null && !permitted(selected)) url.addQueryParameter("prompt","consent")
                        openBrowser(url.build().toString())
                        val (code,issued)=listener.awaitReturn(antiCsrf,client,loginForeground) {
                            state.value=state.value.copy(status="Authorization received · return to app to finish")
                        }
                        // Retain the issued registration even if code exchange requires a fresh sign-in.
                        val a=selected ?: JSONObject().put("client_id",issued).put("label","Registration ${accounts().length()+1}").also { accounts().put(it) }
                        records.put("pending_login",issued)
                        save(); publishAccounts()
                        val tokens=loginStep("Exchanging sign-in code") { form("${ChatProtocol.ISSUER}/api/accounts/oauth/token",mapOf("grant_type" to "authorization_code","client_id" to issued,"code" to code,"code_verifier" to verifier,"redirect_uri" to redirect,"resource" to ChatProtocol.RESOURCE)) }
                        val claims=loginStep("Verifying ChatGPT identity") { identity(tokens.getString("id_token"),issued,nonce,selected?.optString("subject")?.takeIf { it.isNotBlank() }) }
                        if(!a.has("subject") || a.getString("label").startsWith("Registration ")) a.put("label", "${claims.optString("email").ifBlank { "ChatGPT account" }} · ${accounts().length().coerceAtLeast(1)}")
                        a.put("subject",claims.getString("sub"))
                        a.put("scope",tokens.optString("scope"))
                        updateTokens(a,tokens); records.put("active",issued); records.remove("pending_login"); save(); publishAccounts()
                        state.value=state.value.copy(models=emptyList(),messages=emptyList(),status=if(permitted(a)) "Signed in · refresh models" else "Signed in · ChatGPT plan permission not enabled",welcome=permitted(a) && !records.optBoolean("welcome_seen"))
                    } finally { listener.close() }
                }
            } catch(_: TimeoutCancellationException) { state.value=state.value.copy(error="Sign-in timed out; try again") }
            catch(t: CancellationException) { throw t }
            catch(_: LoginStepFailure) { /* The failed step already supplied a safe, actionable error. */ }
            catch(t: Throwable) { failure(t) }
            finally {
                state.value=state.value.copy(signingIn=false)
                if(foreground && state.value.allowed && state.value.models.isEmpty()) refreshModels()
            }
        }
    }
    fun signOut() = run {
        val a=account() ?: return@run
        var revoked=a.optString("refresh_token").isBlank()
        if(!revoked) {
            repeat(3) { attempt ->
                if(!revoked) try {
                    val endpoint=discovery().getString("revocation_endpoint")
                    form(endpoint,mapOf("token" to a.getString("refresh_token"),"token_type_hint" to "refresh_token","client_id" to a.getString("client_id")))
                    revoked=true
                } catch(t: CancellationException) { throw t } catch(_: Exception) { if(attempt<2) delay(500L*(attempt+1)) }
            }
        }
        clearTokens(a); save(); publishAccounts()
        state.value=state.value.copy(models=emptyList(),messages=emptyList(),status=if(revoked) "Signed out" else "Signed out locally · remote revocation unconfirmed; disconnect in ChatGPT settings")
    }
    fun close() { stop(); cancelLogin(); http.dispatcher.executorService.shutdown(); http.connectionPool.evictAll() }
}
