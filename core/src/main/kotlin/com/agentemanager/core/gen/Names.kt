package com.agentemanager.core.gen

import com.agentemanager.core.model.Country

/** Bancos de nombres ficticios pero "reconocibles" por país. */
internal object Names {
    val leagueNames: Map<Country, List<String>> = mapOf(
        Country.SPAIN to listOf("Liga Ibérica", "Segunda Ibérica", "Primera Federación", "Regional Juvenil"),
        Country.ENGLAND to listOf("Premier Albion", "Albion Championship", "League One Albion", "County Youth League"),
        Country.ITALY to listOf("Serie Aurea", "Serie Bronzo", "Lega Pro Italica", "Primavera Regionale"),
        Country.GERMANY to listOf("Erste Liga", "Zweite Liga", "Dritte Liga", "Jugend Oberliga"),
        Country.FRANCE to listOf("Ligue Élite", "Ligue Seconde", "National Gaulois", "Régional Jeunes"),
    )

    val clubsPerTier = listOf(20, 20, 18, 16)

    val towns: Map<Country, List<String>> = mapOf(
        Country.SPAIN to listOf(
            "Valdemora", "Sorvilla", "Marbeyo", "Castrocid", "Almadena", "Riosalto", "Torrelúa", "Montejara",
            "Villabrava", "Puertollano Alto", "Santaclara", "Cieza Real", "Alcorón", "Benimar", "Lugarnés", "Oscaya",
            "Valderrubio", "Peñalba", "Navalcruz", "Torremar", "Ribagorda", "Castellbó", "Fuentesol", "Mirandés",
            "Aranda Vieja", "Lorquí", "Sotoverde", "Calahorra Baja", "Gavarres", "Burgalés", "Cartaya", "Medinilla",
            "Olivenza Norte", "Tarifeña", "Villaluz", "Altamira", "Monteluz", "Ronquera", "Zalamera", "Arrigorri",
            "Ensanche", "Valverde", "Riomar", "Pozuelo Sur", "Sierralta", "Castilblanco", "Almenar", "Bañeza",
            "Carrión", "Laguardia", "Daroca", "Ezcaray", "Jumilla Alta", "Moraleda", "Noja", "Orduña", "Potes",
            "Requena Vieja", "Sahagún", "Tordesillas", "Uncastillo", "Vinaròs", "Yecla Norte", "Zafra", "Bembibre",
            "Cuéllar", "Elorrio", "Graus", "Hellín", "Igualada", "Jaraíz", "Llanes", "Mondoñedo", "Nerja Alta", "Olot",
        ),
        Country.ENGLAND to listOf(
            "Ashford", "Kingsbridge", "Northam", "Westbury", "Hollowmere", "Redcastle", "Fernley", "Stonebridge",
            "Blackmoor", "Whitchester", "Lowton", "Marlhaven", "Eastwick", "Cranford", "Dunmore", "Elmstead",
            "Foxley", "Greywater", "Harlow Vale", "Ironbridge", "Kestrel Bay", "Langdale", "Millbrook", "Norbury",
            "Oakhurst", "Pendleton", "Queensbury", "Rotherford", "Saltmarsh", "Thornbury", "Upton Mere", "Wexham",
            "Yarwood", "Ambleside", "Brackley", "Chesterby", "Dorrington", "Easterly", "Felling", "Gatesby",
            "Hartwell", "Ilkley Moor", "Jarrow Vale", "Kirkwell", "Lindale", "Morecombe Bay", "Netherfield",
            "Oldcastle", "Prestbury", "Ramsgate Vale", "Shipley", "Tadley", "Ulverby", "Ventnor", "Whitstone",
            "Alderley", "Bramhall", "Coldharbour", "Denby", "Elstow", "Frampton", "Glossop Vale", "Hexley", "Ingleby",
            "Kendal Rise", "Ludlow Cross", "Moorgate", "Newbold", "Ormsby", "Pickering", "Radcliffe", "Selby Moor",
            "Tetbury", "Wainfleet", "Yeadon",
        ),
        Country.ITALY to listOf(
            "Montelupo", "Ravena", "Castelvetro", "Portofino Alto", "Sanfiore", "Valdarno", "Belpasso", "Corleto",
            "Fiorenzuola", "Gravina", "Lucera", "Monteverde", "Novalesa", "Orvieto Sud", "Pietralba", "Roccaforte",
            "Sansepolcro", "Tarquinia", "Urbisaglia", "Velletri Alta", "Ziano", "Abbadia", "Brindello", "Cerveteri",
            "Diano", "Empoli Vecchia", "Fabriano", "Gubbio Alta", "Imola Nord", "Jesi", "Lanciano", "Macerata Sud",
            "Nardò", "Ostuni", "Pescia", "Recanati", "Sulmona", "Termoli", "Udine Vecchia", "Vasto", "Agnone",
            "Bassano", "Chioggia", "Dolceacqua", "Este", "Feltre", "Gaeta Alta", "Ischia Porto", "Lodi Vecchio",
            "Mantova Sud", "Noto", "Ortona", "Parma Alta", "Ragusa Ibla", "Siena Vecchia", "Trani", "Vicenza Nord",
            "Alba", "Biella", "Cuneo Alta", "Domodossola", "Fermo", "Grosseto Mare", "Ivrea", "Loreto", "Matera",
            "Nuoro", "Osimo", "Pavia Vecchia", "Rieti", "Sondrio", "Treviso Alta", "Viterbo", "Cortona", "Spoleto", "Asolo",
        ),
        Country.GERMANY to listOf(
            "Rheinau", "Lindhafen", "Waldberg", "Hohenstein", "Grünau", "Kaltenbach", "Steinfurt", "Eichental",
            "Falkenburg", "Rosental", "Wolfsheim", "Adlersberg", "Bachheim", "Dornstadt", "Elbhausen", "Feldkirch",
            "Goldbach", "Hasselfeld", "Ilmenau Süd", "Jagstheim", "Kirchberg", "Lauterbach", "Mühlhausen", "Neustadt Ost",
            "Oberau", "Pfalzheim", "Quellenburg", "Rothenfels", "Sonnenberg", "Tannheim", "Unterwald", "Vogelsang",
            "Weißenfels", "Zellhausen", "Altmühl", "Bergedorf", "Celleheim", "Donauwörth Nord", "Erlenbach", "Fichtelberg",
            "Gernsbach", "Heidenau", "Isarstadt", "Kronach", "Lindenfels", "Moosburg", "Nordhorn Ost", "Ottobrunn",
            "Pirmasau", "Ravensau", "Schwarzach", "Traunstein", "Uelzen Nord", "Viersen", "Wertheim", "Zwiesel",
            "Ahlen", "Bocholt Süd", "Coburg Alt", "Dachau Nord", "Emden", "Fulda Süd", "Goslar", "Hameln", "Itzehoe",
            "Jever", "Kempten", "Lahr", "Marburg Ost", "Neuss Alt", "Passau Süd", "Rheine", "Bamberg Süd", "Celle", "Detmold", "Eutin",
        ),
        Country.FRANCE to listOf(
            "Marsol", "Bréville", "Montclair", "Saint-Aubert", "Valmont", "Rochefort-sur-Mer", "Beaulieu", "Castelnau",
            "Dunval", "Étangs", "Fontrouge", "Granville Haute", "Hautmont", "Issoire", "Jonzac", "Lavaur", "Morlaix Sud",
            "Nérac", "Orval", "Pontivy", "Quimperlé", "Riom", "Sarlat", "Thiers", "Uzès", "Vannes Nord", "Annonay",
            "Bergerac Est", "Cognac", "Dole", "Épernay", "Figeac", "Gaillac", "Honfleur", "Lunel", "Millau", "Nogent",
            "Oloron", "Pézenas", "Royan", "Saumur", "Tulle", "Vierzon", "Agde", "Blois Sud", "Cahors", "Dinan",
            "Évian", "Fougères", "Guérande", "Hyères Est", "Laval Nord", "Menton Haut", "Niort", "Orange Sud", "Pau Est",
            "Redon", "Sedan", "Tarbes Sud", "Vichy", "Alès", "Brive", "Carpentras", "Dax", "Foix", "Gap", "Lisieux",
            "Mâcon", "Nevers", "Périgueux", "Rodez", "Sète", "Troyes Est", "Vitré",
        ),
    )

