package ru.plug.cards

import android.animation.ValueAnimator
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class BarcodeActivity : ComponentActivity() {
    private var anim: ValueAnimator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val card = Store.find(this, intent.getStringExtra("id") ?: "")
        if (card == null) { finish(); return }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge()
        setContent { PlugTheme { BarcodeScreen(card) { finish() } } }
    }

    override fun onResume() {
        super.onResume()
        val from = try { Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }
        catch (e: Exception) { 0.5f }
        anim = ValueAnimator.ofFloat(from.coerceIn(0.05f, 1f), 1f).apply {
            duration = 450
            addUpdateListener { setBrightness(it.animatedValue as Float) }
            start()
        }
    }

    override fun onPause() {
        anim?.cancel()
        setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        super.onPause()
    }

    private fun setBrightness(v: Float) {
        val lp = window.attributes
        lp.screenBrightness = v
        window.attributes = lp
    }
}

@Composable
fun BarcodeScreen(card: CardItem, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val bmp = remember(card) { Barcode.make(card.number, card.format).asImageBitmap() }
    val art = remember(card) { CardArt.render(ctx, card, 480, 302).asImageBitmap() }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { onClose() },
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(shown, enter = fadeIn() + scaleIn(initialScale = 0.9f, animationSpec = spring(dampingRatio = 0.8f))) {
            Column(
                Modifier.padding(20.dp).systemBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Image(art, card.name, Modifier.fillMaxWidth(0.55f).aspectRatio(640f / 403f))
                Surface(shape = RoundedCornerShape(28.dp), color = Color.White, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(bmp, null, Modifier.fillMaxWidth().heightIn(max = 360.dp),
                            contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
                        Spacer(Modifier.height(10.dp))
                        Text(card.number, color = Color.Black, fontSize = 20.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium)
                    }
                }
                Text("Нажмите в любом месте, чтобы закрыть", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

class PayPickerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PlugTheme { Picker { finish() } } }
    }
}

@Composable
fun Picker(close: () -> Unit) {
    val ctx = LocalContext.current
    val apps = remember { Pay.apps(ctx) }
    val cur = remember { Pay.current(ctx, apps) }
    val can = remember { Pay.canWrite(ctx) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    Box(
        Modifier.fillMaxSize()
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { close() },
        contentAlignment = Alignment.Center
    ) {
        AnimatedVisibility(shown, enter = fadeIn() + scaleIn(initialScale = 0.85f, animationSpec = spring(dampingRatio = 0.75f))) {
            Surface(
                shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp, shadowElevation = 12.dp,
                modifier = Modifier.padding(28.dp).widthIn(max = 320.dp)
                    .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) { }
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("Оплата по умолчанию", style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(12.dp, 8.dp))
                    if (apps.isEmpty()) Text("Платёжные приложения не найдены",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(12.dp))
                    for (a in apps) key(a.pkg) {
                        val logo = remember(a.pkg) { Pay.logo(ctx, a.pkg, 128).asImageBitmap() }
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                                .clickable { Pay.choose(ctx, a); close() }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(logo, a.label, Modifier.size(40.dp))
                            Text(a.label, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1,
                                overflow = TextOverflow.Ellipsis, fontWeight = if (a.pkg == cur) FontWeight.SemiBold else FontWeight.Normal)
                            if (a.pkg == cur) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (!can && apps.isNotEmpty()) Text("Откроются системные настройки NFC-оплаты",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp, 8.dp))
                }
            }
        }
    }
}
