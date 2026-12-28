package hu.csalad.zsoltvaros.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.csalad.zsoltvaros.R
import hu.csalad.zsoltvaros.game.Building
import hu.csalad.zsoltvaros.game.Quarter

val Emerald = Color(0xFF0B4A3A)
val Deep = Color(0xFF06291F)
val Ivory = Color(0xFFFCF8EE)
val Ink = Color(0xFF2E2B24)
val Soft = Color(0xFF5E5642)
val Gold = Color(0xFFE9C46A)
val GoldLine = Color(0xFFC6973A)
val PaleGold = Color(0xFFF7E3A1)

val Title = FontFamily(Font(R.font.cim, FontWeight.Bold))
private val Body = FontFamily(Font(R.font.poppins_regular, FontWeight.Normal), Font(R.font.poppins_bold, FontWeight.Bold))

val pawnNames = listOf("Lángos", "Kacsa", "Fogaskerék", "Hajó", "Kulcs", "Lámpa")
val pawnImages = listOf(R.drawable.pawn_0, R.drawable.pawn_1, R.drawable.pawn_2, R.drawable.pawn_3, R.drawable.pawn_4, R.drawable.pawn_5)
val pawnColors = listOf(
    Color(0xFFD9304A), Color(0xFF2E9E4F), Color(0xFF8E4FD0), Color(0xFF1688C9), Color(0xFFF08A00), Color(0xFF0FA3A3)
)

@get:DrawableRes
val Building.image: Int get() = when (this) {
    Building.HOUSE -> R.drawable.b_house
    Building.SHOP -> R.drawable.b_shop
    Building.FACTORY -> R.drawable.b_factory
    Building.HOTEL -> R.drawable.b_hotel
    Building.MALL -> R.drawable.b_mall
    Building.PLANT -> R.drawable.b_plant
    Building.TOWER -> R.drawable.b_tower
}

val Quarter.color: Color get() = when (this) {
    Quarter.MARKET -> Color(0xFF8E2A3A)
    Quarter.PARK -> Color(0xFF1F6148)
    Quarter.WORKS -> Color(0xFF553872)
    Quarter.HARBOR -> Color(0xFF1C5078)
}

@Composable
fun CityTheme(content: @Composable () -> Unit) {
    val t = Typography()
    fun TextStyle.b() = copy(fontFamily = Body)
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Emerald, onPrimary = PaleGold, secondary = GoldLine,
            background = Deep, onBackground = Ivory, surface = Ivory, onSurface = Ink, onSurfaceVariant = Soft,
            surfaceContainerHigh = Ivory, surfaceContainerHighest = Color(0xFFEFE6D0), outline = GoldLine
        ),
        typography = Typography(
            headlineSmall = t.headlineSmall.copy(fontFamily = Title), titleLarge = t.titleLarge.b(), titleMedium = t.titleMedium.b(),
            bodyLarge = t.bodyLarge.b(), bodyMedium = t.bodyMedium.b(), bodySmall = t.bodySmall.b(),
            labelLarge = t.labelLarge.b(), labelMedium = t.labelMedium.b(), labelSmall = t.labelSmall.b()
        ),
        content = content
    )
}

@Composable
fun Backdrop(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Emerald, Deep)))) { content() }
}

@Composable
fun Heading(text: String, size: TextUnit, modifier: Modifier = Modifier, color: Color = PaleGold) {
    Text(text, modifier, color = color, fontFamily = Title, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size * 1.15f, textAlign = TextAlign.Center)
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier, RoundedCornerShape(14.dp), color = Ivory, contentColor = Ink, border = BorderStroke(1.5.dp, GoldLine)) {
        Column(Modifier.padding(14.dp), content = content)
    }
}

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick, modifier.heightIn(min = 48.dp), enabled, RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(Emerald, PaleGold), border = BorderStroke(1.5.dp, if (enabled) GoldLine else Color.Transparent),
        contentPadding = PaddingValues(12.dp, 6.dp)
    ) { Text(text, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, fontSize = 15.sp) }
}

@Composable
fun SideButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick, modifier.heightIn(min = 48.dp), enabled, RoundedCornerShape(12.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Emerald), border = BorderStroke(1.5.dp, GoldLine.copy(alpha = if (enabled) 1f else 0.35f)),
        contentPadding = PaddingValues(8.dp, 6.dp)
    ) { Text(text, textAlign = TextAlign.Center, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
}

/** Alulról felugró lap; a sötét részre koppintva vagy a vissza gombbal bezárható. */
@Composable
fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(Color(0xB0000000))
            .clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Bezárás", onClick = onClose),
        Alignment.BottomCenter
    ) {
        Surface(
            Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null) {},
            RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp), color = Ivory, contentColor = Ink, border = BorderStroke(2.dp, GoldLine)
        ) {
            Column(Modifier.navigationBarsPadding().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), color = Emerald, fontFamily = Title, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                    TextButton(onClose) { Text("Bezárás") }
                }
                Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                    content()
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}
