package com.unciv.logic.online

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/** What an online call gave: the answer, a refusal with the server's message, or no answer at all */
sealed class OnlineResult<out T> {
    class Ok<T>(val value: T) : OnlineResult<T>() { override fun toString() = "Ok($value)" }
    class Refused(val status: Int, val message: String) : OnlineResult<Nothing>() { override fun toString() = "Refused($status, $message)" }
    class NoConnection(val reason: String) : OnlineResult<Nothing>() { override fun toString() = "NoConnection($reason)" }
}

/** The app's side of the online server's calls. [token] is the login; calls that need it send it. */
class OnlineClient(val serverUrl: String, var token: String = "", private val http: HttpClient = defaultHttp) {
    suspend fun register(username: String, password: String) =
        send(Login.serializer()) { post(url("register")) { body(Credentials.serializer(), Credentials(username, password)) } }

    suspend fun login(username: String, password: String) =
        send(Login.serializer()) { post(url("login")) { body(Credentials.serializer(), Credentials(username, password)) } }

    suspend fun me() = send(Me.serializer()) { get(url("me")) { auth() } }

    suspend fun nations() = send(ListSerializer(String.serializer())) { get(url("world/nations")) }

    suspend fun chooseCountry(nation: String) =
        send(Me.serializer()) { post(url("country")) { auth(); body(CountryChoice.serializer(), CountryChoice(nation)) } }

    /** Pays the admin's price in gems for another country; the land is converted when the app next opens it */
    suspend fun changeCountry(nation: String) =
        send(Me.serializer()) { post(url("country/change")) { auth(); body(CountryChoice.serializer(), CountryChoice(nation)) } }

    /** Every player in the world. An unchanged list is not downloaded again: the server answers "not modified". */
    suspend fun players(): OnlineResult<Players> {
        val seen = playersSeen[serverUrl]
        var tag: String? = null
        val result = send(Players.serializer(), unchanged = seen?.second) {
            get(url("world/players")) { if (seen != null) header(HttpHeaders.IfNoneMatch, seen.first) }
                .also { tag = it.headers[HttpHeaders.ETag] }
        }
        val newTag = tag
        if (result is OnlineResult.Ok && newTag != null) playersSeen[serverUrl] = newTag to result.value
        return result
    }

    suspend fun worldMap(): OnlineResult<String> = send(null) { get(url("world/map")) }

    suspend fun settings() = send(WorldSettings.serializer()) { get(url("settings")) }

    suspend fun land(playerId: Long) = send(Land.serializer()) { get(url("lands/$playerId")) { auth() } }

    /** My deliveries waiting to be settled, without the land save */
    suspend fun myDeliveries() = send(ListSerializer(Delivery.serializer())) { get(url("land/deliveries")) { auth() } }

    /** [settled]: the deliveries [save] now holds */
    /** My home land; a vassal's [tribute] (gold) goes to their master as [tributeResult]; [era]: my gate era's index */
    suspend fun putLand(save: String, basedOn: Int, settled: List<Long> = emptyList(), tribute: Int = 0, tributeResult: String? = null,
                        era: Int = -1, barbarians: BarbarianCount? = null) = send(Land.serializer()) {
        put(url("land")) { auth(); body(LandUpload.serializer(), LandUpload(save, basedOn, settled, tribute, tributeResult, era,
            barbarians?.camps ?: -1, barbarians?.units ?: -1)) }
    }

    suspend fun startFight(start: StartFight) =
        send(FightInfo.serializer()) { post(url("fights")) { auth(); body(StartFight.serializer(), start) } }

    suspend fun joinFight(id: Long, join: JoinFight) =
        send(FightInfo.serializer()) { post(url("fights/$id/join")) { auth(); body(JoinFight.serializer(), join) } }

    suspend fun fight(id: Long) = send(Fight.serializer()) { get(url("fights/$id")) { auth() } }

    /** Running fights I am in, then the last ones that ended */
    suspend fun myFights() = send(ListSerializer(FightInfo.serializer())) { get(url("fights")) { auth() } }

    /** Every running fight in the world: which lands are under attack */
    suspend fun runningFights() = send(ListSerializer(FightInfo.serializer())) { get(url("fights/running")) { auth() } }

    suspend fun uploadTurn(id: Long, upload: TurnUpload) =
        send(FightInfo.serializer()) { post(url("fights/$id/turn")) { auth(); body(TurnUpload.serializer(), upload) } }

    /** My calendar: the year, the time items in stock, when each era opens */
    suspend fun myCalendar() = send(MyCalendar.serializer()) { get(url("calendar")) { auth() } }

    suspend fun useTimeMachine() = send(MyCalendar.serializer()) { post(url("calendar/machine")) { auth() } }

    suspend fun useAccelerator() = send(MyCalendar.serializer()) { post(url("calendar/accelerator")) { auth() } }
    suspend fun useResearchAccelerator() = send(MyCalendar.serializer()) { post(url("calendar/research-accelerator")) { auth() } }

    /** My choices, master, vassals, taken lands and requests */
    suspend fun ties() = send(Ties.serializer()) { get(url("ties")) { auth() } }

