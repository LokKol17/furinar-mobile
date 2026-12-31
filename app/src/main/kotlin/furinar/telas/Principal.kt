package furinar.telas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.text.BasicText

class Principal : ComponentActivity() {
    companion object {
        const val ABRIR_PLAYER = "abrir_player"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BasicText("Furinar") }
    }
}
