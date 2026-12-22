import sys
E='enum'
player=[("id","Long"),("firstName","String"),("lastName","String"),("age","Int"),("country",("Country",E)),("position",("Position",E)),
("ca","Int"),("pa","Int"),("scoutKnowledge","Int"),("form","Int"),("morale","Int"),("ambition","Int"),("loyalty","Int"),("professionalism","Int"),
("temperament","Int"),("charisma","Int"),("personality",("Personality",E)),("environment",("Environment",E)),("trait",("HiddenTrait",E)),
("traitKnown","Boolean"),("clubId","Long?"),("salary","Long"),("contractYearsLeft","Int"),("releaseClause","Long"),("isClient","Boolean"),
("rivalAgencyId","Long?"),("agentSatisfaction","Int"),("agentFeePct","Int"),("seasonMinutes","Int"),("seasonGoals","Int"),("overloadWeeks","Int"),
("injuredWeeks","Int"),("mediaExposure","Int"),("coachRelation","Int"),("hasTutor","Boolean"),("isolatedWeeks","Int"),("frozen","Boolean"),
("retired","Boolean"),("calledUp","Boolean"),("shortlisted","Boolean"),("clientSinceSeason","Int"),("recruitedTier","Int"),("recruitedValue","Long"),
("timesSoldByAgency","Int"),("clubChangesWhileClient","Int"),
("loanParentClubId","Long?"),("loanBuyOption","Long"),("preContractClubId","Long?"),("preContractSalary","Long"),("preContractYears","Int"),("careerLog","String"),
("trialClubId","Long?")]
# Columnas añadidas en la versión 3 de la base de datos (migración 2→3): necesitan valor por defecto
DEFAULTS={"loanBuyOption":"0","preContractSalary":"0","preContractYears":"0","careerLog":"''"}
club=[("id","Long"),("name","String"),("leagueId","Long"),("tier","Int"),("country",("Country",E)),("prestige","Int"),("transferBudget","Long"),
("wageBudget","Long"),("agentRelation","Int"),("squadQuality","Int"),("directorStyle",("DirectorStyle",E)),("inChampions","Boolean"),
("played","Int"),("won","Int"),("drawn","Int"),("lost","Int"),("goalsFor","Int"),("goalsAgainst","Int"),("titles","Int")]
sponsor=[("id","Long"),("playerId","Long"),("brand","String"),("category",("SponsorCategory",E)),("tier",("SponsorTier",E)),("annualValue","Long"),
("yearsLeft","Int"),("weeklyHours","Int"),("moralClause","Boolean"),("active","Boolean"),("seasonSigned","Int")]
rival=[("id","Long"),("name","String"),("boss","String"),("style",("RivalStyle",E)),("reputation","Int"),("money","Long"),("relation","Int"),
("seasonIncome","Long"),("awards","Int")]

def ent(name, table, fields, pk, autogen=False, indices=""):
    out=[f'@Entity(tableName = "{table}"{indices})', f"data class {name}("]
    for f,t in fields:
        tt = "String" if isinstance(t,tuple) else t
        if f==pk:
            out.append(f"    @PrimaryKey{'(autoGenerate = true)' if autogen else ''} val {f}: {tt}{' = 0' if autogen else ''},")
        elif f in DEFAULTS and table=="players":
            out.append(f'    @ColumnInfo(defaultValue = "{DEFAULTS[f]}") val {f}: {tt},')
        else:
            out.append(f"    val {f}: {tt},")
    out.append(")")
    return "\n".join(out)

def to_entity(model, entity, fields):
    args=", ".join([f"{f} = {f}.name" if isinstance(t,tuple) else f"{f} = {f}" for f,t in fields])
    return f"fun {model}.toEntity() = {entity}({args})"

def to_model(model, entity, fields):
    args=", ".join([f"{f} = {t[0]}.valueOf({f})" if isinstance(t,tuple) else f"{f} = {f}" for f,t in fields])
    return f"fun {entity}.toModel() = {model}({args})"

print("""package com.agentemanager.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.agentemanager.core.engine.*
import com.agentemanager.core.model.*

// Archivo generado a partir de las listas de campos de los modelos de :core (ver tools/gen_entities.py)
""")
print(ent("PlayerEntity","players",player,"id",indices=', indices = [Index("clubId"), Index("isClient"), Index("ca"), Index("rivalAgencyId")]'))
print(); print(to_entity("Player","PlayerEntity",player)); print(); print(to_model("Player","PlayerEntity",player)); print()
print(ent("ClubEntity","clubs",club,"id",indices=', indices = [Index("leagueId"), Index("tier")]'))
print(); print(to_entity("Club","ClubEntity",club)); print(); print(to_model("Club","ClubEntity",club)); print()
print(ent("SponsorEntity","sponsors",sponsor,"id",autogen=True,indices=', indices = [Index("playerId")]'))
print(); print(to_entity("SponsorDeal","SponsorEntity",sponsor)); print(); print(to_model("SponsorDeal","SponsorEntity",sponsor)); print()
print(ent("RivalEntity","rivals",rival,"id"))
print(); print(to_entity("RivalAgency","RivalEntity",rival)); print(); print(to_model("RivalAgency","RivalEntity",rival))
