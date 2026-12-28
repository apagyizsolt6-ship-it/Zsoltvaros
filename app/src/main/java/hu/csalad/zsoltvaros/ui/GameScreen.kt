package hu.csalad.zsoltvaros.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.csalad.zsoltvaros.game.Board
import hu.csalad.zsoltvaros.game.Building
import hu.csalad.zsoltvaros.game.Card
import hu.csalad.zsoltvaros.game.Game
import hu.csalad.zsoltvaros.game.Phase
import hu.csalad.zsoltvaros.game.Player
import hu.csalad.zsoltvaros.game.Special
import kotlin.random.Random
import kotlinx.coroutines.delay

/** A felugró lapok. A lot csak ott számít, ahol egy telekről van szó. */
private enum class Page { FIELD, ESTATE, CARDS, GOALS, PLAYERS, MENU, HALL, TAXI, MOTHER }

@Composable
fun GameScreen(
    game: Game, uid: String, code: String, missing: Set<String>, enabled: Boolean, isHost: Boolean, vibration: Boolean,
    act: ((Game) -> Game) -> Unit, onAway: (Boolean) -> Unit, onVibration: (Boolean) -> Unit,
    onAgain: () -> Unit, onExit: () -> Unit, startPage: String? = null
) {
    val me = game.player(uid) ?: return
    var page by rememberSaveable { mutableStateOf(startPage) }
    var field by rememberSaveable { mutableIntStateOf(0) }
    val open = { p: Page -> page = p.name }
    val close = { page = null }
    BackHandler { page = Page.MENU.name }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 6.dp)) {
            Header(game, code) { open(Page.MENU) }
            PlayerRow(game, uid, missing) { open(Page.PLAYERS) }
            BoardView(game, { field = it; open(Page.FIELD) }, Modifier.weight(1f).fillMaxWidth())
            Panel(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                if (game.phase == Phase.OVER) {
                    Text("Vége a játéknak! Az új polgármester: ${game.ranking.first().name}", fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    MainButton("Eredmény", Modifier.fillMaxWidth()) { open(Page.PLAYERS) }
                } else {
                    Status(game, uid)
                    if (uid in game.actors && !me.away) Actions(game, me, enabled, act, open)
                    if (me.away) MainButton("Visszaveszem a játékot", Modifier.fillMaxWidth().padding(top = 8.dp), enabled) { onAway(false) }
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SideButton("Telkeim", Modifier.weight(1f)) { open(Page.ESTATE) }
                        SideButton("Kártyáim (${me.cards.size + me.bonuses.size})", Modifier.weight(1.25f)) { open(Page.CARDS) }
                        SideButton("Küldetés", Modifier.weight(1.1f)) { open(Page.GOALS) }
                    }
                }
            }
        }
        NewsBanner(game, Modifier.align(Alignment.Center))

        when (page?.let(Page::valueOf)) {
            null -> Unit
            Page.FIELD -> FieldSheet(game, me, field, enabled, act, close)
            Page.ESTATE -> Sheet("Telkeim", close) { Estate(game, me, enabled, act) }
            Page.CARDS -> Sheet("Kártyáim", close) { Cards(game, me, enabled, act, open, close) }
            Page.GOALS -> Sheet("Küldetések", close) { Goals(game, me) }
            Page.PLAYERS -> Sheet(if (game.phase == Phase.OVER) "Eredmény" else "Játékosok", close) { Standings(game, isHost, enabled, onAgain, onExit) }
            Page.HALL -> Sheet("Árverési csarnok", close) {
                Text("Melyik telket bocsátod licitre?")
                LotList(game, game.hallLots(uid), enabled) { lot -> close(); act { it.hall(uid, lot) } }
            }
            Page.TAXI -> Sheet("Taxi!", close) {
                Text("Melyik telkedre viszünk?")
                LotList(game, game.lotsOf(uid), enabled) { lot -> close(); act { it.taxi(uid, lot) } }
            }
            Page.MOTHER -> Sheet("Anyós érkezik", close) {
                Text("Kinek a vendége? A legdrágább szállodád díját fizeti ki.")
                val hotel = game.lotsOf(uid).filter { game.lots[it].building == Building.HOTEL }.maxByOrNull(game::rentOf)
                if (hotel != null) Rivals(game, uid, enabled) { rival -> close(); act { it.motherInLaw(uid, rival, hotel) } }
            }
            Page.MENU -> Sheet("Menü", close) {
                SwitchRow("Rezgés, amikor te jössz", vibration, onVibration)
                SwitchRow("Gép játsszon helyettem", me.away, onAway)
                Text("A szobakód: $code. Ezzel később is visszaléphetsz, a játék megmarad.", Modifier.padding(vertical = 8.dp), color = Soft)
                MainButton("Kilépés a főmenübe", Modifier.fillMaxWidth()) { onExit() }
                Heading("Mi történt?", 19.sp, Modifier.padding(top = 14.dp), Emerald)
                game.log.asReversed().forEach { Text("• $it", Modifier.padding(top = 4.dp), fontSize = 14.sp) }
            }
        }
    }
}

