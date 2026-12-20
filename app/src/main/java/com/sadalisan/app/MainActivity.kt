@file:OptIn(ExperimentalMaterial3Api::class)

package com.sadalisan.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private val LightC = lightColorScheme(
    primary = Color(0xFF4F8A86), onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EBE8), onPrimaryContainer = Color(0xFF173B38),
    secondary = Color(0xFF7C93B5), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E8F4),
    background = Color(0xFFF5F8F7), onBackground = Color(0xFF1B2B2A),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1B2B2A),
    surfaceVariant = Color(0xFFE6EEEC), onSurfaceVariant = Color(0xFF47605E),
    outline = Color(0xFFA9BAB8)
)
private val DarkC = darkColorScheme(
    primary = Color(0xFF8CC7C1), onPrimary = Color(0xFF00201E),
    primaryContainer = Color(0xFF244744), onPrimaryContainer = Color(0xFFD6EBE8),
    secondary = Color(0xFF9DB4D6), onSecondary = Color(0xFF0B1B33),
    secondaryContainer = Color(0xFF2B3A52),
    background = Color(0xFF0F1A1E), onBackground = Color(0xFFE3EEED),
    surface = Color(0xFF16252A), onSurface = Color(0xFFE3EEED),
    surfaceVariant = Color(0xFF1F3238), onSurfaceVariant = Color(0xFFB4CBC8),
    outline = Color(0xFF5E7673)
)

fun langName(code: String, appLang: String): String =
    Locale.forLanguageTag(code).getDisplayLanguage(Locale.forLanguageTag(appLang))
        .replaceFirstChar { it.uppercase() }

class MainActivity : ComponentActivity() {
    private var screen by mutableStateOf("splash")
    private var accepted by mutableStateOf(false)
    private var askedNotif = false

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) begin()
            else toast(Tx(Cfg.s.appLang).g("need_audio"))
        }

    private val projLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val d = r.data
            if (r.resultCode == RESULT_OK && d != null) {
                val i = Intent(this, CaptureService::class.java)
                    .putExtra("code", r.resultCode).putExtra("data", d)
                ContextCompat.startForegroundService(this, i)
                moveTaskToBack(true)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Cfg.init(applicationContext)
        setContent { Root() }
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    private fun metered(): Boolean =
        getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered

    private fun begin() {
        val s = Cfg.s
        val tx = Tx(s.appLang)
        Bus.error = ""
        if (!ModelManager.installed(this, s.srcLang)) {
            toast(tx.g("need_model")); screen = "packs"; return
        }
        if (!Settings.canDrawOverlays(this)) {
            toast(tx.g("need_overlay"))
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val need = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            need += Manifest.permission.RECORD_AUDIO
        if (Build.VERSION.SDK_INT >= 33 && !askedNotif &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            askedNotif = true
            need += Manifest.permission.POST_NOTIFICATIONS
        }
        if (need.isNotEmpty()) {
            permLauncher.launch(need.toTypedArray()); return
        }
        projLauncher.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
    }

    private fun stopCapture() {
        stopService(Intent(this, CaptureService::class.java))
    }

    private fun downloadModel(l: VoskLang) {
        val tx = Tx(Cfg.s.appLang)
        if (Cfg.s.wifiOnly && metered()) { toast(tx.g("wifi_needed")); return }
        if (Bus.progress.containsKey(l.code)) return
        Bus.progress[l.code] = 0
        lifecycleScope.launch {
            try {
                ModelManager.download(this@MainActivity, l) { p ->
                    runOnUiThread { Bus.progress[l.code] = p }
                }
            } catch (e: Throwable) {
                toast(tx.g("dl_fail") + ": " + (e.message ?: ""))
            } finally {
                Bus.progress.remove(l.code)
                Bus.rev++
            }
        }
    }

    private fun downloadTr() {
        val s = Cfg.s
        val tx = Tx(s.appLang)
        if (s.srcLang == s.tgtLang) { Bus.tr = "done"; return }
        if (s.wifiOnly && metered()) { toast(tx.g("wifi_needed")); return }
        Bus.tr = "busy"
        lifecycleScope.launch {
            try {
                downloadTranslation(s.srcLang, s.tgtLang, s.wifiOnly)
                Bus.tr = "done"
            } catch (e: Throwable) {
                Bus.tr = "fail"
            }
        }
    }

    @Composable
    private fun Root() {
        val s = Cfg.s
        val tx = Tx(s.appLang)
        val dark = when (s.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
        val rtl = s.appLang == "ar"
        MaterialTheme(colorScheme = if (dark) DarkC else LightC) {
            CompositionLocalProvider(
                LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    BackHandler(enabled = screen !in listOf("splash", "welcome", "home")) {
                        screen = if (s.onboarded) "home" else "welcome"
                    }
                    when (screen) {
                        "splash" -> Splash(tx) { screen = if (s.onboarded) "home" else "welcome" }
                        "welcome" -> Welcome(tx, accepted, { accepted = it }, { screen = "privacy" }) {
                            s.onboarded = true
                            screen = "home"
                        }
                        "home" -> Home(tx, { begin() }, { stopCapture() }) { screen = it }
                        "settings" -> SettingsScreen(tx) { screen = "home" }
                        "packs" -> PacksScreen(tx, { screen = "home" }, { downloadModel(it) }, { downloadTr() })
                        "history" -> HistoryScreen(tx) { screen = "home" }
                        "privacy" -> PrivacyScreen(tx) { screen = if (s.onboarded) "home" else "welcome" }
                        "about" -> AboutScreen(tx) { screen = "home" }
                        else -> {}
                    }
                }
            }
        }
    }
}

// ───────────────────────── مكوّنات مشتركة ─────────────────────────

@Composable
private fun V(h: Int) = Spacer(Modifier.height(h.dp))

@Composable
private fun Card2(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) { Column(Modifier.padding(16.dp), content = content) }
}

