package com.agentemanager.core.engine

import com.agentemanager.core.model.*
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * Explotación comercial: patrocinios, TV, documentales y crisis de imagen.
 *
 *  valorAnual = baseTier × (carisma/50)^2 × factorDivisión × (1 + 0.15·marketing + bonusTrasfondo + (atribMarketing−5)·0.03)
 *               × personalidad.marketing × entorno.marketing × ruido(0.8..1.2)
 *  carga semanal = Σ horas de contratos activos. Si supera personality.mediaLoadCap → −forma y −progresión
 *  ("más preocupado por su marca que por el balón").
 *  % derechos de imagen para la agencia = 15% + (atribMarketing − 5)·0.5%  (+ bonus de trasfondo)
 */
object MarketingEngine {
    const val WEEKS_PER_SEASON = 32

    private val brands: Map<SponsorCategory, List<String>> = mapOf(
        SponsorCategory.BOOTS to listOf("Strada Boots", "Volt Sports", "Kinetiq", "Aerion"),
        SponsorCategory.APPAREL to listOf("Nordpeak", "Kinetiq Wear", "Pulse Athletics", "Orion Sport"),
        SponsorCategory.CARS to listOf("Vela Motors", "Auron", "Kessler Automobile", "Concessionari Rossi"),
        SponsorCategory.WATCHES to listOf("Aurex Watches", "Helvar", "Montclair Horlogerie"),
        SponsorCategory.VIDEOGAMES to listOf("PixelForge", "Goal Legends Online", "Nexo Games"),
        SponsorCategory.BETTING to listOf("BetRápido", "Golazo Bet", "LuckyKick"),
        SponsorCategory.LOCAL_BUSINESS to listOf("Asador El Puerto", "Talleres Hermanos Gil", "Panadería La Espiga", "Gimnasio Titán"),
        SponsorCategory.STREETWEAR to listOf("Barrio Club", "NoFilter Wear", "Asphalt Kings"),
        SponsorCategory.TV_EXCLUSIVE to listOf("Canal Deporte+", "Sport24 TV", "Telefútbol"),
        SponsorCategory.DOCUMENTARY to listOf("StreamFlix", "PrimeGoal", "Óvalo Studios"),
    )

    fun tierFor(charisma: Int): SponsorTier = when {
        charisma >= 75 -> SponsorTier.GLOBAL
        charisma >= 40 -> SponsorTier.NATIONAL
        else -> SponsorTier.LOCAL
    }

    fun valueFor(p: Player, tier: SponsorTier, clubTier: Int?, agency: Agency, rng: Random): Long {
        val charismaF = (p.charisma / 50.0).pow(2)
        val divF = when (clubTier ?: 4) { 1 -> 1.3; 2 -> 0.8; 3 -> 0.5; else -> 0.35 }
        val agencyF = 1.0 + agency.marketers * 0.15 + agency.agent.background.sponsorship + (agency.agent.marketing - 5) * 0.03
        val v = tier.baseValue * charismaF * divF * agencyF * p.personality.marketing * p.environment.marketing * (0.8 + rng.nextDouble() * 0.4)
        return v.roundToLong().coerceAtLeast(1_500)
    }

    /** Genera una oferta de patrocinio adecuada al perfil del jugador. Null si no encaja ninguna. */
    fun offer(p: Player, clubTier: Int?, agency: Agency, rng: Random): SponsorDeal? {
        val tier = tierFor(p.charisma)
        val categories = SponsorCategory.entries.filter { c ->
            c != SponsorCategory.TV_EXCLUSIVE && c != SponsorCategory.DOCUMENTARY &&
                (p.personality.acceptsTraditionalAds || !c.traditional) &&
                (c != SponsorCategory.LOCAL_BUSINESS || tier == SponsorTier.LOCAL)
        }
        if (categories.isEmpty()) return null
        val cat = categories[rng.nextInt(categories.size)]
        val brand = brands.getValue(cat).let { it[rng.nextInt(it.size)] }
        return SponsorDeal(
            playerId = p.id, brand = brand, category = cat, tier = tier,
            annualValue = valueFor(p, tier, clubTier, agency, rng) * (if (cat.risky) 2 else 1),
            yearsLeft = 1 + rng.nextInt(3), weeklyHours = tier.weeklyHours, moralClause = !cat.risky,
            seasonSigned = agency.season,
        )
    }

    fun tvExclusive(p: Player, fee: Long, agency: Agency, rng: Random): SponsorDeal {
        val value = (fee * 0.01 + p.charisma * 2_000.0).roundToLong() * (1 + agency.marketers) / 1
        return SponsorDeal(
            playerId = p.id, brand = brands.getValue(SponsorCategory.TV_EXCLUSIVE).random(rng),
            category = SponsorCategory.TV_EXCLUSIVE, tier = tierFor(p.charisma), annualValue = value, yearsLeft = 1,
            weeklyHours = 1, moralClause = false, seasonSigned = agency.season,
        )
    }

    fun documentary(p: Player, clubTier: Int?, agency: Agency, rng: Random): SponsorDeal = SponsorDeal(
        playerId = p.id, brand = brands.getValue(SponsorCategory.DOCUMENTARY).random(rng),
        category = SponsorCategory.DOCUMENTARY, tier = SponsorTier.GLOBAL,
        annualValue = valueFor(p, SponsorTier.GLOBAL, clubTier, agency, rng) * 2, yearsLeft = 1, weeklyHours = 5,
        moralClause = true, seasonSigned = agency.season,
    )

    fun weeklyLoad(deals: List<SponsorDeal>): Int = deals.filter { it.active }.sumOf { it.weeklyHours }

    /** Sobrecarga mediática (horas por encima de lo que tolera su personalidad). */
    fun overload(p: Player, deals: List<SponsorDeal>): Int = (weeklyLoad(deals) - p.personality.mediaLoadCap).coerceAtLeast(0)

    fun weeklyIncome(d: SponsorDeal): Long = if (d.active) d.annualValue / WEEKS_PER_SEASON else 0

    fun imageRightsPct(agency: Agency): Double =
        0.15 + (agency.agent.marketing - 5) * 0.005 + agency.agent.background.sponsorship * 0.1

    fun agencyCut(amount: Long, agency: Agency): Long = (amount * imageRightsPct(agency)).roundToLong()

    /** Variación semanal de carisma: goles, selección, exposición; tiende a bajar sin foco. */
    fun weeklyCharismaDelta(p: Player, goals: Int, played: Boolean, rng: Random): Int {
        var d = goals * 2 + (if (p.calledUp) 1 else 0)
        if (played && p.mediaExposure > 60) d += 1
        if (!played && rng.nextDouble() < 0.3) d -= 1
        return d
    }

    /** Coste de una agencia de RR.PP. para salvar contratos tras un escándalo. */
    fun prCost(p: Player, deals: List<SponsorDeal>, agency: Agency): Long {
        val atStake = deals.filter { it.active && it.moralClause }.sumOf { it.annualValue }
        val skill = 1.0 - (agency.agent.crisis - 5) * 0.04 - agency.agent.background.sponsorship * 0.5
        return (5_000 + atStake * 0.15 * skill).roundToLong()
    }
}
