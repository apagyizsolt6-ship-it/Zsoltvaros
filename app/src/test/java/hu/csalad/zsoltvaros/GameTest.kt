package hu.csalad.zsoltvaros

import hu.csalad.zsoltvaros.game.*
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class GameTest {
    private val rnd = Random(7)
    private fun game(vararg players: Player, phase: Phase = Phase.BUILD, round: Int = 1) =
        Game(players = players.toList(), phase = phase, round = round, quests = Quest.entries)
    private fun Game.owns(lot: Int, id: String, b: Building? = null) =
        copy(lots = lots.mapIndexed { i, l -> if (i == lot) Lot(id, b) else l })
    private val a = Player("a", "Anna")
    private val b = Player("b", "Béla")

    @Test fun boardMatchesRulebook() {
        assertEquals(34, Board.fields.size)
        assertEquals((0..19).toList(), Board.fields.map { it.lot }.filter { it >= 0 })
        assertEquals(listOf(Special.FLAG, Special.TARGET, Special.HEART, Special.HALL), listOf(0, 7, 17, 24).map { Board.fields[it].special })
        assertEquals(Board.lots.map { it.price }.sorted(), Board.lots.map { it.price })
        assertEquals(4, Board.fields.count { it.special == Special.NEWS })
        assertEquals(4, Board.fields.count { it.special == Special.CARD })
        assertEquals(2, Board.fields.count { it.special == Special.TURN })
    }

    @Test fun rents() {
        val g = game(a, b)
        assertEquals(10, g.owns(19, "a").rentOf(19))
        assertEquals(70, g.owns(19, "a", Building.HOTEL).rentOf(19))
        assertEquals(8, g.owns(4, "a", Building.HOUSE).rentOf(4))
        assertEquals(40, g.owns(19, "a", Building.SHOP).owns(0, "a", Building.MALL).rentOf(19))
        assertEquals(150, g.copy(round = 29).owns(19, "a", Building.TOWER).rentOf(19))
    }

    @Test fun flagPaysOnlyAfterTwentySteps() {
        val near = game(a.copy(pos = 33, steps = 33), b, phase = Phase.DICE).copy(dice = listOf(1, 2))
        assertEquals(540, near.move("a", 0, rnd).player("a")!!.cash)
        val short = game(a.copy(pos = 33, steps = 5), b, phase = Phase.DICE).copy(dice = listOf(1, 2))
        assertEquals(500, short.move("a", 0, rnd).player("a")!!.cash)
    }

    @Test fun auctionTieIsRepeated() {
        var g = game(a, b, phase = Phase.BUY).let { it.copy(players = listOf(a.copy(pos = 1), b)) }.pass("a")
        g = g.bid("a", 9, rnd)
        assertEquals("a fél ár alatti ajánlat nem számít", 2, g.actors.size)
        g = g.bid("a", 15, rnd).bid("b", 15, rnd)
        assertTrue(g.auction!!.again)
        g = g.bid("a", 15, rnd).bid("b", 18, rnd)
        assertEquals("b", g.lots[0].owner)
        assertEquals(482, g.player("b")!!.cash)
    }

    @Test fun rebidGivesMoneyBack() {
        var g = game(a.copy(pos = 1, cards = listOf(Card.REBID)), b, phase = Phase.BUY).pass("a").bid("a", 0, rnd).bid("b", 12, rnd)
        g = g.rebid("a")
        assertEquals(500, g.player("b")!!.cash)
        assertNull(g.lots[0].owner)
        assertEquals(Phase.AUCTION, g.phase)
    }

    @Test fun buildingOrder() {
        val g = game(a, b).owns(19, "a")
        assertTrue(g.canBuild("a", 19, Building.HOUSE))
        assertFalse(g.canBuild("a", 19, Building.FACTORY))
        assertFalse(g.canBuild("a", 19, Building.HOTEL))
        val boom = g.copy(round = 13)
        assertTrue(boom.canBuild("a", 19, Building.FACTORY))
        assertFalse(boom.owns(19, "a", Building.HOUSE).canBuild("a", 19, Building.HOTEL))
        assertTrue(boom.owns(19, "a", Building.HOUSE).owns(18, "a").canBuild("a", 19, Building.HOTEL))
        val rush = g.copy(round = 29).owns(19, "a", Building.HOTEL).owns(18, "a")
        assertFalse(rush.canBuild("a", 19, Building.TOWER))
        assertTrue(rush.owns(17, "a").canBuild("a", 19, Building.TOWER))
        val done = g.build("a", 19, Building.HOUSE)
        assertEquals(450, done.player("a")!!.cash)
        assertFalse(done.owns(18, "a").canBuild("a", 18, Building.HOUSE))
    }

    @Test fun debtThenLoanThenBankruptcy() {
        val pos = Board.fieldOf(19) - 3
        val base = game(a.copy(pos = pos, cash = 5), b, phase = Phase.DICE).copy(dice = listOf(1, 2)).owns(19, "b", Building.HOTEL)
        val owing = base.move("a", 0, rnd)
        assertEquals(Phase.DEBT, owing.phase)
        val paid = owing.takeLoan("a")
        assertEquals(35, paid.player("a")!!.cash)
        assertEquals(570, paid.player("b")!!.cash)
        val broke = base.copy(players = listOf(base.players[0].copy(loanUsed = true), b)).move("a", 0, rnd)
        assertEquals(Phase.OVER, broke.phase)
        assertEquals(505, broke.player("b")!!.cash)
        assertEquals("b", broke.ranking.first().id)
    }

    @Test fun pointsFollowRulebook() {
        val g = game(a.copy(missionDone = true, quests = listOf(Quest.DUCKS)), b)
            .owns(17, "a", Building.HOUSE).owns(18, "a", Building.HOTEL).owns(19, "a", Building.TOWER)
        // (500 + 275) / 50 = 15, épületek 10, negyed 2, családi 1, kis küldetés 2, titkos 10
        assertEquals(40, g.points("a"))
    }

    @Test fun strangersCannotMove() {
        val g = game(a, b, phase = Phase.ROLL)
        assertSame(g, g.roll("b", rnd))
        assertSame(g, g.endTurn("a"))
    }

    /** Teljes játszmák gépekkel: sosem akad el, nem lesz negatív pénz; a mérések a naplóba kerülnek. */
    @Test fun fullGames() {
        for (size in 2..6) {
            var spread = 0; var bust = 0; var missions = 0; var over = 0; var top = 0; var unsold = 0
            val done = mutableMapOf<Mission, Int>(); val dealt = mutableMapOf<Mission, Int>()
            val games = 300
            repeat(games) { seed ->
                val r = Random(seed * 31 + size)
                var g = Game(players = List(size) { Player("p$it", "Gép $it", bot = BotLevel.entries[(it + seed) % 3]) }).start(r)
                var steps = 0
                while (g.phase != Phase.OVER) {
                    val id = g.actors.first()
                    val next = Bot.act(g, id, g.player(id)!!.bot!!, r)
                    assertNotEquals("Elakadt: ${g.phase}", g, next)
                    g = next
                    assertTrue(g.players.all { it.cash >= 0 })
                    assertTrue(g.lots.all { l -> l.owner == null || !g.player(l.owner!!)!!.out })
                    assertTrue("Túl hosszú", ++steps < 20_000)
                }
                val pts = g.ranking.map { g.points(it.id) }
                spread += pts[0] - pts[1]; top += pts[0]
                bust += g.players.count { it.out }; if (g.alive.size == 1) over++
                unsold += g.lots.count { it.owner == null }
                g.players.forEach { p -> dealt.merge(p.mission!!, 1, Int::plus); if (p.missionDone) { missions++; done.merge(p.mission!!, 1, Int::plus) } }
            }
            println("$size játékos: győztes ${top / games} pont, előnye ${spread / games}, csőd ${"%.2f".format(bust / games.toDouble())}, idő előtti vég ${over * 100 / games}%, eladatlan ${unsold / games}, küldetés ${missions * 100 / (games * size)}% " +
                Mission.entries.joinToString { "${it.title} ${(done[it] ?: 0) * 100 / (dealt[it] ?: 1)}%" })
        }
    }
}