@Composable
private fun Sec(t: String) = Text(
    t, style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp)
)

@Composable
private fun Page(title: String, tx: Tx, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = { TextButton(onClick = onBack) { Text(tx.g("back")) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content
        )
    }
}

@Composable
private fun Logo(d: Dp) {
    Canvas(Modifier.size(d)) {
        val w = this.size.width
        drawCircle(
            Brush.linearGradient(listOf(Color(0xFF6FA8A2), Color(0xFF3F7571))),
            radius = w / 2
        )
        drawRoundRect(
            Color.White, topLeft = Offset(w * .24f, w * .28f),
            size = Size(w * .52f, w * .38f), cornerRadius = CornerRadius(w * .09f)
        )
        val tail = Path().apply {
            moveTo(w * .34f, w * .64f); lineTo(w * .30f, w * .78f); lineTo(w * .48f, w * .64f); close()
        }
        drawPath(tail, Color.White)
        val cy = w * .47f
        val bars = listOf(.38f to .04f, .46f to .07f, .54f to .09f, .62f to .05f)
        bars.forEach { (x, hh) ->
            drawLine(
                Color(0xFF3F7571), Offset(w * x, cy - w * hh), Offset(w * x, cy + w * hh),
                strokeWidth = w * .045f, cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun Chips(opts: List<String>, sel: Int, on: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        opts.forEachIndexed { i, o ->
            FilterChip(selected = sel == i, onClick = { on(i) }, label = { Text(o) })
        }
    }
}

@Composable
private fun SwitchRow(title: String, sub: String?, v: Boolean, on: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (sub != null) Text(
                sub, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = v, onCheckedChange = on)
    }
}

@Composable
private fun LangPicker(label: String, value: String, codes: List<String>, appLang: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Text("$label: ${langName(value, appLang)}")
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { open = false }) { Text(Tx(appLang).g("close")) } },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(codes) { c ->
                        TextButton(onClick = { onPick(c); open = false }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                langName(c, appLang),
                                fontWeight = if (c == value) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        )
    }
}

// ───────────────────────── الشاشات ─────────────────────────

