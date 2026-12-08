package com.docview

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import com.docview.ui.DocViewTheme
import com.docview.ui.HomeScreen
import com.docview.ui.ViewerScreen
import java.io.File

class MainActivity : AppCompatActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent)
        setContent {
            val dark = when (vm.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
            DocViewTheme(dark) { Root(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        intent ?: return
        when (intent.action) {
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> intent.data?.let { vm.open(it) }
            Intent.ACTION_SEND -> {
                val stream: Uri? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
                if (stream != null) vm.open(stream)
                else intent.getStringExtra(Intent.EXTRA_TEXT)?.let { text ->
                    val dir = File(cacheDir, "open/shared").apply { mkdirs() }
                    val name = (intent.getStringExtra(Intent.EXTRA_SUBJECT)?.let { Loader.safeName(it) } ?: getString(R.string.shared_text)) + ".txt"
                    val f = File(dir, name).apply { writeText(text) }
                    vm.openLocal(f)
                }
            }
        }
    }
}

@Composable
private fun Root(vm: AppViewModel) {
    val viewer = vm.viewer
    BackHandler(enabled = viewer != null) { vm.close() }
    AnimatedContent(targetState = viewer?.uri, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { uri ->
        val v = vm.viewer
        if (uri == null || v == null) HomeScreen(vm) else ViewerScreen(v, vm)
    }
}
