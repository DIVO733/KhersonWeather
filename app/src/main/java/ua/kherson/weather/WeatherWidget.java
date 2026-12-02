package ua.kherson.weather;

import android.app.*;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;
import android.graphics.Color;

import org.json.JSONObject;

public class WeatherWidget extends AppWidgetProvider {

    private static final String REFRESH =
        "ua.kherson.weather.REFRESH_WIDGET";

    @Override
    public void onUpdate(
        Context context,
        AppWidgetManager manager,
        int[] ids) {

        WeatherWorker.schedule(context);

        updateAll(context);

        long updated = MainActivity.cache(context)
            .getLong("updated", 0);

        if (System.currentTimeMillis()
            - updated >= 10800000L) {

            WeatherWorker.refreshNow(context);
        }
    }

    @Override
    public void onReceive(
        Context context,
        Intent intent) {

        super.onReceive(context, intent);

        if (REFRESH.equals(intent.getAction())) {

            AppWidgetManager manager =
                AppWidgetManager.getInstance(context);

            int[] ids = manager.getAppWidgetIds(

                new ComponentName(
                    context, WeatherWidget.class));

            for (int id : ids) {

                RemoteViews views = new RemoteViews(

                    context.getPackageName(),

                    R.layout.weather_widget);

                views.setTextViewText(

                    R.id.widget_updated,

                    "Обновление...");

                manager.partiallyUpdateAppWidget(
                    id, views);
            }

            WeatherWorker.refreshNow(context);
        }
    }

    static void updateAll(Context context) {

        AppWidgetManager manager =
            AppWidgetManager.getInstance(context);

        int[] ids = manager.getAppWidgetIds(

            new ComponentName(
                context, WeatherWidget.class));

        SharedPreferences prefs =
            MainActivity.cache(context);

        int opacity = prefs.getInt(
            "widget_opacity", 90);

        opacity = Math.max(
            0, Math.min(100, opacity));

        int background = Color.argb(

            Math.round(opacity * 255 / 100f),

            16, 25, 35);

        for (int id : ids) {

            RemoteViews views = new RemoteViews(

                context.getPackageName(),

                R.layout.weather_widget);

            views.setInt(

                R.id.widget_root,

                "setBackgroundColor",

                background);

            // Открытие приложения.

            Intent openIntent = new Intent(

                context, MainActivity.class);

            PendingIntent openPending =
                PendingIntent.getActivity(

                    context,

                    0,

                    openIntent,

                    PendingIntent.FLAG_UPDATE_CURRENT
                    | PendingIntent.FLAG_IMMUTABLE);

            views.setOnClickPendingIntent(

                R.id.widget_root,

                openPending);

            // Ручное обновление виджета.

            Intent refreshIntent = new Intent(

                context, WeatherWidget.class);

            refreshIntent.setAction(REFRESH);

            PendingIntent refreshPending =
                PendingIntent.getBroadcast(

                    context,

                    1,

                    refreshIntent,

                    PendingIntent.FLAG_UPDATE_CURRENT
                    | PendingIntent.FLAG_IMMUTABLE);

            views.setOnClickPendingIntent(

                R.id.widget_refresh,

                refreshPending);

            try {

                String raw = prefs.getString(
                    "data", "");

                JSONObject c = new JSONObject(raw)
                    .getJSONObject("current");

                int code = c.optInt(
                    "weather_code", -1);

                boolean day =
                    c.optInt("is_day", 1) == 1;

                double forecast =
                    c.optDouble("temperature_2m");

                String source = prefs.getString(

                    "display_source",

                    "Open-Meteo Auto");

                // Основная температура прогноза.

                views.setTextViewText(

                    R.id.widget_temp,

                    MainActivity.icon(code, day)

                    + " "

                    + MainActivity.temp(forecast));

                // Фактическая температура,
                // если измерение не устарело.

                if (WeatherObservations
                    .isFresh(context)) {

                    double actual =
                        WeatherObservations
                            .latestTemperature(context);

                    views.setTextViewText(

                        R.id.widget_feels,

                        "Факт: "

                        + MainActivity.precise(actual));

                } else {

                    views.setTextViewText(

                        R.id.widget_feels,

                        "Ощущается "

                        + MainActivity.temp(

                            c.optDouble(
                                "apparent_temperature")));
                }

                // Ветер.

                views.setTextViewText(

                    R.id.widget_wind,

                    "Ветер "

                    + MainActivity.dir(

                        c.optDouble(
                            "wind_direction_10m"))

                    + " "

                    + MainActivity.num(

                        c.optDouble(
                            "wind_speed_10m"))

                    + " м/с");

                // Атмосферное давление.

                views.setTextViewText(

                    R.id.widget_pressure,

                    MainActivity.integer(

                        c.optDouble(
                            "surface_pressure"))

                    + " гПа");

                // Источник и время обновления.

                long updated = prefs.getLong(
                    "updated", 0);

                if ("Open-Meteo Auto".equals(source))
                    source = "Auto";

                String label = source

                    + " · "

                    + MainActivity.date(
                        updated, "dd.MM HH:mm");

                if (System.currentTimeMillis()
                    - updated > 21600000L) {

                    label = "⚠ " + label;
                }

                views.setTextViewText(

                    R.id.widget_updated,

                    label);

            } catch (Exception e) {

                views.setTextViewText(
                    R.id.widget_temp, "—°");

                views.setTextViewText(
                    R.id.widget_feels, "Нет данных");

                views.setTextViewText(
                    R.id.widget_wind, "Ветер —");

                views.setTextViewText(
                    R.id.widget_pressure, "— гПа");

                views.setTextViewText(
                    R.id.widget_updated,
                    "Ожидание прогноза");
            }

            manager.updateAppWidget(id, views);
        }
    }
}
