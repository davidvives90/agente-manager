package com.agentemanager.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.agentemanager.core.engine.*
import com.agentemanager.core.model.*

// Archivo generado a partir de las listas de campos de los modelos de :core (ver tools/gen_entities.py)

@Entity(tableName = "players", indices = [Index("clubId"), Index("isClient"), Index("ca"), Index("rivalAgencyId")])
data class PlayerEntity(
    @PrimaryKey val id: Long,
    val firstName: String,
    val lastName: String,
    val age: Int,
    val country: String,
    val position: String,
    val ca: Int,
    val pa: Int,
    val scoutKnowledge: Int,
    val form: Int,
    val morale: Int,
    val ambition: Int,
    val loyalty: Int,
    val professionalism: Int,
    val temperament: Int,
    val charisma: Int,
    val personality: String,
    val environment: String,
    val trait: String,
    val traitKnown: Boolean,
    val clubId: Long?,
    val salary: Long,
    val contractYearsLeft: Int,
    val releaseClause: Long,
    val isClient: Boolean,
    val rivalAgencyId: Long?,
    val agentSatisfaction: Int,
    val agentFeePct: Int,
    val seasonMinutes: Int,
    val seasonGoals: Int,
    val overloadWeeks: Int,
    val injuredWeeks: Int,
    val mediaExposure: Int,
    val coachRelation: Int,
    val hasTutor: Boolean,
    val isolatedWeeks: Int,
    val frozen: Boolean,
    val retired: Boolean,
    val calledUp: Boolean,
    val shortlisted: Boolean,
    val clientSinceSeason: Int,
    val recruitedTier: Int,
    val recruitedValue: Long,
    val timesSoldByAgency: Int,
    val clubChangesWhileClient: Int,
    val loanParentClubId: Long?,
    @ColumnInfo(defaultValue = "0") val loanBuyOption: Long,
    val preContractClubId: Long?,
    @ColumnInfo(defaultValue = "0") val preContractSalary: Long,
    @ColumnInfo(defaultValue = "0") val preContractYears: Int,
    @ColumnInfo(defaultValue = "''") val careerLog: String,
    val trialClubId: Long?,
)

fun Player.toEntity() = PlayerEntity(id = id, firstName = firstName, lastName = lastName, age = age, country = country.name, position = position.name, ca = ca, pa = pa, scoutKnowledge = scoutKnowledge, form = form, morale = morale, ambition = ambition, loyalty = loyalty, professionalism = professionalism, temperament = temperament, charisma = charisma, personality = personality.name, environment = environment.name, trait = trait.name, traitKnown = traitKnown, clubId = clubId, salary = salary, contractYearsLeft = contractYearsLeft, releaseClause = releaseClause, isClient = isClient, rivalAgencyId = rivalAgencyId, agentSatisfaction = agentSatisfaction, agentFeePct = agentFeePct, seasonMinutes = seasonMinutes, seasonGoals = seasonGoals, overloadWeeks = overloadWeeks, injuredWeeks = injuredWeeks, mediaExposure = mediaExposure, coachRelation = coachRelation, hasTutor = hasTutor, isolatedWeeks = isolatedWeeks, frozen = frozen, retired = retired, calledUp = calledUp, shortlisted = shortlisted, clientSinceSeason = clientSinceSeason, recruitedTier = recruitedTier, recruitedValue = recruitedValue, timesSoldByAgency = timesSoldByAgency, clubChangesWhileClient = clubChangesWhileClient, loanParentClubId = loanParentClubId, loanBuyOption = loanBuyOption, preContractClubId = preContractClubId, preContractSalary = preContractSalary, preContractYears = preContractYears, careerLog = careerLog, trialClubId = trialClubId)

