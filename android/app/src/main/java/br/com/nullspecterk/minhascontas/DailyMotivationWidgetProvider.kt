package br.com.nullspecterk.minhascontas

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DailyMotivationWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { updateWidget(context, appWidgetManager, it) }
    }

    companion object {
        private val fallbackPhrases = listOf(
            "Um passo de cada vez, hoje já é um bom dia para organizar.",
            "Você não precisa resolver tudo hoje, só o próximo passo.",
            "Devagar também é progresso."
        )

        fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_daily_motivation)
            val phrases = loadPhrases(context)
            val calendar = Calendar.getInstance()
            val dayIndex = (calendar.get(Calendar.DAY_OF_YEAR) - 1) % phrases.size
            val phrase = phrases[dayIndex]
            val dateLabel = SimpleDateFormat(
                "EEEE, d 'de' MMMM",
                Locale("pt", "BR")
            ).format(Date())

            views.setTextViewText(R.id.widget_date, dateLabel)
            views.setTextViewText(R.id.widget_phrase, phrase)

            val openIntent = Intent(context, MainActivity::class.java)
            val openPendingIntent = PendingIntent.getActivity(
                context,
                widgetId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_open, openPendingIntent)

            manager.updateAppWidget(widgetId, views)
        }

        private fun loadPhrases(context: Context): List<String> {
            return try {
                val json = context.assets.open("daily-motivations.json")
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                val array = JSONArray(json)
                (0 until array.length())
                    .map { array.getString(it).trim() }
                    .filter { it.isNotEmpty() }
                    .takeIf { it.isNotEmpty() } ?: fallbackPhrases
            } catch (_: Exception) {
                fallbackPhrases
            }
        }

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, DailyMotivationWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            ids.forEach { updateWidget(context, manager, it) }
        }
    }
}
