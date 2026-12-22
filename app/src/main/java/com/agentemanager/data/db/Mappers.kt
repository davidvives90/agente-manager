package com.agentemanager.data.db

import com.agentemanager.core.engine.*
import com.agentemanager.core.model.*
import org.json.JSONArray
import org.json.JSONObject

// ------------------------------------------------------------------ entidad <-> modelo

fun AgencyEntity.toModel() = Agency(
    name = name, money = money, reputation = reputation, officeLevel = officeLevel, scouts = scouts,
    lawyers = lawyers, marketers = marketers, medicalTeam = medicalTeam, vipBox = vipBox, privateJet = privateJet,
    season = season, phase = Phase.valueOf(phase), dayOrWeek = dayOrWeek, actionsLeft = actionsLeft, hour = hour,
    morality = morality, favorsCoach = favorsCoach, favorsDirector = favorsDirector, favorsPress = favorsPress,
    loan = loan, weeksInRed = weeksInRed, seasonIncome = seasonIncome, gameOver = gameOver, tutorialStep = tutorialStep,
    agent = AgentProfile(
        firstName = agentFirstName, lastName = agentLastName, nationality = Country.valueOf(agentNationality), age = agentAge,
        background = Background.valueOf(agentBackground), negotiation = agentNegotiation, scouting = agentScouting,
        marketing = agentMarketing, crisis = agentCrisis, network = agentNetwork, title = agentTitle,
    ),
)

fun Agency.toEntity(seed: Long, imageRightsSeason: Long) = AgencyEntity(
    name = name, money = money, reputation = reputation, officeLevel = officeLevel, scouts = scouts, lawyers = lawyers,
    marketers = marketers, medicalTeam = medicalTeam, vipBox = vipBox, privateJet = privateJet, season = season,
    phase = phase.name, dayOrWeek = dayOrWeek, actionsLeft = actionsLeft, hour = hour, morality = morality,
    favorsCoach = favorsCoach, favorsDirector = favorsDirector, favorsPress = favorsPress, loan = loan,
    weeksInRed = weeksInRed, seasonIncome = seasonIncome, gameOver = gameOver,
    agentFirstName = agent.firstName, agentLastName = agent.lastName, agentNationality = agent.nationality.name,
    agentAge = agent.age, agentBackground = agent.background.name, agentNegotiation = agent.negotiation,
    agentScouting = agent.scouting, agentMarketing = agent.marketing, agentCrisis = agent.crisis,
    agentNetwork = agent.network, agentTitle = agent.title, seed = seed, imageRightsSeason = imageRightsSeason,
    tutorialStep = tutorialStep,
)

fun League.toEntity() = LeagueEntity(id, country.name, name, tier)
fun LeagueEntity.toModel() = League(id, Country.valueOf(country), name, tier)

fun GameEvent.toEntity() = EventEntity(
    kind = kind.name, playerId = playerId, title = title, body = body, severity = severity.name,
    choicesJson = Codec.choices(choices).toString(), resolved = resolved, resultText = resultText,
    season = season, stamp = stamp, channel = channel,
)

fun EventEntity.toModel() = GameEvent(
    id = id, kind = EventKind.valueOf(kind), playerId = playerId, title = title, body = body,
    severity = Severity.valueOf(severity), choices = Codec.choices(JSONArray(choicesJson)),
    resolved = resolved, resultText = resultText, season = season, stamp = stamp, channel = channel,
)

// ------------------------------------------------------------------ JSON (org.json viene en Android)

object Codec {
    fun terms(t: Terms) = JSONObject()
        .put("salary", t.salary).put("years", t.years).put("signingBonus", t.signingBonus)
        .put("performanceBonus", t.performanceBonus).put("bonusProbability", t.bonusProbability).put("releaseClause", t.releaseClause)
        .put("sellOnPct", t.sellOnPct).put("agentFeePct", t.agentFeePct).put("hiddenCommission", t.hiddenCommission)

    fun terms(o: JSONObject) = Terms(
        salary = o.getLong("salary"), years = o.getInt("years"), signingBonus = o.getLong("signingBonus"),
        performanceBonus = o.getLong("performanceBonus"), bonusProbability = o.optInt("bonusProbability", 50), releaseClause = o.getLong("releaseClause"),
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
        .put("clubTactics", JSONArray().apply { s.clubTacticsUsed.forEach { put(it.name) } })
        .put("directorStyle", s.directorStyle.name).put("leverageBonus", s.leverageBonus).put("bluffCaught", s.bluffCaught)
        .put("flashOffer", s.flashOffer).put("benchThreat", s.benchThreat).put("packagePlayerId", s.packagePlayerId ?: JSONObject.NULL)
        .put("strategicClause", s.strategicClause).put("panicApplied", s.panicApplied).put("collapseReason", s.collapseReason ?: JSONObject.NULL)
        .put("playerCharismaDelta", s.playerCharismaDelta).put("satisfactionDelta", s.satisfactionDelta).put("moralityDelta", s.moralityDelta)
        .put("favorsDirectorDelta", s.favorsDirectorDelta).put("favorsPressDelta", s.favorsPressDelta)
        .put("sellerAsk", s.sellerAsk).put("buyerMaxFee", s.buyerMaxFee).put("need", s.need)
        .put("clubRelationDelta", s.clubRelationDelta).put("sellerRelationDelta", s.sellerRelationDelta)
        .put("reputationDelta", s.reputationDelta).put("playerCoachDelta", s.playerCoachDelta)
        .put("playerMoraleDelta", s.playerMoraleDelta)
        .toString()

    fun negotiation(json: String): NegotiationState {
        val o = JSONObject(json)
        val msgs = o.getJSONArray("messages")
        val tactics = o.getJSONArray("tactics")
        val clubTactics = o.optJSONArray("clubTactics") ?: JSONArray()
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
            clubTacticsUsed = (0 until clubTactics.length()).map { ClubTactic.valueOf(clubTactics.getString(it)) }.toSet(),
            directorStyle = DirectorStyle.valueOf(o.optString("directorStyle", "REASONABLE")),
            leverageBonus = o.optInt("leverageBonus"), bluffCaught = o.optBoolean("bluffCaught"),
            flashOffer = o.optBoolean("flashOffer"), benchThreat = o.optBoolean("benchThreat"),
            packagePlayerId = if (o.isNull("packagePlayerId")) null else o.getLong("packagePlayerId"),
            strategicClause = o.optBoolean("strategicClause"), panicApplied = o.optBoolean("panicApplied"),
            collapseReason = if (o.isNull("collapseReason")) null else o.getString("collapseReason"),
            playerCharismaDelta = o.optInt("playerCharismaDelta"), satisfactionDelta = o.optInt("satisfactionDelta"),
            moralityDelta = o.optInt("moralityDelta"), favorsDirectorDelta = o.optInt("favorsDirectorDelta"),
            favorsPressDelta = o.optInt("favorsPressDelta"),
        )
    }