    val clubPatterns: Map<Country, List<String>> = mapOf(
        Country.SPAIN to listOf("Real %s", "Atlético %s", "CD %s", "%s CF", "UD %s", "Deportivo %s", "Racing %s", "SD %s", "Sporting %s", "CF %s"),
        Country.ENGLAND to listOf("%s United", "%s City", "%s Town", "%s Rovers", "%s Athletic", "%s Albion", "%s Wanderers", "%s FC", "%s County", "%s Rangers"),
        Country.ITALY to listOf("AC %s", "US %s", "Calcio %s", "Sporting %s", "Atletico %s", "Virtus %s", "Real %s", "FC %s", "SS %s", "Pro %s"),
        Country.GERMANY to listOf("SV %s", "FC %s", "Borussia %s", "VfB %s", "TSV %s", "Eintracht %s", "SC %s", "1. FC %s", "Fortuna %s", "Union %s"),
        Country.FRANCE to listOf("Olympique %s", "AS %s", "FC %s", "Stade %s", "Racing %s", "SC %s", "US %s", "AJ %s", "En Avant %s", "Girondins de %s"),
    )

    val firstNames: Map<Country, List<String>> = mapOf(
        Country.SPAIN to listOf("Pablo", "Álvaro", "Hugo", "Marcos", "Iker", "Sergio", "Rubén", "Adrián", "Dani", "Javi", "Raúl", "Unai", "Gonzalo", "Iñigo", "Rodrigo", "Mario", "Carlos", "Diego", "Jorge", "Nico", "Aitor", "Alex", "Óscar", "Fermín"),
        Country.ENGLAND to listOf("Jack", "Harry", "Oliver", "George", "Charlie", "James", "Mason", "Declan", "Callum", "Reece", "Jordan", "Ben", "Tom", "Kyle", "Luke", "Ethan", "Jude", "Cole", "Marcus", "Kieran"),
        Country.ITALY to listOf("Lorenzo", "Matteo", "Federico", "Alessandro", "Nicolò", "Gianluca", "Davide", "Simone", "Riccardo", "Andrea", "Marco", "Giacomo", "Sandro", "Manuel", "Pietro", "Fabio", "Luca", "Daniele"),
        Country.GERMANY to listOf("Lukas", "Leon", "Jonas", "Niklas", "Florian", "Maximilian", "Kai", "Julian", "Timo", "Felix", "Jamal", "Leroy", "Serge", "Joshua", "Thilo", "Benedikt", "Robin", "Marc", "Jannik"),
        Country.FRANCE to listOf("Antoine", "Kylian", "Théo", "Lucas", "Hugo", "Adrien", "Aurélien", "Benjamin", "Clément", "Dayot", "Eduardo", "Jules", "Mattéo", "Ousmane", "Randal", "Warren", "Youssouf", "Bradley", "Rayan", "Enzo"),
    )

