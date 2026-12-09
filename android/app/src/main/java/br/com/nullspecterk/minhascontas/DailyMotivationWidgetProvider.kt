package br.com.nullspecterk.minhascontas

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class DailyMotivationWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Usa os IDs fornecidos pelo launcher: são a fonte confiável durante a primeira inclusão.
        updateWidgets(context.applicationContext, manager, ids)
    }

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        runCatching { scheduleNextMidnight(context.applicationContext) }
            .onFailure { Log.e(TAG, "Não foi possível agendar a atualização inicial da meia-noite.", it) }
    }

    override fun onDisabled(context: Context) {
        cancelMidnight(context)
        super.onDisabled(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        runCatching { updateWidget(context.applicationContext, appWidgetManager, appWidgetId) }
            .onFailure { Log.e(TAG, "Não foi possível redesenhar o widget após redimensionar.", it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            ACTION_WIDGET_MIDNIGHT -> updateAll(context)
        }
    }

    companion object {
        const val PREFS_NAME = "minhas_contas_widget"
        const val PREFS_SUMMARY = "summary_json"

        private const val TAG = "MinhaContasWidget"
        private const val ACTION_WIDGET_MIDNIGHT =
            "br.com.nullspecterk.minhascontas.ACTION_WIDGET_MIDNIGHT"
        private const val REQUEST_MIDNIGHT = 81405

        private const val FALLBACK = "Abra o app para atualizar"
        private const val FALLBACK_AMOUNT = "—"
        private const val FALLBACK_DUE = "Dados ainda não sincronizados"

        private val ALLOWED_THEMES = setOf(
            "ameixa", "lavanda", "rosa", "salvia", "noite",
            "oceano", "menta", "areia", "terracota", "grafite"
        )

        private data class WidgetPalette(
            val rootBackground: Int,
            val balanceBackground: Int,
            val softBackground: Int,
            val ink: Int,
            val muted: Int,
            val primary: Int,
            val accent: Int,
            val onPrimary: Int,
            val panelLabel: Int,
            val phraseText: Int,
            val line: Int
        )

        private data class PendingBill(
            val name: String,
            val amount: Double,
            val day: Int
        )

        private data class NextBillInfo(
            val name: String,
            val amount: String,
            val meta: String
        )

        fun updateAll(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val component = ComponentName(appContext, DailyMotivationWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            updateWidgets(appContext, manager, ids)
        }

        private fun updateWidgets(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray
        ) {
            if (ids.isEmpty()) return

            ids.distinct().forEach { widgetId ->
                runCatching {
                    updateWidget(context, manager, widgetId)
                }.onFailure { error ->
                    Log.e(TAG, "Falha ao atualizar o widget $widgetId; mantendo o layout inicial simples.", error)
                    runCatching {
                        updateFallbackWidget(context, manager, widgetId)
                    }.onFailure { fallbackError ->
                        Log.e(TAG, "Falha também no layout inicial do widget $widgetId.", fallbackError)
                    }
                }
            }

            runCatching { scheduleNextMidnight(context) }
                .onFailure { Log.e(TAG, "Falha ao programar a próxima atualização do widget.", it) }
        }

        private fun updateWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int
        ) {
            val today = Calendar.getInstance()
            val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(today.time)
            val todayMonthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(today.time)

            val stored = runCatching {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(PREFS_SUMMARY, null)
            }.getOrNull()

            val summary = stored
                ?.takeIf { it.isNotBlank() }
                ?.let { runCatching { JSONObject(it) }.getOrNull() }

            val summaryMonthKey = safeText(summary, "monthKey", "", 7)
            val deviceMonthKey = safeText(summary, "deviceMonthKey", "", 7)
            val summaryDateKey = safeText(summary, "syncDateKey", "", 10)

            // O mês selecionado no app pode ser histórico. O mês do aparelho
            // permite preservar esse resumo enquanto ele ainda pertence ao mês atual.
            val summaryUsable = summary != null &&
                (summaryDateKey == todayKey || deviceMonthKey == todayMonthKey)

            val dataAvailable = summaryUsable &&
                runCatching { summary?.optBoolean("dataAvailable", false) == true }.getOrDefault(false)

            // Sem sincronização ainda, não envia o layout completo nem ações de tema.
            // O launcher recebe somente o RemoteViews mínimo configurado como initialLayout.
            if (!dataAvailable) {
                Log.i(TAG, "Widget $widgetId sem dados sincronizados; exibindo fallback inicial.")
                updateFallbackWidget(context, manager, widgetId)
                return
            }

            val views = RemoteViews(context.packageName, R.layout.widget_daily_motivation)
            val themeName = safeText(summary, "theme", "ameixa", 16)
                .lowercase(Locale.ROOT)
                .takeIf { it in ALLOWED_THEMES } ?: "ameixa"
            val palette = paletteFor(themeName)
            applyPalette(views, palette)

            val deviceMonthLabel = titleCase(
                SimpleDateFormat("MMMM 'de' yyyy", Locale("pt", "BR")).format(today.time)
            )
            val monthValue = if (summaryUsable) {
                safeText(summary, "monthLabel", deviceMonthLabel, 48)
                    .ifBlank { deviceMonthLabel }
            } else {
                deviceMonthLabel
            }

            val balanceValue = if (summaryUsable) {
                safeText(summary, "balanceText", FALLBACK, 64)
            } else {
                FALLBACK
            }

            val monthForBills = summaryMonthKey.takeIf { it.matches(Regex("^\\d{4}-(0[1-9]|1[0-2])$")) }
                ?: todayMonthKey
            val dayForBills = if (monthForBills == todayMonthKey) {
                today.get(Calendar.DAY_OF_MONTH)
            } else {
                1
            }

            val nextBillInfo = nextBill(summary, dayForBills, monthForBills)

            val phrase = phraseForToday(context, today)
            val dateLabel = SimpleDateFormat("dd MMM", Locale("pt", "BR"))
                .format(today.time)
                .replace(".", "")
                .uppercase(Locale("pt", "BR"))

            views.setTextViewText(R.id.widget_month, monthValue)
            views.setTextViewTextSize(
                R.id.widget_month,
                TypedValue.COMPLEX_UNIT_SP,
                when {
                    monthValue.length > 22 -> 13f
                    monthValue.length > 18 -> 15f
                    else -> 17f
                }
            )

            views.setTextViewText(R.id.widget_date, dateLabel)

            views.setTextViewText(R.id.widget_balance, balanceValue)
            views.setTextViewTextSize(
                R.id.widget_balance,
                TypedValue.COMPLEX_UNIT_SP,
                when {
                    balanceValue == FALLBACK -> 13f
                    balanceValue.length > 20 -> 15f
                    balanceValue.length > 17 -> 17f
                    balanceValue.length > 14 -> 19f
                    balanceValue.length > 11 -> 22f
                    else -> 25f
                }
            )

            views.setTextViewText(
                R.id.widget_next_bill,
                nextBillInfo.name.ifBlank { FALLBACK }
            )
            views.setTextViewTextSize(
                R.id.widget_next_bill,
                TypedValue.COMPLEX_UNIT_SP,
                when {
                    nextBillInfo.name.length > 30 -> 10f
                    nextBillInfo.name.length > 21 -> 11f
                    else -> 13f
                }
            )

            views.setTextViewText(
                R.id.widget_next_amount,
                nextBillInfo.amount.ifBlank { FALLBACK_AMOUNT }
            )
            views.setTextViewTextSize(
                R.id.widget_next_amount,
                TypedValue.COMPLEX_UNIT_SP,
                when {
                    nextBillInfo.amount.length > 18 -> 8f
                    nextBillInfo.amount.length > 15 -> 9f
                    nextBillInfo.amount.length > 12 -> 10f
                    else -> 12f
                }
            )

            views.setTextViewText(
                R.id.widget_next_meta,
                nextBillInfo.meta.ifBlank { FALLBACK_DUE }
            )
            views.setTextViewText(R.id.widget_phrase, phrase)

            // Os três campos da próxima conta ficam visíveis também nos fallbacks:
            // nome, valor e vencimento nunca recebem conteúdo nulo/vazio.
            views.setViewVisibility(R.id.widget_next_amount, View.VISIBLE)
            views.setViewVisibility(R.id.widget_next_meta, View.VISIBLE)
            views.setViewVisibility(R.id.widget_phrase, View.VISIBLE)

            val openIntent = Intent(context, MainActivity::class.java)
            val openPendingIntent = PendingIntent.getActivity(
                context,
                widgetId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPendingIntent)

            manager.updateAppWidget(widgetId, views)
        }

        private fun updateFallbackWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int
        ) {
            val views = RemoteViews(context.packageName, R.layout.widget_daily_motivation_fallback)
            val today = Calendar.getInstance()
            val month = titleCase(
                SimpleDateFormat("MMMM 'de' yyyy", Locale("pt", "BR")).format(today.time)
            )
            val date = SimpleDateFormat("dd MMM", Locale("pt", "BR"))
                .format(today.time).replace(".", "").uppercase(Locale("pt", "BR"))

            views.setTextViewText(R.id.widget_fallback_month, month)
            views.setTextViewText(R.id.widget_fallback_date, date)
            views.setTextViewText(R.id.widget_fallback_balance, FALLBACK)
            views.setTextViewText(R.id.widget_fallback_bill, FALLBACK)
            views.setTextViewText(R.id.widget_fallback_amount, FALLBACK_AMOUNT)
            views.setTextViewText(R.id.widget_fallback_due, FALLBACK_DUE)
            views.setTextViewText(R.id.widget_fallback_phrase, phraseForToday(context, today))

            val openPendingIntent = PendingIntent.getActivity(
                context,
                widgetId,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_fallback_root, openPendingIntent)
            manager.updateAppWidget(widgetId, views)
        }

        private fun applyPalette(views: RemoteViews, palette: WidgetPalette) {
            // setBackgroundResource preserva os cantos e bordas definidos nos drawables.
            views.setInt(R.id.widget_root, "setBackgroundResource", palette.rootBackground)
            views.setInt(R.id.widget_balance_panel, "setBackgroundResource", palette.balanceBackground)
            views.setInt(R.id.widget_date, "setBackgroundResource", palette.softBackground)
            views.setInt(R.id.widget_phrase_panel, "setBackgroundResource", palette.softBackground)
            views.setInt(R.id.widget_phrase_bar, "setBackgroundColor", palette.accent)

            views.setTextColor(R.id.widget_month, palette.ink)
            views.setTextColor(R.id.widget_date, palette.primary)
            views.setTextColor(R.id.widget_balance_label, palette.panelLabel)
            views.setTextColor(R.id.widget_balance, palette.onPrimary)
            views.setTextColor(R.id.widget_bill_label, palette.accent)
            views.setTextColor(R.id.widget_next_bill, palette.ink)
            views.setTextColor(R.id.widget_next_amount, palette.primary)
            views.setTextColor(R.id.widget_next_meta, palette.muted)
            views.setTextColor(R.id.widget_phrase_label, palette.accent)
            views.setTextColor(R.id.widget_phrase, palette.phraseText)
            views.setInt(R.id.widget_divider, "setBackgroundColor", palette.line)
        }

        private fun paletteFor(theme: String): WidgetPalette = when (theme) {
            "lavanda" -> WidgetPalette(
                R.drawable.widget_bg_lavanda, R.drawable.widget_panel_lavanda, R.drawable.widget_soft_lavanda,
                color("#231F38"), color("#615A7D"), color("#4C3F8A"), color("#8A3D6B"),
                Color.WHITE, color("#E8E5FB"), color("#433D5E"), color("#E9E6F3")
            )
            "rosa" -> WidgetPalette(
                R.drawable.widget_bg_rosa, R.drawable.widget_panel_rosa, R.drawable.widget_soft_rosa,
                color("#2E1A1E"), color("#6F5559"), color("#8A3B4B"), color("#5B2A4F"),
                Color.WHITE, color("#F8E8EB"), color("#53393E"), color("#F0E1DD")
            )
            "salvia" -> WidgetPalette(
                R.drawable.widget_bg_salvia, R.drawable.widget_panel_salvia, R.drawable.widget_soft_salvia,
                color("#1F2A23"), color("#5A675E"), color("#3F5E4C"), color("#8A3D52"),
                Color.WHITE, color("#E2EDE5"), color("#3C4A40"), color("#E3E7DD")
            )
            "noite" -> WidgetPalette(
                R.drawable.widget_bg_noite, R.drawable.widget_panel_noite, R.drawable.widget_soft_noite,
                color("#F6EEF4"), color("#BFAEC0"), color("#E3B6D4"), color("#F0A3B5"),
                color("#2A1426"), color("#6D455F"), color("#E2D3DE"), color("#4A3A52")
            )
            "oceano" -> WidgetPalette(
                R.drawable.widget_bg_oceano, R.drawable.widget_panel_oceano, R.drawable.widget_soft_oceano,
                color("#1C2E3A"), color("#617786"), color("#225F8A"), color("#3C7B6C"),
                Color.WHITE, color("#E5F0F7"), color("#3B5363"), color("#DCE7EE")
            )
            "menta" -> WidgetPalette(
                R.drawable.widget_bg_menta, R.drawable.widget_panel_menta, R.drawable.widget_soft_menta,
                color("#20342A"), color("#607668"), color("#34745A"), color("#66894E"),
                Color.WHITE, color("#E5F1E8"), color("#3C5849"), color("#DDE9E0")
            )
            "areia" -> WidgetPalette(
                R.drawable.widget_bg_areia, R.drawable.widget_panel_areia, R.drawable.widget_soft_areia,
                color("#342B1E"), color("#776A58"), color("#896B37"), color("#A45E45"),
                Color.WHITE, color("#F7F0E1"), color("#5B4E3B"), color("#ECE3D2")
            )
            "terracota" -> WidgetPalette(
                R.drawable.widget_bg_terracota, R.drawable.widget_panel_terracota, R.drawable.widget_soft_terracota,
                color("#35231E"), color("#7A6259"), color("#A34F38"), color("#6D7151"),
                Color.WHITE, color("#F7EAE2"), color("#5E4138"), color("#EEDFD7")
            )
            "grafite" -> WidgetPalette(
                R.drawable.widget_bg_grafite, R.drawable.widget_panel_grafite, R.drawable.widget_soft_grafite,
                color("#F1F3F5"), color("#AAB4BE"), color("#B5C4D5"), color("#75B8A5"),
                color("#20242A"), color("#303841"), color("#D2D8DE"), color("#414A54")
            )
            else -> WidgetPalette(
                R.drawable.widget_daily_motivation_bg, R.drawable.widget_balance_panel_bg, R.drawable.widget_date_chip_bg,
                color("#2A1A28"), color("#6A5667"), color("#5B2A4F"), color("#9B3A53"),
                Color.WHITE, color("#EBDCE7"), color("#4A3847"), color("#EEE4E1")
            )
        }

        private fun color(value: String): Int = Color.parseColor(value)

        private fun safeText(
            json: JSONObject?,
            key: String,
            fallback: String,
            maxLength: Int
        ): String {
            if (json == null || json.isNull(key)) return fallback
            val raw = runCatching { json.optString(key, fallback) }
                .getOrNull()
                ?.trim()
                ?: return fallback
            if (raw.isBlank() || raw.equals("null", ignoreCase = true)) return fallback
            val cleaned = raw
                .replace(Regex("[\\p{Cc}\\p{Cf}]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            return cleaned.take(maxLength).ifBlank { fallback }
        }

        private fun titleCase(value: String): String = value.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale("pt", "BR")) else it.toString()
        }

        private fun nextBill(
            summary: JSONObject?,
            todayDay: Int,
            monthKey: String
        ): NextBillInfo {
            val billsJson = summary?.optJSONArray("pendingBills")
            if (billsJson == null) {
                val legacy = safeText(summary, "nextBillText", FALLBACK, 100)
                val parts = legacy.split(" · ", limit = 2)
                val name = parts.firstOrNull()?.takeIf { it.isNotBlank() } ?: FALLBACK
                val amount = parts.getOrNull(1)?.takeIf { it.isNotBlank() } ?: FALLBACK_AMOUNT
                val due = safeText(summary, "nextBillMeta", "Vencimento não informado", 64)
                return NextBillInfo(name, amount, due)
            }

            val bills = mutableListOf<PendingBill>()
            for (index in 0 until minOf(billsJson.length(), 30)) {
                val item = billsJson.optJSONObject(index) ?: continue
                val name = safeText(item, "name", "", 60)
                val amount = runCatching { item.optDouble("amount", Double.NaN) }
                    .getOrDefault(Double.NaN)
                val day = runCatching { item.optInt("day", 0) }.getOrDefault(0)

                if (
                    name.isNotBlank() &&
                    amount.isFinite() &&
                    amount >= 0.0 &&
                    day in 0..31
                ) {
                    bills += PendingBill(name, amount, day)
                }
            }

            if (bills.isEmpty()) {
                val hasData = runCatching { summary?.optBoolean("dataAvailable", false) == true }
                    .getOrDefault(false)
                return if (hasData) {
                    NextBillInfo("Nenhuma conta pendente", FALLBACK_AMOUNT, "Tudo em dia")
                } else {
                    NextBillInfo(FALLBACK, FALLBACK_AMOUNT, FALLBACK_DUE)
                }
            }

            val overdue = bills
                .filter { it.day in 1 until todayDay }
                .minByOrNull { it.day }
            val next = overdue
                ?: bills.filter { it.day >= todayDay && it.day > 0 }.minByOrNull { it.day }
                ?: bills.firstOrNull { it.day == 0 }
                ?: bills.first()

            val money = NumberFormat.getCurrencyInstance(Locale("pt", "BR"))
                .format(next.amount)
            val monthNumber = monthKey.substringAfter('-', "")
                .toIntOrNull()
                ?.takeIf { it in 1..12 }
                ?: Calendar.getInstance().get(Calendar.MONTH) + 1
            val monthDate = Calendar.getInstance().apply {
                clear()
                set(2000, monthNumber - 1, 1)
            }.time
            val monthShort = SimpleDateFormat("MMM", Locale("pt", "BR"))
                .format(monthDate)
                .replace(".", "")
                .uppercase(Locale("pt", "BR"))

            val meta = when {
                next.day == 0 -> "Vencimento não informado"
                overdue != null -> String.format(
                    Locale("pt", "BR"),
                    "Vencida · venceu dia %02d/%s",
                    next.day,
                    monthShort
                )
                else -> String.format(
                    Locale("pt", "BR"),
                    "Vence dia %02d/%s",
                    next.day,
                    monthShort
                )
            }

            return NextBillInfo(next.name, money, meta)
        }

        private fun phraseForToday(context: Context, calendar: Calendar): String {
            val phrases = runCatching {
                context.assets.open("daily-motivations.json")
                    .bufferedReader(Charsets.UTF_8)
                    .use { reader ->
                        val array = JSONArray(reader.readText())
                        (0 until array.length())
                            .mapNotNull { index ->
                                if (array.isNull(index)) null
                                else array.optString(index, "").trim()
                            }
                            .filter {
                                it.isNotBlank() &&
                                    !it.equals("null", ignoreCase = true)
                            }
                    }
            }.getOrDefault(emptyList())

            if (phrases.isEmpty()) return "Um passo de cada vez."

            val localDateAsUtc = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(
                    calendar.get(Calendar.YEAR),
                    calendar.get(Calendar.MONTH),
                    calendar.get(Calendar.DAY_OF_MONTH),
                    0,
                    0,
                    0
                )
            }
            val daySerial = TimeUnit.MILLISECONDS.toDays(localDateAsUtc.timeInMillis)
            val index = Math.floorMod(daySerial, phrases.size.toLong()).toInt()
            return phrases[index].take(140).ifBlank { "Um passo de cada vez." }
        }

        private fun scheduleNextMidnight(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, DailyMotivationWidgetProvider::class.java)
                .setAction(ACTION_WIDGET_MIDNIGHT)
            val pending = PendingIntent.getBroadcast(
                context,
                REQUEST_MIDNIGHT,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val next = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 5)
                set(Calendar.MILLISECOND, 0)
            }

            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    // O Android pode postergar alarmes não exatos durante o modo Doze.
                    alarmManager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        next.timeInMillis,
                        pending
                    )
                } else {
                    @Suppress("DEPRECATION")
                    alarmManager.set(AlarmManager.RTC_WAKEUP, next.timeInMillis, pending)
                }
            }.onFailure {
                Log.e(TAG, "Não foi possível programar a atualização da meia-noite.", it)
            }
        }

        private fun cancelMidnight(context: Context) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
            val intent = Intent(context, DailyMotivationWidgetProvider::class.java)
                .setAction(ACTION_WIDGET_MIDNIGHT)
            val pending = PendingIntent.getBroadcast(
                context,
                REQUEST_MIDNIGHT,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            pending?.let {
                alarmManager.cancel(it)
                it.cancel()
            }
        }
    }
}
