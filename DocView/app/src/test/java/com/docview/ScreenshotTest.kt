package com.docview

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import com.docview.formats.Formats
import com.docview.formats.Kind
import com.docview.ui.DocViewTheme
import com.docview.ui.HomeScreen
import com.docview.ui.ViewerScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Snimci ekrana (Robolectric, pravo iscrtavanje) za pregled izgleda bez telefona: app/build/shots (PNG) */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h860dp-xhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private fun fx(name: String) = File(javaClass.classLoader!!.getResource("fixtures/$name")!!.toURI())

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.setContent { DocViewTheme(dark) { Box(Modifier.fillMaxSize()) { content() } } }
        rule.mainClock.advanceTimeBy(1500)
        rule.waitForIdle()
        val v = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { v.draw(android.graphics.Canvas(bmp)) }
        val out = File("build/shots/$name.png").apply { parentFile!!.mkdirs() }
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun vm() = AppViewModel(ApplicationProvider.getApplicationContext())

    private fun viewer(name: String, dark: Boolean = false, shotName: String = name.replace('.', '_')) {
        val f = fx(name)
        val kind = Formats.detect(f, name)
        val content = Formats.read(f, kind, name)
        val v = Viewer(Uri.fromFile(f), name, kind, f, f.length(), Phase.Ready(content))
        val m = vm()
        shot(shotName, dark) { ViewerScreen(v, m) }
    }

    @Test fun homeEmpty() { val m = vm(); m.recents.clear(); shot("home_empty") { HomeScreen(m) } }

    @Test fun homeRecents() {
        val m = vm(); m.recents.clear()
        val now = System.currentTimeMillis()
        listOf(
            Recent("u1", "Godišnji izveštaj 2025.pdf", Kind.PDF, 2_400_000, now - 60_000, true),
            Recent("u2", "Budžet - kvartal 3.xlsx", Kind.XLSX, 84_000, now - 3_600_000, true),
            Recent("u3", "Ugovor o saradnji.docx", Kind.DOCX, 51_000, now - 7_200_000),
            Recent("u4", "Prezentacija proizvoda.pptx", Kind.PPTX, 3_100_000, now - 86_400_000),
            Recent("u5", "Stari izveštaj.doc", Kind.DOC, 120_000, now - 2 * 86_400_000),
            Recent("u6", "README.md", Kind.MD, 3_000, now - 3 * 86_400_000),
            Recent("u7", "spisak.csv", Kind.CSV, 900, now - 5 * 86_400_000),
        ).forEach { m.recents.add(it) }
        shot("home_recents") { HomeScreen(m) }
    }

    @Test fun docx() = viewer("sample.docx")
    @Test fun docxDark() = viewer("sample.docx", dark = true, shotName = "sample_docx_dark")
    @Test fun doc() = viewer("sample.doc")
    @Test fun xlsx() = viewer("sample.xlsx")
    @Test fun xls() = viewer("sample.xls")
    @Test fun pptx() = viewer("sample.pptx")
    @Test fun ppt() = viewer("sample.ppt")
    @Test fun odp() = viewer("sample.odp")
    @Test fun md() = viewer("sample.md")
    @Test fun csv() = viewer("sample.csv")
    @Test fun txt() = viewer("cp1250.txt")
}
