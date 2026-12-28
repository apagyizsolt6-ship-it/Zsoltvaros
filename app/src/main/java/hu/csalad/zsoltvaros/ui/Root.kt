package hu.csalad.zsoltvaros.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import hu.csalad.zsoltvaros.BuildConfig
import hu.csalad.zsoltvaros.GameViewModel
import hu.csalad.zsoltvaros.game.BotLevel
import hu.csalad.zsoltvaros.game.Game
import hu.csalad.zsoltvaros.game.Phase
import hu.csalad.zsoltvaros.net.MAX_HUMANS
import hu.csalad.zsoltvaros.net.Room
import hu.csalad.zsoltvaros.update.UpdateViewModel

@Composable
fun Root(vm: GameViewModel, ready: Boolean) {
    Backdrop {
        val room = vm.room
        when {
            room == null -> {
                val updates = viewModel<UpdateViewModel>()
                HomeScreen(vm.name, vm::rename, vm.lastRoom, ready && !vm.busy, vm::createRoom, vm::joinRoom, updates::checkManually)
            }
            room.game.phase == Phase.LOBBY -> {
                BackHandler { vm.leaveLobby() }
                LobbyScreen(room, vm.uid.orEmpty(), !vm.busy, vm::choosePawn, vm::addBot, vm::edit, vm::start, vm::leaveLobby)
            }
            else -> GameScreen(
                room.game, vm.uid.orEmpty(), room.code, vm.missing, !vm.busy, vm.isHost, vm.vibration,
                act = vm::edit, onAway = vm::setAway, onVibration = vm::useVibration, onAgain = vm::again,
                onExit = { vm.close(forget = room.game.phase == Phase.OVER) }
            )
        }
    }
    vm.message?.let { text ->
        AlertDialog(
            onDismissRequest = { vm.message = null }, text = { Text(text) },
            confirmButton = { TextButton({ vm.message = null }) { Text("Rendben") } }
        )
    }
}

@Composable
fun HomeScreen(
    name: String, onName: (String) -> Unit, lastRoom: String?, enabled: Boolean,
    onCreate: () -> Unit, onJoin: (String) -> Unit, onUpdate: () -> Unit
) {
    var code by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(20.dp))
        Heading("Zsoltváros", 52.sp)
        Text("Városépítő társasjáték", color = Ivory)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            pawnImages.forEach { Image(painterResource(it), null, Modifier.height(58.dp)) }
        }
        Panel(Modifier.fillMaxWidth()) {
            OutlinedTextField(
                name, onName, Modifier.fillMaxWidth(), label = { Text("A neved") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
            )
            Spacer(Modifier.height(12.dp))
            MainButton("Új szoba nyitása", Modifier.fillMaxWidth(), enabled, onCreate)
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    code, { code = it.uppercase().take(8) }, Modifier.weight(1f), label = { Text("Szobakód") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false)
                )
                Spacer(Modifier.width(10.dp))
                SideButton("Belépés", enabled = enabled) { onJoin(code) }
            }
            if (lastRoom != null) {
                Spacer(Modifier.height(10.dp))
                SideButton("Folytatás: $lastRoom szoba", Modifier.fillMaxWidth(), enabled) { onJoin(lastRoom) }
            }
        }
        TextButton(onUpdate) { Text("Verzió: ${BuildConfig.VERSION_NAME} · Frissítés keresése", color = PaleGold) }
    }
}

@Composable
fun LobbyScreen(
    room: Room, uid: String, enabled: Boolean, onPawn: (Int) -> Unit, onBot: (BotLevel) -> Unit,
    onEdit: ((Game) -> Game) -> Unit, onStart: () -> Unit, onLeave: () -> Unit
) {
    val context = LocalContext.current
    val game = room.game
    val host = room.host == uid
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Szobakód", color = Ivory)
        Heading(room.code, 44.sp)
        MainButton("Meghívó küldése") {
            val text = "Gyere Zsoltvárosba! A szobakód: ${room.code}\nAz app: https://github.com/${BuildConfig.GITHUB_REPO}/releases/latest"
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Meghívó küldése"))
        }
        Panel(Modifier.fillMaxWidth()) {
            Text("Játékosok (${game.players.size}/${Game.MAX_PLAYERS})", fontWeight = FontWeight.Bold)
            game.players.forEach { p ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(pawnImages[p.pawn]), null, Modifier.height(46.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, fontWeight = FontWeight.Bold)
                        Text(p.bot?.let { "Gépi játékos, ${it.title}" } ?: if (p.id == room.host) "A szoba nyitója" else pawnNames[p.pawn], fontSize = 13.sp, color = Soft)
                    }
                    if (host && p.bot != null) TextButton({ onEdit { g -> g.copy(players = g.players.filter { it.id != p.id }) } }, enabled = enabled) { Text("Törlés") }
                }
            }
            Text("Legfeljebb $MAX_HUMANS ember, gépekkel együtt ${Game.MAX_PLAYERS} játékos.", Modifier.padding(top = 8.dp), fontSize = 13.sp, color = Soft)
        }
        Panel(Modifier.fillMaxWidth()) {
            Text("A bábud", fontWeight = FontWeight.Bold)
            pawnNames.indices.chunked(3).forEach { row ->
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { pawn ->
                        val owner = game.players.firstOrNull { it.pawn == pawn }
                        val mine = owner?.id == uid
                        Choice(mine, Modifier.weight(1f).alpha(if (owner == null || mine) 1f else 0.3f), enabled && owner == null, { onPawn(pawn) }) {
                            Image(painterResource(pawnImages[pawn]), null, Modifier.height(56.dp))
                            Text(pawnNames[pawn], fontSize = 13.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
        if (host) {
            if (game.players.size < Game.MAX_PLAYERS) Panel(Modifier.fillMaxWidth()) {
                Text("Gépi játékos hozzáadása", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotLevel.entries.forEach { level -> SideButton(level.title.replaceFirstChar { it.uppercase() }, Modifier.weight(1f), enabled) { onBot(level) } }
                }
            }
            Panel(Modifier.fillMaxWidth()) {
                Text("Polgármester mód: a játék hossza", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(20 to "Rövid", 40 to "Közepes", 60 to "Hosszú").forEach { (rounds, label) ->
                        Choice(game.settings.rounds == rounds, Modifier.weight(1f), enabled, { onEdit { it.copy(settings = it.settings.copy(rounds = rounds)) } }) {
                            Text(label, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("$rounds kör", fontSize = 13.sp)
                        }
                    }
                }
            }
            MainButton(
                if (game.players.size < 2) "Legalább 2 játékos kell" else "Kezdődjön a játék!",
                Modifier.fillMaxWidth(), enabled && game.players.size >= 2, onStart
            )
        } else {
            Text("Polgármester mód, ${game.settings.rounds} kör.\nVárjuk, hogy a szoba nyitója elindítsa a játékot…", color = Ivory, textAlign = TextAlign.Center)
        }
        TextButton(onLeave, enabled = enabled) { Text(if (host) "Szoba bezárása" else "Kilépés a szobából", color = PaleGold) }
    }
}

@Composable
fun Choice(selected: Boolean, modifier: Modifier, enabled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(
        modifier.clickable(enabled = enabled, onClick = onClick), RoundedCornerShape(12.dp),
        color = if (selected) PaleGold else Ivory, contentColor = Ink,
        border = BorderStroke(if (selected) 2.5.dp else 1.dp, if (selected) Emerald else GoldLine)
    ) {
        Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}
