package hu.csalad.zsoltvaros

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import hu.csalad.zsoltvaros.game.*
import hu.csalad.zsoltvaros.net.Room
import hu.csalad.zsoltvaros.ui.*
import java.io.File
import kotlin.random.Random
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Minden képernyőt megnyit és lerajzol egy átlagos telefon méretében. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi", application = Application::class)
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun picture(name: String, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { CityTheme { Backdrop(content) } }
        rule.mainClock.advanceTimeBy(3_000)
        val view = rule.activity.window.decorView
        rule.runOnUiThread {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File("build/reports/kepek").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    private val names = listOf("Zsolt", "Niki", "Máté", "Rozi (gép)")

    /** Gépekkel lejátszott valódi állás, amíg a feltétel nem teljesül. */
    private fun played(round: Int, until: (Game) -> Boolean): Game {
        for (seed in 1..60) {
            val r = Random(seed)
            var g = Game(players = names.mapIndexed { i, n -> Player("p$i", n, i, bot = BotLevel.HARD) }).start(r)
            while (g.phase != Phase.OVER) {
                if (g.round >= round && until(g)) return g
                g = Bot.act(g, g.actors.first(), BotLevel.HARD, r)
            }
            if (until(g)) return g
        }
        error("Nincs ilyen állás")
    }

    @Composable private fun Show(g: Game, uid: String = g.actors.firstOrNull() ?: "p0", page: String? = null) =
        GameScreen(g, uid, "ABC234", emptySet(), true, true, true, {}, {}, {}, {}, {}, page)

    private val lobby = Room("ABC234", "p0", listOf("p0", "p1"), 1, Game(players = names.take(2).mapIndexed { i, n -> Player("p$i", n, i) }))

    @Test fun home() = picture("01_kezdolap") { HomeScreen("Zsolt", {}, "ABC234", true, {}, {}, {}) }
    @Test fun lobby() = picture("02_szoba") { LobbyScreen(lobby, "p0", true, {}, {}, {}, {}, {}) }
    @Test fun roll() = picture("03_dobas") { Show(played(1) { it.phase == Phase.ROLL }) }
    @Test fun buy() = picture("04_vasarlas") { Show(played(2) { it.phase == Phase.BUY }) }
    @Test fun auction() = picture("05_licit") { Show(played(3) { it.phase == Phase.AUCTION }) }
    @Test fun late() = picture("06_epites") { Show(played(30) { it.phase == Phase.BUILD }) }
    @Test fun estate() = picture("07_telkeim") {
        Show(played(15) { g -> g.phase == Phase.BUILD && g.lotsOf(g.current.id).any { l -> Building.entries.any { g.canBuild(g.current.id, l, it) } } }, page = "ESTATE")
    }
    @Test fun lot() = picture("08_telek") { Show(played(30) { it.phase == Phase.BUILD }, page = "FIELD") }
    @Test fun cards() = picture("09_kartyak") { Show(played(8) { it.phase == Phase.BUILD && it.current.cards.size >= 2 }, page = "CARDS") }
    @Test fun goals() = picture("10_kuldetes") { Show(played(8) { it.phase == Phase.BUILD }, page = "GOALS") }
    @Test fun end() = picture("11_eredmeny") { Show(played(99) { it.phase == Phase.OVER }, "p0", "PLAYERS") }
    @Test fun duel() = picture("12_parbaj") { Show(played(3) { it.phase == Phase.DUEL }) }
}
