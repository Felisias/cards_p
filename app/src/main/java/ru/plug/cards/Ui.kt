@file:OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)

package ru.plug.cards

import android.appwidget.AppWidgetManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.nfc.NfcAdapter
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.io.File
import java.util.UUID
import kotlin.math.max

object Tick { var n by mutableIntStateOf(0) }

val FORMATS = listOf("CODE_128", "EAN_13", "EAN_8", "UPC_A", "CODE_39", "ITF", "QR_CODE", "DATA_MATRIX", "PDF_417", "AZTEC")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PayWatchJob.schedule(this)
        setContent { PlugTheme { App() } }
    }

    override fun onResume() {
        super.onResume()
        Tick.n++
        PayWidget.updateAll(this)
    }
}

@Composable
fun PlugTheme(content: @Composable () -> Unit) {
    val cs = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFF9EA2FF), onPrimary = Color(0xFF14154D),
        primaryContainer = Color(0xFF2A2C6B), onPrimaryContainer = Color(0xFFE0E1FF),
        secondaryContainer = Color(0xFF2A2C6B), onSecondaryContainer = Color(0xFFE0E1FF),
        background = Color(0xFF101114), surface = Color(0xFF1B1C21), surfaceVariant = Color(0xFF25272E),
        onSurfaceVariant = Color(0xFFA9ACBA)
    ) else lightColorScheme(
        primary = Color(0xFF4F54F5), onPrimary = Color.White,
        primaryContainer = Color(0xFFE3E4FF), onPrimaryContainer = Color(0xFF14154D),
        secondaryContainer = Color(0xFFE3E4FF), onSecondaryContainer = Color(0xFF14154D),
        background = Color(0xFFF6F7FB), surface = Color.White, surfaceVariant = Color(0xFFECEEF6),
        onSurfaceVariant = Color(0xFF6B6F80)
    )
    MaterialTheme(
        colorScheme = cs,
        shapes = Shapes(
            small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp)
        ),
        content = content
    )
}

fun pinWidget(ctx: Context, cls: Class<*>) {
    val m = AppWidgetManager.getInstance(ctx)
    if (m.isRequestPinAppWidgetSupported) m.requestPinAppWidget(ComponentName(ctx, cls), null, null)
    else Toast.makeText(ctx, "Добавьте виджет через меню виджетов на рабочем столе", Toast.LENGTH_LONG).show()
}

@Composable
fun App() {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var cards by remember { mutableStateOf(Store.load(ctx)) }
    var showEditor by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CardItem?>(null) }
    fun commit(l: List<CardItem>) { Store.save(ctx, l); cards = l }
    fun close() { showEditor = false; editing = null }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.List, null) }, label = { Text("Карты") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Default.CheckCircle, null) }, label = { Text("Оплата") })
            }
        },
        floatingActionButton = {
            if (tab == 0) FloatingActionButton(onClick = { editing = null; showEditor = true }, shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                Icon(Icons.Default.Add, "Добавить карту")
            }
        }
    ) { pad ->
        Crossfade(tab, label = "tab", modifier = Modifier.padding(pad)) { t ->
            if (t == 0) CardsScreen(cards,
                onEdit = { editing = it; showEditor = true },
                onPin = { c -> commit(cards.map { if (it.id == c.id) it.copy(inWidget = !it.inWidget) else it }) })
            else PayScreen()
        }
    }

    if (showEditor) key(editing?.id) {
        EditorSheet(editing, onDismiss = { close() },
            onSave = { c ->
                commit(if (cards.any { it.id == c.id }) cards.map { if (it.id == c.id) c else it } else cards + c)
                close()
            },
            onDelete = editing?.let { e ->
                {
                    e.imagePath?.let { File(it).delete() }
                    commit(cards.filter { it.id != e.id }); close()
                }
            })
    }
}

@Composable
fun CardsScreen(cards: List<CardItem>, onEdit: (CardItem) -> Unit, onPin: (CardItem) -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    val shown = remember(cards, q) {
        if (q.isBlank()) cards else cards.filter { it.name.contains(q, true) || it.number.contains(q) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Плаг Карты", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = { pinWidget(ctx, CardsWidget::class.java) }) { Text("Виджет") }
        }
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("Поиск карт") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (q.isNotEmpty()) IconButton({ q = "" }) { Icon(Icons.Default.Close, "Очистить") } },
            shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        if (shown.isEmpty()) {
            Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text(if (cards.isEmpty()) "Добавьте первую карту кнопкой +" else "Ничего не найдено",
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else LazyVerticalGrid(
            columns = GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            items(shown, key = { it.id }) { c -> CardTile(c, Modifier.animateItemPlacement(), onEdit, onPin) }
        }
    }
}

@Composable
fun CardTile(c: CardItem, modifier: Modifier, onEdit: (CardItem) -> Unit, onPin: (CardItem) -> Unit) {
    val ctx = LocalContext.current
    val bmp = remember(c.id, c.name, c.presetId, c.imagePath) { CardArt.render(ctx, c, 480, 302).asImageBitmap() }
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.6f), label = "press")
    Box(
        modifier.graphicsLayer { scaleX = sc; scaleY = sc }
            .clip(RoundedCornerShape(18.dp))
            .clickable(interactionSource = src, indication = null) {
                ctx.startActivity(Intent(ctx, BarcodeActivity::class.java).putExtra("id", c.id))
            }
    ) {
        Image(bmp, c.name, Modifier.fillMaxWidth().aspectRatio(640f / 403f))
        Row(Modifier.align(Alignment.TopEnd).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniBtn(Icons.Default.Star, if (c.inWidget) Color(0xFFFFD54F) else Color.White) { onPin(c) }
            MiniBtn(Icons.Default.Edit, Color.White) { onEdit(c) }
        }
    }
}

