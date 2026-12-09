package br.com.nullspecterk.minhascontas

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.text.NumberFormat
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class DailyMotivationWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateWidget(context, manager, it) }
        scheduleNextMidnight(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            ACTION_WIDGET_MIDNIGHT -> {
                updateAll(context)
                scheduleNextMidnight(context)
            }
        }
    }

    companion object {
        const val PREFS_NAME = "minhas_contas_widget"
        const val PREFS_SUMMARY = "summary_json"
        private const val ACTION_WIDGET_MIDNIGHT = "br.com.nullspecterk.minhascontas.ACTION_WIDGET_MIDNIGHT"
        private const val REQUEST_MIDNIGHT = 81405
        private const val FALLBACK = "Abra o app para atualizar"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, DailyMotivationWidgetProvider::class.java)
            manager.getAppWidgetIds(component).forEach { updateWidget(context, manager, it) }
            scheduleNextMidnight(context)
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_daily_motivation)
            val today = Calendar.getInstance()
            val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(today.time)
            val todayMonthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(today.time)
            val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(PREFS_SUMMARY, null)
            val summary = try {
                if (stored.isNullOrBlank()) null else JSONObject(stored)
            } catch (_: Exception) { null }
            val summaryMonthKey = summary?.optString("monthKey", "") ?: ""
            val deviceMonthKey = summary?.optString("deviceMonthKey", "") ?: ""
            val summaryDateKey = summary?.optString("syncDateKey", "") ?: ""
            // Mês selecionado no app pode ser histórico/futuro; o mês do aparelho
            // determina quando um resumo financeiro precisa ser atualizado.
            val summaryUsable = summary != null &&
                (summaryDateKey == todayKey || deviceMonthKey == todayMonthKey)
            val monthLabel = if (summaryUsable) summary?.optString("monthLabel", "") ?: "" else
                SimpleDateFormat("MMMM 'de' yyyy", Locale("pt", "BR")).format(today.time)
            val balance = if (summaryUsable) summary?.optString("balanceText", FALLBACK) ?: FALLBACK else FALLBACK
            val dataAvailable = summaryUsable && (summary?.optBoolean("dataAvailable", false) == true)
            val dayForMonth = if (summaryMonthKey == todayMonthKey) today.get(Calendar.DAY_OF_MONTH) else 1
            val nextBillInfo = if (dataAvailable) nextBill(summary, dayForMonth, summaryMonthKey)
                else NextBillInfo(FALLBACK)
            val phrase = phraseForToday(context, today)
            val dateLabel = SimpleDateFormat("dd MMM", Locale("pt", "BR"))
                .format(today.time).replace(".", "").uppercase(Locale("pt", "BR"))

            val monthValue = monthLabel.ifBlank { todayMonthKey }
            views.setTextViewText(R.id.widget_month, monthValue)
            views.setTextViewTextSize(
                R.id.widget_month,
                TypedValue.COMPLEX_UNIT_SP,
                if (monthValue.length > 18) 16f else 18f
            )
            views.setTextViewText(R.id.widget_date, dateLabel)

            val balanceValue = balance.ifBlank { FALLBACK }
            views.setTextViewText(R.id.widget_balance, balanceValue)
            val balanceTextSize = when {
                balanceValue == FALLBACK -> 13f
                balanceValue.length > 18 -> 18f
                balanceValue.length > 15 -> 20f
                balanceValue.length > 12 -> 22f
                else -> 25f
            }
            views.setTextViewTextSize(R.id.widget_balance, TypedValue.COMPLEX_UNIT_SP, balanceTextSize)

            val billName = nextBillInfo.name.ifBlank { FALLBACK }
            views.setTextViewText(R.id.widget_next_bill, billName)
            views.setTextViewTextSize(
                R.id.widget_next_bill,
                TypedValue.COMPLEX_UNIT_SP,
                if (billName.length > 22) 11f else 13f
            )
            views.setTextViewText(R.id.widget_next_amount, nextBillInfo.amount)
            val amountTextSize = when {
                nextBillInfo.amount.length > 17 -> 9f
                nextBillInfo.amount.length > 13 -> 10f
                else -> 12f
            }
            views.setTextViewTextSize(
                R.id.widget_next_amount,
                TypedValue.COMPLEX_UNIT_SP,
                amountTextSize
            )
            views.setTextViewText(R.id.widget_next_meta, nextBillInfo.meta)
            views.setTextViewText(R.id.widget_phrase, phrase)
            views.setViewVisibility(R.id.widget_next_amount, if (nextBillInfo.amount.isBlank()) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_next_meta, if (nextBillInfo.meta.isBlank()) View.GONE else View.VISIBLE)

            val openIntent = Intent(context, MainActivity::class.java)
            val openPendingIntent = PendingIntent.getActivity(
                context, widgetId, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPendingIntent)
            manager.updateAppWidget(widgetId, views)
        }

        private data class PendingBill(val name: String, val amount: Double, val day: Int)
        private data class NextBillInfo(
            val name: String,
            val amount: String = "",
            val meta: String = ""
        )

        private fun nextBill(summary: JSONObject?, todayDay: Int, monthKey: String): NextBillInfo {
            val billsJson = summary?.optJSONArray("pendingBills") ?: return NextBillInfo(
                summary?.optString("nextBillText", FALLBACK) ?: FALLBACK,
                "",
                summary?.optString("nextBillMeta", "") ?: ""
            )
            val bills = mutableListOf<PendingBill>()
            for (index in 0 until billsJson.length()) {
                val item = billsJson.optJSONObject(index) ?: continue
                val name = item.optString("name", "Conta").take(60)
                val amount = item.optDouble("amount", Double.NaN)
                val day = item.optInt("day", 0)
                if (name.isNotBlank() && amount.isFinite() && amount >= 0 && day in 0..31) {
                    bills += PendingBill(name, amount, day)
                }
            }
            if (bills.isEmpty()) {
                return if (summary?.optBoolean("dataAvailable", false) == true)
                    NextBillInfo("Nenhuma conta pendente") else NextBillInfo(FALLBACK)
            }
            val overdue = bills.filter { it.day in 1 until todayDay }.minByOrNull { it.day }
            val next = overdue
                ?: bills.filter { it.day >= todayDay && it.day > 0 }.minByOrNull { it.day }
                ?: bills.firstOrNull { it.day == 0 }
                ?: bills.first()
            val money = NumberFormat.getCurrencyInstance(Locale("pt", "BR")).format(next.amount)
            val monthNumber = monthKey.substringAfter('-', "").toIntOrNull()?.coerceIn(1, 12) ?: 1
            val monthDate = Calendar.getInstance().apply {
                clear()
                set(2000, monthNumber - 1, 1)
            }.time
            val monthShort = SimpleDateFormat("MMM", Locale("pt", "BR"))
                .format(monthDate).replace(".", "").uppercase(Locale("pt", "BR"))
            val meta = when {
                next.day == 0 -> "Vencimento não informado"
                overdue != null -> String.format(Locale("pt", "BR"), "Vencida · venceu dia %02d/%s", next.day, monthShort)
                else -> String.format(Locale("pt", "BR"), "Vence dia %02d/%s", next.day, monthShort)
            }
            return NextBillInfo(next.name, money, meta)
        }

        private fun phraseForToday(context: Context, calendar: Calendar): String {
            val phrases = try {
                val json = context.assets.open("daily-motivations.json")
                    .bufferedReader(Charsets.UTF_8).use { it.readText() }
                val array = JSONArray(json)
                (0 until array.length()).map { array.optString(it).trim() }.filter { it.isNotEmpty() }
            } catch (_: Exception) { emptyList() }
            if (phrases.isEmpty()) return "Um passo de cada vez."
            // Sete datas consecutivas usam sete índices diferentes; a lista tem 100.
            val localDateAsUtc = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH), 0, 0, 0)
            }
            val daySerial = TimeUnit.MILLISECONDS.toDays(localDateAsUtc.timeInMillis)
            val index = Math.floorMod(daySerial, phrases.size.toLong()).toInt()
            return phrases[index]
        }

        private fun scheduleNextMidnight(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, DailyMotivationWidgetProvider::class.java).setAction(ACTION_WIDGET_MIDNIGHT)
            val pending = PendingIntent.getBroadcast(
                context, REQUEST_MIDNIGHT, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val next = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 5)
                set(Calendar.MILLISECOND, 0)
            }
            // Alarme não exato; o Android pode atrasá-lo um pouco durante o Doze.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pending)
            } else {
                @Suppress("DEPRECATION")
                alarmManager.set(AlarmManager.RTC_WAKEUP, next.timeInMillis, pending)
            }
        }
    }
}
