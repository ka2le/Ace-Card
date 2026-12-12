package dev.kalle.discgolf

import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.net.URI
import java.net.URLDecoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64

data class ChatModel(val slug: String, val name: String)
data class ChatMessage(val role: String, val text: String, val status: String = "completed", val images: List<String> = emptyList())
class ChatAuthorizationDeclined: IllegalStateException(uiText("Sign-in declined or failed", "Inloggningen nekades eller misslyckades"))

/** Protocol-only logic: no BLE, tools, server bridge, or credential logging. */
object ChatProtocol {
    const val RESOURCE = "https://api.openai.com/v1"
    const val ISSUER = "https://auth.openai.com"
    const val SCOPES = "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct"
    const val DEFAULT_MODEL = "gpt-6-luna"
    const val RETURN_URI = "dev.kalle.discgolf://chatgpt/return"
    fun callbackPage(accepted: Boolean): String = """<!doctype html><html lang="${uiText("en", "sv")}"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>${uiText("Return to app", "Tillbaka till appen")}</title><style>body{background:#101718;color:#e5ebe7;font:18px system-ui;margin:0;padding:32px;line-height:1.5}main{max-width:32rem;margin:15vh auto}a{display:block;background:#b9cdb6;color:#101718;padding:16px 24px;border-radius:20px;text-align:center;text-decoration:none;margin-top:24px}</style><main><p>${if(accepted) uiText("Authorization received. Return to the app to finish signing in.", "Godkännandet har tagits emot. Gå tillbaka till appen för att slutföra inloggningen.") else uiText("Callback rejected. Return to the app to retry or cancel.", "Återanropet avvisades. Gå tillbaka till appen för att försöka igen eller avbryta.")}</p><a href="intent://chatgpt/return#Intent;scheme=dev.kalle.discgolf;package=dev.kalle.discgolf;end">${uiText("Return to app", "Tillbaka till appen")}</a></main></html>"""
    fun random(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32).also { SecureRandom().nextBytes(it) })
    fun challenge(verifier: String): String = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    fun callback(target: String, state: String, client: String?): Pair<String,String> {
        val uri = URI(target)
        require(uri.path == "/auth/callback" && !uri.isAbsolute && uri.rawAuthority == null) { uiText("Invalid callback path", "Ogiltig sökväg för återanrop") }
        val params = mutableMapOf<String,String>()
        uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }.forEach {
            val kv = it.split('=', limit=2)
            val key = URLDecoder.decode(kv[0], "UTF-8")
            require(!params.containsKey(key)) { uiText("Duplicate callback field", "Dubblerat fält i återanrop") }
            params[key] = URLDecoder.decode(kv.getOrElse(1) { "" }, "UTF-8")
        }
        require(params["state"] == state) { uiText("Invalid sign-in state", "Ogiltigt inloggningstillstånd") }
        if(params.containsKey("error")) throw ChatAuthorizationDeclined()
        val issued = params["client_id"] ?: client
        require(!issued.isNullOrBlank() && issued != "dynamic_agent_client") { uiText("Registration did not return a client ID", "Registreringen gav inget klient-ID") }
        require(client == null || issued == client) { uiText("Sign-in client changed", "Inloggningsklienten ändrades") }
        val code = params["code"].orEmpty()
        require(code.isNotBlank()) { uiText("Missing authorization code", "Auktoriseringskod saknas") }
        return code to issued
    }

    fun validateIdentity(jwt: String, jwks: JSONObject, client: String, nonce: String?, subject: String? = null, now: Long = System.currentTimeMillis()/1000): JSONObject {
        val parts = jwt.split('.')
        require(parts.size == 3) { uiText("Invalid identity token", "Ogiltig identitetstoken") }
        fun decode(s: String) = Base64.getUrlDecoder().decode(s)
        val header = JSONObject(String(decode(parts[0]), Charsets.UTF_8))
        require(header.getString("alg") == "RS256") { uiText("Unsupported identity signature", "Identitetssignaturen stöds inte") }
        require(!header.has("crit")) { uiText("Unsupported identity header", "Identitetshuvudet stöds inte") }
        val keys = jwks.getJSONArray("keys")
        val matches = (0 until keys.length()).map { keys.getJSONObject(it) }.filter { it.optString("kid") == header.getString("kid") && it.optString("kty") == "RSA" && it.optString("use", "sig") == "sig" }
        require(matches.size == 1) { uiText("Unknown identity signing key", "Okänd signeringsnyckel för identiteten") }
        val key = matches.single()
        val pub = KeyFactory.getInstance("RSA").generatePublic(RSAPublicKeySpec(BigInteger(1,decode(key.getString("n"))),BigInteger(1,decode(key.getString("e")))))
        val signature = Signature.getInstance("SHA256withRSA")
        signature.initVerify(pub); signature.update("${parts[0]}.${parts[1]}".toByteArray(Charsets.US_ASCII))
        require(signature.verify(decode(parts[2]))) { uiText("Invalid identity signature", "Ogiltig identitetssignatur") }
        val claims = JSONObject(String(decode(parts[1]),Charsets.UTF_8))
        val aud = claims.get("aud")
        val audiences = if(aud is JSONArray) (0 until aud.length()).map { aud.getString(it) } else listOf(aud as String)
        require(claims.getString("iss") == ISSUER && client in audiences) { uiText("Invalid identity issuer or audience", "Ogiltig utfärdare eller mottagare av identiteten") }
        require((audiences.size == 1 && !claims.has("azp")) || claims.optString("azp") == client) { uiText("Invalid identity authorized party", "Ogiltig behörig part för identiteten") }
        require(claims.getLong("exp") > now && claims.optLong("iat",now) <= now+60 && claims.optLong("nbf",0) <= now+60) { uiText("Identity token expired or not yet valid", "Identitetstoken har gått ut eller är ännu inte giltig") }
        if(nonce != null) require(claims.optString("nonce") == nonce) { uiText("Invalid identity nonce", "Ogiltigt engångsvärde för identiteten") }
        require(claims.getString("sub").isNotBlank() && (subject == null || claims.getString("sub") == subject)) { uiText("Signed-in identity changed", "Den inloggade identiteten ändrades") }
        return claims
    }

    fun models(json: JSONObject): List<ChatModel> {
        val array = json.getJSONArray("models")
        return (0 until array.length()).map { array.getJSONObject(it) }.filter { it.optString("visibility") == "list" }
            .map { ChatModel(it.getString("slug"),it.getString("display_name")) }.filter { it.slug.isNotBlank() }.distinctBy { it.slug }
    }
    fun request(model: String, history: List<ChatMessage>, instructions: String = CHAT_INSTRUCTIONS): JSONObject {
        require(model.isNotBlank() && history.isNotEmpty())
        require(history.all { it.role in listOf("user","assistant") && it.status == "completed" })
        return JSONObject().put("model",model).put("store",false).put("stream",true)
            .put("instructions",instructions)
            .put("input",JSONArray(history.map { message ->
                require(message.images.size <= 4 && message.images.all { it.startsWith("data:image/jpeg;base64,") && it.length <= 6000000 }) { uiText("Choose up to four smaller images", "Välj högst fyra mindre bilder") }
                JSONObject().put("role",message.role).put("content", if (message.images.isEmpty()) message.text else
                    JSONArray().put(JSONObject().put("type","input_text").put("text",message.text)).apply {
                        message.images.forEach { put(JSONObject().put("type","input_image").put("image_url",it)) }
                    })
            }))
            .apply {
                // Non-reasoning GPT-4/3.5 models have no reasoning parameter. Other models must
                // explicitly honor off or fail visibly; never retry with thinking enabled.
                if (!model.startsWith("gpt-4") && !model.startsWith("gpt-3.5") && !model.startsWith("chatgpt-4o"))
                    put("reasoning",JSONObject().put("effort","none"))
            }
    }
    private const val CHAT_INSTRUCTIONS = "You help read disc golf course scorecards. Keep replies concise."
}

/** Bounded SSE framing; a closed socket is never a successful response. */
class ChatEvents(private val event: (JSONObject)->Unit) {
    private val data = StringBuilder()
    var terminal = false; private set
    var completed = false; private set
    fun line(line: String) {
        require(line.length <= 262144 && data.length+line.length <= 262144) { uiText("Response event too large", "Svarshändelsen är för stor") }
        if(line.isEmpty()) {
            if(data.isNotEmpty()) {
                val value = data.toString().trimEnd('\n'); data.setLength(0)
                if(value != "[DONE]") {
                    check(!terminal) { uiText("Unexpected event after completion", "Oväntad händelse efter slutfört svar") }
                    val json = JSONObject(value)
                    val type = json.optString("type")
                    if(type in listOf("response.completed","response.failed","response.incomplete","error")) {
                        terminal=true; completed=type == "response.completed"
                    }
                    event(json)
                }
            }
        } else if(line.startsWith("data:")) data.append(line.substring(5).removePrefix(" ")).append('\n')
    }
    fun finish() { line(""); check(completed) { uiText("Response interrupted before completion", "Svaret avbröts innan det var klart") } }
}
