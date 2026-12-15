# Agente Manager · Diseño de la fase 2

Documento técnico y funcional de los cuatro pilares de profundidad (negociación, scouting, entorno, marketing) y de la capa final (enganche, ranuras, logros, personalidades, creador de agente). Todo el código de reglas vive en `core/` (Kotlin puro, testeado); `app/` solo orquesta Room y Compose.

## 1. Modelo de datos

| Clase | Campos nuevos clave |
|---|---|
| `Player` | `charisma` (1–100), `personality` (18), `environment` (4), `trait` oculto + `traitKnown`, `scoutKnowledge`, `rivalAgencyId`, `agentSatisfaction`, `overloadWeeks`, `hasTutor`, `isolatedWeeks`, `frozen` (grada), `calledUp`, `shortlisted`, historial (`clientSinceSeason`, `recruitedTier`, `recruitedValue`, `timesSoldByAgency`, `clubChangesWhileClient`) |
| `Club` | `directorStyle` (Duro, Razonable, Político, Impulsivo, Analítico), `inChampions`, tabla (`played/won/drawn/lost/goalsFor/goalsAgainst`), `titles`, `vetoesAgent` (relación ≤ −60) |
| `NegotiationState` | `directorStyle`, `leverageBonus`, `bluffCaught`, `flashOffer`, `benchThreat`, `packagePlayerId`, `strategicClause`, `panicApplied`, `collapseReason`, `clubTacticsUsed` y deltas de carisma, satisfacción, moralidad y favores |
| `Terms` | `bonusProbability` → `expectedBonus`, `isTrapBonus` (< 20%) |
| `SponsorDeal` | marca, categoría (botas, ropa, coches, relojes, videojuegos, apuestas, negocio local, streetwear, exclusiva TV, documental), nivel (local/nacional/global), valor anual, años, horas/semana, cláusula moral |
| `Agency` | `agent: AgentProfile`, `officeLevel` (5), `actionsLeft`, `hour` (Deadline Day), `morality` (−100 Tiburón … +100 Protector), favores (míster/director/prensa), `loan`, `medicalTeam`, `vipBox`, `privateJet` |
| `RivalAgency` | 5 rivales persistentes con estilo, reputación, caja, relación contigo, ingresos de temporada y premios |

## 2. Motor de negociación (`NegotiationEngine`)

- **Límites ocultos del director** = salarioJusto(CA, división) × necesidad × relación × reputación × carisma × deadline × entorno × ruido.
- **Ratio de codicia** = coste del paquete / presupuesto. Coste = salario·años + prima + primas·años·P(objetivos) + comisión%·salario·años + oculta·1,3 + % futura venta.
- **Paciencia**: cada ronda sin acuerdo cuesta `(6 + 45·max(0, ratio−1) + 6·puntosInasumibles + 1,5·ronda) × estiloDirector × (1,3 − apalancamiento/100) × (1 − 0,08·abogados) × (0,75 en deadline) × (1,2 si te pilló un farol)`.
- **Apalancamiento** (0–100) = 30 + 60·(necesidad−1) + 12·(2 − años de contrato en renovaciones) + forma/5 + reputación/5 + bonus de tácticas.
- **Tácticas del agente**: filtración a la prensa (farol: detección = estilo del director − carisma/marketing), amenaza Bosman, rebeldía / transfer request (depende de la personalidad), operación puente con un juvenil de tu cartera, cláusula liberatoria estratégica, ultimátum, gastar favor, palco VIP. Cada una muestra su probabilidad antes de confirmarla.
- **IA del club**: grada (el jugador no juega y pierde un 30% de valor), campaña de desprestigio (−reputación, −carisma), oferta relámpago (1 turno: contraofertar la retira) y variables trampa (primas enormes con probabilidad < 20%).
- **Convencer a tu cliente**: cuando el club dice sí, `PlayerDecision.appeal` pondera dinero, minutos, proyecto, cercanía a casa, aventura y escaparate según su personalidad y entorno; si no llega a 0,5 tienes que convencerle con un argumento (7 opciones, cada una con su probabilidad).
- **Firma**: fax del Deadline Day (15% entre 23:00 y 23:59), médico (2%; 12% si es de cristal; +25% si está lesionado), Fair Play Financiero (25% si el traspaso supera el 80% del presupuesto de un club de 1ª).

