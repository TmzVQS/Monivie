package app.monivie.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Hiking
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.PedalBike
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pool
import androidx.compose.material.icons.filled.Skateboarding
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.monivie.geo.PlaceKind
import app.monivie.geo.TrailKind

/** Un niveau : la première sortie, quatre semaines pour progresser, des conseils. */
private class Level(val first: String, val plan: List<String>, val tips: List<String>)

/** Fiche « Débuter » d'une activité. [gps] : s'enregistre avec Moni-sport (sinon : seulement « où pratiquer »). */
private class Guide(
    val id: String, val name: String, val icon: ImageVector, val color: Long, val summary: String,
    val how: String, val gear: List<String>, val levels: List<Level>, val safety: List<String>,
    val trails: Set<TrailKind>, val places: Set<PlaceKind>, val km: Int, val gps: Boolean,
)

private val LEVELS = listOf("Jamais fait", "Un peu", "Régulier")

private val GUIDES = listOf(
    Guide("rando", "Randonnée", Icons.Default.Hiking, 0xFFE5484D, "Marcher sur des sentiers balisés, à son rythme.",
        "On suit un sentier balisé : marques jaunes pour les petites randonnées (PR), blanc et rouge pour les grandes (GR), jaune et rouge pour les tours de pays (GRP). " +
            "Sur le plat, on avance à environ 4 km/h ; chaque montée de 300 m ajoute à peu près une heure. On fait une courte pause toutes les heures, et on mange un peu souvent plutôt que beaucoup d'un coup.",
        listOf("Chaussures de marche à semelle crantée, déjà portées (jamais neuves le jour J)", "Sac à dos de 20 à 30 litres",
            "1,5 litre d'eau par personne (plus s'il fait chaud)", "En-cas : fruits secs, barres, pain, fromage",
            "Veste coupe-vent et imperméable", "Une couche chaude (polaire), même en été", "Casquette, lunettes de soleil, crème solaire",
            "Petite trousse : pansements, pansements ampoules, désinfectant", "Téléphone chargé et la carte gardée hors ligne (Réglages › Cartes hors ligne)",
            "Lampe frontale si la sortie est longue"),
        listOf(
            Level("5 à 8 km, moins de 300 m de dénivelé : 2 à 3 heures pauses comprises, sur un petit itinéraire balisé (PR) près de chez vous. Partez le matin, à deux si possible.",
                listOf("Semaine 1 : 5 km presque plats", "Semaine 2 : 7 km avec 200 m de montée", "Semaine 3 : 8 à 10 km, 300 m de montée", "Semaine 4 : 10 à 12 km, 400 à 500 m de montée"),
                listOf("Partez lentement : si vous ne pouvez plus parler en montant, ralentissez.", "Petits pas en montée, genoux souples en descente.",
                    "Buvez quelques gorgées toutes les 20 minutes, avant d'avoir soif.", "Prévoyez d'être rentré bien avant la nuit.")),
            Level("10 à 15 km et 400 à 700 m de dénivelé : une vraie journée, pique-nique compris.",
                listOf("Semaine 1 : 12 km, 500 m", "Semaine 2 : 15 km, 600 m", "Semaine 3 : une sortie plus courte, plus rapide", "Semaine 4 : 15 à 18 km, 800 m"),
                listOf("Des bâtons soulagent les genoux en descente.", "Regardez le profil du parcours (onglet Parcours) avant de partir.",
                    "Gardez toujours une réserve d'eau et d'en-cas pour le retour.")),
            Level("20 km et plus, ou 1 000 m de dénivelé ; puis une itinérance sur un GR, avec nuits en gîte ou en refuge.",
                listOf("Semaine 1 : 20 km, 800 m", "Semaine 2 : 1 000 m de dénivelé", "Semaine 3 : deux jours d'affilée, sac chargé", "Semaine 4 : préparez l'itinérance (étapes, gîtes, points d'eau)"),
                listOf("En montagne, partez tôt : les orages arrivent souvent l'après-midi.", "Réservez les refuges en saison.",
                    "Le bivouac a ses règles : renseignez-vous sur les parcs et réserves traversés.")),
        ),
        listOf("Regardez la météo avant de partir, et renoncez en cas d'orage annoncé.", "Dites à quelqu'un où vous allez et quand vous rentrez.",
            "Restez sur le sentier ; faire demi-tour n'est jamais un échec.", "Après la sortie, cherchez les tiques (jambes, plis).", "Urgence : 112, même sans réseau de votre opérateur."),
        setOf(TrailKind.HIKING), setOf(PlaceKind.WATER, PlaceKind.PARK), 20, true),

    Guide("course", "Course à pied", Icons.AutoMirrored.Filled.DirectionsRun, 0xFFF76B15, "Commencer en alternant marche et course.",
        "On court lentement, à une allure où l'on peut encore parler : c'est la base de tout, même chez les coureurs confirmés. " +
            "Au début, on alterne course et marche, trois fois par semaine, avec un jour de repos entre deux sorties. Le souffle progresse vite ; les tendons, plus lentement : patience.",
        listOf("Chaussures de course essayées en magasin (pas des baskets de ville)", "Tenue respirante : évitez le coton, qui garde la transpiration",
            "Une veste légère s'il fait frais", "De l'eau si la sortie dépasse 45 minutes ou s'il fait chaud", "Le téléphone, pour enregistrer et pour la sécurité",
            "Gilet ou brassard réfléchissant et lampe s'il fait sombre"),
        listOf(
            Level("20 minutes en alternant 1 minute de course lente et 2 minutes de marche. Objectif : courir 20 à 30 minutes sans s'arrêter en 6 à 8 semaines, puis 5 km.",
                listOf("Semaine 1 : 8 fois (1 min course + 2 min marche), 3 fois", "Semaine 2 : 6 fois (2 min course + 2 min marche)",
                    "Semaine 3 : 6 fois (3 min course + 1 min 30 marche)", "Semaine 4 : 4 fois (5 min course + 1 min marche)"),
                listOf("Trop essoufflé ? Courez plus lentement, pas moins longtemps.", "10 minutes de marche rapide pour s'échauffer, autant pour finir.",
                    "Une courbature, c'est normal ; une douleur qui dure ou qui boite, non : arrêtez quelques jours.")),
            Level("Trois sorties par semaine, dont une un peu plus longue. Objectif : 10 km.",
                listOf("Semaine 1 : 3 × 30 min tranquille", "Semaine 2 : 2 × 30 min + 1 × 45 min", "Semaine 3 : 2 × 35 min + 1 × 50 min", "Semaine 4 : plus léger (récupération)"),
                listOf("N'augmentez pas votre distance de plus de 10 % par semaine.", "Une semaine sur quatre, courez moins : c'est là que le corps progresse.",
                    "Regardez vos allures par kilomètre dans chaque activité.")),
            Level("80 % de sorties faciles, 20 % plus intenses. Objectif : semi-marathon ou un chrono sur 10 km.",
                listOf("Chaque semaine : 1 séance de fractionné (par exemple 6 × 400 m vite, récupération en trottinant)", "1 sortie longue, de 1 h à 1 h 30",
                    "Le reste en endurance tranquille", "Semaine 4 : allégée, avec un test sur 5 km"),
                listOf("Comparez vos meilleurs efforts (1 km, 5 km, 10 km) dans Activités.", "Une ceinture cardio (Réglages › Capteurs) aide à rester vraiment facile.",
                    "Pour une course officielle : certificat médical ou « Parcours prévention santé » de la Fédération d'athlétisme.")),
        ),
        listOf("Douleur dans la poitrine, malaise, palpitations : arrêtez et consultez.", "Soyez visible la nuit et courez face aux voitures hors agglomération.",
            "Buvez quand il fait chaud, et courez tôt le matin en été.", "Urgence : 112."),
        setOf(TrailKind.RUNNING), setOf(PlaceKind.TRACK, PlaceKind.PARK, PlaceKind.WATER), 10, true),

    Guide("trail", "Trail", Icons.Default.Terrain, 0xFFAD7F58, "Courir sur les chemins, en marchant les montées.",
        "Le trail, c'est la course sur sentiers, avec du dénivelé. On court sur le plat et en descente, et l'on marche dans les montées raides : tout le monde le fait. " +
            "On parle en dénivelé autant qu'en kilomètres : 10 km avec 500 m de montée prennent bien plus de temps que 10 km sur route.",
        listOf("Chaussures de trail (crampons, accroche)", "Gilet ou ceinture d'hydratation, 0,5 à 1,5 litre d'eau", "En-cas (barres, pâtes de fruits)",
            "Veste coupe-vent", "Couverture de survie et sifflet (très légers)", "Téléphone chargé, carte hors ligne", "Bâtons pour les longues montées (plus tard)"),
        listOf(
            Level("Savoir déjà courir 30 à 45 minutes. Premier trail : 8 à 10 km et 200 à 300 m de dénivelé, sur des chemins que vous connaissez.",
                listOf("Semaine 1 : 45 min sur chemins plats", "Semaine 2 : 1 h avec quelques côtes (marchez-les)", "Semaine 3 : 8 km, 200 m", "Semaine 4 : 10 km, 300 m"),
                listOf("En descente : petits pas rapides, regardez 3 à 4 m devant vous.", "Marcher vite en montée est souvent plus efficace que courir.",
                    "Gardez le même effort, pas la même vitesse.")),
            Level("15 à 20 km et 600 à 1 000 m : une vraie sortie de trail, ou une première course courte.",
                listOf("Semaine 1 : 1 h 30 vallonné", "Semaine 2 : séance de côtes (8 × 1 min en montée)", "Semaine 3 : 15 km, 600 m", "Semaine 4 : allégée"),
                listOf("Mangez un peu toutes les 45 minutes dès que la sortie dépasse 1 h 30.", "Travaillez la descente : c'est là qu'on gagne du temps (et qu'on se blesse).")),
            Level("Trails longs (30 km et plus) ou montagne. Matériel obligatoire des courses à respecter même à l'entraînement.",
                listOf("Chaque semaine : 1 sortie longue en dénivelé", "1 séance de côtes ou de fractionné", "Renforcement des chevilles et des cuisses", "Semaine 4 : allégée"),
                listOf("Apprenez à gérer l'eau et la nourriture sur la durée.", "Testez votre matériel à l'entraînement, jamais le jour de la course.")),
        ),
        listOf("Météo et orages en montagne : renoncez sans hésiter.", "Dites où vous partez ; seul, restez sur des sentiers fréquentés.",
            "Une cheville tordue loin de tout : couverture de survie et sifflet servent alors.", "Urgence : 112."),
        setOf(TrailKind.HIKING, TrailKind.RUNNING), setOf(PlaceKind.WATER), 30, true),

    Guide("velo", "Vélo", Icons.AutoMirrored.Filled.DirectionsBike, 0xFF0090FF, "Rouler en balade puis plus loin, sur voies vertes et petites routes.",
        "Pour commencer, les voies vertes et véloroutes sont idéales : plates, sans voitures, souvent le long d'un canal ou d'une ancienne voie ferrée. " +
            "On roule à 15 km/h environ en balade. Un vélo bien réglé (selle à la bonne hauteur : jambe presque tendue en bas) change tout.",
        listOf("Un vélo vérifié : freins, pneus gonflés, chaîne graissée", "Casque (obligatoire avant 12 ans, conseillé à tout âge)",
            "Éclairage avant et arrière (obligatoire la nuit)", "Gilet réfléchissant hors agglomération la nuit (obligatoire)",
            "Kit crevaison : chambre à air, démonte-pneus, pompe", "Eau et un en-cas", "Antivol si vous vous arrêtez"),
        listOf(
            Level("15 à 20 km sur une voie verte plate, en 1 h 30 environ, avec une pause.",
                listOf("Semaine 1 : 15 km plats", "Semaine 2 : 20 km", "Semaine 3 : 25 km avec une petite côte", "Semaine 4 : 30 à 40 km, pique-nique compris"),
                listOf("Utilisez les vitesses : il vaut mieux pédaler vite et léger que lourd et lent.", "Anticipez les arrêts : passez une petite vitesse avant de freiner.",
                    "Apprenez à réparer une crevaison chez vous, au calme.")),
            Level("40 à 60 km, avec quelques côtes. Une sortie d'une demi-journée.",
                listOf("Semaine 1 : 40 km", "Semaine 2 : 50 km vallonnés", "Semaine 3 : 2 sorties de 30 km", "Semaine 4 : 60 km"),
                listOf("Mangez un peu toutes les 45 minutes.", "Un cuissard rembourré évite bien des douleurs.")),
            Level("80 à 100 km et plus, cols, ou voyage à vélo sur plusieurs jours (EuroVelo, véloroutes).",
                listOf("Chaque semaine : 1 longue sortie", "1 sortie plus rapide ou en côtes", "Travail en groupe (relais)", "Semaine 4 : allégée"),
                listOf("Un capteur de cadence ou de puissance (Réglages › Capteurs) aide à doser l'effort.", "En voyage : sacoches plutôt que sac à dos.")),
        ),
        listOf("Code de la route : vous êtes un véhicule (feux, priorités).", "Restez visible : couleurs vives, lumières dès que le jour baisse.",
            "Gardez de la distance avec les portières des voitures garées.", "Urgence : 112."),
        setOf(TrailKind.BIKE), setOf(PlaceKind.WATER), 30, true),

    Guide("vtt", "VTT", Icons.Default.PedalBike, 0xFF8E4EC6, "Rouler sur les chemins, en commençant par les circuits faciles.",
        "Les sites VTT balisés ont des couleurs, comme les pistes de ski : vert très facile, bleu facile, rouge difficile, noir très difficile. " +
            "Commencez par du vert ou du bleu. La technique compte plus que la force : regarder loin, rester souple, freiner avant le virage et pas dedans.",
        listOf("Un VTT adapté à votre taille, freins vérifiés", "Casque", "Gants (ils protègent les mains en cas de chute)", "Lunettes",
            "Kit réparation : chambre à air ou mèches tubeless, pompe, multi-outil", "Sac d'hydratation ou bidon", "Genouillères (pour les descentes)"),
        listOf(
            Level("10 à 20 km sur un circuit vert ou bleu, 200 à 300 m de dénivelé, sur des chemins larges.",
                listOf("Semaine 1 : chemins larges, 10 km", "Semaine 2 : circuit vert, 15 km", "Semaine 3 : circuit bleu court", "Semaine 4 : circuit bleu, 20 km"),
                listOf("En descente : pédales à plat, fesses légèrement en arrière, bras et jambes souples.", "Regardez où vous voulez aller, pas l'obstacle.",
                    "Freinez surtout de l'avant, mais doucement ; jamais à fond dans un virage.", "Pied à terre dans un passage qui fait peur : c'est normal.")),
            Level("25 à 40 km, circuits bleus et rouges, 500 à 800 m de dénivelé.",
                listOf("Semaine 1 : circuit bleu long", "Semaine 2 : un rouge court", "Semaine 3 : travail technique (virages, petites marches)", "Semaine 4 : sortie de 40 km"),
                listOf("Un stage ou une sortie en club fait progresser très vite en technique.", "Adaptez la pression des pneus au terrain.")),
            Level("Circuits rouges et noirs, grandes traversées, VTT de montagne.",
                listOf("Chaque semaine : 1 longue sortie", "1 séance technique (descente, franchissements)", "Renforcement du haut du corps et du gainage", "Semaine 4 : allégée"),
                listOf("Protections plus complètes pour l'enduro.", "Respectez les randonneurs : ils sont prioritaires sur les chemins partagés.")),
        ),
        listOf("Ne roulez pas seul sur des sentiers isolés et techniques.", "Chemins privés, réserves : respectez les interdictions.",
            "Après une chute à la tête, même sans douleur, consultez.", "Urgence : 112."),
        setOf(TrailKind.MTB), setOf(PlaceKind.WATER), 30, true),

    Guide("natation", "Natation", Icons.Default.Pool, 0xFF0090FF, "Nager en piscine, longueur après longueur.",
        "En piscine, les lignes d'eau sont souvent réparties par vitesse : choisissez la plus lente au début. On nage à droite de la ligne, et l'on double par la gauche. " +
            "Une longueur fait en général 25 m. Au début, on nage une ou deux longueurs, on souffle au bord, on recommence.",
        listOf("Maillot de bain (le short de bain est souvent interdit)", "Bonnet de bain (souvent obligatoire)", "Lunettes de natation",
            "Serviette, sandales de piscine, gel douche", "Une pièce ou un jeton pour le casier", "Une gourde : on transpire aussi dans l'eau"),
        listOf(
            Level("15 à 20 minutes : 10 longueurs de 25 m à votre rythme, avec une pause après chacune.",
                listOf("Semaine 1 : 10 × 25 m", "Semaine 2 : 15 × 25 m", "Semaine 3 : 8 × 50 m", "Semaine 4 : 400 m d'affilée, même lentement"),
                listOf("La brasse et le dos sont plus faciles pour commencer.", "Soufflez dans l'eau (par le nez et la bouche) : c'est la clé de l'aisance.",
                    "Les piscines proposent souvent des cours pour adultes, même pour apprendre.")),
            Level("1 000 à 1 500 m par séance, en apprenant le crawl.",
                listOf("Semaine 1 : 4 × 200 m", "Semaine 2 : éducatifs crawl (planche, battements)", "Semaine 3 : 1 000 m", "Semaine 4 : 1 200 m avec un peu de crawl"),
                listOf("Respirez tous les 3 mouvements de bras en crawl (des deux côtés).", "Planche et pull-buoy font travailler jambes et bras séparément.")),
            Level("2 000 m et plus, séances avec fractions ; puis l'eau libre (lac, mer) encadrée.",
                listOf("Chaque séance : échauffement 400 m, série principale (10 × 100 m), retour au calme", "Travail technique", "Une séance plus longue", "Semaine 4 : allégée"),
                listOf("En eau libre : jamais seul, bouée de nage visible, zones surveillées.")),
        ),
        listOf("Ne nagez jamais seul en eau libre.", "Respectez le règlement et les maîtres-nageurs.", "Fatigue ou crampe : mettez-vous sur le dos et rejoignez le bord."),
        emptySet(), setOf(PlaceKind.POOL), 15, false),

    Guide("workout", "Street workout", Icons.Default.FitnessCenter, 0xFFF76B15, "Se renforcer au poids du corps, dehors et gratuitement.",
        "Les aires de street workout ont des barres (tractions, dips) et des espaces au sol. On travaille au poids du corps, en petits circuits. " +
            "Deux à trois séances par semaine suffisent, avec au moins un jour de repos entre deux séances pour les mêmes muscles.",
        listOf("Tenue souple, chaussures de sport", "Une serviette, de l'eau", "Gants ou magnésie (facultatif, pour les barres)"),
        listOf(
            Level("Un circuit de 3 tours : 10 squats, 6 à 8 pompes inclinées (mains sur une barre basse), 6 tractions « australiennes » (barre basse, corps penché), 20 secondes de gainage. 1 minute de pause entre les tours.",
                listOf("Semaine 1 : 3 tours, 2 fois", "Semaine 2 : 3 tours, 3 fois", "Semaine 3 : 4 tours", "Semaine 4 : pompes au sol à genoux, gainage 30 s"),
                listOf("Un mouvement bien fait vaut mieux que dix bâclés.", "Échauffez poignets, épaules et genoux 5 minutes avant.",
                    "Courbatures les premiers jours : normal, elles passent.")),
            Level("Premières vraies tractions et dips, pompes au sol, squats sautés.",
                listOf("Semaine 1 : tractions négatives (descendre lentement) 3 × 5", "Semaine 2 : dips sur barres parallèles 3 × 6", "Semaine 3 : 4 tours, plus de répétitions", "Semaine 4 : 1 à 3 tractions complètes"),
                listOf("Notez vos répétitions : vous verrez les progrès semaine après semaine.")),
            Level("Figures (muscle-up, front lever…) et séances par groupes musculaires.",
                listOf("Séance tirage (tractions, rowing)", "Séance poussée (dips, pompes)", "Séance jambes et gainage", "Semaine 4 : allégée"),
                listOf("Progressez par étapes (versions plus faciles des figures).")),
        ),
        listOf("Douleur articulaire vive : arrêtez l'exercice.", "Vérifiez la solidité des barres avant de vous y suspendre."),
        emptySet(), setOf(PlaceKind.WORKOUT, PlaceKind.GYM), 10, false),

    Guide("roller", "Roller et skate", Icons.Default.Skateboarding, 0xFF3A3F42, "Apprendre à freiner et à tomber, puis glisser.",
        "On commence sur une surface lisse et vide : parking désert, place, piste cyclable large. Les deux premières choses à apprendre : s'arrêter et tomber sans se faire mal. " +
            "Au skatepark, on attend son tour, on regarde avant de s'élancer, et l'on vient tôt le matin quand il y a moins de monde.",
        listOf("Casque", "Protège-poignets (les blessures les plus fréquentes)", "Genouillères et coudières", "Roller ou skate à votre taille, roues en bon état"),
        listOf(
            Level("20 à 30 minutes sur un parking vide : position fléchie, petits pas, puis freiner (frein arrière du roller, ou pied au sol en skate).",
                listOf("Semaine 1 : équilibre, tomber en avant sur les protections", "Semaine 2 : freiner", "Semaine 3 : virages", "Semaine 4 : une petite balade sur piste cyclable"),
                listOf("Genoux fléchis, poids vers l'avant : c'est la position de base.", "Pour tomber : en avant, sur les protections, jamais en arrière.")),
            Level("Balades plus longues, freinage en T ou en chasse-neige, premières courbes au skatepark.",
                listOf("Semaine 1 : 5 km de balade", "Semaine 2 : freinages", "Semaine 3 : skatepark, courbes douces", "Semaine 4 : 10 km"),
                listOf("Regardez loin devant, pas vos pieds.")),
            Level("Figures, rampes, randonnées roller en groupe.",
                listOf("Travail des figures", "Sorties en groupe", "Renforcement des jambes", "Semaine 4 : allégée"),
                listOf("Les clubs organisent des randonnées et des cours.")),
        ),
        listOf("Évitez les descentes tant que vous ne savez pas freiner.", "Attention aux graviers et aux bouches d'égout.", "Jamais sans casque."),
        emptySet(), setOf(PlaceKind.SKATE), 15, true),

    Guide("bmx", "BMX", Icons.Default.PedalBike, 0xFF3A3F42, "Rouler sur une piste ou au skatepark, puis sauter.",
        "Le BMX se pratique en course sur une piste de bosses (race), au skatepark ou sur des bosses de terre (freestyle). " +
            "On commence par rouler debout sur les pédales, pédales à l'horizontale, et par passer les bosses en souplesse avant de chercher à sauter. " +
            "Les clubs de BMX prêtent souvent vélo et protections pour les premières séances.",
        listOf("Casque (intégral pour la piste et les sauts)", "Gants", "Genouillères et protège-tibias (les pédales font mal)", "BMX à votre taille, freins réglés", "Chaussures plates à semelle souple"),
        listOf(
            Level("30 minutes sur une piste de BMX ou un skatepark peu fréquenté : rouler debout, pédales à plat, et passer les petites bosses en laissant le vélo monter.",
                listOf("Semaine 1 : position debout, freinage", "Semaine 2 : passer les bosses en « pompant » (bras et jambes)", "Semaine 3 : premières courbes relevées", "Semaine 4 : un tour complet de piste sans pédaler dans les bosses"),
                listOf("Bras et jambes fléchis, regard loin devant.", "Un cours d'essai en club évite de prendre de mauvaises habitudes.")),
            Level("Petits sauts (bunny hop), manuals, tours de piste chronométrés.",
                listOf("Semaine 1 : bunny hop sur place puis en roulant", "Semaine 2 : manual (roue avant levée) sur quelques mètres", "Semaine 3 : enchaîner les bosses", "Semaine 4 : chrono d'un tour de piste"),
                listOf("Notez vos figures dans « Séance sans GPS » pour suivre vos réussites.")),
            Level("Sauts plus grands, figures au skatepark, compétitions de club.",
                listOf("Travail technique ciblé", "Renforcement (gainage, jambes)", "Séance de vitesse sur piste", "Semaine 4 : allégée"),
                listOf("Apprenez une nouvelle figure d'abord en petit, sur une bosse ou une courbe douce.")),
        ),
        listOf("Jamais sans casque ; intégral dès les sauts.", "Vérifiez le serrage des roues et du guidon avant de rouler.", "Au skatepark : regardez avant de vous élancer, chacun son tour."),
        emptySet(), setOf(PlaceKind.SKATE), 20, true),

    Guide("escalade", "Escalade", Icons.Default.Landscape, 0xFFAD7F58, "Commencer en salle, au bloc ou encadré.",
        "En salle, le « bloc » se grimpe sans corde, à faible hauteur, au-dessus de gros tapis : c'est le plus simple pour commencer. " +
            "Les voies avec corde demandent de savoir assurer : une initiation est indispensable (la plupart des salles la proposent). Les couleurs des prises indiquent la difficulté.",
        listOf("Chaussons d'escalade (en location sur place au début)", "Tenue souple", "Magnésie (souvent prêtée)", "De l'eau"),
        listOf(
            Level("Une séance découverte en salle de bloc, ou une initiation encadrée. Grimpez les blocs les plus faciles et redescendez en désescaladant.",
                listOf("Semaine 1 : séance découverte", "Semaine 2 : blocs faciles, 1 h", "Semaine 3 : initiation à l'assurage (si voies)", "Semaine 4 : 2 séances"),
                listOf("Ce sont les jambes qui poussent, les bras servent surtout à garder l'équilibre.", "Reposez-vous entre deux essais : les avant-bras fatiguent vite.")),
            Level("Blocs de niveau intermédiaire, voies en moulinette puis en tête (encadré).",
                listOf("Travail des pieds précis", "Essayer plusieurs fois le même bloc", "Voies plus longues", "Semaine 4 : allégée"),
                listOf("Observez les grimpeurs plus forts : la technique s'apprend en regardant.")),
            Level("Falaise, avec un club ou un professionnel ; projets de voies plus dures.",
                listOf("Sorties en falaise encadrées", "Renforcement des doigts (avec prudence)", "Travail de projet", "Semaine 4 : allégée"),
                listOf("En falaise : casque, vérification des nœuds et du système d'assurage à chaque fois.")),
        ),
        listOf("En voie : vérification croisée du nœud et de l'assurage avant chaque montée.", "Jamais en falaise sans formation.", "Au bloc, apprenez à tomber sur les tapis (pieds puis rouler)."),
        emptySet(), setOf(PlaceKind.CLIMB), 20, false),
)

