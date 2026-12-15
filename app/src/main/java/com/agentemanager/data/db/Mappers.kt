package com.agentemanager.data.db

import com.agentemanager.core.engine.*
import com.agentemanager.core.model.*
import org.json.JSONArray
import org.json.JSONObject

// ------------------------------------------------------------------ entidad <-> modelo

fun AgencyEntity.toModel() = Agency(
    name = name, money = money, reputation = reputation, officeLevel = officeLevel, scouts = scouts,
    lawyers = lawyers, marketers = marketers, season = season, phase = Phase.valueOf(phase),
    dayOrWeek = dayOrWeek, actionAvailable = actionAvailable,
)

fun Agency.toEntity(agentName: String, seed: Long) = AgencyEntity(
    agentName = agentName, name = name, money = money, reputation = reputation, officeLevel = officeLevel,
    scouts = scouts, lawyers = lawyers, marketers = marketers, season = season, phase = phase.name,
    dayOrWeek = dayOrWeek, actionAvailable = actionAvailable, seed = seed,
)

fun League.toEntity() = LeagueEntity(id, country.name, name, tier)
fun LeagueEntity.toModel() = League(id, Country.valueOf(country), name, tier)

fun Club.toEntity() = ClubEntity(id, name, leagueId, tier, country.name, prestige, transferBudget, wageBudget, agentRelation, squadQuality)
fun ClubEntity.toModel() = Club(id, name, leagueId, tier, Country.valueOf(country), prestige, transferBudget, wageBudget, agentRelation, squadQuality)

fun Player.toEntity() = PlayerEntity(
    id, firstName, lastName, age, country.name, position.name, ca, pa, paKnown, form, morale, ambition, loyalty,
    professionalism, temperament, marketability, clubId, salary, contractYearsLeft, releaseClause, isClient,
    agentFeePct, seasonMinutes, injuredWeeks, mediaExposure, coachRelation,
)

fun PlayerEntity.toModel() = Player(
    id = id, firstName = firstName, lastName = lastName, age = age, country = Country.valueOf(country),
    position = Position.valueOf(position), ca = ca, pa = pa, paKnown = paKnown, form = form, morale = morale,
    ambition = ambition, loyalty = loyalty, professionalism = professionalism, temperament = temperament,
    marketability = marketability, clubId = clubId, salary = salary, contractYearsLeft = contractYearsLeft,
    releaseClause = releaseClause, isClient = isClient, agentFeePct = agentFeePct, seasonMinutes = seasonMinutes,
    injuredWeeks = injuredWeeks, mediaExposure = mediaExposure, coachRelation = coachRelation,
)

fun GameEvent.toEntity() = EventEntity(
    kind = kind.name, playerId = playerId, title = title, body = body, severity = severity.name,
    choicesJson = Codec.choices(choices).toString(), resolved = resolved, resultText = resultText,
    season = season, stamp = stamp,
)

fun EventEntity.toModel() = GameEvent(
    id = id, kind = EventKind.valueOf(kind), playerId = playerId, title = title, body = body,
    severity = Severity.valueOf(severity), choices = Codec.choices(JSONArray(choicesJson)),
    resolved = resolved, resultText = resultText, season = season, stamp = stamp,
)

// ------------------------------------------------------------------ JSON (org.json viene en Android)

object Codec {
    fun terms(t: Terms) = JSONObject()
        .put("salary", t.salary).put("years", t.years).put("signingBonus", t.signingBonus)
        .put("performanceBonus", t.performanceBonus).put("releaseClause", t.releaseClause)
        .put("sellOnPct", t.sellOnPct).put("agentFeePct", t.agentFeePct).put("hiddenCommission", t.hiddenCommission)

    fun terms(o: JSONObject) = Terms(
        salary = o.getLong("salary"), years = o.getInt("years"), signingBonus = o.getLong("signingBonus"),
        performanceBonus = o.getLong("performanceBonus"), releaseClause = o.getLong("releaseClause"),
        sellOnPct = o.getInt("sellOnPct"), agentFeePct = o.getInt("agentFeePct"), hiddenCommission = o.getLong("hiddenCommission"),
    )

    private fun limits(l: ClubLimits) = JSONObject()
        .put("maxSalary", l.maxSalary).put("minYears", l.minYears).put("maxYears", l.maxYears)
        .put("maxSigningBonus", l.maxSigningBonus).put("maxPerformanceBonus", l.maxPerformanceBonus)
        .put("minReleaseClause", l.minReleaseClause).put("maxSellOnPct", l.maxSellOnPct)
        .put("maxAgentFeePct", l.maxAgentFeePct).put("maxHiddenCommission", l.maxHiddenCommission)

    private fun limits(o: JSONObject) = ClubLimits(
        maxSalary = o.getLong("maxSalary"), minYears = o.getInt("minYears"), maxYears = o.getInt("maxYears"),
        maxSigningBonus = o.getLong("maxSigningBonus"), maxPerformanceBonus = o.getLong("maxPerformanceBonus"),
        minReleaseClause = o.getLong("minReleaseClause"), maxSellOnPct = o.getInt("maxSellOnPct"),
        maxAgentFeePct = o.getInt("maxAgentFeePct"), maxHiddenCommission = o.getLong("maxHiddenCommission"),
    )