## 3. Scouting (`ScoutingEngine`)

`semiancho(PA) = 18 × (1 − 0,17·estrellas) × (1 − conocimiento/140) × (1 − precisiónTrasfondo) × (1 − (scoutingAgente−5)·0,02) × (0,85 si es de tu país)`, mínimo 1 antes de los 27 años. CA = 0,6 × ese ancho. Un ojeador novato desplaza el centro hasta ±0,6·semiancho (falsos positivos, siempre igual para el mismo jugador). Rasgos ocultos: *cristal* lo ve un ojeador ≥4★ con conocimiento ≥60 o tu equipo médico; *desarrollo tardío* solo 5★ y conocimiento ≥80; *estancado* se produce por entorno tóxico, lesiones o poca profesionalidad. Filtros inteligentes: juveniles, acaban contrato, cláusula baja, infravalorados en ligas menores, libres, descontentos con su agente (radar de poaching) y mi lista.

## 4. Entorno del futbolista

| Entorno | Progresión | Riesgo de eventos | Marketing | Negociación | Conservadurismo |
|---|---|---|---|---|---|
| Sin entorno / Desarraigado | ×0,85 | ×1,4 | ×0,9 | 0 | 0,3 |
| Tranquilo / Familiar | ×1,05 | ×0,6 | ×0,85 | +0,2 | 0,8 |
| Apacible / Profesional | ×1,15 | ×0,5 | ×1,25 | +0,5 | 0,4 |
| Conflictivo / Tóxico | ×0,85 | ×1,8 | ×1,0 | −0,6 | 0,1 |

Herramientas: tutor personal (1.000 €/semana), aislar del entorno (8.000 €, 10 semanas), pagar silencios (baja tu moralidad).

## 5. Catálogo de eventos (entorno × marketing × rendimiento)

16 plantillas en `EnvironmentEvents.kt`, cada una con su peso según personalidad, entorno y carga mediática, y con consecuencias numéricas por opción (moral, forma, carisma, CA, lesiones, caja, reputación, moralidad, favores, patrocinios):

1. Entorno tóxico pide comisión por debajo de la mesa
2. Amigos interesados empujan a una fiesta antes del derbi
3. Desarraigo: solo en otro país
4. Entorno familiar se niega a una campaña agresiva
5. Entorno profesional: nutricionista y dieta
6. Entorno profesional potencia su imagen
7. Entorno tóxico filtra alineaciones
8. Entorno tóxico presiona para cambiar de club por dinero rápido
9. Sobrecarga mediática: "más preocupado por su marca que por el balón"
10. Escándalo nocturno → marcas cancelan
11. Documental en streaming
12. Tímido obligado a una gran entrevista
13. Rebelde se niega a un anuncio tradicional
14. Escándalo de casas de apuestas
15. Veterano mentor
16. Entorno tóxico intenta despedirte

Además hay eventos genéricos (lesiones, rachas, ofertas de clubes, cláusulas pagadas, poaching rival, préstamos, pruebas de amateurs) y cisnes negros (lesión pre-firma, FFP, convocatoria de última hora).

## 6. Marketing

- Carisma sube con goles, minutos, títulos, selección y exclusivas; baja si no juega.
- Ofertas según carisma: local (< 40), nacional (40–74), global (≥ 75). Valor base × división × personalidad × entorno × trasfondo.
- Cada contrato consume horas semanales. Por encima del tope de su personalidad (3 h tímido … 12 h narcisista) el jugador pierde forma cada semana.
- La agencia cobra `15% + (marketing−5)·0,5% + 10%·bonus de trasfondo` de los derechos de imagen.
- Rebeldes rechazan anuncios tradicionales; las apuestas pagan más pero pueden estallar en escándalo.