    private fun sponsor(d: SponsorDeal) = JSONObject()
        .put("playerId", d.playerId).put("brand", d.brand).put("category", d.category.name).put("tier", d.tier.name)
        .put("annualValue", d.annualValue).put("yearsLeft", d.yearsLeft).put("weeklyHours", d.weeklyHours)
        .put("moralClause", d.moralClause).put("seasonSigned", d.seasonSigned)

    private fun sponsor(o: JSONObject) = SponsorDeal(
        playerId = o.getLong("playerId"), brand = o.getString("brand"), category = SponsorCategory.valueOf(o.getString("category")),
        tier = SponsorTier.valueOf(o.getString("tier")), annualValue = o.getLong("annualValue"), yearsLeft = o.getInt("yearsLeft"),
        weeklyHours = o.getInt("weeklyHours"), moralClause = o.getBoolean("moralClause"), seasonSigned = o.optInt("seasonSigned", 1),
    )

    private fun effect(e: Effect) = JSONObject()
        .put("morale", e.morale).put("form", e.form).put("coachRelation", e.coachRelation).put("charisma", e.charisma)
        .put("professionalism", e.professionalism).put("exposure", e.exposure).put("injuryWeeks", e.injuryWeeks)
        .put("caDelta", e.caDelta).put("agencyMoney", e.agencyMoney).put("playerIncome", e.playerIncome)
        .put("reputation", e.reputation).put("clubRelation", e.clubRelation).put("satisfaction", e.satisfaction)
        .put("morality", e.morality).put("favorsCoach", e.favorsCoach).put("favorsDirector", e.favorsDirector)
        .put("favorsPress", e.favorsPress).put("tutor", e.tutor ?: JSONObject.NULL).put("isolateWeeks", e.isolateWeeks)
        .put("newEnvironment", e.newEnvironment?.name ?: JSONObject.NULL).put("cancelSponsors", e.cancelSponsors)
        .put("sponsorDeal", e.sponsorDeal?.let { sponsor(it) } ?: JSONObject.NULL)
        .put("dropHeaviestSponsor", e.dropHeaviestSponsor).put("unfreeze", e.unfreeze).put("leavesAgency", e.leavesAgency)
        .put("openClub", e.openNegotiationClubId ?: JSONObject.NULL)
        .put("openKind", e.openNegotiationKind?.name ?: JSONObject.NULL)
        .put("loan", e.loan).put("signAsClient", e.signAsClient).put("achievementTag", e.achievementTag ?: JSONObject.NULL)

    private fun effect(o: JSONObject) = Effect(
        morale = o.optInt("morale"), form = o.optInt("form"), coachRelation = o.optInt("coachRelation"),
        charisma = o.optInt("charisma"), professionalism = o.optInt("professionalism"), exposure = o.optInt("exposure"),
        injuryWeeks = o.optInt("injuryWeeks"), caDelta = o.optInt("caDelta"), agencyMoney = o.optLong("agencyMoney"),
        playerIncome = o.optLong("playerIncome"), reputation = o.optInt("reputation"), clubRelation = o.optInt("clubRelation"),
        satisfaction = o.optInt("satisfaction"), morality = o.optInt("morality"), favorsCoach = o.optInt("favorsCoach"),
        favorsDirector = o.optInt("favorsDirector"), favorsPress = o.optInt("favorsPress"),
        tutor = if (o.isNull("tutor")) null else o.getBoolean("tutor"), isolateWeeks = o.optInt("isolateWeeks"),
        newEnvironment = if (o.isNull("newEnvironment")) null else Environment.valueOf(o.getString("newEnvironment")),
        cancelSponsors = o.optBoolean("cancelSponsors"),
        sponsorDeal = if (o.isNull("sponsorDeal")) null else sponsor(o.getJSONObject("sponsorDeal")),
        dropHeaviestSponsor = o.optBoolean("dropHeaviestSponsor"), unfreeze = o.optBoolean("unfreeze"),
        leavesAgency = o.optBoolean("leavesAgency"),
        openNegotiationClubId = if (o.isNull("openClub")) null else o.getLong("openClub"),
        openNegotiationKind = if (o.isNull("openKind")) null else NegotiationKind.valueOf(o.getString("openKind")),
        loan = o.optLong("loan"), signAsClient = o.optBoolean("signAsClient"),
        achievementTag = if (o.isNull("achievementTag")) null else o.getString("achievementTag"),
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
