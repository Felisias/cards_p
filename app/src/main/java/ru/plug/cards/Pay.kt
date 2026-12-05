package ru.plug.cards

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.*
import android.provider.Settings
import android.widget.Toast
import org.xmlpull.v1.XmlPullParser

data class PayApp(val pkg: String, val service: ComponentName, val label: String)

object Pay {
    /** Ключ системной настройки, где Android хранит платёжное приложение по умолчанию. */
    const val KEY = "nfc_payment_default_component"
    const val GRANT_CMD = "adb shell pm grant ru.plug.cards android.permission.WRITE_SECURE_SETTINGS"
    private const val NS = "http://schemas.android.com/apk/res/android"

    private fun sp(c: Context) = c.getSharedPreferences("plug", Context.MODE_PRIVATE)

    @Suppress("DEPRECATION")
    fun apps(ctx: Context): List<PayApp> {
        val pm = ctx.packageManager
        val out = LinkedHashMap<String, PayApp>()
        val variants = listOf(
            "android.nfc.cardemulation.action.HOST_APDU_SERVICE" to "android.nfc.cardemulation.host_apdu_service",
            "android.nfc.cardemulation.action.OFFHOST_APDU_SERVICE" to "android.nfc.cardemulation.off_host_apdu_service"
        )
        for ((action, meta) in variants) {
            val list = try { pm.queryIntentServices(Intent(action), PackageManager.GET_META_DATA) }
            catch (e: Exception) { emptyList() }
            for (ri in list) {
                val si = ri.serviceInfo ?: continue
                if (si.packageName in out || !si.enabled) continue
                if (!isPayment(pm, si, meta)) continue
                out[si.packageName] = PayApp(si.packageName, ComponentName(si.packageName, si.name),
                    si.applicationInfo.loadLabel(pm).toString())
            }
        }
        return out.values.sortedBy { it.label.lowercase() }
    }

    private fun isPayment(pm: PackageManager, si: ServiceInfo, meta: String): Boolean {
        return try {
            val p = si.loadXmlMetaData(pm, meta)
            if (p == null) false else {
                var found = false
                var ev = p.eventType
                while (ev != XmlPullParser.END_DOCUMENT && !found) {
                    if (ev == XmlPullParser.START_TAG && p.name == "aid-group" &&
                        p.getAttributeValue(NS, "category") == "payment") found = true
                    ev = p.next()
                }
                p.close()
                found
            }
        } catch (e: Exception) { false }
    }

    fun current(ctx: Context, apps: List<PayApp>): String? {
        val v = try { Settings.Secure.getString(ctx.contentResolver, KEY) } catch (e: Exception) { null }
        val pkg = v?.let { ComponentName.unflattenFromString(it)?.packageName }
        val last = sp(ctx).getString("last", null)
        return pkg ?: last?.takeIf { l -> apps.any { it.pkg == l } }
    }

    fun canWrite(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** Реальное переключение. false — нет разрешения или система отказала. */
    fun set(ctx: Context, app: PayApp): Boolean {
        if (!canWrite(ctx)) return false
        return try {
            val ok = Settings.Secure.putString(ctx.contentResolver, KEY, app.service.flattenToString())
            if (ok) sp(ctx).edit().putString("last", app.pkg).apply()
            ok
        } catch (e: Exception) { false }
    }

    fun openSettings(ctx: Context) {
        try {
            ctx.startActivity(Intent(Settings.ACTION_NFC_PAYMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            try { ctx.startActivity(Intent(Settings.ACTION_NFC_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e2: Exception) { }
        }
    }

    fun choose(ctx: Context, app: PayApp) {
        if (set(ctx, app)) {
            Toast.makeText(ctx, "Оплата: ${app.label}", Toast.LENGTH_SHORT).show()
        } else {
            openSettings(ctx)
            Toast.makeText(ctx, "Выберите «${app.label}» в настройках NFC-оплаты", Toast.LENGTH_LONG).show()
        }
        PayWidget.updateAll(ctx)
    }

    /** Настоящий значок приложения, скруглённый. */
    fun logo(ctx: Context, pkg: String, size: Int = 192): Bitmap {
        val d = try { ctx.packageManager.getApplicationIcon(pkg) }
        catch (e: Exception) { ctx.getDrawable(R.mipmap.ic_launcher)!! }
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, size, size)
        d.draw(c)
        return bmp
    }
}
