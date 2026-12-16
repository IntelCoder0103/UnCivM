package com.unciv.app.server.online

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

/** A player's calendar and time items, under /online (mounted by [onlineRoutes]). All need a login. */
fun Route.onlineCalendarRoutes(store: OnlineStore, clocks: OnlineClockStore, clock: () -> Long) {
    get("/calendar") {
        val account = call.account(store) ?: return@get call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        val calendar = clocks.calendar(account.id, clock())
            ?: return@get call.respond(HttpStatusCode.Conflict, Problem("Choose a country first"))
        call.respond(calendar)
    }
    post("/calendar/machine") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        call.answer(clocks.useMachine(account.id, clock()))
    }
    post("/calendar/accelerator") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        call.answer(clocks.useAccelerator(account.id, clock()))
    }
    post("/calendar/research-accelerator") {
        val account = call.account(store) ?: return@post call.respond(HttpStatusCode.Unauthorized, Problem("Please log in"))
        call.answer(clocks.useResearchAccelerator(account.id, clock()))
    }
}

/** The admin's calls, under /online/admin; each needs the header `X-Admin-Key`. Without a key set they are all off. */
fun Route.onlineAdminRoutes(store: OnlineStore, clocks: OnlineClockStore, adminKey: String?, clock: () -> Long) {
    post("/admin/settings") {
        if (!call.isAdmin(adminKey)) return@post
        val settings = call.receiveSmall(WorldSettings.serializer(), 65_536) ?: return@post
        problemWith(settings)?.let { return@post call.respond(HttpStatusCode.BadRequest, Problem(it)) }
        // calendars keep the year they reached and move at the new rates from now on
        store.transaction {
            clocks.rebaseAll(store.settings(), clock())
            store.saveSettings(settings)
        }
        call.respond(store.settings())
    }
    get("/admin/players") {
        if (!call.isAdmin(adminKey)) return@get
        call.respond(clocks.adminPlayers(clock()))
    }
    post("/admin/give") {
        if (!call.isAdmin(adminKey)) return@post
        val gift = call.receiveSmall(Gift.serializer()) ?: return@post
        if (gift.machines !in 0..1000 || gift.accelerators !in 0..1000 || gift.gems !in 0..1000 || gift.researchAccelerators !in 0..1000)
            return@post call.respond(HttpStatusCode.BadRequest, Problem("Give 0 to 1000 of each"))
        val given = clocks.give(gift) ?: return@post call.respond(HttpStatusCode.NotFound, Problem("Unknown player"))
        call.respond(mapOf("given" to given))
    }
    post("/admin/lands/{id}/reset") {
        if (!call.isAdmin(adminKey)) return@post
        val id = call.parameters["id"]?.toLongOrNull() ?: return@post call.respond(HttpStatusCode.NotFound, Problem("Unknown player"))
        when (val answer = clocks.resetLand(id)) {
            is FightAnswer.Done -> call.respond(mapOf("reset" to id))
            is FightAnswer.Refused -> call.respond(HttpStatusCode.fromValue(answer.status), Problem(answer.message))
        }
    }
}

/** True for the admin; otherwise answers 404 (no key set) or 403 itself */
private suspend fun ApplicationCall.isAdmin(adminKey: String?): Boolean {
    if (adminKey == null) {
        respond(HttpStatusCode.NotFound, Problem("Admin calls are off"))
        return false
    }
    if (request.headers["X-Admin-Key"] != adminKey) {
        respond(HttpStatusCode.Forbidden, Problem("Wrong admin key"))
        return false
    }
    return true
}

private suspend fun ApplicationCall.answer(answer: FightAnswer<MyCalendar>) = when (answer) {
    is FightAnswer.Done -> respond(answer.value)
    is FightAnswer.Refused -> respond(HttpStatusCode.fromValue(answer.status), Problem(answer.message))
}

/** Why the admin's [settings] cannot be used, or null */
internal fun problemWith(settings: WorldSettings): String? {
    val rows = settings.calendar
    return when {
        settings.rounds !in 1..100 -> "Rounds: 1 to 100"
        settings.turnSeconds !in 10..3600 -> "Turn time: 10 to 3600 seconds"
        settings.wakeDistance !in 1..10 -> "Waking distance: 1 to 10 hexes"
        settings.entryDistance !in 2..30 -> "Arrival distance: 2 to 30 hexes"
        settings.immuneHours !in 0..10_000 -> "Immune period: 0 to 10000 hours"
        rows.isEmpty() -> "The calendar needs a row"
        rows.any { it.fromYear >= it.toYear } -> "Each calendar row ends after it starts"
        rows.zipWithNext().any { (a, b) -> b.fromYear != a.toYear } -> "Each calendar row starts where the one before ends"
        rows.any { it.yearsPerDay !in 1..1000 } -> "Years a day: 1 to 1000"
        settings.dayMinutes !in 1..100_000 -> "A day: 1 to 100000 minutes"
        settings.eraYears.values.any { it !in rows.first().fromYear..rows.last().toYear } -> "Each era opens within the calendar"
        settings.machineYears !in 1..2000 -> "Time machine: 1 to 2000 years"
        settings.acceleratorSpeed !in 2..100 -> "Accelerator: 2 to 100 times faster"
        settings.acceleratorHours !in 1..10_000 -> "Accelerator: 1 to 10000 hours"
        settings.vassalLockMinutes !in 1..100_000 -> "Vassal lock: 1 to 100000 minutes"
        settings.choiceMinutes !in 1..100_000 -> "Time to choose: 1 to 100000 minutes"
        settings.maxTributePercent !in 0..100 -> "Most tribute: 0 to 100%"
        settings.supportArmies !in 1..50 -> "Support: 1 to 50 units"
        settings.supportMinutes !in 1..10_000 -> "Time to send support: 1 to 10000 minutes"
        settings.techGemCost !in 0..100_000 -> "A tech's cost: 0 to 100000 gems"
        settings.countryChangeGems !in 0..100_000 -> "Changing country: 0 to 100000 gems"
        settings.researchMinutes.values.any { it !in 1..1440 } -> "Minutes per research turn: 1 to 1440"
        settings.researchAcceleratorSpeed !in 2..10 -> "Research accelerator: 2 to 10 times faster"
        settings.researchAcceleratorHours !in 1..168 -> "Research accelerator: 1 to 168 hours"
        settings.catchUpMarginMinutes !in 0..10_080 -> "Catch-up margin: 0 to 10080 minutes"
        settings.lastEraDays !in 1..365 -> "Last era: 1 to 365 days"
        else -> null
    }
}
