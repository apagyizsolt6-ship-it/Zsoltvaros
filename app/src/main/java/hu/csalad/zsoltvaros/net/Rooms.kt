package hu.csalad.zsoltvaros.net

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import hu.csalad.zsoltvaros.game.Game
import hu.csalad.zsoltvaros.game.Phase
import hu.csalad.zsoltvaros.game.Player
import kotlin.random.Random
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class Room(val code: String, val host: String, val uids: List<String>, val rev: Long, val game: Game)

/** A felhasználónak is megmutatható hiba. */
class RoomException(message: String) : Exception(message)

const val MAX_HUMANS = 4

/** Egy szoba egyetlen dokumentum; minden lépés eggyel növeli a sorszámát (rev). */
class Rooms {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    private val json = Json { ignoreUnknownKeys = true }

    private fun doc(code: String) = db.collection("rooms").document(code)

    suspend fun signIn(): String {
        auth.currentUser?.let { return it.uid }
        return auth.signInAnonymously().await().user?.uid ?: throw RoomException("Nem sikerült a belépés.")
    }

    suspend fun create(name: String, pawn: Int): String {
        val uid = signIn()
        repeat(5) {
            val code = List(6) { ALPHABET[Random.nextInt(ALPHABET.length)] }.joinToString("")
            if (!doc(code).get(Source.SERVER).await().exists()) {
                val game = Game(players = listOf(Player(id = uid, name = name, pawn = pawn)))
                doc(code).set(fields(uid, listOf(uid), 1, game)).await()
                return code
            }
        }
        throw RoomException("Nem sikerült szobát nyitni, próbáld újra.")
    }

    suspend fun join(code: String, name: String, pawn: Int) {
        val uid = signIn()
        db.runTransaction { transaction ->
            val room = parse(transaction.get(doc(code)))
                ?: throw JoinError("Nincs ilyen szoba. Ellenőrizd a kódot.")
            if (uid !in room.uids) {
                if (room.game.phase != Phase.LOBBY) throw JoinError("Ez a játék már elkezdődött.")
                if (room.uids.size >= MAX_HUMANS || room.game.players.size >= Game.MAX_PLAYERS) throw JoinError("Ez a szoba megtelt.")
                val game = room.game.copy(players = room.game.players + Player(id = uid, name = name, pawn = freePawn(room.game, pawn)))
                transaction.set(doc(code), fields(room.host, room.uids + uid, room.rev + 1, game))
            }
            null
        }.awaitJoin()
    }

    /**
     * A lépést mindig a legfrissebb álláson hajtja végre, így licitnél ketten egyszerre
     * is léphetnek. onlyRev: csak akkor lép, ha közben senki más nem lépett (gépi játékos).
     */
    suspend fun update(code: String, onlyRev: Long? = null, leaving: String? = null, change: (Game) -> Game) {
        db.runTransaction { transaction ->
            val room = parse(transaction.get(doc(code)))
            if (room != null && (onlyRev == null || onlyRev == room.rev)) {
                val game = change(room.game)
                if (game != room.game) {
                    transaction.set(doc(code), fields(room.host, room.uids - setOfNotNull(leaving), room.rev + 1, game))
                }
            }
            null
        }.await()
    }

    suspend fun delete(code: String) {
        doc(code).delete().await()
    }

    /** null: a szoba megszűnt. */
    fun listen(code: String): Flow<Room?> = callbackFlow {
        val registration = doc(code).addSnapshotListener { snapshot, error ->
            when {
                error != null -> close(error)
                snapshot == null -> Unit
                snapshot.exists() -> parse(snapshot)?.let { trySend(it) }
                // A gyorsítótár üres válasza még nem jelenti, hogy nincs szoba
                !snapshot.metadata.isFromCache -> trySend(null)
            }
        }
        awaitClose { registration.remove() }
    }

    suspend fun beat(code: String, uid: String) {
        doc(code).collection("presence").document(uid)
            .set(mapOf("seen" to FieldValue.serverTimestamp())).await()
    }

    /** Akiktől éppen életjel érkezett. */
    fun beats(code: String): Flow<List<String>> = callbackFlow {
        val registration = doc(code).collection("presence").addSnapshotListener { snapshot, error ->
            if (error != null) close(error)
            else if (snapshot != null) trySend(snapshot.documentChanges.map { it.document.id })
        }
        awaitClose { registration.remove() }
    }

    private fun fields(host: String, uids: List<String>, rev: Long, game: Game): Map<String, Any> = mapOf(
        "host" to host,
        "uids" to uids,
        "phase" to when (game.phase) {
            Phase.LOBBY -> "lobby"
            Phase.OVER -> "end"
            else -> "game"
        },
        "rev" to rev,
        "state" to json.encodeToString(game),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    private fun parse(snapshot: DocumentSnapshot): Room? {
        if (!snapshot.exists()) return null
        return Room(
            code = snapshot.id,
            host = snapshot.getString("host") ?: return null,
            uids = (snapshot.get("uids") as? List<*>)?.filterIsInstance<String>() ?: return null,
            rev = snapshot.getLong("rev") ?: return null,
            game = json.decodeFromString<Game>(snapshot.getString("state") ?: return null)
        )
    }

    /** A Firestore becsomagolhatja a tranzakcióban dobott hibát, ezért az okát is megnézzük. */
    private class JoinError(message: String) : RuntimeException(message)

    private suspend fun com.google.android.gms.tasks.Task<*>.awaitJoin() {
        try {
            await()
        } catch (e: Exception) {
            val reason = generateSequence<Throwable>(e) { it.cause }.filterIsInstance<JoinError>().firstOrNull()
            throw if (reason != null) RoomException(reason.message.orEmpty()) else e
        }
    }

    companion object {
        // Összetéveszthető karakterek (0/O, 1/I/L) nélkül
        private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"

        fun freePawn(game: Game, wanted: Int): Int {
            val taken = game.players.map { it.pawn }
            return if (wanted !in taken) wanted else (0 until Game.MAX_PLAYERS).first { it !in taken }
        }
    }
}