fun PlayerEntity.toModel() = Player(id = id, firstName = firstName, lastName = lastName, age = age, country = Country.valueOf(country), position = Position.valueOf(position), ca = ca, pa = pa, scoutKnowledge = scoutKnowledge, form = form, morale = morale, ambition = ambition, loyalty = loyalty, professionalism = professionalism, temperament = temperament, charisma = charisma, personality = Personality.valueOf(personality), environment = Environment.valueOf(environment), trait = HiddenTrait.valueOf(trait), traitKnown = traitKnown, clubId = clubId, salary = salary, contractYearsLeft = contractYearsLeft, releaseClause = releaseClause, isClient = isClient, rivalAgencyId = rivalAgencyId, agentSatisfaction = agentSatisfaction, agentFeePct = agentFeePct, seasonMinutes = seasonMinutes, seasonGoals = seasonGoals, overloadWeeks = overloadWeeks, injuredWeeks = injuredWeeks, mediaExposure = mediaExposure, coachRelation = coachRelation, hasTutor = hasTutor, isolatedWeeks = isolatedWeeks, frozen = frozen, retired = retired, calledUp = calledUp, shortlisted = shortlisted, clientSinceSeason = clientSinceSeason, recruitedTier = recruitedTier, recruitedValue = recruitedValue, timesSoldByAgency = timesSoldByAgency, clubChangesWhileClient = clubChangesWhileClient, loanParentClubId = loanParentClubId, loanBuyOption = loanBuyOption, preContractClubId = preContractClubId, preContractSalary = preContractSalary, preContractYears = preContractYears, careerLog = careerLog, trialClubId = trialClubId)

@Entity(tableName = "clubs", indices = [Index("leagueId"), Index("tier")])
data class ClubEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val leagueId: Long,
    val tier: Int,
    val country: String,
    val prestige: Int,
    val transferBudget: Long,
    val wageBudget: Long,
    val agentRelation: Int,
    val squadQuality: Int,
    val directorStyle: String,
    val inChampions: Boolean,
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val goalsFor: Int,
    val goalsAgainst: Int,
    val titles: Int,
)

fun Club.toEntity() = ClubEntity(id = id, name = name, leagueId = leagueId, tier = tier, country = country.name, prestige = prestige, transferBudget = transferBudget, wageBudget = wageBudget, agentRelation = agentRelation, squadQuality = squadQuality, directorStyle = directorStyle.name, inChampions = inChampions, played = played, won = won, drawn = drawn, lost = lost, goalsFor = goalsFor, goalsAgainst = goalsAgainst, titles = titles)

fun ClubEntity.toModel() = Club(id = id, name = name, leagueId = leagueId, tier = tier, country = Country.valueOf(country), prestige = prestige, transferBudget = transferBudget, wageBudget = wageBudget, agentRelation = agentRelation, squadQuality = squadQuality, directorStyle = DirectorStyle.valueOf(directorStyle), inChampions = inChampions, played = played, won = won, drawn = drawn, lost = lost, goalsFor = goalsFor, goalsAgainst = goalsAgainst, titles = titles)

@Entity(tableName = "sponsors", indices = [Index("playerId")])
data class SponsorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playerId: Long,
    val brand: String,
    val category: String,
    val tier: String,
    val annualValue: Long,
    val yearsLeft: Int,
    val weeklyHours: Int,
    val moralClause: Boolean,
    val active: Boolean,
    val seasonSigned: Int,
)

fun SponsorDeal.toEntity() = SponsorEntity(id = id, playerId = playerId, brand = brand, category = category.name, tier = tier.name, annualValue = annualValue, yearsLeft = yearsLeft, weeklyHours = weeklyHours, moralClause = moralClause, active = active, seasonSigned = seasonSigned)

fun SponsorEntity.toModel() = SponsorDeal(id = id, playerId = playerId, brand = brand, category = SponsorCategory.valueOf(category), tier = SponsorTier.valueOf(tier), annualValue = annualValue, yearsLeft = yearsLeft, weeklyHours = weeklyHours, moralClause = moralClause, active = active, seasonSigned = seasonSigned)

@Entity(tableName = "rivals")
data class RivalEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val boss: String,
    val style: String,
    val reputation: Int,
    val money: Long,
    val relation: Int,
    val seasonIncome: Long,
    val awards: Int,
)

fun RivalAgency.toEntity() = RivalEntity(id = id, name = name, boss = boss, style = style.name, reputation = reputation, money = money, relation = relation, seasonIncome = seasonIncome, awards = awards)

fun RivalEntity.toModel() = RivalAgency(id = id, name = name, boss = boss, style = RivalStyle.valueOf(style), reputation = reputation, money = money, relation = relation, seasonIncome = seasonIncome, awards = awards)