@Composable
fun MiniBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.38f)).clickable { onClick() },
        Alignment.Center
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(17.dp)) }
}

@Composable
fun PayScreen() {
    val ctx = LocalContext.current
    val tick = Tick.n
    val apps = remember(tick) { Pay.apps(ctx) }
    var picked by remember(tick, apps) { mutableStateOf(Pay.current(ctx, apps)) }
    val canWrite = remember(tick) { Pay.canWrite(ctx) }
    val nfc = remember(tick) { NfcAdapter.getDefaultAdapter(ctx)?.isEnabled }
    val curApp = apps.firstOrNull { it.pkg == picked }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp).animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Бесконтактная оплата", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                val pkg = curApp?.pkg ?: ctx.packageName
                val logo = remember(pkg) { Pay.logo(ctx, pkg, 160).asImageBitmap() }
                Image(logo, null, Modifier.size(64.dp))
                Column(Modifier.padding(start = 16.dp)) {
                    Text("Сейчас по умолчанию", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f))
                    Text(curApp?.label ?: "Не определено", style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }

        if (nfc == null) Notice("На этом устройстве нет NFC.", null) {}
        else if (!nfc) Notice("NFC выключен — бесконтактная оплата не работает.", "Включить NFC") {
            ctx.startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
        }

        if (!canWrite) {
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Переключение в одно касание", fontWeight = FontWeight.SemiBold)
                    Text("Android разрешает менять платёжное приложение только системе. Один раз выдайте приложению " +
                        "разрешение с компьютера (по USB), и выбор ниже будет менять настройку сразу. " +
                        "Пока разрешения нет — откроются системные настройки.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Pay.GRANT_CMD, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton({
                            ctx.getSystemService(ClipboardManager::class.java)
                                .setPrimaryClip(ClipData.newPlainText("adb", Pay.GRANT_CMD))
                            Toast.makeText(ctx, "Команда скопирована", Toast.LENGTH_SHORT).show()
                        }) { Text("Копировать") }
                        TextButton({ Pay.openSettings(ctx) }) { Text("Настройки NFC") }
                    }
                }
            }
        }

        if (apps.isEmpty()) Text("Платёжные приложения не найдены. Установите Яндекс Пэй, T-Pay, Mir Pay, SberPay и т.п.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)

        for (a in apps) key(a.pkg) {
            val logo = remember(a.pkg) { Pay.logo(ctx, a.pkg, 128).asImageBitmap() }
            Surface(
                onClick = { Pay.choose(ctx, a); picked = Pay.current(ctx, apps) ?: a.pkg.takeIf { Pay.canWrite(ctx) } },
                shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp
            ) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(logo, a.label, Modifier.size(44.dp))
                    Text(a.label, Modifier.weight(1f).padding(horizontal = 14.dp), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                    RadioButton(selected = a.pkg == picked, onClick = null)
                }
            }
        }

        FilledTonalButton({ pinWidget(ctx, PayWidget::class.java) }, Modifier.fillMaxWidth()) { Text("Добавить виджет 1×1") }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun Notice(text: String, action: String?, onAction: () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer,
                style = MaterialTheme.typography.bodyMedium)
            if (action != null) TextButton(onAction) { Text(action) }
        }
    }
}

