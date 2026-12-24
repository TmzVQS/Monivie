package app.monivie.geo

/** Prise en main de Moni-sport : ce que fait chaque onglet, comment s'en servir, et les mots du sport expliqués. */
object Tutorial {
    /** Une étape : titre, à quoi ça sert, puis les gestes. [tab] : onglet à ouvrir (nom de Tab), si l'étape en a un. */
    data class Step(val title: String, val what: String, val how: List<String>, val tab: String? = null)

    val STEPS = listOf(
        Step("Le principe",
            "Moni-sport enregistre vos sorties (course, vélo, VTT, BMX, skate, roller, randonnée, natation, escalade, street workout…), " +
                "les analyse et vous aide à progresser. Tout reste sur votre téléphone : pas de compte, pas d'abonnement, et presque tout marche sans réseau.",
            listOf("En bas de l'écran, cinq onglets : Activités, Explorer, Parcours, Débuter et Réglages.",
                "Vos données ne quittent le téléphone que si vous le décidez (partage, sauvegarde, classement facultatif).",
                "Faites une sauvegarde de temps en temps dans Réglages : changer de téléphone sans sauvegarde, c'est tout perdre.")),
        Step("Enregistrer une sortie",
            "Le bouton « Démarrer une activité » de l'onglet Activités lance le GPS : distance, vitesse ou allure, temps, dénivelé, et la carte en direct.",
            listOf("Choisissez le sport en haut, attendez que le GPS soit prêt, puis touchez GO.",
                "Pause et reprise à tout moment ; l'écran peut s'éteindre, l'enregistrement continue (une notification le montre).",
                "À la fin : « Terminer l'activité », donnez un titre si vous voulez, puis « Enregistrer l'activité ».",
                "Si le téléphone s'éteint en route, l'appli propose de reprendre l'enregistrement interrompu au prochain lancement.",
                "Vous pouvez suivre un parcours (onglet Parcours) : l'appli prévient si vous en sortez."), "ACTIVITIES"),
        Step("Séances sans GPS",
            "Pour la natation en bassin, le street workout, la musculation ou l'escalade en salle : le carnet « Séance sans GPS » de l'onglet Activités.",
            listOf("Notez vos séries (répétitions, charge, temps), vos longueurs de bassin ou vos blocs et voies avec leur cotation.",
                "« Comment faire » montre chaque exercice en animation, avec les erreurs à éviter et des variantes plus faciles ou plus dures.",
                "Un minuteur de repos sonne entre les séries ; une séance commencée est gardée si vous quittez l'appli."), "ACTIVITIES"),
        Step("Revoir une activité",
            "Touchez une activité de la liste pour l'ouvrir : la carte, les chiffres et tout ce que l'appli en a tiré.",
            listOf("Kilomètre par kilomètre, profil d'altitude, montées, zones cardio si vous aviez une ceinture ou une montre.",
                "Meilleurs efforts (votre meilleur 1 km, 5 km…) et segments : des passages chronométrés que vous comparez d'une fois à l'autre.",
                "Ajoutez une note, votre ressenti, des photos ; la météo du moment s'ajoute seule.",
                "« Partager une image » crée une carte de la sortie ; « Exporter (GPX) » l'envoie à une autre appli.")),
        Step("Progresser",
            "La carte « Progrès » de l'onglet Activités résume vos semaines et vous fixe des objectifs.",
            listOf("Objectifs : par exemple 20 km par semaine ou 3 sorties ; la barre avance à chaque sortie.",
                "Charge d'entraînement : l'effort accumulé. Si elle monte trop vite d'une semaine à l'autre, le risque de blessure augmente : levez le pied.",
                "Records, calendrier, bilan de l'année et trophées pour garder la motivation.",
                "Coach et fractionné (Réglages) : annonces vocales pendant la sortie et séances guidées, par exemple 6 × 400 m.")),
        Step("Explorer autour de vous",
            "L'onglet Explorer montre sur la carte les sentiers de randonnée, de VTT, les skateparks, pistes de BMX, sites d'escalade, piscines, agrès de street workout, points d'eau…",
            listOf("« Catégories » : choisissez ce que vous cherchez.",
                "« Chercher dans cette zone » ou « Autour de moi » : la recherche demande le réseau, ensuite les résultats restent sur le téléphone.",
                "Touchez un lieu pour sa fiche : horaires, accès, cotations et liste des voies pour l'escalade, bouton « Y aller ».",
                "Le bouton de téléchargement garde la carte de la zone pour l'utiliser sans réseau, en montagne par exemple."), "EXPLORE"),
        Step("Parcours",
            "L'onglet Parcours garde les tracés que vous voulez suivre.",
            listOf("« Me proposer un parcours » : une boucle de la longueur voulue depuis votre position, en suivant les chemins.",
                "« Tracer un parcours sur la carte » : touchez les points de passage, l'appli suit les routes et chemins.",
                "« Importer un fichier » : un GPX, FIT ou KML venu de Visorando, AllTrails, Komoot ou d'un ami ; « Reprendre mon historique Strava » importe vos anciennes sorties.",
                "« Suivre ce parcours » lance l'enregistrement avec le tracé à l'écran."), "ROUTES"),
        Step("Sécurité",
            "Pour sortir seul sereinement : réglez-la une fois dans Réglages › Coach et fractionné, elle veille ensuite pendant chaque enregistrement.",
            listOf("Indiquez un proche : si vous restez immobile pendant le temps choisi, le téléphone sonne ; sans réponse dans la minute, un SMS part vers ce proche avec votre position.",
                "Balise : un SMS à intervalle régulier pour dire « tout va bien » avec votre position.",
                "Les SMS partent du téléphone, sans Internet ; ils coûtent comme un SMS normal selon votre forfait. Une pause demandée ne déclenche rien."), "SETTINGS"),
        Step("Capteurs et montres",
            "Ceinture cardio, capteur de cadence, de puissance ou foulée Bluetooth se branchent dans Réglages › Capteurs Bluetooth.",
            listOf("Une fois appairés, ils se reconnectent tout seuls au départ d'une activité.",
                "Les sorties d'une montre (Garmin, Coros, Suunto…) s'importent en fichier FIT ou GPX, avec leurs mesures.",
                "Sans capteur, l'appli estime l'effort à partir de la vitesse et du dénivelé."), "SETTINGS"),
        Step("Débuter un sport",
            "Plus bas dans cet onglet : une fiche par activité pour ceux qui commencent.",
            listOf("Choisissez votre niveau : l'appli propose une première sortie et quatre semaines pour progresser.",
                "Cochez ce qu'il faut prévoir avant de partir ; « Où pratiquer près de moi » ouvre Explorer sur les bons lieux.")),
    )

