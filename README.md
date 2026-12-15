# Agente Manager

Juego mánager para Android en el que eres **agente de futbolistas y dueño de una agencia de representación**.
Texto, tarjetas y tablas, modo oscuro, 100 % offline (base de datos local Room/SQLite). Sin servidores.

> **Descargar el APK:** pestaña [Releases](../../releases) del repositorio (la más reciente arriba).

---

## 1. Stack tecnológico

| Capa | Elección | Por qué |
|---|---|---|
| Lenguaje | **Kotlin 2.0** | Nativo Android, sin puente JS/Dart; APK pequeño. |
| UI | **Jetpack Compose + Material 3** | UI declarativa: tarjetas, barras, chat de negociación con poco código. |
| Persistencia | **Room (SQLite)** con KSP | Offline, tipado, consultas reactivas con `Flow`. |
| Lógica de juego | Módulo **`:core` puro Kotlin/JVM** | Motores sin Android: se testean en segundos con JUnit y podrían reutilizarse (desktop, servidor, KMP). |
| Build/CI | Gradle 8.11 + AGP 8.7, **GitHub Actions** | Cada push a `main` compila, ejecuta tests y publica el APK en Releases. |

`minSdk 26` (Android 8.0) · `targetSdk 35`.

## 2. Arquitectura de carpetas

```
agente-manager/
├── core/                                   ← lógica pura (sin Android)
│   └── src/main/kotlin/com/agentemanager/core/
│       ├── model/        Models.kt          Player, Club, League, Agency, Valuation (valor de mercado, salario justo)
│       │                 GameCalendar.kt    Mercado verano (15 días) → 1ª vuelta → Mercado invierno (15 días) → 2ª vuelta
│       ├── engine/       NegotiationEngine  Motor de negociación (paciencia, contraofertas, cláusulas, tácticas de presión)
│       │                 NegotiationModels  Terms, ClubLimits, NegotiationState, PressureTactic, ChatMessage
│       │                 EventSimulator     Dilemas dinámicos + consultas de mercado + Deadline Day
│       │                 PlayerDevelopment  Evolución CA→PA por edad, minutos, club y entorno
│       │                 Economy            Comisiones, derechos de imagen, mejoras de la agencia, captación
│       └── gen/          WorldGenerator     Generador procedural: 5 países × 4 divisiones, 370 clubes, ~6.800 jugadores
│                         Names              Nombres ficticios "reconocibles" por país
│   └── src/test/…        EngineTest.kt      12 tests del motor
└── app/                                    ← Android
    └── src/main/java/com/agentemanager/
        ├── data/db/      Entities, Daos, AppDatabase, Mappers (JSON con org.json)
        ├── data/repo/    GameRepository     Orquesta Room + motores (única puerta a los datos)
        ├── GameViewModel.kt                 Estado de UI, navegación, acciones
        └── ui/
            ├── theme/        Paleta pizarra / esmeralda / ámbar / rojo
            ├── components/   SectionCard, StatBar, Tag, KeyValue…
            ├── dashboard/    Pantalla principal
            ├── negotiation/  Pantalla de negociación (chat + editor de términos + tácticas)
            ├── players/      Clientes, ficha de jugador, mercado de talento
            └── events/       Diálogo de dilemas, pantalla de Agencia
```

## 3. Esquema de base de datos (Room)

| Tabla | Campos principales | Notas |
|---|---|---|
| `agency` | id=1, agentName, name, money, reputation, officeLevel, scouts, lawyers, marketers, season, phase, dayOrWeek, actionAvailable, seed | Fila única: el agente y su agencia. |
| `leagues` | id, country, name, tier | 20 ligas (tier 1 = máxima, 4 = regional/juvenil). |
| `clubs` | id, name, leagueId, tier, country, prestige, transferBudget, wageBudget, **agentRelation** (−100..100), squadQuality | `agentRelation ≤ −60` ⇒ el club veta tu agencia. |
| `players` | id, nombre, age, country, position, **ca**, **pa**, paKnown, form, morale, ambition, loyalty, professionalism, temperament, **marketability**, clubId, salary, contractYearsLeft, releaseClause, isClient, agentFeePct, seasonMinutes, injuredWeeks, mediaExposure, coachRelation | PA oculto hasta que lo ojea un scout. |
| `contracts` | id, playerId, clubId, kind, season, salary, years, signingBonus, performanceBonus, releaseClause, sellOnPct, agentFeePct, hiddenCommission, transferFee, agencyIncome | Libro de operaciones cerradas por la agencia. |
| `events` | id, kind, playerId, title, body, severity, choicesJson, resolved, resultText, season, stamp | Las opciones y sus efectos se guardan en JSON. |
| `negotiations` | id, playerId, clubId, kind, status, stateJson, updatedAt | Estado completo del motor (límites ocultos, chat, tácticas usadas). |
| `news` | id, text, tone, stamp | Teletipo del Dashboard. |