    val lastNames: Map<Country, List<String>> = mapOf(
        Country.SPAIN to listOf("García", "Navarro", "Iglesias", "Moreno", "Herrera", "Castillo", "Ortega", "Rubio", "Molina", "Delgado", "Vidal", "Campos", "Serrano", "Gil", "Lozano", "Prieto", "Cabrera", "Fuentes", "Vega", "Ramos", "Marín", "Soler", "Pascual", "Bravo", "Aguirre", "Etxeberria", "Arrieta", "Zubiri"),
        Country.ENGLAND to listOf("Walker", "Henderson", "Shaw", "Stones", "Rice", "Mount", "Saka", "Foden", "Wright", "Barnes", "Clarke", "Holloway", "Pickford", "Gallagher", "Bellamy", "Trippier", "Maddison", "Watkins", "Bowen", "Toney", "Ward", "Fletcher", "Hughes", "Palmer"),
        Country.ITALY to listOf("Rossi", "Bianchi", "Ferrari", "Esposito", "Romano", "Colombo", "Ricci", "Marino", "Greco", "Bruno", "Gallo", "Conti", "De Luca", "Mancini", "Costa", "Giordano", "Rizzo", "Lombardi", "Moretti", "Barbieri", "Fontana", "Santoro", "Mariani", "Caruso"),
        Country.GERMANY to listOf("Müller", "Schmidt", "Schneider", "Fischer", "Weber", "Meyer", "Wagner", "Becker", "Hoffmann", "Schulz", "Koch", "Richter", "Klein", "Wolf", "Schröder", "Neumann", "Braun", "Zimmermann", "Krüger", "Hartmann", "Lange", "Werner", "Krause", "Brandt"),
        Country.FRANCE to listOf("Martin", "Bernard", "Dubois", "Thomas", "Robert", "Richard", "Petit", "Durand", "Leroy", "Moreau", "Simon", "Laurent", "Lefebvre", "Michel", "Garnier", "Faure", "Rousseau", "Blanc", "Guerin", "Muller", "Henry", "Roussel", "Nicolas", "Perrin", "Kanté", "Diallo", "Traoré", "Mendy"),
    )
}
