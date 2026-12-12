package id.tragulus.notula.desktop

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Notula Mac 0.2.15: komponen gaya HP (ui/components/Common.kt di :app) untuk Mac: kartu datar bergaris tipis, judul
 * bagian abu-abu kecil, label pil, tombol bersegmen, dan ikon vektor yang dibaca dari drawable HP.
 */

/** Kartu datar Notula: tanpa bayangan, garis tepi sangat tipis (sama dengan AppCard HP). */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = container),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) { Column(content = content) }
}

/** Judul bagian: label kecil abu-abu berhuruf kapital (sama dengan SectionTitle HP). */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = 8.dp, bottom = 4.dp),
    )
}

/** Label kecil bergaris tepi, huruf kapital (status, draf). */
@Composable
fun Pill(text: String, content: Color, modifier: Modifier = Modifier, container: Color = MaterialTheme.colorScheme.surface) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(5.dp),
        color = container,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Text(
            text = text.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = content,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** Tombol utama HP berbentuk pil. */
val PillShape = RoundedCornerShape(50)

/** Pilihan bersegmen selebar penuh; yang dipilih terisi gelap (terang di mode gelap), seperti Pengaturan HP. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index = i, count = options.size),
                icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.onBackground,
                    activeContentColor = MaterialTheme.colorScheme.background,
                    inactiveContainerColor = MaterialTheme.colorScheme.surface,
                ),
            ) { Text(label, maxLines = 1) }
        }
    }
}

/** Ikon dari drawable HP (vektor Android: viewport, path, fillColor), disalin ke sumber daya icons/ saat build. */
object AppIcons {
    private val cache = HashMap<String, ImageVector?>()
    private val attr = { tag: String, name: String -> Regex("""android:$name="([^"]*)"""").find(tag)?.groupValues?.get(1) }

    @Synchronized
    fun get(name: String): ImageVector? = cache.getOrPut(name) {
        runCatching {
            val xml = AppIcons::class.java.getResourceAsStream("/icons/$name.xml")!!.bufferedReader().readText()
            val root = Regex("""<vector[^>]*>""").find(xml)!!.value
            val w = attr(root, "width")!!.removeSuffix("dp").toFloat()
            val h = attr(root, "height")!!.removeSuffix("dp").toFloat()
            val b = ImageVector.Builder(name, w.dp, h.dp, attr(root, "viewportWidth")!!.toFloat(), attr(root, "viewportHeight")!!.toFloat())
            Regex("""<path[^>]*/>""").findAll(xml).forEach { m ->
                val d = attr(m.value, "pathData") ?: return@forEach
                val fill = attr(m.value, "fillColor")?.let(::parseColor) ?: Color.Black
                b.addPath(pathData = addPathNodes(d), fill = SolidColor(fill))
            }
            b.build()
        }.getOrNull()
    }

    private fun parseColor(hex: String): Color {
        val v = hex.removePrefix("#")
        val argb = when (v.length) { 6 -> "FF$v"; 8 -> v; else -> "FF000000" }
        return Color(argb.toLong(16).toInt())
    }
}

/** Ikon satu warna (diwarnai ulang seperti Icon di HP). */
@Composable
fun AppIcon(name: String, size: Dp = 18.dp, tint: Color = MaterialTheme.colorScheme.onSurface, modifier: Modifier = Modifier) {
    AppIcons.get(name)?.let { Icon(it, contentDescription = null, tint = tint, modifier = modifier.size(size)) }
}

/** Logo berwarna asli (titik merah dan baris), tanpa pewarnaan ulang. */
@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier) {
    AppIcons.get("ic_launcher_foreground")?.let {
        androidx.compose.foundation.Image(it, contentDescription = "Notula", modifier = modifier.requiredSize(size))
    }
}
