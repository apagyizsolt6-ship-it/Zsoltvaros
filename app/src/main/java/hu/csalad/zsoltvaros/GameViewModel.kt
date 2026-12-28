package hu.csalad.zsoltvaros

import android.app.Application
import android.content.Context
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import hu.csalad.zsoltvaros.game.Bot
import hu.csalad.zsoltvaros.game.BotLevel
import hu.csalad.zsoltvaros.game.Game
import hu.csalad.zsoltvaros.game.Phase
import hu.csalad.zsoltvaros.game.Player
import hu.csalad.zsoltvaros.net.Room
import hu.csalad.zsoltvaros.net.RoomException
import hu.csalad.zsoltvaros.net.Rooms
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Ennyi életjel nélküli idő után számít valaki hiányzónak. */
private const val MISSING_MILLIS = 75_000L
private const val BEAT_MILLIS = 25_000L

class GameViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("zsoltvaros", Context.MODE_PRIVATE)
    private val rooms by lazy { Rooms() }
    private val vibrator = application.getSystemService(Vibrator::class.java)

    var room by mutableStateOf<Room?>(null)
        private set
    var uid by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var name by mutableStateOf(prefs.getString("name", "").orEmpty())
        private set
    var lastRoom by mutableStateOf(prefs.getString("room", null))
        private set
    var missing by mutableStateOf<Set<String>>(emptySet())
        private set
    var vibration by mutableStateOf(prefs.getBoolean("vibration", true))
        private set

    val isHost: Boolean get() = room?.host == uid

    private var roomJob: Job? = null
    private var acting = false
    private var changedAt = 0L
    private val seenAt = mutableMapOf<String, Long>()

    fun rename(value: String) {
        name = value.take(14)
        prefs.edit().putString("name", name).apply()
    }

    fun useVibration(value: Boolean) {
        vibration = value
        prefs.edit().putBoolean("vibration", value).apply()
    }

    private val pawn: Int get() = prefs.getInt("pawn", 0)

    fun choosePawn(value: Int) {
        prefs.edit().putInt("pawn", value).apply()
        edit { g ->
            if (g.players.any { it.pawn == value }) g
            else g.copy(players = g.players.map { if (it.id == uid) it.copy(pawn = value) else it })
        }
    }

    // ---- Szoba ----

    fun createRoom() = run { enter(rooms.create(cleanName(), pawn)) }

    fun joinRoom(code: String) = run {
        val clean = code.filter { it.isLetterOrDigit() }.uppercase()
        if (clean.length != 6) throw RoomException("A szobakód 6 betűből vagy számból áll.")
        rooms.join(clean, cleanName(), pawn)
        enter(clean)
    }

    private fun cleanName(): String = name.trim().ifEmpty { throw RoomException("Előbb írd be a neved.") }

    private suspend fun enter(code: String) {
        uid = rooms.signIn()
        prefs.edit().putString("room", code).apply()
        lastRoom = code
        roomJob?.cancel()
        seenAt.clear()
        missing = emptySet()
        roomJob = viewModelScope.launch {
            launch { guarded { rooms.listen(code).collect(::received) } }
            launch { quietly { rooms.beats(code).collect { ids -> ids.forEach { seenAt[it] = now() } } } }
            launch {
                while (isActive) {
                    quietly { rooms.beat(code, uid!!) }
                    delay(BEAT_MILLIS)
                }
            }
            launch {
                while (isActive) {
                    delay(400)
                    quietly { tick() }
                }
            }
        }
    }

    private fun received(fresh: Room?) {
        if (fresh == null || uid !in fresh.uids) {
            close(forget = true)
            message = "A szoba megszűnt."
            return
        }
        val old = room
        if (old != null && fresh.rev <= old.rev) return
        changedAt = now()
        fresh.uids.forEach { seenAt.getOrPut(it) { changedAt } }
        room = fresh
        if (old != null && uid in fresh.game.actors && uid !in old.game.actors) buzz()
    }

    private fun buzz() {
        if (vibration) runCatching { vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 120, 90, 120), -1)) }
    }

    /** Leállítja a szoba figyelését. A játékba később vissza lehet lépni. */
    fun close(forget: Boolean = false) {
        roomJob?.cancel()
        roomJob = null
        room = null
        if (forget) {
            prefs.edit().remove("room").apply()
            lastRoom = null
        }
    }

    fun leaveLobby() = run {
        val current = room ?: return@run
        val me = uid!!
        val host = isHost
        // Előbb a figyelés áll le, hogy a saját kilépésünkről ne jöjjön hibaüzenet
        close(forget = true)
        if (host) rooms.delete(current.code)
        else rooms.update(current.code, leaving = me) { g -> g.copy(players = g.players.filter { it.id != me }) }
    }

    fun edit(change: (Game) -> Game) = run { room?.let { rooms.update(it.code, change = change) } }

    fun addBot(level: BotLevel) = edit { g ->
        if (g.phase != Phase.LOBBY || g.players.size >= Game.MAX_PLAYERS) return@edit g
        val number = (1..9).first { n -> g.players.none { it.id == "bot$n" } }
        g.copy(players = g.players + Player("bot$number", "${botNames[number - 1]} (gép)", Rooms.freePawn(g, Random.nextInt(6)), bot = level))
    }

    fun start() = edit { it.start(Random.Default) }

    fun setAway(away: Boolean) = edit { g ->
        g.copy(players = g.players.map { if (it.id == uid) it.copy(away = away) else it })
    }

    /** Új játék ugyanebben a szobában, ugyanazokkal a játékosokkal. */
    fun again() = edit { g ->
        if (g.phase != Phase.OVER) g
        else Game(settings = g.settings, players = g.players.map { Player(it.id, it.name, it.pawn, bot = it.bot) })
    }

    // ---- Gépi és hiányzó játékosok ----

    private fun isMissing(p: Player) = p.bot == null && p.id != uid && now() - (seenAt[p.id] ?: now()) > MISSING_MILLIS

    /** Az első jelen lévő játékos telefonja lépteti a gépeket. */
    private suspend fun tick() {
        val current = room ?: return
        val g = current.game
        missing = g.players.filter(::isMissing).map { it.id }.toSet()
        if (g.phase == Phase.LOBBY || g.phase == Phase.OVER || acting) return
        if (g.players.firstOrNull { it.bot == null && !isMissing(it) }?.id != uid) return
        val actor = g.actors.mapNotNull(g::player).firstOrNull { it.bot != null || it.away || isMissing(it) } ?: return
        // Legyen idő látni, mi történt
        val pause = if (g.phase == Phase.AUCTION) 900L else if (g.phase == Phase.BUILD) 2_300L else 1_500L
        if (now() - changedAt < pause) return
        acting = true
        try {
            rooms.update(current.code, onlyRev = current.rev) { Bot.act(it, actor.id, actor.bot ?: BotLevel.MEDIUM, Random.Default) }
            changedAt = now()
        } finally {
            acting = false
        }
    }

    private fun now() = SystemClock.elapsedRealtime()

    private fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch {
            try {
                guarded(block)
            } finally {
                busy = false
            }
        }
    }

    private suspend fun guarded(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = describe(e)
        }
    }

    private suspend fun quietly(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Egy kimaradt életjel vagy gépi lépés nem állíthatja meg a játékot, a következő pótolja
        }
    }

    private fun describe(error: Exception): String = when {
        error is RoomException -> error.message.orEmpty()
        error is FirebaseNetworkException -> "Nincs internetkapcsolat."
        error is FirebaseAuthException -> "A belépés nincs bekapcsolva a Firebase-ben (Authentication → Anonymous)."
        error is FirebaseFirestoreException -> when (error.code) {
            FirebaseFirestoreException.Code.PERMISSION_DENIED -> "A Firebase nem engedi. Ellenőrizd a Firestore szabályait (Rules)."
            FirebaseFirestoreException.Code.UNAVAILABLE -> "Nincs internetkapcsolat."
            FirebaseFirestoreException.Code.NOT_FOUND -> "Még nincs létrehozva a Firestore adatbázis."
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED -> "Mára elfogyott az ingyenes keret."
            else -> "Hiba: ${error.code}"
        }
        else -> "Hiba: ${error.message}"
    }

    private companion object {
        val botNames = listOf("Rozi", "Berci", "Panka", "Tódor", "Zsófi", "Ödön", "Lenke", "Vili", "Dorka")
    }
}