private val eras = listOf("Alapítás", "Fellendülés", "Nagy hajrá")

@Composable
private fun Header(game: Game, code: String, onMenu: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${game.round}/${game.settings.rounds}. kör · ${eras[game.era - 1]}", Modifier.weight(1f), color = PaleGold, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text("Menü", Modifier.clickable(onClick = onMenu).padding(horizontal = 12.dp, vertical = 12.dp), color = PaleGold, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun PlayerRow(game: Game, uid: String, missing: Set<String>, onClick: () -> Unit) {
    // Négyen egyszerre elférnek, öt-hat játékosnál oldalra lehet húzni
    val few = game.players.size <= 4
    val row = if (few) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
    Row(row.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        game.players.forEach { p ->
            val active = p.id in game.actors
            Surface(
                (if (few) Modifier.weight(1f) else Modifier).clickable(onClick = onClick).alpha(if (p.out) 0.5f else 1f), RoundedCornerShape(10.dp),
                color = if (active) PaleGold else Ivory, contentColor = Ink, border = BorderStroke(if (active) 3.dp else 2.dp, pawnColors[p.pawn])
            ) {
                Row(Modifier.padding(4.dp, 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(pawnImages[p.pawn]), null, Modifier.height(28.dp))
                    Column(Modifier.padding(start = 3.dp)) {
                        Text(if (p.id == uid) "Te" else p.name.removeSuffix(" (gép)"), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, lineHeight = 16.sp, overflow = TextOverflow.Ellipsis)
                        val state = when { p.out -> "ellenőr"; p.away || p.id in missing -> "gépi"; else -> "${p.cash} M" }
                        Text(state, fontSize = 13.sp, maxLines = 1, lineHeight = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Status(game: Game, uid: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (game.dice.size == 2) {
            Dice(game.dice, game.turnNo)
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            val waiting = game.actors.filter { it != uid }.mapNotNull { game.player(it)?.name }
            Text(
                if (uid in game.actors) "Te jössz!" else "Várunk rá: ${waiting.joinToString()}",
                fontWeight = FontWeight.Bold, color = Emerald, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            game.log.takeLast(2).forEach { Text(it, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun Dice(values: List<Int>, turnNo: Int) {
    var shown by remember { mutableStateOf(values) }
    LaunchedEffect(values, turnNo) {
        repeat(6) {
            shown = List(2) { Random.nextInt(1, 7) }
            delay(80)
        }
        shown = values
    }
    Row(Modifier.semantics { contentDescription = "Dobás: ${values.joinToString(" és ")}" }, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        shown.forEachIndexed { index, value ->
            val dark = index == 1
            Canvas(Modifier.size(38.dp)) {
                drawRoundRect(GoldLine, cornerRadius = CornerRadius(size.width * 0.2f))
                val edge = size.width * 0.05f
                drawRoundRect(
                    if (dark) Color(0xFF8E2A3A) else Color(0xFFFFFCF4), Offset(edge, edge),
                    androidx.compose.ui.geometry.Size(size.width - 2 * edge, size.height - 2 * edge), CornerRadius(size.width * 0.17f)
                )
                val spots = when (value) {
                    1 -> listOf(0 to 0)
                    2 -> listOf(-1 to -1, 1 to 1)
                    3 -> listOf(-1 to -1, 0 to 0, 1 to 1)
                    4 -> listOf(-1 to -1, 1 to -1, -1 to 1, 1 to 1)
                    5 -> listOf(-1 to -1, 1 to -1, 0 to 0, -1 to 1, 1 to 1)
                    else -> listOf(-1 to -1, 1 to -1, -1 to 0, 1 to 0, -1 to 1, 1 to 1)
                }
                spots.forEach { (x, y) ->
                    drawCircle(if (dark) PaleGold else Color(0xFF8E2A3A), size.width * 0.085f, center + Offset(x * size.width * 0.25f, y * size.width * 0.25f))
                }
            }
        }
    }
}

// ---- A soron lévő teendő ----

@Composable
private fun ColumnScope.Actions(game: Game, me: Player, enabled: Boolean, act: ((Game) -> Game) -> Unit, open: (Page) -> Unit) {
    val id = me.id
    val wide = Modifier.fillMaxWidth().padding(top = 8.dp)
    @Composable
    fun Pair(first: String, firstOn: Boolean, onFirst: () -> Unit, second: String, onSecond: () -> Unit) {
        Row(wide, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MainButton(first, Modifier.weight(1f), enabled && firstOn, onFirst)
            SideButton(second, Modifier.weight(1f), enabled, onSecond)
        }
    }
    when (game.phase) {
        Phase.LOBBY, Phase.OVER -> Unit
        Phase.ROLL -> MainButton("Dobok!", wide, enabled) { act { it.roll(id, Random.Default) } }
        Phase.DICE -> {
            val sum = game.dice.sum()
            MainButton("Lépek $sum mezőt", wide, enabled) { act { it.move(id, 0, Random.Default) } }
            if (Card.DUCKING in me.cards) Row(wide, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(-1, 1).forEach { d -> SideButton("Kacsázás: ${sum + d}", Modifier.weight(1f), enabled) { act { it.move(id, d, Random.Default) } } }
            }
            if (Board.MATE in me.bonuses) SideButton("Máté tér: újradobás", wide, enabled) { act { it.reroll(id, Random.Default) } }
        }
        Phase.BUY -> {
            val lot = Board.lots[Board.fields[me.pos].lot]
            Text("${lot.name}, ${lot.quarter.title}: ${lot.price} millió. Megveszed?", Modifier.padding(top = 6.dp))
            Pair("Megveszem", me.cash >= lot.price, { act { it.buy(id) } }, "Legyen licit") { act { it.pass(id) } }
        }
        Phase.AUCTION -> Bidding(game, me, enabled, act)
        Phase.TURN -> {
            Text("Irányváltó: merre mész a következő dobásnál?", Modifier.padding(top = 6.dp))
            Pair("Tovább", true, { act { it.turnAround(id, false) } }, "Megfordulok") { act { it.turnAround(id, true) } }
        }
        Phase.DUEL -> {
            Text("Kockapárbaj ${Game.DUEL_STAKE} millióért! Kit hívsz ki?", Modifier.padding(top = 6.dp))
            Rivals(game, id, enabled) { rival -> act { it.duel(id, rival, Random.Default) } }
        }
        Phase.HALL -> Pair("Telket választok", true, { open(Page.HALL) }, "Most nem") { act { it.hall(id, null) } }
        Phase.RENT -> {
            val rent = game.rent
            Text("Bérleti díj: ${rent?.amount} millió, a gazda: ${rent?.to?.let(game::player)?.name}", Modifier.padding(top = 6.dp))
            MainButton("Kifizetem", wide, enabled) { act { it.payRent(id) } }
            if (Card.NOT_HOME in me.cards) SideButton("Nem vagyok itthon!", wide, enabled) { act { it.skipRent(id, true) } }
            if (Board.REKA in me.bonuses) SideButton("Réka körtér bónusza: elengedve", wide, enabled) { act { it.skipRent(id, false) } }
        }
        Phase.DEBT -> {
            val debt = game.debts.first()
            Text("Nincs elég pénzed! Kell ${debt.amount} millió, van ${me.cash}.", Modifier.padding(top = 6.dp), fontWeight = FontWeight.Bold)
            Pair("Eladok valamit", true, { open(Page.ESTATE) }, if (me.loanUsed) "Volt már kölcsön" else "Kölcsön: ${Game.LOAN} M") { act { it.takeLoan(id) } }
        }
        Phase.BUILD -> {
            val possible = game.lotsOf(id).any { lot -> Building.entries.any { game.canBuild(id, lot, it) } }
            if (possible) Pair("Kör vége", true, { act { it.endTurn(id) } }, "Építkezem") { open(Page.ESTATE) }
            else MainButton("Kör vége", wide, enabled) { act { it.endTurn(id) } }
        }
        Phase.INSPECT -> Text("Városi ellenőr vagy! Koppints egy foglalt telekre a táblán, és változtasd meg a díját.", Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun ColumnScope.Bidding(game: Game, me: Player, enabled: Boolean, act: ((Game) -> Game) -> Unit) {
    val auction = game.auction ?: return
    val lot = Board.lots[auction.lot]
    var amount by remember(auction.lot, auction.again, game.turnNo) { mutableIntStateOf(auction.min) }
    val can = me.cash >= auction.min
    Text(
        if (auction.again) "Egyenlő ajánlat! Újra: ${lot.name}, legalább ${auction.min} millió"
        else "Titkos licit: ${lot.name} (ára ${lot.price}), legalább ${auction.min} millió",
        Modifier.padding(top = 6.dp)
    )
    if (can) Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.spacedBy(5.dp), Alignment.CenterVertically) {
        fun shift(by: Int) { amount = (amount + by).coerceIn(auction.min, me.cash) }
        SideButton("–10", Modifier.weight(1f)) { shift(-10) }
        SideButton("–1", Modifier.weight(1f)) { shift(-1) }
        Text("$amount", Modifier.weight(1.1f), fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        SideButton("+1", Modifier.weight(1f)) { shift(1) }
        SideButton("+10", Modifier.weight(1f)) { shift(10) }
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
        MainButton("Ajánlom", Modifier.weight(1f), enabled && can) { val bid = amount; act { it.bid(me.id, bid, Random.Default) } }
        SideButton("Nem kérem", Modifier.weight(1f), enabled) { act { it.bid(me.id, 0, Random.Default) } }
    }
}

@Composable
private fun Rivals(game: Game, uid: String, enabled: Boolean, onPick: (String) -> Unit) {
    game.alive.filter { it.id != uid }.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(6.dp)) {
            row.forEach { p -> SideButton(p.name.removeSuffix(" (gép)"), Modifier.weight(1f), enabled) { onPick(p.id) } }
        }
    }
}

// ---- Lapok ----

@Composable
private fun LotList(game: Game, lots: List<Int>, enabled: Boolean, onPick: (Int) -> Unit) {
    lots.forEach { lot ->
        SideButton("${Board.lots[lot].name}, ${Board.lots[lot].price} millió" + if (game.lots[lot].owner != null) " (tiéd)" else "",
            Modifier.fillMaxWidth().padding(top = 8.dp), enabled) { onPick(lot) }
    }
}

@Composable
private fun Line(label: String, value: String, strong: Boolean = false) {
    val weight = if (strong) FontWeight.Bold else FontWeight.Normal
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, Modifier.weight(1f), fontWeight = weight)
        Text(value, fontWeight = weight)
    }
}

@Composable
private fun FieldSheet(game: Game, me: Player, index: Int, enabled: Boolean, act: ((Game) -> Game) -> Unit, close: () -> Unit) {
    val field = Board.fields[index]
    if (field.lot < 0) {
        val (title, text) = when (field.special!!) {
            Special.FLAG -> "Zászló" to "Ha ráérsz vagy áthaladsz rajta, ${Game.FLAG_PRIZE} millió jár. Újra akkor, ha közben legalább ${Game.FLAG_STEPS} mezőt léptél."
            Special.TARGET -> "Céltábla" to "Kockapárbajra hívsz valakit. A nagyobb dobás ${Game.DUEL_STAKE} milliót nyer a másiktól."
            Special.HEART -> "Szomszédünnep" to "A következő bérleti díjadat nem kell kifizetned."
            Special.HALL -> "Árverési csarnok" to "Licitre bocsáthatsz egy gazdátlan telket vagy egy sajátodat, amin nincs épület."
            Special.NEWS -> "Városi hír" to "Húzol egy hírt, ami mindenkire hat."
            Special.CARD -> "Zsebkártya" to "Húzol egy lapot, elrejted, és később játszod ki."
            Special.TURN -> "Irányváltó" to "Eldöntöd, hogy továbbmész vagy megfordulsz."
        }
        Sheet(title, close) { Text(text) }
        return
    }
    val lot = field.lot
    val info = Board.lots[lot]
    val state = game.lots[lot]
    Sheet(info.name + if (info.family) " ★" else "", close) {
        Surface(color = info.quarter.color, contentColor = PaleGold, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
            Text(info.quarter.title, Modifier.padding(10.dp, 6.dp), fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        val owner = state.owner?.let(game::player)
        Line("Gazdája", owner?.name ?: "még senki", true)
        if (owner != null) Line("Bérleti díj most", "${game.rentOf(lot)} millió", true)
        state.building?.let { Line("Épület", it.title) }
        Line("Vételár", "${info.price} millió")
        HorizontalDivider(Modifier.padding(vertical = 6.dp), color = GoldLine)
        Line("Üres telek díja", "${Game.percent(info.price, 10)} millió")
        Building.entries.forEach { b ->
            Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(b.image), null, Modifier.size(30.dp))
                Text(b.title, Modifier.weight(1f).padding(start = 8.dp))
                Text("ára ${game.costOf(lot, b, false)} · díja ${Game.percent(info.price, b.rent)}", fontSize = 14.sp)
            }
        }
        if (info.family) Text("Családi utca, bónusza: ${bonusText(lot)}", Modifier.padding(top = 6.dp), color = Soft)
        if (game.phase == Phase.INSPECT && me.id in game.actors && owner != null) {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), Arrangement.spacedBy(8.dp)) {
                MainButton("Díj –25%", Modifier.weight(1f), enabled) { close(); act { it.inspect(me.id, lot, false) } }
                MainButton("Díj +25%", Modifier.weight(1f), enabled) { close(); act { it.inspect(me.id, lot, true) } }
            }
        }
    }
}

private fun bonusText(lot: Int) = when (lot) {
    Board.MARCI -> "egy bolt féláron"
    Board.REKA -> "egy bérleti díj elengedve"
    Board.MATE -> "egy dobás megismételhető"
    else -> "egyszer dupla bérleti díj"
}

@Composable
private fun Estate(game: Game, me: Player, enabled: Boolean, act: ((Game) -> Game) -> Unit) {
    val id = me.id
    val lots = game.lotsOf(id)
    val debt = game.phase == Phase.DEBT && game.debts.firstOrNull()?.from == id
    val manage = debt || (game.phase == Phase.BUILD && game.current.id == id)
    var selling by remember { mutableStateOf<Int?>(null) }
    Text("Készpénz: ${me.cash} millió" + if (debt) ", kell: ${game.debts.first().amount} millió" else "", fontWeight = FontWeight.Bold)
    if (manage && !me.loanUsed) SideButton("Kölcsön: ${Game.LOAN} millió (visszajár ${Game.LOAN_BACK})", Modifier.fillMaxWidth().padding(top = 8.dp), enabled) { act { it.takeLoan(id) } }
    if (me.loan) SideButton(
        "Kölcsön visszafizetése: ${Game.LOAN_BACK} millió", Modifier.fillMaxWidth().padding(top = 8.dp),
        enabled && game.phase == Phase.BUILD && game.current.id == id && me.cash >= Game.LOAN_BACK
    ) { act { it.repay(id) } }
    if (lots.isEmpty()) Text("Még nincs telked.", Modifier.padding(top = 10.dp))
    if (game.built && game.current.id == id) Text("Ebben a körben már építettél.", Modifier.padding(top = 8.dp), color = Soft)
    lots.forEach { lot ->
        val info = Board.lots[lot]
        val building = game.lots[lot].building
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = GoldLine)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp, 38.dp).background(info.quarter.color, RoundedCornerShape(3.dp)))
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(info.name + if (info.family) " ★" else "", fontWeight = FontWeight.Bold)
                Text("${building?.title ?: "Üres telek"} · díja ${game.rentOf(lot)} millió", fontSize = 13.sp, color = Soft)
            }
            building?.let { Image(painterResource(it.image), null, Modifier.size(38.dp)) }
        }
        Building.entries.filter { game.canBuild(id, lot, it) }.forEach { b ->
            val full = game.costOf(lot, b, false)
            MainButton("${b.title}: $full millió", Modifier.fillMaxWidth().padding(top = 6.dp), enabled && me.cash >= full) { act { it.build(id, lot, b) } }
            if (game.canHalve(id, b)) {
                val half = game.costOf(lot, b, true)
                SideButton("${b.title} féláron: $half millió", Modifier.fillMaxWidth().padding(top = 6.dp), enabled && me.cash >= half) { act { it.build(id, lot, b, true) } }
            }
        }
        if (manage) {
            val gain = if (building != null) Game.percent(info.price, building.cost) / 2 else info.price / 2
            val what = if (building != null) "${building.title} lebontása" else "Telek eladása"
            // Két koppintás kell hozzá, hogy véletlenül ne történjen meg
            SideButton(if (selling == lot) "Biztos? Koppints újra! (+$gain millió)" else "$what: +$gain millió", Modifier.fillMaxWidth().padding(top = 6.dp), enabled) {
                if (selling == lot) { selling = null; act { it.sell(id, lot) } } else selling = lot
            }
        }
    }
}

@Composable
private fun Cards(game: Game, me: Player, enabled: Boolean, act: ((Game) -> Game) -> Unit, open: (Page) -> Unit, close: () -> Unit) {
    val id = me.id
    val myTime = game.current.id == id && (game.phase == Phase.ROLL || game.phase == Phase.BUILD)
    if (me.cards.isEmpty() && me.bonuses.isEmpty()) Text("Még nincs zsebkártyád. A lila, csillagos mezőkön húzhatsz.")
    if (me.freeRents > 0) Text("Szomszédünnep: a következő ${me.freeRents} bérleti díjad ingyenes.", fontWeight = FontWeight.Bold)
    if (me.boost > 100) Text("A következő díj, amit kapsz: ${me.boost}%", fontWeight = FontWeight.Bold)
    @Composable
    fun Item(title: String, text: String, usable: Boolean, onUse: (() -> Unit)?) {
        Surface(Modifier.fillMaxWidth().padding(top = 10.dp), RoundedCornerShape(10.dp), color = Color(0xFF4A1428), contentColor = Ivory, border = BorderStroke(1.5.dp, GoldLine)) {
            Column(Modifier.padding(12.dp)) {
                Text(title, fontFamily = Title, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = PaleGold)
                Text(text, fontSize = 14.sp)
                if (onUse != null && usable) MainButton("Kijátszom", Modifier.padding(top = 8.dp), enabled, onUse)
            }
        }
    }
    me.cards.forEach { card ->
        when (card) {
            Card.TAXI -> Item(card.title, card.text, myTime && game.lotsOf(id).isNotEmpty()) { open(Page.TAXI) }
            Card.BOOST -> Item(card.title, card.text, myTime && me.boost == 100) { act { it.boost(id, true) } }
            Card.REBID -> Item(card.title, card.text, game.canRebid(id)) { close(); act { it.rebid(id) } }
            Card.MOTHER_IN_LAW -> Item(card.title, card.text,
                myTime && game.phase == Phase.BUILD && game.lotsOf(id).any { game.lots[it].building == Building.HOTEL && game.rentOf(it) > 0 }) { open(Page.MOTHER) }
            Card.LADDER -> Item(card.title, card.text + " Építkezéskor választhatod.", false, null)
            Card.DUCKING -> Item(card.title, card.text + " Dobás után választhatod.", false, null)
            Card.NOT_HOME -> Item(card.title, card.text + " Fizetés előtt választhatod.", false, null)
            Card.IN_LAW -> Item(card.title, card.text, false, null)
        }
    }
    me.bonuses.forEach { lot ->
        Item("★ ${Board.lots[lot].name}", bonusText(lot).replaceFirstChar { it.uppercase() } + ".", lot == Board.NIKI && myTime && me.boost == 100,
            if (lot == Board.NIKI) ({ act { it.boost(id, false) } }) else null)
    }
}

@Composable
private fun Goals(game: Game, me: Player) {
    var visible by remember { mutableStateOf(false) }
    me.mission?.let { mission ->
        Surface(Modifier.fillMaxWidth().clickable { visible = !visible }, RoundedCornerShape(12.dp), color = Emerald, contentColor = Ivory, border = BorderStroke(2.dp, GoldLine)) {
            Column(Modifier.padding(14.dp)) {
                Text("Titkos nagy küldetés (10 pont)", color = PaleGold, fontWeight = FontWeight.Bold)
                if (visible) {
                    Text(mission.title, fontFamily = Title, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                    Text(mission.text)
                    Text(if (me.missionDone) "Teljesítve!" else "Még nincs kész.", color = PaleGold)
                } else Text("Koppints ide, de más ne lássa!")
            }
        }
    }
    Heading("Kis küldetések (2 pont)", 19.sp, Modifier.padding(top = 14.dp), Emerald)
    if (game.openQuests.isEmpty()) Text("Mind elkelt.")
    game.openQuests.forEach { q ->
        Text("${q.title}: ${q.prize} millió", Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold)
        Text(q.text)
    }
    HorizontalDivider(Modifier.padding(vertical = 10.dp), color = GoldLine)
    Line("Most ennyi pontod van", "${game.points(me.id)}", true)
    Text("Vagyon: 50 millióként 1 · épület: 1, 3 vagy 6 · egy negyedben 3, 4 vagy 5 telek: 2, 4 vagy 7 · családi utca: 1", fontSize = 13.sp, color = Soft)
}

@Composable
private fun Standings(game: Game, isHost: Boolean, enabled: Boolean, onAgain: () -> Unit, onExit: () -> Unit) {
    val over = game.phase == Phase.OVER
    (if (over) game.ranking else game.players).forEachIndexed { index, p ->
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(pawnImages[p.pawn]), null, Modifier.height(46.dp))
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text((if (over) "${index + 1}. " else "") + p.name, fontWeight = FontWeight.Bold)
                Text("${p.cash} millió · ${game.lotsOf(p.id).size} telek · ${p.cards.size} zsebkártya" + if (p.loan) " · kölcsön" else "", fontSize = 13.sp, color = Soft)
                if (over) Text("${p.mission?.title}: ${if (p.missionDone) "teljesítve" else "nem sikerült"}", fontSize = 13.sp)
                else if (p.out) Text("Városi ellenőr", fontSize = 13.sp)
            }
            // A titkos küldetés pontja menet közben elárulná, hogy valaki már teljesítette
            if (over) Text("${game.points(p.id)} pont", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        }
        HorizontalDivider(color = GoldLine)
    }
    if (over) {
        if (isHost) MainButton("Új játék ugyanitt", Modifier.fillMaxWidth().padding(top = 12.dp), enabled, onAgain)
        SideButton("Kilépés a főmenübe", Modifier.fillMaxWidth().padding(top = 8.dp), onClick = onExit)
    }
}

@Composable
private fun NewsBanner(game: Game, modifier: Modifier) {
    var visible by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(game.lastNews) }
    LaunchedEffect(game.lastNews, game.turnNo) {
        val news = game.lastNews ?: return@LaunchedEffect
        delay(900)
        shown = news
        visible = true
        delay(4_000)
        visible = false
    }
    AnimatedVisibility(visible, modifier, enter = fadeIn(), exit = fadeOut()) {
        shown?.let {
            Surface(Modifier.padding(28.dp).clickable { visible = false }, RoundedCornerShape(16.dp), color = Emerald, contentColor = Ivory, border = BorderStroke(3.dp, GoldLine)) {
                Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Városi hír", color = PaleGold)
                    Heading(it.title, 28.sp)
                    Spacer(Modifier.height(8.dp))
                    Text(it.text, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
