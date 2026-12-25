package app.monivie.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* La barre d'onglets flottante (téléphone), la colonne de gauche (grand écran), et le verre dépoli qui va avec. */

val Tab.icon: ImageVector get() = when (this) {
    Tab.TODAY -> Icons.Rounded.FavoriteBorder
    Tab.TRENDS -> Icons.AutoMirrored.Rounded.ShowChart
    Tab.SPORT, Tab.ACTIVITIES -> Icons.AutoMirrored.Rounded.DirectionsRun
    Tab.REPORT -> Icons.Outlined.Description
    Tab.EXPLORE -> Icons.Outlined.Explore
    Tab.ROUTES -> Icons.Outlined.Route
    Tab.GUIDES -> Icons.Outlined.School
    Tab.SETTINGS -> Icons.Outlined.Settings
}

private val canBlur = android.os.Build.VERSION.SDK_INT >= 31

/** Ce qui se voit à travers le verre. */
fun Modifier.glassSource(layer: GraphicsLayer): Modifier = if (!canBlur) this else drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

/** Verre dépoli : le contenu derrière, flouté (Android 12 et plus), sous un voile de la couleur des cartes. */
@Composable
fun Modifier.glass(source: GraphicsLayer, shape: Shape): Modifier {
    val dark = isDark()
    val veil = if (dark) Color(0xFF28282B) else Color.White
    val blur = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    return shadow(14.dp, shape, ambientColor = Color.Black.copy(.35f), spotColor = Color.Black.copy(.35f)).clip(shape)
        .onGloballyPositioned { at = it.positionInRoot() }
        .drawBehind {
            if (canBlur) {
                val r = 18.dp.toPx()
                blur.renderEffect = BlurEffect(r, r, TileMode.Clamp)
                blur.record { translate(-at.x, -at.y) { drawLayer(source) } }
                drawRect(if (dark) Color.Black else Color.White); drawLayer(blur)
            }
            drawRect(veil.copy(alpha = if (canBlur) .82f else .97f))
        }
        .border(.5.dp, if (dark) Color.White.copy(alpha = .14f) else Color.Black.copy(alpha = .06f), shape)
}

@Composable
private fun RowScope.TabItem(t: Tab, on: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val bg by animateColorAsState(if (on) Color(0xFF767680).copy(alpha = if (isDark()) .30f else .13f) else Color.Transparent, label = "onglet")
    val fg = if (on) c.primary else c.onSurface
    Box(Modifier.weight(1f).fillMaxHeight().press(src).clip(RoundedCornerShape(50)).background(bg)
        .selectable(on, src, null, role = Role.Tab, onClick = onClick), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(horizontal = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(t.icon, null, Modifier.size(24.dp), tint = fg)
            // Une seule ligne, qui rapetisse avec un très gros texte (« Aujourd'hui » ne se coupe pas)
            androidx.compose.foundation.text.BasicText(t.label, maxLines = 1, softWrap = false, style = androidx.compose.ui.text.TextStyle(color = fg, fontWeight = FontWeight.SemiBold),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 11.sp, stepSize = .5.sp), modifier = Modifier.height(15.dp))
        }
    }
}

/** Barre flottante : les onglets dans une capsule de verre. */
@Composable
fun FloatingTabs(nav: Nav, source: GraphicsLayer, modifier: Modifier = Modifier) {
    Row(modifier.padding(horizontal = 12.dp).widthIn(max = 520.dp).fillMaxWidth().height(62.dp).glass(source, RoundedCornerShape(50)).padding(4.dp)) {
        Tab.shown.forEach { t -> TabItem(t, nav.tab == t) { nav.tab = t } }
    }
}

/** Grand écran (tablette, pliant ouvert) : les onglets dans une colonne à gauche. */
@Composable
fun SideTabs(nav: Nav) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxHeight().background(c.surfaceContainerLow).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
        .width(232.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(app.monivie.Edition.name, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp, bottom = 12.dp))
        Tab.shown.forEach { t ->
            val on = nav.tab == t
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) c.surfaceContainerHigh else Color.Transparent)
                .selectable(on, role = Role.Tab) { nav.stack.clear(); nav.tab = t }.heightIn(min = 48.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(t.icon, null, Modifier.size(23.dp), tint = c.primary); Spacer(Modifier.width(12.dp))
                Text(t.label, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

/** Fenêtre plein écran : heure et icônes du système lisibles sur le fond de l'appli. */
@Composable
fun DialogBars() {
    val view = androidx.compose.ui.platform.LocalView.current
    val dark = Palette.colors.isDark
    androidx.compose.runtime.SideEffect {
        val window = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return@SideEffect
        androidx.core.view.WindowCompat.getInsetsController(window, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
    }
}
