package hu.csalad.zsoltvaros.game

import kotlin.math.floor
import kotlin.random.Random
import kotlinx.serialization.Serializable

@Serializable
enum class Phase { LOBBY, ROLL, DICE, BUY, AUCTION, TURN, DUEL, HALL, RENT, DEBT, BUILD, INSPECT, OVER }

@Serializable
enum class BotLevel(val title: String) { EASY("könnyű"), MEDIUM("közepes"), HARD("nehéz") }

@Serializable
data class Settings(val rounds: Int = 40)

@Serializable
data class Player(
    val id: String,
    val name: String,
    val pawn: Int = 0,
    val color: Int = 0,
    val bot: BotLevel? = null,
    /** Ideiglenesen gép játszik helyette. */
    val away: Boolean = false,
    val cash: Int = Game.START_CASH,
    val pos: Int = 0,
    val forward: Boolean = true,
    /** Lépések a zászló legutóbbi pénze óta. */
    val steps: Int = 0,
    val cards: List<Card> = emptyList(),
    val mission: Mission? = null,
    val missionDone: Boolean = false,
    val quests: List<Quest> = emptyList(),
    val loan: Boolean = false,
    val loanUsed: Boolean = false,
    val out: Boolean = false,
    /** Szomszédünnep: ennyi következő bérleti díj ingyenes. */
    val freeRents: Int = 0,
    /** A következő beszedett díj szorzója százalékban. */
    val boost: Int = 100,
    val bonuses: List<Int> = emptyList(),
    val hadBonuses: List<Int> = emptyList(),
    val doubles: Int = 0,
    val produced: Int = 0,
    val guests: List<String> = emptyList(),
    val wasLow: Boolean = false
)

@Serializable
data class Lot(val owner: String? = null, val building: Building? = null, val boughtTurn: Int = -1)

@Serializable
data class Effect(
    val news: News? = null, val lot: Int = -1, val percent: Int = 100,
    val left: Int, val exempt: List<String> = emptyList()
)

@Serializable
data class Debt(val from: String, val to: String?, val amount: Int)

@Serializable
data class Auction(
    val lot: Int, val seller: String?, val bidders: List<String>, val min: Int,
    val bids: Map<String, Int> = emptyMap(), val again: Boolean = false
)

@Serializable
data class Sale(val lot: Int, val seller: String?, val winner: String, val price: Int, val old: Lot)

/**
 * A teljes játékállás. Minden lépés új állást ad vissza; a szabálytalan lépés
 * változatlanul hagyja, így két egyszerre koppintó telefon sem ronthatja el.
 */
