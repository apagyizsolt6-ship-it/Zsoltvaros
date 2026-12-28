package hu.csalad.zsoltvaros

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.firebase.FirebaseApp
import hu.csalad.zsoltvaros.ui.CityTheme
import hu.csalad.zsoltvaros.ui.Root
import hu.csalad.zsoltvaros.update.UpdateDialog
import hu.csalad.zsoltvaros.update.UpdateViewModel

class MainActivity : ComponentActivity() {
    private val game: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val dark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = dark, navigationBarStyle = dark)
        val ready = FirebaseApp.getApps(this).isNotEmpty()
        setContent {
            CityTheme {
                Root(game, ready)
                UpdateDialog(viewModel<UpdateViewModel>())
            }
        }
    }
}