/** Onglet « Débuter » : une activité, son niveau, ce qu'il faut savoir et prévoir, et où pratiquer. */
@Composable
fun GuidesView(bottomPadding: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("debuter", android.content.Context.MODE_PRIVATE) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val g = GUIDES.firstOrNull { it.id == open }
    if (open == "tuto") {
        BackHandler { open = null }
        TutorialDetail(bottomPadding) { open = null }
    } else if (g == null) {
        LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding + 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Text("Nouveau sur Moni-sport ? Commencez par la prise en main. Vous n'avez jamais fait de randonnée, de course ou de VTT ? Choisissez ensuite une activité : comment ça se passe, quoi prévoir, une première sortie à votre niveau et où pratiquer près de chez vous.",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.colors.textSecondary, modifier = Modifier.padding(bottom = 4.dp))
            }
            item(key = "tuto") { TutorialRow { open = "tuto" } }
            item { Text("Débuter un sport", style = MaterialTheme.typography.titleMedium, color = Palette.colors.text, modifier = Modifier.padding(top = 6.dp)) }
            items(GUIDES, key = { it.id }) { gd -> GuideRow(gd) { open = gd.id } }
        }
    } else {
        BackHandler { open = null }
        GuideDetail(g, prefs, bottomPadding) { open = null }
    }
}