## 7. Capa de enganche

- **Deadline Day** (día 15): reloj 08:00–24:00; oferta 2 h, ronda o táctica 1 h, viaje a otro país 3 h (0 con jet). Desde las 18:00 los límites suben un 20–40%; entre las 23:00 y las 23:59 hay un 15% de fax fallido.
- **Superagentes rivales**: Apex Sports Group (Tiburón), Cantera Sur Management (Cazatalentos), Gentleman's Football (Diplomático), Spotlight Athletes (Magnate mediático), Hermanos Ortiz (Firma familiar). Intentan robar a tus clientes descontentos, pujan por tus objetivos (sube el precio) y compiten en el ranking anual. Gala: 1º +250.000 € y +6 de reputación, 2º +100.000 € y +3, 3º +40.000 € y +1.
- **Favores**: se ganan con cenas, exclusivas reales y comisiones bajas; se gastan en minutos, artículos o desbloquear vetos.
- **Oficinas**: Cafetería (3 clientes, sin acceso a clubes de prestigio ≥ 80) → Despacho compartido (6, 20k) → Oficinas propias (10, 150k) → Sede internacional (16, 900k) → Torre (25, 5M). Palco VIP (400k) y Jet privado (3M, 2 acciones por día).
- **Moralidad dual**: Protector (≥ 40) atrae familias y promesas; Tiburón (≤ −40) cobra más rápido pero sube los vetos.

## 8. Las 18 personalidades