@Serializable
data class Game(
    val players: List<Player> = emptyList(),
    val settings: Settings = Settings(),
    val lots: List<Lot> = List(20) { Lot() },
    val phase: Phase = Phase.LOBBY,
    val turn: Int = 0,
    val turnNo: Int = 0,
    val round: Int = 1,
    val dice: List<Int> = emptyList(),
    val built: Boolean = false,
    val effects: List<Effect> = emptyList(),
    val debts: List<Debt> = emptyList(),
    val rent: Debt? = null,
    val auction: Auction? = null,
    val sale: Sale? = null,
    val quests: List<Quest> = emptyList(),
    val newsDeck: List<News> = emptyList(),
    val cardDeck: List<Card> = emptyList(),
    val lastNews: News? = null,
    val log: List<String> = emptyList()
) {
    val current: Player get() = players[turn]
    val alive: List<Player> get() = players.filter { !it.out }
    val era: Int get() = when {
        round * 10 <= settings.rounds * 3 -> 1
        round * 10 <= settings.rounds * 7 -> 2
        else -> 3
    }
    val openQuests: List<Quest> get() = quests.take(3)

    fun player(id: String): Player? = players.find { it.id == id }
    fun lotsOf(id: String): List<Int> = lots.indices.filter { lots[it].owner == id }
    fun inQuarter(id: String, quarter: Quarter): Int = lotsOf(id).count { Board.lots[it].quarter == quarter }

    /** Akire a játék éppen vár. */
    val actors: List<String> get() = when (phase) {
        Phase.LOBBY, Phase.OVER -> emptyList()
        Phase.AUCTION -> auction?.let { a -> a.bidders.filter { it !in a.bids } }.orEmpty()
        Phase.DEBT -> listOfNotNull(debts.firstOrNull()?.from)
        else -> listOf(current.id)
    }

    // ---- Indulás ----

    fun start(rnd: Random): Game {
        if (phase != Phase.LOBBY || players.size !in 2..MAX_PLAYERS) return this
        val missions = Mission.entries.shuffled(rnd)
        return copy(
            players = players.shuffled(rnd).mapIndexed { i, p -> p.copy(mission = missions[i]) },
            quests = Quest.entries.shuffled(rnd),
            phase = Phase.ROLL
        ).say("Kezdődik a játék, ${settings.rounds} kör vár rátok!")
    }

    // ---- Dobás és lépés ----

    fun roll(id: String, rnd: Random): Game {
        if (!mine(id, Phase.ROLL)) return this
        return thrown(rnd)
    }

    private fun thrown(rnd: Random): Game {
        val d = List(2) { rnd.nextInt(1, 7) }
        val p = current
        val g = copy(dice = d, phase = Phase.DICE)
            .change(p.id) { if (d[0] == d[1]) it.copy(doubles = it.doubles + 1) else it }
            .say("${p.name} dobása: ${d[0]} + ${d[1]}")
            .checked()
        // Csak akkor állunk meg, ha módosítani is tudna rajta
        return if (Card.DUCKING in p.cards || Board.MATE in p.bonuses) g else g.move(p.id, 0, rnd)
    }

    /** Lépés a dobással; delta: a Kacsázás lap (-1, 0, +1). */
    fun move(id: String, delta: Int, rnd: Random): Game {
        if (!mine(id, Phase.DICE) || delta !in -1..1) return this
        if (delta != 0 && Card.DUCKING !in current.cards) return this
        val g = if (delta == 0) this else spend(id, Card.DUCKING)
        return g.walked(id, dice.sum() + delta).land(rnd)
    }

    fun reroll(id: String, rnd: Random): Game {
        if (!mine(id, Phase.DICE) || Board.MATE !in current.bonuses) return this
        return change(id) { it.copy(bonuses = it.bonuses - Board.MATE) }.thrown(rnd)
    }

    private fun walked(id: String, count: Int): Game {
        var g = this
        repeat(count) {
            g = g.change(id) { p ->
                val size = Board.fields.size
                val pos = (p.pos + (if (p.forward) 1 else size - 1)) % size
                val steps = p.steps + 1
                if (pos == 0 && steps >= FLAG_STEPS) p.copy(pos = pos, steps = 0, cash = p.cash + FLAG_PRIZE)
                else p.copy(pos = pos, steps = steps)
            }
        }
        val gain = g.player(id)!!.cash - player(id)!!.cash
        return if (gain > 0) g.say("${player(id)!!.name} áthaladt a zászlón: +$gain millió") else g
    }

    private fun land(rnd: Random): Game {
        val p = current
        val field = Board.fields[p.pos]
        if (field.lot >= 0) return landOnLot(field.lot)
        return when (field.special!!) {
            Special.FLAG -> copy(phase = Phase.BUILD)
            Special.TARGET -> copy(phase = Phase.DUEL)
            Special.TURN -> copy(phase = Phase.TURN)
            Special.HALL -> if (hallLots(p.id).isEmpty()) copy(phase = Phase.BUILD) else copy(phase = Phase.HALL)
            Special.HEART -> change(p.id) { it.copy(freeRents = it.freeRents + 1) }
                .copy(phase = Phase.BUILD).say("Szomszédünnep! ${p.name} következő bérleti díja ingyenes.")
            Special.CARD -> {
                val deck = cardDeck.ifEmpty { Card.entries.shuffled(rnd) }
                change(p.id) { it.copy(cards = it.cards + deck.first()) }
                    .copy(cardDeck = deck.drop(1), phase = Phase.BUILD).say("${p.name} zsebkártyát húzott.")
            }
            Special.NEWS -> {
                val deck = newsDeck.ifEmpty { News.entries.shuffled(rnd) }
                copy(newsDeck = deck.drop(1), lastNews = deck.first(), phase = Phase.BUILD).news(deck.first())
            }
        }
    }

    private fun landOnLot(lot: Int): Game {
        val p = current
        val owner = lots[lot].owner?.let { player(it) }
        if (owner == null) return copy(phase = Phase.BUY)
        if (owner.id == p.id) return copy(phase = Phase.BUILD)
        val amount = rentOf(lot)
        if (amount == 0) return copy(phase = Phase.BUILD).say("${p.name} most ingyen szállt meg itt: ${Board.lots[lot].name}")
        if (p.freeRents > 0) {
            return change(p.id) { it.copy(freeRents = it.freeRents - 1) }.copy(phase = Phase.BUILD)
                .say("Szomszédünnep: ${p.name} nem fizet bérleti díjat.")
        }
        val g = copy(rent = Debt(p.id, owner.id, amount), phase = Phase.RENT)
        return if (Card.NOT_HOME in p.cards || Board.REKA in p.bonuses) g else g.payRent(p.id)
    }

    // ---- Bérleti díj ----

    fun rentOf(lot: Int): Int {
        val state = lots[lot]
        val owner = state.owner?.let { player(it) } ?: return 0
        val info = Board.lots[lot]
        val building = state.building
        var percent = building?.rent ?: 10
        if (building?.isShop == true) percent += 5 * lotsOf(owner.id).count { it != lot && lots[it].building?.isShop == true }
        var value = info.price * percent / 100.0
        if (era == 3) value *= 1.5
        effects.forEach { e ->
            if (owner.id in e.exempt) return@forEach
            when {
                e.lot == lot -> value *= e.percent / 100.0
                e.news == News.LANGOS && info.quarter == Quarter.MARKET -> value *= 2
                e.news == News.DUCKS && info.quarter == Quarter.PARK -> value = 0.0
                e.news == News.STORM && building == Building.HOTEL -> value = 0.0
            }
        }
        return floor(value * owner.boost / 100.0 + 0.5 + 1e-9).toInt()
    }

    fun payRent(id: String): Game {
        val r = rent
        if (!mine(id, Phase.RENT) || r == null) return this
        return copy(rent = null, phase = Phase.BUILD)
            .change(r.to!!) { it.copy(boost = 100, guests = (it.guests + id).distinct()) }
            .say("${current.name} bérleti díja: ${r.amount} millió → ${player(r.to)!!.name}")
            .charge(r)
    }

    /** A „Nem vagyok itthon!” lappal vagy a Réka körtér bónuszával. */
    fun skipRent(id: String, withCard: Boolean): Game {
        if (!mine(id, Phase.RENT)) return this
        val g = when {
            withCard && Card.NOT_HOME in current.cards -> spend(id, Card.NOT_HOME)
            !withCard && Board.REKA in current.bonuses -> change(id) { it.copy(bonuses = it.bonuses - Board.REKA) }
            else -> return this
        }
        return g.copy(rent = null, phase = Phase.BUILD).say("${current.name} megúszta a bérleti díjat!")
    }

    // ---- Fizetés, adósság, csőd ----

    private fun charge(debt: Debt): Game = copy(debts = debts + debt).settled()

    /** Sorban kifizeti, amit lehet; akinek nincs elég pénze, arra vár a játék. */
    private fun settled(): Game {
        var g = this
        while (g.debts.isNotEmpty()) {
            val d = g.debts.first()
            val payer = g.player(d.from)!!
            if (payer.out) { g = g.copy(debts = g.debts.drop(1)); continue }
            if (payer.cash < d.amount) return if (g.canRaise(d.from) < d.amount) g.bankrupt(d) else g.copy(phase = Phase.DEBT)
            g = g.copy(debts = g.debts.drop(1)).change(d.from) { it.copy(cash = it.cash - d.amount) }
            if (d.to != null) g = g.change(d.to) { it.copy(cash = it.cash + d.amount) }
        }
        return (if (g.phase == Phase.DEBT) g.copy(phase = Phase.BUILD) else g).checked()
    }

    fun canRaise(id: String): Int {
        val p = player(id) ?: return 0
        val property = lotsOf(id).sumOf { l ->
            Board.lots[l].price / 2 + (lots[l].building?.let { half(l, it) } ?: 0)
        }
        return p.cash + property + if (p.loanUsed) 0 else LOAN
    }

    private fun half(lot: Int, b: Building) = percent(Board.lots[lot].price, b.cost) / 2

    private fun bankrupt(debt: Debt): Game {
        val p = player(debt.from)!!
        var g = change(p.id) { it.copy(cash = 0, out = true, cards = emptyList(), bonuses = emptyList(), loan = false) }
        if (debt.to != null) g = g.change(debt.to) { it.copy(cash = it.cash + p.cash) }
        g = g.copy(
            lots = g.lots.map { if (it.owner == p.id) Lot() else it },
            debts = g.debts.filter { it.from != p.id && it.to != p.id },
            sale = null
        ).say("${p.name} csődbe ment, mostantól városi ellenőr.")
        if (g.alive.size <= 1) return g.copy(phase = Phase.OVER, debts = emptyList())
        g = g.settled()
        return if (g.phase == Phase.BUILD && g.current.out) g.next() else g
    }

    private fun mayManage(id: String) =
        (phase == Phase.BUILD && current.id == id) || (phase == Phase.DEBT && debts.first().from == id)

    /** Lebontja az épületet, vagy ha már nincs, eladja a telket a banknak. */
    fun sell(id: String, lot: Int): Game {
        if (!mayManage(id) || lots.getOrNull(lot)?.owner != id) return this
        val building = lots[lot].building
        val gain = if (building != null) half(lot, building) else Board.lots[lot].price / 2
        val what = building?.title?.let { "$it, ${Board.lots[lot].name}" } ?: Board.lots[lot].name
        return with(lot, if (building != null) lots[lot].copy(building = null) else Lot())
            .change(id) { it.copy(cash = it.cash + gain) }
            .copy(sale = null)
            .say("${player(id)!!.name} eladta: $what (+$gain millió)").after()
    }

    fun takeLoan(id: String): Game {
        val p = player(id) ?: return this
        if (!mayManage(id) || p.loanUsed) return this
        return change(id) { it.copy(cash = it.cash + LOAN, loan = true, loanUsed = true) }
            .say("${p.name} kölcsönt kért: $LOAN millió").after()
    }

    fun repay(id: String): Game {
        val p = player(id) ?: return this
        if (!mine(id, Phase.BUILD) || !p.loan || p.cash < LOAN_BACK) return this
        return change(id) { it.copy(cash = it.cash - LOAN_BACK, loan = false) }.say("${p.name} visszafizette a kölcsönt.")
    }

    private fun after(): Game = if (phase == Phase.DEBT) settled() else checked()

    // ---- Vásárlás és licit ----

    fun buy(id: String): Game {
        val lot = Board.fields[current.pos].lot
        if (!mine(id, Phase.BUY) || current.cash < Board.lots[lot].price) return this
        return change(id) { it.copy(cash = it.cash - Board.lots[lot].price) }
            .gained(lot, id).copy(phase = Phase.BUILD)
            .say("${current.name} megvette: ${Board.lots[lot].name}").checked()
    }

    fun pass(id: String): Game =
        if (!mine(id, Phase.BUY)) this else auctioned(Board.fields[current.pos].lot, null)

    fun hallLots(id: String): List<Int> =
        lots.indices.filter { lots[it].owner == null || (lots[it].owner == id && lots[it].building == null) }

    fun hall(id: String, lot: Int?): Game = when {
        !mine(id, Phase.HALL) -> this
        lot == null -> copy(phase = Phase.BUILD)
        lot !in hallLots(id) -> this
        else -> auctioned(lot, lots[lot].owner)
    }

    private fun auctioned(lot: Int, seller: String?): Game = copy(
        auction = Auction(lot, seller, alive.map { it.id }.filter { it != seller }, (Board.lots[lot].price + 1) / 2),
        sale = null, phase = Phase.AUCTION
    ).say("Licit indul: ${Board.lots[lot].name}")

    /** 0: nem kéri. */
    fun bid(id: String, amount: Int, rnd: Random): Game {
        val a = auction
        val p = player(id)
        if (phase != Phase.AUCTION || a == null || p == null || id !in a.bidders || id in a.bids) return this
        if (amount != 0 && amount !in a.min..p.cash) return this
        val bids = a.bids + (id to amount)
        if (bids.size < a.bidders.size) return copy(auction = a.copy(bids = bids))
        val top = bids.values.max()
        val g = copy(auction = null, phase = Phase.BUILD)
        if (top == 0) {
            // Ha az újralicitnél mindenki visszalépne, a korábbi egyenlő ajánlat dönt
            return if (a.again) g.sold(a, a.bidders.random(rnd), a.min)
            else g.say("Senki sem kérte: ${Board.lots[a.lot].name}")
        }
        val best = bids.filterValues { it == top }.keys.toList()
        if (best.size > 1 && !a.again) {
            return copy(auction = Auction(a.lot, a.seller, best, top, again = true)).say("Egyenlő ajánlatok, újra licitáltok!")
        }
        return g.sold(a, best.random(rnd), top)
    }

    private fun sold(a: Auction, winner: String, price: Int): Game {
        var g = change(winner) { it.copy(cash = it.cash - price) }
        if (a.seller != null) g = g.change(a.seller) { it.copy(cash = it.cash + price) }
        return g.gained(a.lot, winner).copy(sale = Sale(a.lot, a.seller, winner, price, lots[a.lot]))
            .say("${player(winner)!!.name} nyerte a licitet: ${Board.lots[a.lot].name}, $price millió").checked()
    }

    /** Jobb ajánlat: a kör végéig bárki újraindíthatja az utolsó licitet, ha a pénz visszaadható. */
    fun canRebid(id: String): Boolean {
        val s = sale ?: return false
        return phase == Phase.BUILD && player(id)?.let { !it.out && Card.REBID in it.cards } == true &&
            lots[s.lot].owner == s.winner && lots[s.lot].building == null &&
            (s.seller == null || player(s.seller)!!.cash >= s.price)
    }

    fun rebid(id: String): Game {
        val s = sale ?: return this
        if (!canRebid(id)) return this
        var g = spend(id, Card.REBID).change(s.winner) { it.copy(cash = it.cash + s.price) }
        if (s.seller != null) g = g.change(s.seller) { it.copy(cash = it.cash - s.price) }
        return g.with(s.lot, s.old).say("${player(id)!!.name}: Jobb ajánlat!").auctioned(s.lot, s.seller)
    }

    private fun gained(lot: Int, id: String): Game = with(lot, Lot(id, boughtTurn = turnNo)).change(id) {
        if (Board.lots[lot].family && lot !in it.hadBonuses) {
            it.copy(bonuses = it.bonuses + lot, hadBonuses = it.hadBonuses + lot)
        } else it
    }

    // ---- Különleges mezők ----

    fun turnAround(id: String, reverse: Boolean): Game {
        if (!mine(id, Phase.TURN)) return this
        val g = copy(phase = Phase.BUILD)
        return if (!reverse) g else g.change(id) { it.copy(forward = !it.forward) }.say("${current.name} megfordult.")
    }

    fun duel(id: String, rival: String, rnd: Random): Game {
        if (!mine(id, Phase.DUEL) || rival == id || alive.none { it.id == rival }) return this
        var a: Int
        var b: Int
        do {
            a = rnd.nextInt(1, 7) + rnd.nextInt(1, 7)
            b = rnd.nextInt(1, 7) + rnd.nextInt(1, 7)
        } while (a == b)
        val (winner, loser) = if (a > b) id to rival else rival to id
        return copy(phase = Phase.BUILD)
            .say("Kockapárbaj: ${current.name} $a – ${player(rival)!!.name} $b")
            .charge(Debt(loser, winner, DUEL_STAKE))
    }

    private fun news(n: News): Game {
        val g = say("${n.title} ${n.text}")
        fun hurt(test: (Player) -> Boolean) = alive.filter { Card.IN_LAW in it.cards && test(it) }.map { it.id }
        fun Game.lasting(exempt: List<String> = emptyList()): Game =
            exempt.fold(copy(effects = effects + Effect(news = n, left = players.size, exempt = exempt))) { x, id -> x.spend(id, Card.IN_LAW) }
        fun Player.buildings() = lotsOf(id).mapNotNull { lots[it].building }
        return when (n) {
            News.LANGOS, News.BUILDERS -> g.lasting()
            News.DUCKS -> g.lasting(hurt { inQuarter(it.id, Quarter.PARK) > 0 })
            News.STORM -> g.lasting(hurt { Building.HOTEL in it.buildings() })
            News.NIGHT -> alive.fold(g) { x, p -> x.produce(p.id) }.checked()
            News.GIFT -> {
                val poor = alive.minBy { wealth(it.id) }
                g.change(poor.id) { it.copy(cash = it.cash + 30) }.say("Az ajándékot kapja: ${poor.name}").checked()
            }
            News.PIPE -> {
                val safe = hurt { it.buildings().isNotEmpty() }
                val bills = alive.filter { it.id !in safe && it.buildings().isNotEmpty() }
                    .map { Debt(it.id, null, it.buildings().size * 2) }
                safe.fold(g) { x, id -> x.spend(id, Card.IN_LAW) }.copy(debts = debts + bills).settled()
            }
            News.PARADE -> alive.fold(g) { x, p -> x.walked(p.id, 3) }.checked()
        }
    }

    // ---- Zsebkártyák és bónuszok ----

    fun boost(id: String, withCard: Boolean): Game {
        if (current.id != id || phase !in listOf(Phase.ROLL, Phase.BUILD) || current.boost != 100) return this
        return when {
            withCard && Card.BOOST in current.cards -> spend(id, Card.BOOST).change(id) { it.copy(boost = 150) }
            !withCard && Board.NIKI in current.bonuses ->
                change(id) { it.copy(boost = 200, bonuses = it.bonuses - Board.NIKI) }
            else -> this
        }
    }

    fun taxi(id: String, lot: Int): Game {
        if (current.id != id || phase !in listOf(Phase.ROLL, Phase.BUILD)) return this
        if (Card.TAXI !in current.cards || lots.getOrNull(lot)?.owner != id) return this
        return spend(id, Card.TAXI).change(id) { it.copy(pos = Board.fieldOf(lot)) }
            .say("${current.name} taxival ide ment: ${Board.lots[lot].name}")
    }

    fun motherInLaw(id: String, rival: String, lot: Int): Game {
        if (!mine(id, Phase.BUILD) || Card.MOTHER_IN_LAW !in current.cards || rival == id) return this
        if (alive.none { it.id == rival } || lots.getOrNull(lot)?.let { it.owner == id && it.building == Building.HOTEL } != true) return this
        val amount = rentOf(lot)
        if (amount == 0) return this
        return spend(id, Card.MOTHER_IN_LAW)
            .change(id) { it.copy(boost = 100, guests = (it.guests + rival).distinct()) }
            .say("Anyós érkezik! ${player(rival)!!.name} fizet: $amount millió").charge(Debt(rival, id, amount))
    }

    // ---- Építkezés ----

    fun canBuild(id: String, lot: Int, b: Building): Boolean {
        val state = lots.getOrNull(lot) ?: return false
        val same = inQuarter(id, Board.lots[lot].quarter)
        return mine(id, Phase.BUILD) && !built && state.owner == id && state.boughtTurn != turnNo &&
            b.follows(state.building) &&
            (b != Building.FACTORY || era >= 2) &&
            (b.level != 2 || (era >= 2 && same >= 2)) &&
            (b != Building.TOWER || (era == 3 && same >= 3 && lotsOf(id).none { lots[it].building == Building.TOWER }))
    }

    fun canHalve(id: String, b: Building): Boolean = player(id)?.let {
        (b == Building.SHOP && Board.MARCI in it.bonuses) || Card.LADDER in it.cards
    } == true

    fun costOf(lot: Int, b: Building, halved: Boolean): Int {
        var value = Board.lots[lot].price * b.cost / 100.0
        if (effects.any { it.news == News.BUILDERS }) value *= 0.8
        if (halved) value /= 2
        return floor(value + 0.5 + 1e-9).toInt()
    }

    fun build(id: String, lot: Int, b: Building, halved: Boolean = false): Game {
        if (!canBuild(id, lot, b) || (halved && !canHalve(id, b))) return this
        val cost = costOf(lot, b, halved)
        if (current.cash < cost) return this
        val g = when {
            !halved -> this
            b == Building.SHOP && Board.MARCI in current.bonuses -> change(id) { it.copy(bonuses = it.bonuses - Board.MARCI) }
            else -> spend(id, Card.LADDER)
        }
        return g.with(lot, lots[lot].copy(building = b)).change(id) { it.copy(cash = it.cash - cost) }
            .copy(built = true).say("${current.name} épített: ${b.title}, ${Board.lots[lot].name}").checked()
    }

    // ---- Kör vége ----

    fun endTurn(id: String): Game = if (mine(id, Phase.BUILD)) next() else this

    /** A csődbe ment játékos ellenőrként ±25%-kal módosítja egy telek díját. */
    fun inspect(id: String, lot: Int, raise: Boolean): Game {
        if (!mine(id, Phase.INSPECT) || lots.getOrNull(lot)?.owner == null) return this
        val g = say("Városi ellenőr: ${Board.lots[lot].name}, ${if (raise) "+" else "–"}25% bérleti díj")
        return g.copy(effects = g.effects + Effect(lot = lot, percent = if (raise) 125 else 75, left = players.size)).next()
    }

    private fun next(): Game {
        val following = (turn + 1) % players.size
        val g = copy(
            turn = following, turnNo = turnNo + 1, round = if (following == 0) round + 1 else round,
            built = false, sale = null, lastNews = null, dice = emptyList(),
            effects = effects.map { it.copy(left = it.left - 1) }.filter { it.left > 0 }
        )
        if (g.round > settings.rounds) return g.copy(round = settings.rounds, phase = Phase.OVER).say("Vége a játéknak!")
        val before = if (g.era != era) g.say(if (g.era == 2) "Fellendülés: jöhetnek a gyárak és a szállodák!" else "Nagy hajrá: minden bérleti díj 50%-kal nő!") else g
        if (g.current.out) {
            return if (g.lots.any { it.owner != null }) before.copy(phase = Phase.INSPECT) else before.next()
        }
        return before.copy(phase = Phase.ROLL).change(g.current.id) { it.copy(guests = emptyList()) }.produce(g.current.id).checked()
    }

    private fun produce(id: String): Game {
        val sum = lotsOf(id).sumOf { percent(Board.lots[it].price, lots[it].building?.yield ?: 0) }
        return if (sum == 0) this
        else change(id) { it.copy(cash = it.cash + sum, produced = it.produced + sum) }.say("${player(id)!!.name} gyárai termeltek: +$sum millió")
    }

    // ---- Küldetések és pontok ----

    private fun achieved(p: Player): Boolean {
        val mine = lotsOf(p.id)
        fun second(l: Int) = (lots[l].building?.level ?: 0) >= 2
        return when (p.mission) {
            null -> false
            Mission.QUARTER -> Quarter.entries.any { q -> mine.count { Board.lots[it].quarter == q && lots[it].building != null } >= 4 }
            Mission.WORLD -> Quarter.entries.all { q -> mine.any { Board.lots[it].quarter == q && second(it) } }
            Mission.HOTELS -> mine.count { lots[it].building == Building.HOTEL } >= 3
            Mission.SHOPS -> mine.count { lots[it].building?.isShop == true } >= 5
            Mission.FACTORY -> p.produced >= 150
            Mission.FAMILY -> mine.count { Board.lots[it].family && second(it) } >= 2
            Mission.TOWER -> p.cash >= 200 && mine.any { lots[it].building == Building.TOWER }
        }
    }

    /** Minden pénzmozgás után: teljesült-e valami. A nagy küldetés titok, ezért nem kerül a naplóba. */
    private fun checked(): Game {
        var g = this
        alive.forEach { p ->
            if (p.cash < 20 && !p.wasLow) g = g.change(p.id) { it.copy(wasLow = true) }
            if (!p.missionDone && achieved(p)) g = g.change(p.id) { it.copy(missionDone = true) }
        }
        // A soron lévő az első, így egyszerre teljesítésnél övé a jutalom
        val order = players.indices.map { players[(turn + it) % players.size].id }
        for (id in order) for (q in g.openQuests) {
            val p = g.player(id)!!
            val done = !p.out && when (q) {
                Quest.DOUBLES -> p.doubles >= 3
                Quest.GUESTS -> p.guests.size >= 2
                Quest.DUCKS -> g.inQuarter(id, Quarter.PARK) >= 3
                Quest.COMEBACK -> p.wasLow && p.cash > 300
            }
            if (done) g = g.change(id) { it.copy(cash = it.cash + q.prize, quests = it.quests + q) }
                .copy(quests = g.quests - q).say("${p.name} teljesítette: ${q.title} (+${q.prize} millió)")
        }
        return g
    }

    fun wealth(id: String): Int = player(id)!!.let { it.cash - if (it.loan) LOAN_BACK else 0 } + lotsOf(id).sumOf { Board.lots[it].price }

    fun points(id: String): Int {
        val p = player(id) ?: return 0
        if (p.out) return 0
        val mine = lotsOf(id)
        return wealth(id).coerceAtLeast(0) / 50 +
            mine.sumOf { when (lots[it].building?.level) { 1 -> 1; 2 -> 3; 3 -> 6; else -> 0 }.toInt() } +
            Quarter.entries.sumOf { when (inQuarter(id, it)) { 3 -> 2; 4 -> 4; 5 -> 7; else -> 0 }.toInt() } +
            mine.count { Board.lots[it].family } + p.quests.size * 2 + if (p.missionDone) 10 else 0
    }

    val ranking: List<Player> get() =
        players.sortedWith(compareBy<Player> { it.out }.thenByDescending { points(it.id) }.thenByDescending { it.cash })

    // ---- Segédek ----

    private fun mine(id: String, wanted: Phase) = phase == wanted && current.id == id
    private fun change(id: String, f: (Player) -> Player) = copy(players = players.map { if (it.id == id) f(it) else it })
    private fun spend(id: String, card: Card) =
        change(id) { it.copy(cards = it.cards - card) }.say("${player(id)!!.name} kijátszotta: ${card.title}")
    private fun with(lot: Int, state: Lot) = copy(lots = lots.mapIndexed { i, l -> if (i == lot) state else l })
    private fun say(text: String) = copy(log = (log + text).takeLast(40))

    companion object {
        const val MAX_PLAYERS = 6
        const val START_CASH = 500
        const val FLAG_PRIZE = 40
        const val FLAG_STEPS = 20
        const val DUEL_STAKE = 20
        const val LOAN = 100
        const val LOAN_BACK = 120

        fun percent(price: Int, percent: Int): Int = (price * percent + 50) / 100
    }
}
