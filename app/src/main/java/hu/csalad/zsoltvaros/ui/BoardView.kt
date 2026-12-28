package hu.csalad.zsoltvaros.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import hu.csalad.zsoltvaros.R
import hu.csalad.zsoltvaros.game.Board
import hu.csalad.zsoltvaros.game.Game
import hu.csalad.zsoltvaros.game.Player
import kotlinx.coroutines.delay

private const val WIDTH = 376f
private const val HEIGHT = 506f
private const val TILE = 39f

/** A mező bal felső sarka a tábla rajzának egységeiben. */
private fun corner(field: Int): Pair<Float, Float> {
    val (col, row) = when {
        field < 7 -> field to 0
        field < 17 -> 7 to field - 7
        field < 24 -> 24 - field to 10
        else -> 0 to 34 - field
    }
    return 18.5f + 43 * col to 18f + 43f * row
}

@Composable
fun BoardView(game: Game, onField: (Int) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier, Alignment.Center) {
        val unit = minOf(maxWidth / WIDTH, maxHeight / HEIGHT)
        Box(Modifier.size(unit * WIDTH, unit * HEIGHT)) {
            Image(painterResource(R.drawable.board), "Zsoltváros táblája", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            Board.fields.forEachIndexed { index, field ->
                val (x, y) = corner(index)
                val state = game.lots.getOrNull(field.lot)
                val owner = state?.owner?.let(game::player)
                val label = if (field.lot >= 0) Board.lots[field.lot].name else "Különleges mező"
                Box(
                    Modifier.offset(unit * x, unit * y).size(unit * TILE).clip(RoundedCornerShape(unit * 5))
                        .then(if (owner != null) Modifier.border(unit * 3.4f, pawnColors[owner.pawn], RoundedCornerShape(unit * 5)) else Modifier)
                        .clickable(onClickLabel = label) { onField(index) }
                ) {
                    state?.building?.let {
                        Image(
                            painterResource(it.image), it.title,
                            Modifier.align(Alignment.TopCenter).padding(top = unit * 3.4f).size(unit * 24, unit * 21.5f)
                                .background(Ivory).padding(unit * 0.5f)
                        )
                    }
                }
            }
            game.players.filter { !it.out }.forEachIndexed { order, player ->
                key(player.id) {
                    val sharing = game.players.filter { !it.out && it.pos == player.pos }
                    val field = walkingField(player)
                    val (x, y) = corner(field)
                    val slot = if (field == player.pos && sharing.size > 1) sharing.indexOf(player) else -1
                    // Közös mezőn kicsit szétállnak a bábuk
                    val dx = if (slot < 0) 7f else -1f + 8f * (slot % 3)
                    val dy = if (slot < 0) -3f else -8f + 14f * (slot / 3)
                    val left by animateFloatAsState(x + dx, tween(130), label = "x$order")
                    val top by animateFloatAsState(y + dy, tween(130), label = "y$order")
                    Image(
                        painterResource(pawnImages[player.pawn]), player.name,
                        Modifier.offset(unit * left, unit * top).size(unit * 26, unit * 32.5f)
                    )
                }
            }
        }
    }
}

/** A bábu mezőről mezőre lépked a céljáig; nagy ugrásnál (taxi) rögtön odakerül. */
@Composable
private fun walkingField(player: Player): Int {
    var shown by remember { mutableIntStateOf(player.pos) }
    LaunchedEffect(player.pos) {
        val size = Board.fields.size
        val ahead = (player.pos - shown + size) % size
        val back = size - ahead
        val step = if (ahead <= back) 1 else size - 1
        if (minOf(ahead, back) > 13) shown = player.pos
        while (shown != player.pos) {
            shown = (shown + step) % size
            delay(140)
        }
    }
    return shown
}