@Composable
private fun Splash(tx: Tx, onDone: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val inf = rememberInfiniteTransition(label = "pulse")
    val sc by inf.animateFloat(
        0.94f, 1.06f,
        infiniteRepeatable(tween(1800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "scale"
    )
    LaunchedEffect(Unit) { delay(2600); onDone() }
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(cs.primaryContainer, cs.background))),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
            Box(Modifier.scale(sc)) { Logo(112.dp) }
            V(24)
            Text(tx.g("app"), style = MaterialTheme.typography.headlineLarge, color = cs.onBackground)
            V(6)
            Text(
                tx.g("tagline"), style = MaterialTheme.typography.bodyMedium,
                color = cs.onSurfaceVariant, textAlign = TextAlign.Center
            )
            V(40)
            LinearProgressIndicator(
                modifier = Modifier.width(120.dp).clip(RoundedCornerShape(8.dp)),
                color = cs.primary, trackColor = cs.surfaceVariant
            )
            V(12)
            Text(tx.g("splash"), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
private fun Welcome(
    tx: Tx, accepted: Boolean, onAccept: (Boolean) -> Unit,
    openPrivacy: () -> Unit, onContinue: () -> Unit
) {
    val s = Cfg.s
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        V(20)
        Logo(84.dp)
        V(16)
        Text(tx.g("welcome"), style = MaterialTheme.typography.headlineMedium, color = cs.onBackground)
        V(6)
        Text(
            tx.g("welcome_sub"), textAlign = TextAlign.Center,
            color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
        )
        V(20)
        Card2 {
            Text(tx.g("app_lang"))
            V(6)
            Chips(listOf("العربية", "English"), if (s.appLang == "ar") 0 else 1) {
                s.appLang = if (it == 0) "ar" else "en"
            }
            V(12)
            LangPicker(tx.g("src_lang"), s.srcLang, Langs.vosk.map { it.code }, s.appLang) { s.srcLang = it }
            V(8)
            LangPicker(tx.g("tgt_lang"), s.tgtLang, Langs.mlkit, s.appLang) { s.tgtLang = it }
        }
        V(14)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = accepted, onCheckedChange = onAccept)
            Text(tx.g("accept"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        }
        TextButton(onClick = openPrivacy) { Text(tx.g("read_privacy")) }
        V(8)
        Button(
            onClick = onContinue, enabled = accepted,
            modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp)
        ) { Text(tx.g("continue"), style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun NavRow(title: String, onClick: () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Card(
        onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(if (rtl) "‹" else "›", color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
private fun Home(tx: Tx, onStart: () -> Unit, onStop: () -> Unit, go: (String) -> Unit) {
    val s = Cfg.s
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Logo(48.dp)
            Column {
                Text(tx.g("app"), style = MaterialTheme.typography.headlineSmall, color = cs.onBackground)
                Text(tx.g("tagline"), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
        }
        Card2 {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (Bus.running) cs.primary else cs.outline))
                Spacer(Modifier.width(8.dp))
                Text(
                    when (Bus.stage) { 1 -> tx.g("loading"); 2 -> tx.g("listening"); else -> tx.g("idle") },
                    style = MaterialTheme.typography.titleMedium
                )
            }
            if (Bus.error.isNotBlank()) {
                V(8)
                Text("${tx.g("error")} ${Bus.error}", color = cs.error, style = MaterialTheme.typography.bodyMedium)
            }
            if (Bus.running && Bus.translated.isNotBlank()) {
                V(10)
                Text(Bus.translated, style = MaterialTheme.typography.titleLarge)
                if (Bus.original.isNotBlank())
                    Text(Bus.original, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            V(6)
            TextButton(onClick = { go("settings") }) {
                Text("${langName(s.srcLang, s.appLang)}  ⇄  ${langName(s.tgtLang, s.appLang)}")
            }
        }
        Button(
            onClick = if (Bus.running) onStop else onStart,
            modifier = Modifier.fillMaxWidth().height(60.dp),
            shape = RoundedCornerShape(30.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (Bus.running) cs.secondary else cs.primary)
        ) {
            Text(
                if (Bus.running) tx.g("stop") else tx.g("start"),
                style = MaterialTheme.typography.titleMedium
            )
        }
        Card2 {
            Text(tx.g("how"), style = MaterialTheme.typography.titleSmall, color = cs.primary)
            V(8)
            listOf("how1", "how2", "how3", "how4").forEach {
                Text(tx.g(it), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                V(4)
            }
        }
        NavRow(tx.g("settings")) { go("settings") }
        NavRow(tx.g("packs")) { go("packs") }
        NavRow(tx.g("history")) { go("history") }
        NavRow(tx.g("privacy")) { go("privacy") }
        NavRow(tx.g("about")) { go("about") }
        V(12)
    }
}

@Composable
private fun Preview(tx: Tx) {
    val s = Cfg.s
    val tc = when (s.textColor) { 1 -> Color(0xFFFFF1D0); 2 -> Color(0xFFD8F5E9); else -> Color.White }
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF7FA6B8), Color(0xFFC9A98A))))
            .padding(24.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier.clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF122028).copy(alpha = s.bgOpacity / 100f))
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                tx.g("preview_a"), color = tc, fontSize = s.fontSize.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
            )
            if (s.showOriginal) Text(
                tx.g("preview_b"), color = tc.copy(alpha = .7f),
                fontSize = (s.fontSize * 0.7f).sp, textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SettingsScreen(tx: Tx, back: () -> Unit) {
    val s = Cfg.s
    Page(tx.g("settings"), tx, back) {
        Sec(tx.g("sec_lang"))
        Card2 {
            Text(tx.g("app_lang"))
            V(6)
            Chips(listOf("العربية", "English"), if (s.appLang == "ar") 0 else 1) {
                s.appLang = if (it == 0) "ar" else "en"
            }
            V(12)
            LangPicker(tx.g("src_lang"), s.srcLang, Langs.vosk.map { it.code }, s.appLang) { s.srcLang = it }
            V(8)
            LangPicker(tx.g("tgt_lang"), s.tgtLang, Langs.mlkit, s.appLang) { s.tgtLang = it }
            TextButton(onClick = {
                if (Langs.voskFor(s.tgtLang) != null) {
                    val a = s.srcLang
                    s.srcLang = s.tgtLang
                    s.tgtLang = a
                }
            }) { Text(tx.g("swap")) }
        }

        Sec(tx.g("sec_look"))
        Preview(tx)
        Card2 {
            Text(tx.g("theme"))
            V(6)
            Chips(listOf(tx.g("t_sys"), tx.g("t_light"), tx.g("t_dark")), s.theme) { s.theme = it }
            V(14)
            Text("${tx.g("font")}: ${s.fontSize}")
            Slider(value = s.fontSize.toFloat(), onValueChange = { s.fontSize = it.toInt() }, valueRange = 14f..34f)
            Text("${tx.g("opacity")}: ${s.bgOpacity}%")
            Slider(value = s.bgOpacity.toFloat(), onValueChange = { s.bgOpacity = it.toInt() }, valueRange = 20f..100f)
            V(6)
            Text(tx.g("pos"))
            V(6)
            Chips(listOf(tx.g("p_bottom"), tx.g("p_top")), s.position) { s.position = it }
            V(14)
            Text(tx.g("color"))
            V(6)
            Chips(listOf(tx.g("c_white"), tx.g("c_cream"), tx.g("c_mint")), s.textColor) { s.textColor = it }
            V(10)
            SwitchRow(tx.g("show_orig"), null, s.showOriginal) { s.showOriginal = it }
        }

        Sec(tx.g("sec_behave"))
        Card2 {
            SwitchRow(tx.g("live"), tx.g("live_d"), s.liveMode) { s.liveMode = it }
            V(10)
            SwitchRow(tx.g("save_hist"), null, s.saveHistory) { s.saveHistory = it }
            V(10)
            SwitchRow(tx.g("wifi"), null, s.wifiOnly) { s.wifiOnly = it }
        }
        V(16)
    }
}

@Composable
private fun PacksScreen(tx: Tx, back: () -> Unit, dl: (VoskLang) -> Unit, dlTr: () -> Unit) {
    val ctx = LocalContext.current
    val s = Cfg.s
    val cs = MaterialTheme.colorScheme
    @Suppress("UNUSED_VARIABLE") val rev = Bus.rev
    LaunchedEffect(s.srcLang, s.tgtLang) { Bus.tr = "" }
    Page(tx.g("packs"), tx, back) {
        Text(tx.g("packs_info"), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Card2 {
            Text(tx.g("tr_pack"), style = MaterialTheme.typography.titleMedium)
            Text(
                "${langName(s.srcLang, s.appLang)}  ⇄  ${langName(s.tgtLang, s.appLang)}",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(tx.g("tr_pack_d"), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            V(10)
            when (Bus.tr) {
                "busy" -> LinearProgressIndicator(Modifier.fillMaxWidth())
                "done" -> Text(tx.g("ready"), color = cs.primary)
                else -> Button(onClick = dlTr) { Text(tx.g("download")) }
            }
            if (Bus.tr == "fail") Text(tx.g("dl_fail"), color = cs.error)
        }
        Langs.vosk.forEach { l ->
            val p = Bus.progress[l.code]
            val inst = ModelManager.installed(ctx, l.code)
            Card2 {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(langName(l.code, s.appLang), style = MaterialTheme.typography.titleSmall)
                        Text(
                            "~${l.mb} MB" + if (inst) "  •  ${tx.g("installed")}" else "",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant
                        )
                    }
                    when {
                        p != null -> Text("$p%")
                        inst -> TextButton(onClick = {
                            ModelManager.delete(ctx, l.code); Bus.rev++
                        }) { Text(tx.g("delete")) }
                        else -> Button(onClick = { dl(l) }) { Text(tx.g("download")) }
                    }
                }
                if (p != null) {
                    V(8)
                    LinearProgressIndicator(progress = p / 100f, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        V(16)
    }
}

@Composable
private fun HistoryScreen(tx: Tx, back: () -> Unit) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    var items by remember { mutableStateOf(History.read(ctx)) }
    var ask by remember { mutableStateOf(false) }
    val df = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT) }
    Page(tx.g("history"), tx, back) {
        if (items.isEmpty()) {
            Text(tx.g("hist_empty"), color = cs.onSurfaceVariant)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val text = items.joinToString("\n\n") { "${it.third}\n(${it.second})" }
                    val i = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    ctx.startActivity(Intent.createChooser(i, null))
                }) { Text(tx.g("share")) }
                OutlinedButton(onClick = { ask = true }) { Text(tx.g("clear")) }
            }
            items.take(150).forEach { (t, o, tr) ->
                Card2 {
                    Text(tr, style = MaterialTheme.typography.titleSmall)
                    Text(o, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    V(4)
                    Text(df.format(Date(t)), style = MaterialTheme.typography.labelSmall, color = cs.outline)
                }
            }
        }
    }
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text(tx.g("clear_q")) },
            confirmButton = {
                TextButton(onClick = { History.clear(ctx); items = emptyList(); ask = false }) { Text(tx.g("yes")) }
            },
            dismissButton = { TextButton(onClick = { ask = false }) { Text(tx.g("no")) } }
        )
    }
}

@Composable
private fun PrivacyScreen(tx: Tx, back: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Page(tx.g("privacy"), tx, back) {
        tx.privacy().forEach { (h, b) ->
            Column {
                Text(h, style = MaterialTheme.typography.titleMedium, color = cs.primary)
                V(4)
                Text(b, style = MaterialTheme.typography.bodyMedium)
            }
        }
        V(16)
    }
}

@Composable
private fun AboutScreen(tx: Tx, back: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Page(tx.g("about"), tx, back) {
        Card2 {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Logo(80.dp)
                V(10)
                Text(tx.g("app"), style = MaterialTheme.typography.headlineSmall)
                Text("${tx.g("version")}: 1.0", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                Text("${tx.g("dev")}: Bilal Al-Nuaimi", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            }
            V(14)
            Text(tx.g("about_text"), style = MaterialTheme.typography.bodyMedium)
        }
    }
}
