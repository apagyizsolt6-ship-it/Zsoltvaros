package hu.csalad.zsoltvaros.game

import kotlinx.serialization.Serializable

enum class Quarter(val title: String) {
    MARKET("Piac tér"), PARK("Ligetváros"), WORKS("Gyártelep"), HARBOR("Kikötő")
}

/** Az ár millió forint. */
data class LotInfo(val name: String, val price: Int, val quarter: Quarter, val family: Boolean)

enum class Special { FLAG, TARGET, HEART, HALL, NEWS, CARD, TURN }

/** Vagy telek (lot >= 0), vagy különleges mező. */
data class Field(val lot: Int, val special: Special?)

object Board {
    val lots: List<LotInfo> = listOf(
        "Lángos köz" to 20, "Savanyú sor" to 22, "Kosár utca" to 24, "Mézes udvar" to 26, "Marci utca" to 30,
        "Mókus sétány" to 35, "Pad utca" to 38, "Hinta köz" to 40, "Gesztenyés" to 42, "Réka körtér" to 45,
        "Csavar utca" to 50, "Kémény sor" to 54, "Gőz utca" to 58, "Fogaskerék köz" to 62, "Máté tér" to 65,
        "Horgony utca" to 75, "Sirály sor" to 80, "Kapitány köz" to 85, "Világítótorony tér" to 90, "Niki sétány" to 100
    ).mapIndexed { i, (name, price) -> LotInfo(name, price, Quarter.entries[i / 5], i % 5 == 4) }

    const val MARCI = 4
    const val REKA = 9
    const val MATE = 14
    const val NIKI = 19

    /** Az óramutató járása szerint a zászlótól: L telek, h hír, z zsebkártya, i irányváltó. */
    private const val PLAN = "FLLhLzLTLLLziLhLLSLLhLzLALLLhiLzLL"

    val fields: List<Field> = run {
        var lot = 0
        PLAN.map {
            when (it) {
                'L' -> Field(lot++, null)
                'h' -> Field(-1, Special.NEWS)
                'z' -> Field(-1, Special.CARD)
                'i' -> Field(-1, Special.TURN)
                'F' -> Field(-1, Special.FLAG)
                'T' -> Field(-1, Special.TARGET)
                'S' -> Field(-1, Special.HEART)
                else -> Field(-1, Special.HALL)
            }
        }
    }

    fun fieldOf(lot: Int): Int = fields.indexOfFirst { it.lot == lot }
}

/** Az ár és a díj a telek árának százaléka. */
@Serializable
enum class Building(val title: String, val level: Int, val cost: Int, val rent: Int) {
    HOUSE("Lakóház", 1, 50, 25),
    SHOP("Bolt", 1, 75, 35),
    FACTORY("Gyár", 1, 75, 20),
    HOTEL("Szálloda", 2, 150, 70),
    MALL("Áruház", 2, 125, 60),
    PLANT("Gyártelep", 2, 125, 35),
    TOWER("Csillagtorony", 3, 200, 100);

    val isShop get() = this == SHOP || this == MALL
    val yield get() = if (this == FACTORY) 10 else if (this == PLANT) 20 else 0

    /** Miből épülhet; null: üres telekre. */
    fun follows(old: Building?): Boolean = when (this) {
        HOUSE, SHOP, FACTORY -> old == null
        HOTEL -> old == HOUSE
        MALL -> old == SHOP
        PLANT -> old == FACTORY
        TOWER -> old?.level == 2
    }
}

@Serializable
enum class News(val title: String, val text: String) {
    LANGOS("Lángosfesztivál!", "A Piac téren egy körig dupla a bérleti díj."),
    DUCKS("Elszabadultak a kacsák!", "A Ligetvárosban egy körig nincs bérleti díj."),
    NIGHT("Éjszakai műszak", "Minden gyár és gyártelep azonnal termel egyet."),
    STORM("Vihar a kikötőben", "A szállodák egy körig nem szednek díjat."),
    PIPE("Csőtörés", "Mindenki fizet minden épülete után 2 milliót."),
    BUILDERS("Építők napja", "Egy körig 20%-kal olcsóbb építkezni."),
    GIFT("Polgármesteri ajándék", "A legszegényebb játékos 30 milliót kap."),
    PARADE("Nagy parádé", "Mindenki előrelép három mezőt, de az új mező nem lép életbe.")
}

@Serializable
enum class Card(val title: String, val text: String) {
    NOT_HOME("Nem vagyok itthon!", "Egy bérleti díjat nem fizetsz ki."),
    MOTHER_IN_LAW("Anyós érkezik", "Egy kiválasztott játékos kifizeti az egyik szállodád díját, bárhol is áll."),
    LADDER("Kölcsönkért létra", "Egy épületet féláron húzol fel."),
    DUCKING("Kacsázás", "A dobásodat eggyel növeled vagy csökkented."),
    REBID("Jobb ajánlat", "Egy éppen lezárt licitet újraindítasz."),
    IN_LAW("Sógor a hivatalban", "Egy rossz városi hír rád nem hat. Magától lép életbe."),
    TAXI("Taxi!", "Bármelyik saját telkedre átugrasz. A zászló pénze ilyenkor nem jár."),
    BOOST("Fizess, szomszéd!", "A következő bérleti díjad másfélszeres.")
}

@Serializable
enum class Mission(val title: String, val text: String) {
    QUARTER("Negyedkirály", "Egy negyedből 4 telek a tiéd, mindegyiken épülettel."),
    WORLD("Világjáró", "Mind a négy negyedben van egy második szintű épületed."),
    HOTELS("Szállodalánc", "3 szállodád van."),
    SHOPS("Boltos birodalom", "5 boltod vagy áruházad van."),
    FACTORY("Gyáriparos", "A gyáraid összesen 150 milliót termeltek."),
    FAMILY("Családfő", "2 családi utca a tiéd, mindkettőn második szintű épülettel."),
    TOWER("Toronyépítő", "Felépíted a Csillagtornyot, és marad 200 milliód.")
}

@Serializable
enum class Quest(val title: String, val text: String, val prize: Int) {
    DOUBLES("Szerencsés flótás", "Háromszor dobsz duplát.", 30),
    GUESTS("Vendégjárás", "Egy körön belül két játékos is fizet neked.", 40),
    DUCKS("Kacsabarát", "3 ligetvárosi telked van.", 40),
    COMEBACK("Talpra állás", "20 millió alól 300 millió fölé jutsz.", 60)
}
