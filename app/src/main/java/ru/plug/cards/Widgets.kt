package ru.plug.cards

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.widget.RemoteViews

private const val PI = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

class CardsWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        mgr.updateAppWidget(ids, build(ctx))
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACT_PREV || intent.action == ACT_NEXT) {
            val n = Store.widgetCards(ctx).size
            if (n > 0) {
                val d = if (intent.action == ACT_NEXT) 1 else -1
                Store.setIndex(ctx, (Store.index(ctx) + d + n) % n)
            }
            updateAll(ctx)
        }
    }

    companion object {
        const val ACT_PREV = "ru.plug.cards.PREV"
        const val ACT_NEXT = "ru.plug.cards.NEXT"

        fun updateAll(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val ids = m.getAppWidgetIds(ComponentName(ctx, CardsWidget::class.java))
            if (ids.isNotEmpty()) m.updateAppWidget(ids, build(ctx))
        }

        private fun build(ctx: Context): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_cards)
            val cards = Store.widgetCards(ctx)
            if (cards.isEmpty()) {
                v.setViewVisibility(R.id.w_card, View.GONE)
                v.setViewVisibility(R.id.w_prev, View.GONE)
                v.setViewVisibility(R.id.w_next, View.GONE)
                v.setViewVisibility(R.id.w_empty, View.VISIBLE)
                v.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 1,
                    Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PI))
                return v
            }
            val c = cards[Store.index(ctx).coerceIn(0, cards.size - 1)]
            v.setViewVisibility(R.id.w_empty, View.GONE)
            v.setViewVisibility(R.id.w_card, View.VISIBLE)
            v.setImageViewBitmap(R.id.w_card, CardArt.render(ctx, c, 420, 265))
            val open = PendingIntent.getActivity(ctx, 2,
                Intent(ctx, BarcodeActivity::class.java).putExtra("id", c.id)
                    .setData(Uri.parse("plug://card/${c.id}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PI)
            v.setOnClickPendingIntent(R.id.w_card, open)
            v.setOnClickPendingIntent(R.id.w_root, open)
            val multi = if (cards.size > 1) View.VISIBLE else View.GONE
            v.setViewVisibility(R.id.w_prev, multi)
            v.setViewVisibility(R.id.w_next, multi)
            fun bc(code: Int, act: String) = PendingIntent.getBroadcast(ctx, code,
                Intent(ctx, CardsWidget::class.java).setAction(act), PI)
            v.setOnClickPendingIntent(R.id.w_prev, bc(3, ACT_PREV))
            v.setOnClickPendingIntent(R.id.w_next, bc(4, ACT_NEXT))
            return v
        }
    }
}

class PayWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        PayWatchJob.schedule(ctx)
        mgr.updateAppWidget(ids, build(ctx))
    }

    override fun onEnabled(ctx: Context) { PayWatchJob.schedule(ctx) }

    companion object {
        fun updateAll(ctx: Context) {
            val m = AppWidgetManager.getInstance(ctx)
            val ids = m.getAppWidgetIds(ComponentName(ctx, PayWidget::class.java))
            if (ids.isNotEmpty()) m.updateAppWidget(ids, build(ctx))
        }

        private fun build(ctx: Context): RemoteViews {
            val v = RemoteViews(ctx.packageName, R.layout.widget_pay)
            val apps = Pay.apps(ctx)
            val cur = Pay.current(ctx, apps) ?: ctx.packageName
            v.setImageViewBitmap(R.id.p_logo, Pay.logo(ctx, cur))
            v.setOnClickPendingIntent(R.id.p_root, PendingIntent.getActivity(ctx, 5,
                Intent(ctx, PayPickerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PI))
            return v
        }
    }
}

/** Срабатывает при любом изменении системной настройки платёжного приложения (даже если приложение закрыто). */
class PayWatchJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        PayWidget.updateAll(this)
        schedule(this)
        return false
    }

    override fun onStopJob(p: JobParameters) = true

    companion object {
        fun schedule(ctx: Context) {
            try {
                val js = ctx.getSystemService(JobScheduler::class.java)
                val uri = Settings.Secure.getUriFor(Pay.KEY)
                val info = JobInfo.Builder(4711, ComponentName(ctx, PayWatchJob::class.java))
                    .addTriggerContentUri(JobInfo.TriggerContentUri(uri, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                    .setTriggerContentUpdateDelay(0)
                    .setTriggerContentMaxDelay(1000)
                    .build()
                js.schedule(info)
            } catch (e: Exception) { }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        PayWatchJob.schedule(ctx)
        PayWidget.updateAll(ctx)
        CardsWidget.updateAll(ctx)
    }
}