    fun negotiation(s: NegotiationState): String = JSONObject()
        .put("id", s.id).put("kind", s.kind.name).put("playerId", s.playerId).put("clubId", s.clubId)
        .put("sellingClubId", s.sellingClubId ?: JSONObject.NULL)
        .put("limits", limits(s.limits)).put("clubOffer", terms(s.clubOffer))
        .put("lastDemand", s.lastDemand?.let { terms(it) } ?: JSONObject.NULL)
        .put("patience", s.patience).put("round", s.round).put("status", s.status.name)
        .put("messages", JSONArray().apply {
            s.messages.forEach { put(JSONObject().put("s", it.sender.name).put("t", it.text).put("tone", it.tone.name)) }
        })
        .put("tactics", JSONArray().apply { s.tacticsUsed.forEach { put(it.name) } })
        .put("sellerAsk", s.sellerAsk).put("buyerMaxFee", s.buyerMaxFee).put("need", s.need)
        .put("clubRelationDelta", s.clubRelationDelta).put("sellerRelationDelta", s.sellerRelationDelta)
        .put("reputationDelta", s.reputationDelta).put("playerCoachDelta", s.playerCoachDelta)
        .put("playerMoraleDelta", s.playerMoraleDelta)
        .toString()

    fun negotiation(json: String): NegotiationState {
        val o = JSONObject(json)
        val msgs = o.getJSONArray("messages")
        val tactics = o.getJSONArray("tactics")
        return NegotiationState(
            id = o.getLong("id"), kind = NegotiationKind.valueOf(o.getString("kind")),
            playerId = o.getLong("playerId"), clubId = o.getLong("clubId"),
            sellingClubId = if (o.isNull("sellingClubId")) null else o.getLong("sellingClubId"),
            limits = limits(o.getJSONObject("limits")), clubOffer = terms(o.getJSONObject("clubOffer")),
            lastDemand = if (o.isNull("lastDemand")) null else terms(o.getJSONObject("lastDemand")),
            patience = o.getInt("patience"), round = o.getInt("round"), status = NegotiationStatus.valueOf(o.getString("status")),
            messages = (0 until msgs.length()).map {
                val m = msgs.getJSONObject(it)
                ChatMessage(Sender.valueOf(m.getString("s")), m.getString("t"), Tone.valueOf(m.getString("tone")))
            },
            tacticsUsed = (0 until tactics.length()).map { PressureTactic.valueOf(tactics.getString(it)) }.toSet(),
            sellerAsk = o.getLong("sellerAsk"), buyerMaxFee = o.getLong("buyerMaxFee"), need = o.getDouble("need"),
            clubRelationDelta = o.getInt("clubRelationDelta"), sellerRelationDelta = o.getInt("sellerRelationDelta"),
            reputationDelta = o.getInt("reputationDelta"), playerCoachDelta = o.getInt("playerCoachDelta"),
            playerMoraleDelta = o.getInt("playerMoraleDelta"),
        )
    }

    private fun effect(e: Effect) = JSONObject()
        .put("morale", e.morale).put("form", e.form).put("coachRelation", e.coachRelation)
        .put("marketability", e.marketability).put("professionalism", e.professionalism).put("exposure", e.exposure)
        .put("injuryWeeks", e.injuryWeeks).put("caDelta", e.caDelta).put("agencyMoney", e.agencyMoney)
        .put("playerIncome", e.playerIncome).put("reputation", e.reputation).put("clubRelation", e.clubRelation)
        .put("leavesAgency", e.leavesAgency)
        .put("openClub", e.openNegotiationClubId ?: JSONObject.NULL)
        .put("openKind", e.openNegotiationKind?.name ?: JSONObject.NULL)

    private fun effect(o: JSONObject) = Effect(
        morale = o.getInt("morale"), form = o.getInt("form"), coachRelation = o.getInt("coachRelation"),
        marketability = o.getInt("marketability"), professionalism = o.getInt("professionalism"),
        exposure = o.getInt("exposure"), injuryWeeks = o.getInt("injuryWeeks"), caDelta = o.getInt("caDelta"),
        agencyMoney = o.getLong("agencyMoney"), playerIncome = o.getLong("playerIncome"),
        reputation = o.getInt("reputation"), clubRelation = o.getInt("clubRelation"),
        leavesAgency = o.getBoolean("leavesAgency"),
        openNegotiationClubId = if (o.isNull("openClub")) null else o.getLong("openClub"),
        openNegotiationKind = if (o.isNull("openKind")) null else NegotiationKind.valueOf(o.getString("openKind")),
    )

    fun choices(list: List<EventChoice>) = JSONArray().apply {
        list.forEach {
            put(
                JSONObject().put("label", it.label).put("chance", it.successChance)
                    .put("success", effect(it.success)).put("successText", it.successText)
                    .put("failure", effect(it.failure)).put("failureText", it.failureText)
            )
        }
    }

    fun choices(a: JSONArray): List<EventChoice> = (0 until a.length()).map {
        val o = a.getJSONObject(it)
        EventChoice(
            label = o.getString("label"), successChance = o.getDouble("chance"),
            success = effect(o.getJSONObject("success")), successText = o.getString("successText"),
            failure = effect(o.getJSONObject("failure")), failureText = o.getString("failureText"),
        )
    }
}
