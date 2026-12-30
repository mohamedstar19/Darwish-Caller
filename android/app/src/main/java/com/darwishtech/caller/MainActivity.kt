package com.darwishtech.caller

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.darwishtech.caller.ui.Root

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels { viewModelFactory { initializer { AppModel(application) } } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app has one light look, so the bars must not follow the phone's dark mode. The demo banner on top is dark.
        val light = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        enableEdgeToEdge(if (model.app.demo) SystemBarStyle.dark(Color.TRANSPARENT) else light, light)
        if (savedInstanceState == null) openFrom(intent)
        setContent { Root(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    private fun openFrom(intent: Intent) {
        intent.getStringExtra(NUMBER)?.let { model.openNumber = it }
    }

    companion object {
        private const val NUMBER = "number"
        fun showNumber(context: Context, number: String): Intent = Intent(context, MainActivity::class.java).putExtra(NUMBER, number)
    }
}
