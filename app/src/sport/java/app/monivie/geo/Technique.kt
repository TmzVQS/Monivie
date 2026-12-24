package app.monivie.geo

/**
 * Fiches technique des exercices, sans vidéo ni réseau : muscles, points clés, erreurs fréquentes,
 * version plus facile et plus dure, et une silhouette animée entre deux positions (vue de côté).
 */
object Technique {
    /** Une articulation dans un carré 0..1 (y vers le bas). */
    data class P(val x: Float, val y: Float)

    /** Position du corps, vue de côté (bras et jambe « 2 » = côté opposé, par défaut confondus). */
    data class Pose(
        val head: P, val shoulder: P, val elbow: P, val hand: P, val hip: P, val knee: P, val foot: P,
        val elbow2: P = elbow, val hand2: P = hand, val knee2: P = knee, val foot2: P = foot,
    ) {
        fun lerp(o: Pose, t: Float): Pose {
            fun l(a: P, b: P) = P(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            return Pose(l(head, o.head), l(shoulder, o.shoulder), l(elbow, o.elbow), l(hand, o.hand), l(hip, o.hip), l(knee, o.knee),
                l(foot, o.foot), l(elbow2, o.elbow2), l(hand2, o.hand2), l(knee2, o.knee2), l(foot2, o.foot2))
        }
    }

    /** Agrès dessiné : sol, barre fixe, barres parallèles, banc. */
    enum class Prop { FLOOR, BAR, PARALLEL, BENCH, LEG_PRESS }

    data class Sheet(
        val name: String, val muscles: String, val cues: List<String>, val mistakes: List<String>,
        val easier: String, val harder: String, val a: Pose? = null, val b: Pose? = null, val prop: Prop = Prop.FLOOR,
        /** Vue de face : les deux côtés du corps dessinés pareil. */
        val front: Boolean = false,
        /** Troisième position (muscle-up : suspendu → poitrine à la barre → au-dessus). */
        val c: Pose? = null,
    )

    private fun p(x: Number, y: Number) = P(x.toFloat(), y.toFloat())

    // Silhouettes, tournées vers la droite
    private val pushTop = Pose(p(.88, .52), p(.78, .58), p(.79, .70), p(.80, .82), p(.45, .68), p(.27, .74), p(.10, .80))
    private val pushLow = Pose(p(.90, .70), p(.78, .75), p(.70, .70), p(.80, .82), p(.45, .77), p(.27, .79), p(.10, .81))
    private val plank = Pose(p(.88, .62), p(.78, .68), p(.78, .82), p(.92, .82), p(.45, .72), p(.27, .76), p(.10, .80))
    private val plankBreath = plank.copy(hip = p(.45, .71), head = p(.88, .61))
    private val pikeTop = Pose(p(.70, .62), p(.66, .55), p(.70, .68), p(.74, .82), p(.45, .30), p(.33, .55), p(.22, .80))
    private val pikeLow = Pose(p(.72, .76), p(.64, .66), p(.58, .74), p(.74, .82), p(.45, .34), p(.33, .57), p(.22, .80))
    private val squatTop = Pose(p(.50, .12), p(.50, .23), p(.63, .25), p(.78, .25), p(.50, .52), p(.51, .71), p(.50, .90))
    private val squatLow = Pose(p(.60, .34), p(.55, .43), p(.68, .45), p(.83, .45), p(.38, .70), p(.64, .72), p(.50, .90))
    private val pistolTop = squatTop.copy(knee2 = p(.62, .60), foot2 = p(.72, .70))
    private val pistolLow = squatLow.copy(knee2 = p(.62, .70), foot2 = p(.85, .72))
    private val lungeTop = Pose(p(.50, .12), p(.50, .23), p(.44, .38), p(.50, .50), p(.50, .52), p(.54, .71), p(.56, .90),
        knee2 = p(.46, .71), foot2 = p(.40, .90))
    private val lungeLow = Pose(p(.48, .28), p(.48, .39), p(.42, .53), p(.48, .64), p(.48, .66), p(.66, .70), p(.67, .90),
        knee2 = p(.38, .88), foot2 = p(.22, .88))
    // Tractions vues de face : bras en V jusqu'à la barre
    private val pullLow = Pose(p(.50, .22), p(.50, .32), p(.38, .21), p(.30, .10), p(.50, .62), p(.46, .80), p(.45, .96),
        elbow2 = p(.62, .21), hand2 = p(.70, .10), knee2 = p(.54, .80), foot2 = p(.55, .96))
    private val pullTop = Pose(p(.50, .03), p(.50, .16), p(.27, .25), p(.30, .10), p(.50, .46), p(.46, .63), p(.45, .79),
        elbow2 = p(.73, .25), hand2 = p(.70, .10), knee2 = p(.54, .63), foot2 = p(.55, .79))
    private val hangSide = Pose(p(.55, .25), p(.50, .31), p(.50, .21), p(.50, .10), p(.50, .62), p(.49, .80), p(.47, .96))
    private val rowLow = Pose(p(.86, .63), p(.78, .62), p(.70, .42), p(.68, .22), p(.45, .70), p(.27, .76), p(.10, .82))
    private val rowTop = Pose(p(.80, .36), p(.72, .38), p(.60, .30), p(.68, .22), p(.42, .58), p(.26, .70), p(.10, .82))
    private val dipTop = Pose(p(.52, .14), p(.48, .25), p(.53, .35), p(.57, .46), p(.46, .56), p(.48, .73), p(.38, .80))
    private val dipLow = Pose(p(.60, .30), p(.55, .40), p(.38, .40), p(.57, .46), p(.44, .68), p(.48, .84), p(.36, .90))
    private val legRaiseLow = hangSide
    private val legRaiseTop = Pose(p(.55, .25), p(.50, .31), p(.50, .21), p(.50, .10), p(.48, .60), p(.66, .56), p(.84, .52))
    private val lsit = Pose(p(.53, .28), p(.50, .38), p(.51, .48), p(.52, .60), p(.46, .55), p(.66, .55), p(.86, .55))
    private val lsitHold = lsit.copy(knee = p(.66, .54), foot = p(.86, .53))
    private val benchLow = Pose(p(.85, .55), p(.72, .58), p(.70, .66), p(.72, .52), p(.40, .58), p(.22, .62), p(.18, .88))
    private val benchTop = benchLow.copy(elbow = p(.72, .45), hand = p(.72, .32))
    private val deadLow = Pose(p(.70, .40), p(.62, .44), p(.62, .62), p(.62, .80), p(.38, .52), p(.52, .70), p(.48, .90))
    private val deadTop = Pose(p(.52, .12), p(.50, .23), p(.50, .38), p(.50, .52), p(.48, .52), p(.49, .71), p(.48, .90))
    private val pressLow = Pose(p(.52, .12), p(.50, .23), p(.62, .30), p(.60, .18), p(.50, .52), p(.50, .71), p(.50, .90))
    private val pressTop = pressLow.copy(elbow = p(.52, .10), hand = p(.53, -.02f))
    private val curlLow = Pose(p(.52, .12), p(.50, .23), p(.50, .38), p(.52, .52), p(.50, .52), p(.50, .71), p(.50, .90))
    private val curlTop = curlLow.copy(hand = p(.60, .27))

    private val muHang = Pose(p(.54, .49), p(.50, .54), p(.50, .46), p(.50, .38), p(.50, .80), p(.49, .90), p(.47, .99))
    private val muChest = Pose(p(.53, .31), p(.47, .40), p(.40, .46), p(.50, .38), p(.45, .64), p(.44, .78), p(.42, .90))
    private val muTop = Pose(p(.56, .08), p(.52, .18), p(.51, .28), p(.50, .38), p(.46, .42), p(.47, .56), p(.44, .68))
    private val leverTuck = Pose(p(.66, .50), p(.58, .46), p(.66, .34), p(.74, .22), p(.42, .48), p(.47, .36), p(.36, .40))
    private val leverFull = Pose(p(.66, .50), p(.58, .46), p(.66, .34), p(.74, .22), p(.36, .46), p(.22, .46), p(.08, .46))
    private val hsA = Pose(p(.58, .74), p(.50, .66), p(.47, .78), p(.44, .90), p(.50, .40), p(.50, .23), p(.50, .06),
        elbow2 = p(.53, .78), hand2 = p(.56, .90))
    private val hsB = hsA.copy(hip = p(.49, .40), knee = p(.48, .23), foot = p(.47, .06))
    private val plancheTuck = Pose(p(.70, .66), p(.60, .70), p(.55, .80), p(.50, .90), p(.45, .70), p(.52, .62), p(.42, .65))
    private val plancheFull = Pose(p(.70, .66), p(.60, .70), p(.55, .80), p(.50, .90), p(.35, .70), p(.20, .70), p(.05, .70))
    // Extension à la poulie, coudes collés au corps
    private val triLow = Pose(p(.53, .12), p(.50, .23), p(.51, .38), p(.64, .30), p(.50, .52), p(.50, .71), p(.50, .90))
    private val triTop = triLow.copy(hand = p(.58, .53))
    private val legPressLow = Pose(p(.14, .50), p(.20, .58), p(.27, .72), p(.34, .76), p(.33, .80), p(.46, .56), p(.60, .64))
    private val legPressTop = legPressLow.copy(knee = p(.54, .64), foot = p(.74, .52))

    val SHEETS: List<Sheet> = listOf(
        Sheet("Pompes", "Pectoraux, triceps, épaules, gainage",
            listOf("Mains un peu plus larges que les épaules, doigts vers l'avant", "Corps droit de la tête aux talons, fessiers serrés",
                "Coudes à 45° du corps, pas à l'équerre", "Poitrine à un poing du sol, puis bras tendus"),
            listOf("Bassin qui s'affaisse ou fesses en l'air", "Amplitude courte", "Tête qui pique vers le sol"),
            "Mains sur un banc ou genoux au sol", "Pieds surélevés, pompes diamant ou archer", pushTop, pushLow),
        Sheet("Tractions", "Dos (grand dorsal), biceps, avant-bras",
            listOf("Prise un peu plus large que les épaules, bras tendus en bas", "Épaules basses et serrées avant de tirer",
                "Tirer les coudes vers les hanches, menton au-dessus de la barre", "Descendre en contrôle jusqu'aux bras tendus"),
            listOf("Élan avec les jambes (kipping) sans le vouloir", "Demi-répétitions", "Épaules qui montent aux oreilles"),
            "Négatives (descente lente en 5 s) ou élastique", "Lest, tractions archer, puis à un bras", pullLow, pullTop, Prop.BAR, front = true),
        Sheet("Dips", "Pectoraux bas, triceps, épaules",
            listOf("Bras tendus, épaules basses, buste un peu penché en avant", "Descendre jusqu'à l'épaule au niveau du coude",
                "Coudes vers l'arrière, pas sur les côtés", "Remonter jusqu'aux bras tendus"),
            listOf("Descendre trop bas en forçant sur l'épaule", "Épaules qui remontent", "Jambes qui balancent"),
            "Dips sur un banc, pieds au sol", "Lest, puis dips sur anneaux", dipTop, dipLow, Prop.PARALLEL),
        Sheet("Muscle-up", "Dos, pectoraux, triceps, explosivité",
            listOf("Traction explosive vers la poitrine, pas vers le menton", "Passer les poignets au-dessus de la barre en penchant le buste",
                "Finir par un dips sur la barre"),
            listOf("Passer un bras après l'autre (poulet)", "Prise trop basse sans fausse prise"),
            "10 tractions strictes et 15 dips d'abord, puis tractions à la poitrine", "Muscle-up strict, lent, puis lesté", muHang, muChest, Prop.BAR, c = muTop),
        Sheet("Squats", "Cuisses, fessiers, gainage",
            listOf("Pieds largeur d'épaules, pointes légèrement ouvertes", "Hanches en arrière comme pour s'asseoir, dos droit",
                "Genoux dans l'axe des pieds", "Descendre cuisses parallèles au sol, pousser dans les talons"),
            listOf("Genoux qui rentrent vers l'intérieur", "Talons qui décollent", "Dos qui s'arrondit en bas"),
            "Squat sur une chaise (s'asseoir, se relever)", "Squat sauté, pistol squat", squatTop, squatLow),
        Sheet("Squat", "Cuisses, fessiers, bas du dos",
            listOf("Barre sur le haut du dos, pieds largeur d'épaules", "Inspirer et gainer avant de descendre",
                "Hanches en arrière, genoux dans l'axe des pieds", "Remonter en poussant dans tout le pied"),
            listOf("Dos qui s'arrondit", "Genoux vers l'intérieur", "Charge trop lourde au détriment de l'amplitude"),
            "Squat au poids du corps ou goblet squat", "Plus de charge, squat avant", squatTop, squatLow),
        Sheet("Tractions australiennes", "Dos, biceps, arrière des épaules",
            listOf("Sous une barre basse, corps droit, talons au sol", "Tirer la poitrine vers la barre", "Serrer les omoplates en haut"),
            listOf("Bassin qui tombe", "Tirer avec le cou"), "Genoux pliés, pieds plus près", "Pieds surélevés, pause en haut", rowLow, rowTop, Prop.BAR),
        Sheet("Relevés de jambes", "Abdominaux, fléchisseurs de hanche",
            listOf("Suspendu, épaules engagées", "Monter les jambes tendues sans élan", "Redescendre lentement"),
            listOf("Balancement", "Jambes qui retombent d'un coup"), "Genoux pliés vers la poitrine", "Orteils à la barre", legRaiseLow, legRaiseTop, Prop.BAR),
        Sheet("Pistol squat", "Cuisses, fessiers, équilibre",
            listOf("Sur une jambe, l'autre tendue devant", "Bras devant pour l'équilibre", "Descendre en contrôle, talon au sol"),
            listOf("Talon qui décolle", "Genou qui rentre", "Chute en bas du mouvement"),
            "Pistol jusqu'à une chaise, ou en tenant un poteau", "Pistol lesté, sauté", pistolTop, pistolLow),
        Sheet("Pompes en pike", "Épaules, triceps",
            listOf("Bassin haut, corps en V inversé", "Tête qui descend devant les mains", "Pousser vers le haut et l'arrière"),
            listOf("Bassin qui descend (pompe classique)", "Coudes trop ouverts"),
            "Pieds plus loin des mains", "Pieds surélevés, puis pompes en équilibre contre un mur", pikeTop, pikeLow),
        Sheet("Gainage", "Abdominaux profonds, dos, épaules",
            listOf("Avant-bras sous les épaules", "Corps droit, fessiers et abdominaux serrés", "Respirer calmement"),
            listOf("Fesses en l'air", "Bas du dos creusé", "Bloquer la respiration"),
            "Sur les genoux", "Un bras ou une jambe levé, gainage dynamique", plank, plankBreath),
        Sheet("L-sit", "Abdominaux, triceps, fléchisseurs de hanche",
            listOf("Bras tendus, épaules basses", "Jambes tendues à l'horizontale", "Pointes de pieds tendues"),
            listOf("Épaules qui remontent", "Genoux pliés sans le vouloir"), "Genoux pliés (tuck), un pied au sol", "V-sit", lsit, lsitHold, Prop.PARALLEL),
        Sheet("Front lever", "Dos, abdominaux, épaules", listOf("Bras tendus, épaules basses", "Corps à l'horizontale, gainé", "Tirer la barre vers les hanches"),
            listOf("Bassin qui tombe", "Bras pliés"), "Tuck (genoux à la poitrine), puis une jambe tendue", "Front lever complet, puis tractions en front lever", leverTuck, leverFull, Prop.BAR),
        Sheet("Équilibre sur les mains", "Épaules, poignets, gainage", listOf("Mains largeur d'épaules, doigts écartés", "Corps aligné, regard entre les mains",
            "Corriger avec les doigts et la paume"), listOf("Dos cambré (banane)", "Bras pliés"), "Contre un mur, ventre face au mur", "Sans mur, puis pompes en équilibre", hsA, hsB, front = true),
        Sheet("Planche", "Épaules, pectoraux, gainage", listOf("Bras tendus, épaules en avant des mains", "Corps à l'horizontale", "Omoplates écartées"),
            listOf("Bras pliés", "Bassin trop haut"), "Planche groupée (tuck), avec élastique", "Planche jambes écartées, puis complète", plancheTuck, plancheFull),
        Sheet("Développé couché", "Pectoraux, triceps, épaules",
            listOf("Omoplates serrées sur le banc, pieds au sol", "Barre au-dessus des épaules, prise un peu plus large",
                "Descendre au bas de la poitrine, coudes à 45°", "Pousser en ligne droite"),
            listOf("Fesses qui décollent", "Rebond sur la poitrine", "Poignets cassés en arrière"),
            "Haltères légers ou pompes", "Plus de charge, pause sur la poitrine", benchLow, benchTop, Prop.BENCH),
        Sheet("Soulevé de terre", "Fessiers, ischios, dos",
            listOf("Barre au-dessus du milieu du pied", "Dos plat, poitrine sortie, regard devant", "Pousser le sol avec les jambes, barre contre les cuisses",
                "Finir debout, sans se pencher en arrière"),
            listOf("Dos rond", "Barre loin du corps", "Hanches qui montent avant les épaules"),
            "Soulevé de terre roumain avec haltères légers", "Plus de charge, déficit", deadLow, deadTop),
        Sheet("Développé militaire", "Épaules, triceps", listOf("Debout, fessiers et abdominaux serrés", "Barre devant le menton, coudes devant", "Pousser au-dessus de la tête, tête qui passe sous la barre"),
            listOf("Dos cambré", "Élan avec les jambes"), "Haltères assis", "Plus de charge, push press", pressLow, pressTop),
        Sheet("Rowing", "Dos, biceps", listOf("Buste penché à 45°, dos plat", "Tirer la barre vers le nombril", "Serrer les omoplates en haut"),
            listOf("Dos rond", "Élan avec le buste"), "Rowing un bras appuyé sur un banc", "Plus de charge, pause en haut", rowLow, rowTop),
        Sheet("Curl biceps", "Biceps, avant-bras", listOf("Coudes collés au corps", "Monter sans balancer", "Descendre lentement"),
            listOf("Élan du dos", "Coudes qui avancent"), "Haltères légers, assis", "Curl marteau, tempo lent", curlLow, curlTop),
        Sheet("Extension triceps", "Triceps", listOf("Coudes fixes", "Tendre complètement les bras", "Descendre en contrôle"),
            listOf("Coudes qui s'écartent", "Mouvement trop court"), "Élastique ou charge légère", "Dips, pompes diamant", triLow, triTop),
        Sheet("Presse à cuisses", "Cuisses, fessiers", listOf("Pieds largeur d'épaules au milieu du plateau", "Descendre jusqu'à 90° aux genoux", "Ne pas verrouiller les genoux en haut"),
            listOf("Bas du dos qui décolle", "Genoux qui rentrent"), "Charge légère, amplitude complète", "Une jambe à la fois", legPressLow, legPressTop, Prop.LEG_PRESS),
        Sheet("Fentes", "Cuisses, fessiers, équilibre",
            listOf("Grand pas en avant, buste droit", "Les deux genoux à 90° en bas", "Genou avant au-dessus de la cheville", "Pousser dans le talon avant"),
            listOf("Genou avant qui dépasse beaucoup les orteils", "Buste penché", "Pas trop court"),
            "Fentes sur place en se tenant", "Fentes sautées, fentes bulgares", lungeTop, lungeLow),
    )

    fun of(name: String): Sheet? = SHEETS.firstOrNull { it.name.equals(name, ignoreCase = true) }

    /** Position à l'instant [ms] : aller-retour lissé entre a et b (cycle de 2,4 s, pauses aux extrêmes). */
    fun at(s: Sheet, ms: Long): Pose? {
        val a = s.a ?: return null; val b = s.b ?: return a
        s.c?.let { c ->
            // a → b → c, pause, retour lent c → a (cycle de 3,6 s)
            val ph = (ms % 3600) / 3600f
            fun sm(t: Float) = t * t * (3 - 2 * t)
            return when {
                ph < 0.10f -> a
                ph < 0.35f -> a.lerp(b, sm((ph - 0.10f) / 0.25f))
                ph < 0.50f -> b.lerp(c, sm((ph - 0.35f) / 0.15f))
                ph < 0.65f -> c
                else -> c.lerp(a, sm((ph - 0.65f) / 0.35f))
            }
        }
        val phase = (ms % 2400) / 2400f
        val t = when {
            phase < 0.15f -> 0f
            phase < 0.5f -> (phase - 0.15f) / 0.35f
            phase < 0.65f -> 1f
            else -> 1f - (phase - 0.65f) / 0.35f
        }
        val e = t * t * (3 - 2 * t)
        return a.lerp(b, e)
    }
}