@Composable
fun EditorSheet(card: CardItem?, onDismiss: () -> Unit, onSave: (CardItem) -> Unit, onDelete: (() -> Unit)?) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(card?.name ?: "") }
    var number by remember { mutableStateOf(card?.number ?: "") }
    var format by remember { mutableStateOf(card?.format ?: "CODE_128") }
    var preset by remember { mutableStateOf(card?.presetId) }
    var imagePath by remember { mutableStateOf(card?.imagePath) }
    var cropSrc by remember { mutableStateOf<Bitmap?>(null) }
    var confirmDel by remember { mutableStateOf(false) }

    val scan = rememberLauncherForActivityResult(ScanContract()) { r ->
        if (r.contents != null) {
            number = r.contents
            format = r.formatName?.takeIf { it in FORMATS } ?: "CODE_128"
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) cropSrc = Img.decode(ctx, uri)
    }
    val preview = remember(name, preset, imagePath) {
        CardArt.render(ctx, CardItem("p", name.ifBlank { "Название" }, "", format, preset, imagePath, false), 480, 302).asImageBitmap()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)
                .navigationBarsPadding().imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(if (card == null) "Новая карта" else "Редактирование", style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
            Image(preview, null, Modifier.fillMaxWidth(0.62f).aspectRatio(640f / 403f).align(Alignment.CenterHorizontally))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(Presets.all, key = { it.id }) { p ->
                    val img = remember(p.id) {
                        CardArt.render(ctx, CardItem("x", p.name, "", "CODE_128", p.id, null, false), 220, 139).asImageBitmap()
                    }
                    val sel = preset == p.id && imagePath == null
                    Image(img, p.name,
                        Modifier.width(110.dp).aspectRatio(640f / 403f).clip(RoundedCornerShape(12.dp))
                            .then(if (sel) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier)
                            .clickable {
                                preset = p.id; imagePath = null
                                if (name.isBlank() || Presets.all.any { it.name == name }) name = p.name
                            })
                }
            }

            OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true,
                shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth())
            OutlinedTextField(number, { number = it }, label = { Text("Номер / код") }, singleLine = true,
                shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    TextButton({
                        scan.launch(ScanOptions().setBeepEnabled(false).setOrientationLocked(false)
                            .setPrompt("Наведите на штрихкод или QR-код"))
                    }) { Text("Скан") }
                })
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FORMATS) { f ->
                    FilterChip(format == f, { format = f }, label = { Text(f.replace('_', ' ')) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    shape = RoundedCornerShape(20.dp)) { Text("Своё изображение") }
                if (imagePath != null) TextButton({ imagePath = null }) { Text("Убрать") }
            }
            Button(
                onClick = {
                    onSave(CardItem(card?.id ?: UUID.randomUUID().toString(), name.trim(), number.trim(), format,
                        preset, imagePath, card?.inWidget ?: true))
                },
                enabled = name.isNotBlank() && number.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(26.dp)
            ) { Text("Сохранить") }
            if (onDelete != null) TextButton(
                onClick = { if (confirmDel) onDelete() else confirmDel = true },
                modifier = Modifier.align(Alignment.CenterHorizontally),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) { Text(if (confirmDel) "Нажмите ещё раз для удаления" else "Удалить карту") }
            Spacer(Modifier.height(16.dp))
        }
    }

    cropSrc?.let { src ->
        CropDialog(src, onCancel = { cropSrc = null }, onDone = { bmp ->
            imagePath = Img.save(ctx, bmp); cropSrc = null
        })
    }
}

@Composable
fun CropDialog(src: Bitmap, onCancel: () -> Unit, onDone: (Bitmap) -> Unit) {
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF0E0F13)) {
            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
                val density = LocalDensity.current
                val fw = with(density) { (maxWidth - 40.dp).toPx() }
                val fh = fw * 403f / 640f
                val s0 = max(fw / src.width, fh / src.height)
                var zoom by remember { mutableFloatStateOf(1f) }
                var off by remember { mutableStateOf(Offset.Zero) }
                fun clamp(o: Offset, z: Float): Offset {
                    val mx = max(0f, (src.width * s0 * z - fw) / 2f)
                    val my = max(0f, (src.height * s0 * z - fh) / 2f)
                    return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
                }
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Перемещайте и масштабируйте", color = Color.White, modifier = Modifier.padding(20.dp))
                    Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                        Box(
                            Modifier.size(with(density) { fw.toDp() }, with(density) { fh.toDp() })
                                .clip(RoundedCornerShape(16.dp))
                                .pointerInput(fw) {
                                    detectTransformGestures { _, pan, g, _ ->
                                        zoom = (zoom * g).coerceIn(1f, 6f)
                                        off = clamp(off + pan, zoom)
                                    }
                                }
                        ) {
                            Image(src.asImageBitmap(), null,
                                Modifier.fillMaxSize().graphicsLayer(scaleX = zoom, scaleY = zoom,
                                    translationX = off.x, translationY = off.y),
                                contentScale = ContentScale.Crop)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(onCancel, Modifier.weight(1f)) { Text("Отмена") }
                        Button({
                            val s = s0 * zoom
                            val left = (src.width / 2f - (fw / 2f + off.x) / s).coerceIn(0f, src.width - 1f)
                            val top = (src.height / 2f - (fh / 2f + off.y) / s).coerceIn(0f, src.height - 1f)
                            val cw = (fw / s).coerceAtMost(src.width - left)
                            val ch = (fh / s).coerceAtMost(src.height - top)
                            val crop = Bitmap.createBitmap(src, left.toInt(), top.toInt(), max(1, cw.toInt()), max(1, ch.toInt()))
                            onDone(Bitmap.createScaledBitmap(crop, 640, 403, true))
                        }, Modifier.weight(1f)) { Text("Готово") }
                    }
                }
            }
        }
    }
}