| # | Personalidad | Entreno | Marketing | Lealtad | Riesgo crisis | Exig. salarial | Fiesta | Extranjero | Presión | Horas medios/sem | Dep. entorno |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | **Profesional Ejemplar** — Entrena al 100%, casi inmune a las fiestas. Prioriza proyectos deportivos serios. | ×1.25 | ×0.9 | 0.2 | ×0.4 | ×1.0 | 0.1 | 0.2 | 0.3 | 6 h | 0.3 |
| 2 | **Mercenario** — Solo mira el dinero y las primas. Fácil de mover, imposible de retener si otro paga más. | ×0.95 | ×1.0 | -0.8 | ×1.0 | ×1.35 | 0.9 | 0.7 | 0.4 | 8 h | 0.5 |
| 3 | **Leal / Hombre de Club** — Rechaza ofertas superiores para quedarse. Exige cláusulas de fidelidad. | ×1.05 | ×0.9 | 0.9 | ×0.6 | ×0.9 | 0.6 | -0.5 | 0.4 | 6 h | 0.4 |
| 4 | **Fiestero / Noctámbulo** — Mucho tirón mediático, pero escándalos nocturnos y lesiones musculares. | ×0.8 | ×1.25 | -0.2 | ×1.8 | ×1.1 | 2.5 | 0.4 | 0.5 | 10 h | 0.7 |
| 5 | **Narcisista / Estrella Mediática** — Quiere ser el mejor pagado, adora la TV y se enfada si no es titular. | ×0.95 | ×1.4 | -0.3 | ×1.4 | ×1.3 | 1.2 | 0.3 | 0.5 | 12 h | 0.5 |
| 6 | **Tímido / Introvertido** — Odia los focos. Rinde muy bien con entorno tranquilo y agente protector. | ×1.1 | ×0.55 | 0.4 | ×0.5 | ×0.9 | 0.3 | -0.3 | 0.7 | 3 h | 0.7 |
| 7 | **Líder Nato / Capitán** — Respetado por los entrenadores. Exige proyectos ganadores y capitanía. | ×1.15 | ×1.1 | 0.5 | ×0.6 | ×1.1 | 0.4 | 0.1 | 0.2 | 7 h | 0.3 |
| 8 | **Temperamental / Volátil** — Expulsiones, peleas con el míster y polémicas en redes. | ×0.95 | ×1.05 | -0.2 | ×1.9 | ×1.05 | 1.2 | 0.2 | 0.6 | 7 h | 0.6 |
| 9 | **Ambicioso Sin Freno** — Quiere un club más grande cada año. Si no se lo consigues, cambia de agente. | ×1.15 | ×1.1 | -0.6 | ×0.9 | ×1.15 | 0.6 | 0.7 | 0.3 | 8 h | 0.4 |
| 10 | **Conformista** — Con un contrato largo baja la intensidad. Prefiere ciudades cómodas. | ×0.85 | ×0.9 | 0.3 | ×0.7 | ×1.0 | 0.8 | -0.2 | 0.5 | 6 h | 0.5 |
| 11 | **Influenciable** — Es lo que es su entorno: con un mal entorno se hunde, con uno bueno brilla. | ×1.0 | ×1.0 | 0.0 | ×1.0 | ×1.0 | 1.0 | 0.1 | 0.6 | 7 h | 1.0 |
| 12 | **Fragilidad Mental / Ansioso** — Sufre la presión de los grandes. Brilla en clubes familiares. | ×1.0 | ×0.7 | 0.3 | ×1.1 | ×0.95 | 0.6 | -0.3 | 1.0 | 4 h | 0.8 |
| 13 | **Trotamundos / Aventurero** — Le encanta cambiar de país y cultura. Se adapta a cualquier liga. | ×1.0 | ×1.1 | -0.5 | ×0.8 | ×1.05 | 0.9 | 1.0 | 0.3 | 8 h | 0.4 |
| 14 | **Casero / Arraigado** — No quiere salir de su país. Se hunde si lo traspasas lejos. | ×1.0 | ×0.9 | 0.6 | ×0.7 | ×0.95 | 0.5 | -1.0 | 0.6 | 6 h | 0.6 |
| 15 | **Competitivo Obsesivo** — Entrena extra y odia perder. Choca con compañeros poco profesionales. | ×1.3 | ×0.85 | 0.1 | ×0.9 | ×1.05 | 0.2 | 0.3 | 0.3 | 5 h | 0.3 |
| 16 | **Veterano Mentor** — A partir de los 30 ayuda a crecer a los jóvenes de tu agencia de su club. | ×1.05 | ×0.9 | 0.5 | ×0.5 | ×0.95 | 0.4 | 0.0 | 0.2 | 6 h | 0.3 |
| 17 | **Rebelde / Anti-Sistema** — No hace anuncios tradicionales, discute con directivas, ídolo de la afición. | ×1.0 | ×0.5 | 0.2 | ×1.5 | ×1.0 | 1.0 | 0.2 | 0.3 | 4 h | 0.5 |
| 18 | **Calculador / Empresario** — Piensa como inversor: pide % alto de derechos de imagen y valora tus finanzas. | ×1.0 | ×1.3 | -0.2 | ×0.6 | ×1.2 | 0.4 | 0.5 | 0.3 | 9 h | 0.4 |

## 9. Trasfondos del creador de agente

| Trasfondo | Efecto | Capital |
|---|---|---|
| Exfutbolista de división inferior | +15% afinidad con jugadores, +10% detección de talento, −15% finanzas | 15.000 € |
| Abogado deportivo | +20% cláusulas y recursos legales, menos contactos en vestuarios, empieza con un abogado | 15.000 € |
| Experto en marketing y RR.PP. | +25% patrocinios, imagen y control de daños, los clubes tradicionales desconfían | 15.000 € |
| Ojeador de cantera | Horquillas 20% más precisas, torneos a 600 €, empieza con 1★ | 6.000 € |
| Hijo de directivo / Enchufado | +10 de relación con clubes de 1ª y 2ª, +6 reputación, los humildes le ven poco trabajador | 60.000 € |

Edad 25–60: joven = +afinidad juvenil, −respeto; veterano = +contactos (1 por cada 3 años sobre 30). 10 puntos libres entre Negociación, Scouting, Marketing, Gestión de crisis y Red de contactos (base 5, máximo 15).