    /** Les mots du sport, en clair. */
    val WORDS = listOf(
        "Allure" to "Le temps pour faire 1 km (par exemple 6'00\"/km). Plus le chiffre est petit, plus vous allez vite.",
        "D+ / D−" to "Le dénivelé : les mètres montés et descendus au total pendant la sortie.",
        "Cadence" to "Le nombre de pas par minute en course (vers 170–180, la foulée est souvent plus économe), ou de tours de pédale à vélo.",
        "Fréquence cardiaque (FC)" to "Les battements du cœur par minute. Les zones 1 à 5 vont de très facile à effort maximal.",
        "Fractionné" to "Alterner des passages rapides et de la récupération, pour progresser plus vite qu'en allant toujours au même rythme.",
        "Charge d'entraînement" to "L'effort accumulé sur les derniers jours. Elle aide à doser : ni trop, ni trop peu.",
        "Segment" to "Un morceau de parcours (une côte, un tour de lac) chronométré à chaque passage.",
        "Cotation" to "La difficulté d'une voie ou d'un bloc d'escalade : 4a est facile, 6a moyen, 7a et plus difficile.",
        "Hors ligne" to "Sans réseau. L'enregistrement, les cartes téléchargées, le carnet et les analyses marchent sans réseau.",
    )
}