    /** The land account a Deport or Merge of choice [fightId] makes: the taken land's civ ID */
    suspend fun reserveLand(fightId: Long) = send(Reserved.serializer()) { post(url("choices/$fightId/reserve")) { auth() } }

    suspend fun choose(fightId: Long, made: ChoiceMade) =
        send(Ties.serializer()) { post(url("choices/$fightId")) { auth(); body(ChoiceMade.serializer(), made) } }

    suspend fun setController(landId: Long, on: Boolean) =
        send(Ties.serializer()) { post(url("held/$landId/controller")) { auth(); body(ControllerSwitch.serializer(), ControllerSwitch(on)) } }

    /** A vassal asks their master to attack [targetId] */
    suspend fun askToAttack(targetId: Long) =
        send(Ties.serializer()) { post(url("permissions")) { auth(); body(PermissionRequest.serializer(), PermissionRequest(targetId)) } }

    suspend fun answerRequest(id: Long, approve: Boolean) =
        send(Ties.serializer()) { post(url("permissions/$id/${if (approve) "approve" else "deny"}")) { auth() } }

    suspend fun revolt() = send(Ties.serializer()) { post(url("revolt")) { auth() } }

    suspend fun setTribute(vassalId: Long, percent: Int) =
        send(Ties.serializer()) { post(url("vassals/$vassalId/tribute")) { auth(); body(TributeSetting.serializer(), TributeSetting(percent)) } }

    /** Gives [gift]'s tech to my vassal or taken land, paying gems: my calendar after */
    suspend fun giveTech(gift: TechGift) = send(MyCalendar.serializer()) { post(url("techs")) { auth(); body(TechGift.serializer(), gift) } }

    suspend fun askSupport(fightId: Long, vassalId: Long) =
        send(Ties.serializer()) { post(url("fights/$fightId/support")) { auth(); body(SupportAsk.serializer(), SupportAsk(vassalId)) } }

    suspend fun sendSupport(fightId: Long, send: SupportSend) =
        send(FightInfo.serializer()) { post(url("fights/$fightId/support/send")) { auth(); body(SupportSend.serializer(), send) } }

    /** My vassal [vassalId] let the time pass: I send the units my app picked from their land */
    suspend fun sendLateSupport(fightId: Long, vassalId: Long, send: SupportSend) =
        send(FightInfo.serializer()) { post(url("fights/$fightId/support/$vassalId/late")) { auth(); body(SupportSend.serializer(), send) } }

    /** Taken land [landId], written by its holder */
    suspend fun putHeldLand(landId: Long, save: String, basedOn: Int, settled: List<Long> = emptyList()) =
        send(Land.serializer()) { put(url("lands/$landId")) { auth(); body(LandUpload.serializer(), LandUpload(save, basedOn, settled)) } }

    private fun url(path: String) = "${serverUrl.trimEnd('/')}/online/$path"

    private fun HttpRequestBuilder.auth() { if (token.isNotEmpty()) header("Authorization", "Bearer $token") }

    private fun <B> HttpRequestBuilder.body(serializer: KSerializer<B>, value: B) {
        contentType(ContentType.Application.Json)
        setBody(json.encodeToString(serializer, value))
    }

    /** Sends a call; a null [serializer] keeps the answer as text. [unchanged] is the answer when the server says "not modified". */
    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> send(serializer: KSerializer<T>?, unchanged: T? = null,
                                 request: suspend HttpClient.() -> HttpResponse): OnlineResult<T> {
        val response = try {
            http.request()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return OnlineResult.NoConnection(e.message ?: e::class.simpleName ?: "no answer")
        }
        val text = try {
            response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return OnlineResult.NoConnection(e.message ?: "answer cut off")
        }
        if (response.status == HttpStatusCode.NotModified && unchanged != null) return OnlineResult.Ok(unchanged)
        if (!response.status.isSuccess()) {
            val message = runCatching { json.decodeFromString(Problem.serializer(), text).message }.getOrElse { response.status.description }
            return OnlineResult.Refused(response.status.value, message)
        }
        if (serializer == null) return OnlineResult.Ok(text as T)
        // Something other than the online server answered (a Wi-Fi login page, a wrong address): treat it as no answer
        return try {
            OnlineResult.Ok(json.decodeFromString(serializer, text))
        } catch (_: Exception) {
            OnlineResult.NoConnection("unexpected answer")
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private const val timeoutMillis = 10_000L

        /** The last player list each server sent, with its tag; the app makes a new client per call, so it lives here */
        private val playersSeen = ConcurrentHashMap<String, Pair<String, Players>>()

        val defaultHttp by lazy { HttpClient(CIO) { setUp(this) } }

        /** How the app's online client is set up; tests set up theirs the same way */
        fun setUp(config: HttpClientConfig<*>) = with(config) {
            expectSuccess = false
            install(ContentEncoding) { gzip() } // the server packs big answers for apps that ask
            install(HttpTimeout) {
                requestTimeoutMillis = timeoutMillis
                connectTimeoutMillis = timeoutMillis
            }
        }
    }
}