## 10. Logros globales (32)

Se guardan aparte de las partidas (SharedPreferences `achievements`), se comparten entre ranuras y muestran un banner al desbloquearse. Cada 5 logros dan un bonus de legado opcional para nuevas partidas (+5.000 € y +1 de reputación).

| Logro | Condición | Categoría | Título que desbloquea |
|---|---|---|---|
| **De barro a oro** | Un jugador que captaste en categoría regional debuta en la Copa de Europa. | Deportivo | Alquimista |
| **Balón de Oro** | Representa al ganador del premio al mejor jugador del mundo. | Deportivo | Agente de Oro |
| **Selección Nacional** | Ten 5 clientes convocados a la vez para un gran torneo. | Deportivo | Seleccionador en la sombra |
| **Campeón** | Un cliente gana una liga de 1ª división. | Deportivo | Campeón |
| **Primera división** | Un cliente juega en un club de 1ª división. | Deportivo | Profesional |
| **Wonderkid** | Representa a un jugador de 21 años o menos con CA ≥ 150. | Deportivo | Ojo clínico |
| **Cinco en la élite** | Ten 5 clientes jugando a la vez en 1ª división. | Deportivo | Superagente |
| **Primer contrato** | Cierra tu primera operación. | Negociación y dinero | Agente FIFA |
| **El Rey del Deadline** | Cierra un traspaso de más de 50 M€ en la última hora del día 15. | Negociación y dinero | Rey del Deadline |
| **Agente Libre** | Consigue una prima de fichaje superior a 10 M€ para un jugador libre. | Negociación y dinero | Señor Bosman |
| **Imperio Financiero** | Acumula 100 M€ de patrimonio neto. | Negociación y dinero | Magnate |
| **El Fax Roto** | Que se te caiga un fichaje en el minuto 23:59. | Negociación y dinero | Gafado |
| **Primer millón** | Ten 1 M€ en caja. | Negociación y dinero | Millonario |
| **Pez gordo** | Cierra un traspaso de 20 M€ o más. | Negociación y dinero | Pez gordo |
| **Mano oculta** | Cierra una operación con comisión oculta. | Negociación y dinero | El Oscuro |
| **Maestro del farol** | Cuela 5 filtraciones a la prensa. | Negociación y dinero | Trilero |
| **Máquina de cerrar** | Cierra 25 operaciones. | Negociación y dinero | Cerrador |
| **Rey de la imagen** | Ingresa 1 M€ en derechos de imagen en una temporada. | Negociación y dinero | Rey de la imagen |
| **El Padre** | Retira a un futbolista tras representarlo más de 12 años sin cambiar de club. | Gestión y moral | El Padre |
| **El Tiburón** | Vende al mismo jugador 4 veces en su carrera. | Gestión y moral | Tiburón |
| **Bombero** | Salva los patrocinios de un jugador tras un escándalo grave. | Gestión y moral | Bombero |
| **Resurrección** | Capta a un jugador valorado en menos de 500 k€ y véndelo por más de 15 M€. | Gestión y moral | Nigromante |
| **Ángel de la guarda** | Alcanza +80 en el medidor Protector. | Gestión y moral | Protector |
| **Sangre fría** | Llega a −80 en el medidor Tiburón. | Gestión y moral | Sangre fría |
| **Cazador furtivo** | Roba un cliente a una agencia rival. | Gestión y moral | Furtivo |
| **Casa llena** | Representa a 10 jugadores a la vez. | Gestión y moral | Casa llena |
| **Sede internacional** | Múdate a una sede internacional. | Gestión y moral | Internacional |
| **Jet set** | Compra un jet privado. | Gestión y moral | Jet set |
| **Agente del Año** | Gana la gala anual del ranking de agencias. | Gestión y moral | Agente del Año |
| **Luces, cámara…** | Produce un documental sobre un cliente. | Gestión y moral | Productor |
| **Superviviente** | Devuelve un préstamo bancario completo. | Gestión y moral | Superviviente |
| **Del barrio al estadio** | Un amateur que captaste firma con un club de 1ª o 2ª. | Gestión y moral | Descubridor |