## 4. Motor de negociación (resumen)

1. Al abrir, el Director Deportivo calcula unos **límites ocultos** (`ClubLimits`): salario máximo, años, primas, cláusula mínima, % futura venta, comisión de agente y si acepta pagos "por fuera". Dependen del salario justo para su división, de la **necesidad deportiva** (CA del jugador vs nivel de plantilla), de tu **reputación**, tu **relación** con el club, el **atractivo publicitario** del jugador y si es **Deadline Day**.
2. Cada propuesta se convierte en un **coste total del paquete** y se compara con el presupuesto del club → *ratio de codicia*.
   - ≤ 1 y sin puntos inasumibles ⇒ **acuerdo**.
   - > 1 ⇒ la **paciencia** baja (más cuanto más abusiva, más rondas y menos abogados tengas) y el club **contraoferta** acercándose a tu petición sin pasar nunca sus límites.
   - Paciencia 0 ⇒ **ruptura**: −relación con el club y −reputación.
3. **Tácticas de presión** (una vez por negociación):
   - *Filtrar interés falso*: si cuela, límites +12 %; si no, −25 paciencia, −relación, −reputación.
   - *Amenazar con salir libre* (renovaciones con ≤1 año): límites +20 %, −15 relación.
   - *Forzar salida* (traspasos): el club vendedor rebaja el precio un 28 %, pero el jugador rompe con su entrenador y su club te odia.
   - *Ultimátum* (últimos días de mercado): funciona si el club te necesita.
4. En traspasos, además, debe haber **acuerdo entre clubes** (lo que pide el vendedor vs lo que puede pagar el comprador).
5. Al cerrar: la agencia cobra **5 % del traspaso + % de comisión sobre el salario + comisión oculta**, y cada fin de temporada cobra la comisión anual de cada cliente. Los patrocinios dejan un **15 % de derechos de imagen**.

## 5. Bucle de juego

- **Mercado (verano e invierno, 15 días):** 1 acción principal por día (ofrecer un jugador a un club, abrir una renovación, captar un cliente, pedir un informe de ojeador). Las rondas dentro de una negociación abierta no gastan acción. Llegan consultas de clubes; el día 15 es **Deadline Day** con ofertas desesperadas. Al cerrar la ventana caducan los traspasos pendientes.
- **Temporada (2 × 16 semanas):** se simulan minutos, forma, moral y lesiones; aparecen dilemas (fiestas, conflictos con el míster, lesiones, crisis en redes, patrocinios, focos vs entrenamiento, renovaciones, agentes rivales, auditorías). Se pagan los gastos fijos de la agencia.
- **Fin de temporada:** los jugadores evolucionan (CA hacia PA), cumplen años, pierden un año de contrato; los que acaban contrato quedan libres.

## 6. Fase 2: profundidad y capa final

Todo el diseño (fórmulas, tablas de las 18 personalidades, trasfondos, 32 logros, catálogo de eventos, mapa de navegación, auditoría de balance y checklist del APK) está en **[docs/DISENO_FASE2.md](docs/DISENO_FASE2.md)**. Resumen:

- **Negociación avanzada:** paciencia, apalancamiento y estilo del director; filtraciones, amenaza Bosman, rebeldía, operación puente, cláusula estratégica; la IA del club responde con grada, desprestigio, oferta relámpago y variables trampa; después hay que convencer al propio jugador.
- **Scouting con niebla de guerra:** horquillas de CA/PA según estrellas del ojeador y tiempo de seguimiento, falsos positivos, rasgos ocultos (cristal, desarrollo tardío, estancado), torneos juveniles, poaching y filtros inteligentes.
- **Entorno y marketing:** 4 entornos, tutor y aislamiento, carisma 1–100, patrocinios por niveles, exclusivas y documentales, sobrecarga mediática y crisis de imagen.
- **Enganche:** Deadline Day por horas, 5 superagencias rivales con ranking y gala, favores, oficinas de cafetería a torre, jet y palco, moralidad Protector/Tiburón, cisnes negros.
- **Partidas:** creador de agente, 5 ranuras con autoguardado de emergencia, duplicar, exportar/importar `.json`, y logros globales compartidos.

## 7. Compilar en local

```bash
./gradlew :core:test           # tests del motor (solo JDK 17+)
./gradlew :app:assembleDebug   # APK de debug (necesita Android SDK)
```

Cada push a `main` compila, ejecuta los tests y publica automáticamente una Release `v0.X.N` con el APK adjunto.

> **Antes de actualizar el APK, exporta tus ranuras** (menú de ranuras → Exportar). El APK de release se firma con la clave de debug del runner si no configuras los secrets `KEYSTORE_*`. Funciona para instalar, pero cada versión lleva una firma distinta: para actualizar sin desinstalar, configura un keystore propio (ver `app/build.gradle.kts`).
