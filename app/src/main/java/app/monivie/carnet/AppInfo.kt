package app.monivie.carnet

import androidx.compose.runtime.Composable
import app.monivie.data.Category
import app.monivie.data.Kind
import app.monivie.data.Metric
import app.monivie.ui.MonivieTheme
import java.time.LocalDate

/** Ce qui est propre à Moni-vie dans l'envoi à Carnet (le reste est commun aux trois applis). */
object AppInfo {
    const val NAME = "Moni-vie"
    const val TU = false
    const val WHERE = "Rapport"

    /** Courbes envoyées avec le rapport : chaque mesure des catégories choisies, un point par jour (unités affichées). */
    fun series(categories: Set<Category>, series: (Metric) -> Map<LocalDate, Double>): List<Carnet.Serie> =
        Metric.entries.filter { it.category in categories }.mapNotNull { m ->
            val pts = series(m).mapValues { (_, v) -> m.display(v) }
            if (pts.isEmpty()) null
            else Carnet.Serie(m.key, m.label, m.unit, m.decimals, if (m.kind == Kind.TOTAL) "barres" else "courbe", null, pts)
        }
}

@Composable
fun CarnetTheme(content: @Composable () -> Unit) = MonivieTheme(content = content)
