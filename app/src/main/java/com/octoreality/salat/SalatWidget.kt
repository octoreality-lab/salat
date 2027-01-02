package com.octoreality.salat

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate

/**
 * Today's five salats for the default profile. A tap moves a salat to its next status.
 * The date, above the salats or beside them, leaves a free space that opens the app.
 */
class SalatWidget : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_CYCLE -> {
                val day = intent.getLongExtra(EXTRA_DAY, 0)
                val prayer = intent.getIntExtra(EXTRA_PRAYER, 0)
                val pending = goAsync()
                // A widget left over from yesterday is refreshed first, never marked by mistake.
                if (day == today().toEpochDay()) context.store.cycleDefault(day, prayer) { pending.finish() }
                else context.store.refreshWidget { pending.finish() }
            }
            ACTION_NEW_DAY, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> refresh(context)
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        refresh(context)

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(newDayIntent(context))
    }

    private fun refresh(context: Context) {
        val pending = goAsync()
        context.store.refreshWidget { pending.finish() }
    }

    companion object {
        private const val ACTION_CYCLE = "com.octoreality.salat.CYCLE"
        private const val ACTION_NEW_DAY = "com.octoreality.salat.NEW_DAY"
        private const val EXTRA_DAY = "day"
        private const val EXTRA_PRAYER = "prayer"
        private const val HEIGHT_WITH_DATE = 110
        private const val HEIGHT_WITH_STATUS = 130
        private const val USUAL_WIDTH = 300
        private const val WIDTH_WITH_LARGE_TEXT = 280

        private val BACKGROUNDS = intArrayOf(
            R.drawable.widget_cell_none,
            R.drawable.widget_cell_qada,
            R.drawable.widget_cell_alone,
            R.drawable.widget_cell_group,
            R.drawable.widget_cell_mosque,
        )

        /** Draws every placed widget. Costs nothing when there is none. */
        fun render(context: Context, store: Store, packed: Int) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, SalatWidget::class.java))
            if (ids.isEmpty()) return
            val date = today()
            for (id in ids) {
                // The size when the phone is held upright.
                val options = manager.getAppWidgetOptions(id)
                val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, USUAL_WIDTH)
                val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, HEIGHT_WITH_DATE)
                manager.updateAppWidget(id, views(context, store, date, packed, width, height))
            }
            val nextMidnight = date.plusDays(1).atStartOfDay(TUNIS).toInstant().toEpochMilli()
            context.getSystemService(AlarmManager::class.java).set(AlarmManager.RTC, nextMidnight, newDayIntent(context))
        }

        fun views(context: Context, store: Store, date: LocalDate, packed: Int, width: Int, height: Int): RemoteViews {
            val dateAbove = height >= HEIGHT_WITH_DATE
            val root = RemoteViews(context.packageName, R.layout.widget)
            val names = context.resources.getStringArray(R.array.prayers)
            val statuses = context.resources.getStringArray(R.array.statuses)
            val times = prayerTimes(date, store.governorate)

            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            )
            root.setOnClickPendingIntent(android.R.id.background, open)
            root.setViewVisibility(R.id.date, if (dateAbove) View.VISIBLE else View.GONE)
            root.setViewVisibility(R.id.short_date, if (dateAbove) View.GONE else View.VISIBLE)
            root.setTextViewText(R.id.short_date, "${date.dayOfMonth}\n${context.resources.getStringArray(R.array.months)[date.monthValue - 1]}")
            root.setTextViewText(R.id.date, buildString {
                append(context.longDate(date))
                if (store.profiles.size > 1) store.profiles.find { it.id == store.defaultId }?.let { append("  ·  ").append(it.name) }
            })

            root.removeAllViews(R.id.cells)
            for (prayer in 0 until PRAYERS) {
                val status = packed.statusOf(prayer)
                val cell = RemoteViews(context.packageName, R.layout.widget_cell)
                cell.setInt(R.id.cell, "setBackgroundResource", BACKGROUNDS[status])
                cell.setTextViewText(R.id.name, names[prayer])
                cell.setTextViewText(R.id.time, clock(times[prayer]))
                cell.setTextViewText(R.id.status, statuses[status])
                if (width < WIDTH_WITH_LARGE_TEXT) {
                    cell.setTextViewTextSize(R.id.name, TypedValue.COMPLEX_UNIT_SP, 12f)
                    cell.setTextViewTextSize(R.id.time, TypedValue.COMPLEX_UNIT_SP, 11f)
                }
                cell.setViewVisibility(R.id.status, if (status == Status.NONE || height < HEIGHT_WITH_STATUS) View.GONE else View.VISIBLE)
                cell.setContentDescription(R.id.cell, "${names[prayer]}، ${clock(times[prayer])}، ${statuses[status]}")
                cell.setOnClickPendingIntent(R.id.cell, cycleIntent(context, date.toEpochDay(), prayer))
                root.addView(R.id.cells, cell)
            }
            return root
        }

        private fun cycleIntent(context: Context, day: Long, prayer: Int): PendingIntent = PendingIntent.getBroadcast(
            context,
            prayer,
            Intent(context, SalatWidget::class.java)
                .setAction(ACTION_CYCLE)
                .setData(Uri.parse("salat:$day/$prayer"))
                .putExtra(EXTRA_DAY, day)
                .putExtra(EXTRA_PRAYER, prayer),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun newDayIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, SalatWidget::class.java).setAction(ACTION_NEW_DAY), PendingIntent.FLAG_IMMUTABLE,
        )
    }
}

fun Context.longDate(date: LocalDate): String =
    "${resources.getStringArray(R.array.weekdays)[date.dayOfWeek.value - 1]} ${shortDate(date)}"

fun Context.shortDate(date: LocalDate): String =
    "${date.dayOfMonth} ${resources.getStringArray(R.array.months)[date.monthValue - 1]} ${date.year}"