## 11. Navegación (pantalla vertical, una mano)

```
Menú de ranuras (5) ── Nueva ─▶ Creador de agente ─▶ Partida
   │ Cargar / Duplicar / Exportar / Importar / Turno anterior / Borrar
   ▼
Barra inferior
 ├─ Despacho   reloj, avanzar día/semana, finanzas, estatus, urgencias, mejoras, noticias
 ├─ Cartera    clientes ─▶ Ficha (personalidad, entorno, imagen, temporada, acciones) ─▶ Negociación
 ├─ Mercado    torneo juvenil, filtros inteligentes, horquillas ─▶ Ficha de scouting (captar, poaching, ojear)
 ├─ Mensajes   Negociaciones · Prensa/Rumores · Dilemas ─▶ Dilema (opciones con consecuencias y % de éxito)
 └─ Mundo      Ligas · Ranking de agencias · Red de favores · Vitrina de logros · Trofeos e historial
```

Confirmaciones obligatorias: aceptar una oferta, levantarse de la mesa, tácticas de presión, contraofertar ante una oferta relámpago, comprar mejoras, rescindir patrocinios, desvincular clientes, aislar a un jugador, avanzar con crisis abiertas, sobrescribir o borrar ranuras (doble confirmación).

## 12. Persistencia

- Cada ranura es su propia base de datos Room (`slot_N.db`, journal TRUNCATE). Todas las mutaciones van dentro de `withTransaction` y protegidas por un mutex: si la app se cierra de golpe, SQLite deshace la transacción incompleta.
- Antes de cada avance se copia la base de datos a `slot_N_prev.db` (autoguardado de emergencia del turno anterior).
- Exportar: `.json` con cabecera legible (agente, agencia, temporada, caja…) y la base de datos en Base64. Importar valida el formato y la cabecera SQLite.

## 13. Auditoría de balance y soft-locks

- **Arranque**: cafetería sin alquiler (0 €/semana), 3 clientes de regional al 10%, caja 6.000–60.000 €. El test `early economy no bankruptcy` simula una temporada sin acciones y la caja no baja de cero.
- **Costes**: ojear a un juvenil regional ~300–600 €, torneo 1.500 € (600 € para el ojeador), primera mudanza 20.000 €. Las primeras comisiones de traspaso (5% del traspaso + 5–10% del salario) cubren la mudanza en 1–2 mercados.
- **Rescates**: préstamo bancario siempre disponible en números rojos (40.000 € + 4.000 €/reputación, 1% semanal, se amortiza solo cuando sobra caja); pruebas de amateurs gratis si tienes menos de 2 clientes; patrocinios locales desde carisma bajo; un torneo juvenil cuesta menos que una semana de oficina.
- **Sin callejones**: los jugadores en la grada se liberan al abrir el mercado; los vetos se levantan con un favor de director; los libres siempre pueden firmar con clubes de 4ª.

## 14. Compilar y probar el APK

1. `./gradlew :core:test` (o en este repo, cada push a `main` lo ejecuta en GitHub Actions).
2. `./gradlew :app:assembleRelease` con JDK 17 y Android SDK 35.
3. Cada push a `main` publica una Release con `AgenteManager-vX.Y.Z.apk`.
4. En el móvil: Ajustes → permitir instalar apps de esta fuente → abrir el APK.
5. Prueba de humo: crear partida en la ranura 1 → avanzar 3 días → ofrecer un cliente → negociar con una táctica → avanzar al Deadline Day → resolver un dilema → exportar la ranura → duplicarla en la 2 → cargar la 2.
6. Antes de actualizar el APK: exporta tus ranuras a Descargas por si acaso.