@Composable
private fun GuideRow(g: Guide, onClick: () -> Unit) {
    val c = Palette.colors
    MvCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(Color(g.color)), contentAlignment = Alignment.Center) {
                Icon(g.icon, null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(g.name, style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(g.summary, style = MaterialTheme.typography.bodySmall, color = c.textSecondary)
            }
            Icon(Icons.Default.ChevronRight, null, tint = c.textSecondary)
        }
    }
}

@Composable
private fun GuideDetail(g: Guide, prefs: android.content.SharedPreferences, bottomPadding: androidx.compose.ui.unit.Dp, onBack: () -> Unit) {
    val c = Palette.colors
    val nav = LocalNav.current
    var level by remember(g.id) { mutableStateOf(prefs.getInt("niveau_${g.id}", 0)) }
    var checked by remember(g.id) { mutableStateOf(prefs.getStringSet("prevu_${g.id}", emptySet())!!.toSet()) }
    val l = g.levels[level]
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding + 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = c.text) }
                Box(Modifier.size(36.dp).clip(CircleShape).background(Color(g.color)), contentAlignment = Alignment.Center) {
                    Icon(g.icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
                }
                Text(g.name, style = MaterialTheme.typography.headlineSmall, color = c.text, modifier = Modifier.padding(start = 12.dp))
            }
        }
        item {
            // Niveau : retenu pour chaque activité
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.card).padding(4.dp)) {
                LEVELS.forEachIndexed { i, name ->
                    val on = i == level
                    Text(name, style = MaterialTheme.typography.labelLarge, color = if (on) c.onAccent else c.text,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) c.accent else Color.Transparent)
                            .clickable { level = i; prefs.edit().putInt("niveau_${g.id}", i).apply() }.padding(vertical = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        item { Section("Comment ça se passe") { Body(g.how) } }
        item { Section(if (level == 0) "Votre première sortie" else "Votre prochain objectif") { Body(l.first) } }
        item {
            Section("Quatre semaines pour progresser") {
                l.plan.forEachIndexed { i, s -> Bullet("${i + 1}", s) }
            }
        }
        item {
            Section("À prévoir") {
                g.gear.forEach { item ->
                    val on = item in checked
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable {
                        checked = if (on) checked - item else checked + item
                        prefs.edit().putStringSet("prevu_${g.id}", checked).apply()
                    }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)).background(if (on) c.accent else Color.Transparent)
                            .then(if (on) Modifier else Modifier.border(2.dp, c.textSecondary, RoundedCornerShape(6.dp))), contentAlignment = Alignment.Center) {
                            if (on) Icon(Icons.Default.Check, null, tint = c.onAccent, modifier = Modifier.size(16.dp))
                        }
                        Text(item, style = MaterialTheme.typography.bodyMedium, color = if (on) c.textSecondary else c.text, modifier = Modifier.padding(start = 12.dp))
                    }
                }
                if (checked.isNotEmpty()) Text("Tout décocher", style = MaterialTheme.typography.labelLarge, color = c.accent,
                    modifier = Modifier.padding(top = 4.dp).clickable { checked = emptySet(); prefs.edit().remove("prevu_${g.id}").apply() })
            }
        }
        item { Section("Conseils") { l.tips.forEach { Bullet("•", it) } } }
        item { Section("Sécurité") { g.safety.forEach { Bullet("•", it) } } }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    explorePreset.value = ExplorePreset(g.trails, g.places, g.km)
                    nav.tab = app.monivie.ui.Tab.EXPLORE
                }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent)) {
                    Icon(Icons.Default.NearMe, null, modifier = Modifier.size(18.dp))
                    Text("  Où pratiquer près de moi (${g.km} km)")
                }
                if (g.gps) OutlinedButton(onClick = { nav.push(Route.Record()) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.PlayArrow, null, tint = c.accent, modifier = Modifier.size(18.dp))
                    Text("  Démarrer l'activité", color = c.accent)
                }
                Text("Conseils généraux : en cas de problème de santé, demandez l'avis de votre médecin avant de vous lancer.",
                    style = MaterialTheme.typography.bodySmall, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    val c = Palette.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(c.card).padding(16.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = c.text)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.colors.text)

@Composable
private fun Bullet(mark: String, text: String) {
    val c = Palette.colors
    Row(Modifier.padding(vertical = 3.dp)) {
        Text(mark, style = MaterialTheme.typography.bodyMedium, color = c.accent, modifier = Modifier.width(22.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = c.text)
    }
}
