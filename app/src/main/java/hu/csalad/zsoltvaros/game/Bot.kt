package hu.csalad.zsoltvaros.game

import kotlin.random.Random

/** Egyetlen lépés a gépi játékos helyett. Csak azt nézi, amit egy ember is látna. */
object Bot {
    fun act(g: Game, id: String, level: BotLevel, rnd: Random): Game {
        val p = g.player(id) ?: return g
        if (id !in g.actors) return g
        val reserve = when (level) { BotLevel.EASY -> 150; BotLevel.MEDIUM -> 90; BotLevel.HARD -> 50 }
        val rivals = g.alive.filter { it.id != id }
        return when (g.phase) {
            Phase.LOBBY, Phase.OVER -> g
            Phase.ROLL -> g.roll(id, rnd)
            Phase.DICE -> dice(g, p, level, rnd)
            Phase.BUY -> {
                val lot = Board.fields[p.pos].lot
                val wants = p.cash - Board.lots[lot].price >= reserve && (level != BotLevel.EASY || rnd.nextInt(4) > 0)
                if (wants) g.buy(id) else g.pass(id)
            }
            Phase.AUCTION -> bid(g, p, level, reserve, rnd)
            Phase.TURN -> g.turnAround(id, level != BotLevel.EASY && danger(g, p, !p.forward) + 1 < danger(g, p, p.forward))
            Phase.DUEL -> g.duel(id, (if (level == BotLevel.EASY) rivals.random(rnd) else rivals.maxBy { g.points(it.id) }).id, rnd)
            Phase.HALL -> g.hall(id, g.hallLots(id).filter { g.lots[it].owner == null && Board.lots[it].price <= p.cash - reserve }.maxOrNull())
            Phase.RENT -> {
                val big = level == BotLevel.EASY || g.rent!!.amount >= 15 || g.rent.amount > p.cash
                when {
                    big && Card.NOT_HOME in p.cards -> g.skipRent(id, true)
                    big && Board.REKA in p.bonuses -> g.skipRent(id, false)
                    else -> g.payRent(id)
                }
            }
            Phase.DEBT -> raise(g, p)
            Phase.BUILD -> build(g, p, level, reserve)
            Phase.INSPECT -> {
                val owned = g.lots.indices.filter { g.lots[it].owner != null }
                val leader = g.ranking.first().id
                val lot = owned.filter { g.lots[it].owner == leader }.maxByOrNull { g.rentOf(it) }
                if (lot != null) g.inspect(id, lot, false) else g.inspect(id, owned.random(rnd), true)
            }
        }
    }

    /** Átlagosan várható bérleti díj a következő dobásnál. */
    private fun danger(g: Game, p: Player, forward: Boolean): Double = (2..12).sumOf { rentAt(g, p, it, forward) * (6 - kotlin.math.abs(7 - it)) / 36.0 }

    private fun rentAt(g: Game, p: Player, steps: Int, forward: Boolean): Int {
        val size = Board.fields.size
        val lot = Board.fields[(p.pos + (if (forward) steps else size - steps)) % size].lot
        return if (lot >= 0 && g.lots[lot].owner != p.id) g.rentOf(lot) else 0
    }

    private fun dice(g: Game, p: Player, level: BotLevel, rnd: Random): Game {
        val sum = g.dice.sum()
        val now = rentAt(g, p, sum, p.forward)
        if (level != BotLevel.EASY && now >= 20) {
            if (Card.DUCKING in p.cards) {
                val best = listOf(-1, 1).minBy { rentAt(g, p, sum + it, p.forward) }
                if (rentAt(g, p, sum + best, p.forward) < now) return g.move(p.id, best, rnd)
            }
            if (Board.MATE in p.bonuses) return g.reroll(p.id, rnd)
        }
        return g.move(p.id, 0, rnd)
    }

    private fun bid(g: Game, p: Player, level: BotLevel, reserve: Int, rnd: Random): Game {
        val a = g.auction!!
        val info = Board.lots[a.lot]
        val worth = info.price * when (level) {
            BotLevel.EASY -> rnd.nextInt(45, 80)
            BotLevel.MEDIUM -> rnd.nextInt(60, 100)
            BotLevel.HARD -> rnd.nextInt(75, 110) + 15 * g.inQuarter(p.id, info.quarter)
        } / 100
        val offer = minOf(worth, p.cash - reserve / 2)
        return g.bid(p.id, if (offer >= a.min) offer else 0, rnd)
    }

    private fun raise(g: Game, p: Player): Game {
        if (!p.loanUsed) return g.takeLoan(p.id)
        // Előbb az üres telkek, aztán a legolcsóbb épületek
        val lot = g.lotsOf(p.id).minBy { (g.lots[it].building?.level ?: 0) * 1000 + Board.lots[it].price }
        return g.sell(p.id, lot)
    }

    private fun build(g: Game, p: Player, level: BotLevel, reserve: Int): Game {
        val id = p.id
        if (p.loan && p.cash >= Game.LOAN_BACK + reserve) return g.repay(id)
        if (p.boost == 100 && g.lotsOf(id).any { g.lots[it].building != null }) {
            if (Card.BOOST in p.cards) return g.boost(id, true)
            if (Board.NIKI in p.bonuses && g.era == 3) return g.boost(id, false)
        }
        val hotel = g.lotsOf(id).filter { g.lots[it].building == Building.HOTEL }.maxByOrNull { g.rentOf(it) }
        if (hotel != null && Card.MOTHER_IN_LAW in p.cards) {
            val next = g.motherInLaw(id, g.alive.filter { it.id != id }.maxBy { it.cash }.id, hotel)
            if (next != g) return next
        }
        val options = g.lotsOf(id).flatMap { lot -> Building.entries.filter { g.canBuild(id, lot, it) }.map { lot to it } }
            .map { (lot, b) -> Triple(lot, b, g.canHalve(id, b)) }
            .filter { (lot, b, half) -> p.cash - g.costOf(lot, b, half) >= reserve }
        val pick = if (level == BotLevel.EASY) options.minByOrNull { (lot, b, half) -> g.costOf(lot, b, half) }
        else options.maxByOrNull { (lot, b, _) -> score(g, p, lot, b, level) }
        return if (pick != null) g.build(id, pick.first, pick.second, pick.third) else g.endTurn(id)
    }

    private fun score(g: Game, p: Player, lot: Int, b: Building, level: BotLevel): Int {
        val base = Board.lots[lot].price * (b.rent + b.yield * 4) / 100 + b.level * 10
        if (level != BotLevel.HARD) return base
        // A nehéz gép a saját titkos küldetésére is épít
        val fits = when (p.mission) {
            Mission.HOTELS -> b == Building.HOUSE || b == Building.HOTEL
            Mission.SHOPS -> b.isShop
            Mission.FACTORY -> b.yield > 0
            Mission.TOWER -> b == Building.TOWER
            Mission.FAMILY -> Board.lots[lot].family
            Mission.QUARTER -> g.lots[lot].building == null
            Mission.WORLD -> b.level == 2 && g.lotsOf(p.id).none { Board.lots[it].quarter == Board.lots[lot].quarter && (g.lots[it].building?.level ?: 0) >= 2 }
            null -> false
        }
        return base + if (fits) 60 else 0
    }
}
